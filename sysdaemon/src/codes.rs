// Copyright (C) 2026 Zexshia
//
// This program is free software: you can redistribute it and/or modify
// it under the terms of the GNU General Public License as published by
// the Free Software Foundation, version 3.
//
// This program is distributed in the hope that it will be useful,
// but WITHOUT ANY WARRANTY; without even the implied warranty of
// MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
// GNU General Public License for more details.
//
// You should have received a copy of the GNU General Public License
// along with this program.  If not, see <https://www.gnu.org/licenses/>.
//
// ---------------- transaction codes (cache + native VDEX/DEX resolver) ----------------
use std::ffi::CString;
use std::fs;
use std::sync::OnceLock;

use crate::log::{debug, error, info, warn};

pub(crate) struct Codes {
    pub(crate) reg: u32, pub(crate) fg_act: u32, pub(crate) fg_svc: u32,
    pub(crate) died: u32, pub(crate) pm_name: u32,
    pub(crate) is_interactive: u32, pub(crate) is_saver: u32, pub(crate) get_zen: u32,
    pub(crate) disp_reg: u32, pub(crate) bat_prop: u32,
    /// IDisplayManager.getDisplayInfo -> actual refresh rate
    pub(crate) get_display_info: u32,
    /// optional
    pub(crate) proc_started: u32, pub(crate) app_label: u32,
    /// IActivityManager.getRecentTasks (the recents of the task manager)
    pub(crate) recent_tasks: u32,
    /// IActivityTaskManager.getTasks (all tasks, the full recents list)
    pub(crate) tasks: u32,
    /// IActivityTaskManager.getFocusedRootTaskInfo (the task on screen);
    /// Android 10-11's getFocusedStackInfo is used as the fallback.
    pub(crate) focused_task: u32,
    /// IWindowManager.registerTaskFpsCallback / unregisterTaskFpsCallback (Android 13+)
    pub(crate) wm_reg_fps: u32,
    pub(crate) wm_unreg_fps: u32,
    /// ITaskFpsCallback.onFpsReported (defaults to FIRST_CALL_TRANSACTION = 1)
    pub(crate) fps_cb_reported: u32,
}
static CODES: OnceLock<Codes> = OnceLock::new();
pub(crate) fn codes() -> &'static Codes { CODES.get().unwrap() }
/// `None` before [`load_codes`] ran (used by the `--label` self test).
pub(crate) fn codes_opt() -> Option<&'static Codes> { CODES.get() }
pub(crate) fn set_codes(c: Codes) { let _ = CODES.set(c); }

impl Codes {
    /// All-zero table used when resolution fails at startup: every caller
    /// treats code 0 as unavailable, so the daemon can degrade instead of
    /// exiting when binder features cannot be resolved on a ROM.
    pub(crate) fn empty() -> Self {
        Self {
            reg: 0, fg_act: 0, fg_svc: 0, died: 0, pm_name: 0,
            is_interactive: 0, is_saver: 0, get_zen: 0, disp_reg: 0, bat_prop: 0,
            get_display_info: 0, proc_started: 0, app_label: 0, recent_tasks: 0,
            tasks: 0, focused_task: 0, wm_reg_fps: 0, wm_unreg_fps: 0, fps_cb_reported: 0,
        }
    }
}

const Q: [&str; 18] = [
    "android.app.IActivityManager.Stub::TRANSACTION_registerProcessObserver",
    "android.app.IProcessObserver.Stub::TRANSACTION_onForegroundActivitiesChanged",
    "android.app.IProcessObserver.Stub::TRANSACTION_onForegroundServicesChanged",
    "android.app.IProcessObserver.Stub::TRANSACTION_onProcessDied",
    "android.content.pm.IPackageManager.Stub::TRANSACTION_getNameForUid",
    "android.os.IPowerManager.Stub::TRANSACTION_isInteractive",
    "android.os.IPowerManager.Stub::TRANSACTION_isPowerSaveMode",
    "android.app.INotificationManager.Stub::TRANSACTION_getZenMode",
    "android.hardware.display.IDisplayManager.Stub::TRANSACTION_registerCallback",
    "android.os.IBatteryPropertiesRegistrar.Stub::TRANSACTION_getProperty",
    "android.hardware.display.IDisplayManager.Stub::TRANSACTION_getDisplayInfo",
    "android.app.IProcessObserver.Stub::TRANSACTION_onProcessStarted",
    "android.app.IActivityManager.Stub::TRANSACTION_getRecentTasks",
    "android.app.IActivityTaskManager.Stub::TRANSACTION_getTasks",
    "android.app.IActivityTaskManager.Stub::TRANSACTION_getFocusedRootTaskInfo",
    "android.view.IWindowManager.Stub::TRANSACTION_registerTaskFpsCallback",
    "android.view.IWindowManager.Stub::TRANSACTION_unregisterTaskFpsCallback",
    "android.window.ITaskFpsCallback.Stub::TRANSACTION_onFpsReported",
];

// Removed from the AIDL in Android 16, so it is only queried on older ROMs.
const LABEL_Q: &str = "android.content.pm.IPackageManager.Stub::TRANSACTION_getApplicationLabel";

// Android 10-11 have getFocusedStackInfo; Android 12 renamed it to
// getFocusedRootTaskInfo. Only the one that exists is queried.
const FOCUSED_STACK_Q: &str =
    "android.app.IActivityTaskManager.Stub::TRANSACTION_getFocusedStackInfo";

#[cfg(target_os = "android")]
unsafe extern "C" {
    fn __system_property_get(name: *const libc::c_char, value: *mut libc::c_char) -> libc::c_int;
}

fn prop(k: &str) -> String {
    #[cfg(target_os = "android")]
    {
        let Ok(cname) = CString::new(k) else {
            return String::new();
        };
        let mut buf = [0u8; 92]; // PROP_VALUE_MAX
        let len = unsafe {
            __system_property_get(cname.as_ptr(), buf.as_mut_ptr() as *mut libc::c_char)
        };
        if len > 0 {
            let n = (len as usize).min(buf.len());
            return String::from_utf8_lossy(&buf[..n]).trim().to_string();
        }
        String::new()
    }
    #[cfg(not(target_os = "android"))]
    {
        let _ = CString::new(k);
        String::new()
    }
}

/// `ro.build.version.sdk`, cached. 0 when the property is missing, which makes
/// callers pick the most conservative argument list.
pub(crate) fn android_sdk() -> u32 {
    static SDK: OnceLock<u32> = OnceLock::new();
    *SDK.get_or_init(|| prop("ro.build.version.sdk").parse().unwrap_or(0))
}

fn parse_codes(text: &str, with_label: bool) -> Option<Codes> {
    let get = |q: &str| text.lines().find_map(|l| {
        let (k, v) = l.rsplit_once(' ')?;
        if k == q { v.parse::<u32>().ok() } else { None }
    }).unwrap_or(0);
    let c = Codes {
        reg: get(Q[0]), fg_act: get(Q[1]), fg_svc: get(Q[2]),
        died: get(Q[3]), pm_name: get(Q[4]),
        is_interactive: get(Q[5]), is_saver: get(Q[6]), get_zen: get(Q[7]),
        disp_reg: get(Q[8]),
        bat_prop: get(Q[9]),
        get_display_info: get(Q[10]),
        proc_started: get(Q[11]),
        app_label: if with_label { get(LABEL_Q) } else { 0 },
        recent_tasks: get(Q[12]),
        tasks: get(Q[13]),
        // Android 10-11 only have getFocusedStackInfo; Android 12 renamed it.
        focused_task: {
            let root = get(Q[14]);
            if root != 0 { root } else { get(FOCUSED_STACK_Q) }
        },
        wm_reg_fps: get(Q[15]),
        wm_unreg_fps: get(Q[16]),
        fps_cb_reported: {
            let cb = get(Q[17]);
            if cb != 0 { cb } else { 1 }
        },
    };
    // bat_prop, wm_*_fps, proc_started, app_label, focused_task are optional
    let req = [c.reg, c.fg_act, c.died, c.pm_name,
               c.is_interactive, c.is_saver, c.get_zen, c.disp_reg];
    req.iter().all(|&v| v != 0).then_some(c)
}

fn log_codes(c: &Codes) {
    info!("transaction codes: registerProcessObserver={} fgActivities={} fgServices={} processDied={} getNameForUid={}",
          c.reg, c.fg_act, c.fg_svc, c.died, c.pm_name);
    info!("transaction codes: isInteractive={} isPowerSaveMode={} getZenMode={} registerDisplayCallback={} getProperty={} getDisplayInfo={}",
          c.is_interactive, c.is_saver, c.get_zen, c.disp_reg, c.bat_prop, c.get_display_info);
    info!("transaction codes: processStarted={} getApplicationLabel={} getRecentTasks={} getTasks={} focusedTask={}",
          c.proc_started, c.app_label, c.recent_tasks, c.tasks, c.focused_task);
    info!("transaction codes: wmRegFps={} wmUnregFps={} fpsCbReported={}",
          c.wm_reg_fps, c.wm_unreg_fps, c.fps_cb_reported);
}

/// Marker of the cache file: the hash of the query list. A new query (a new
/// transaction) needs a new resolver run, so an old cache is not used.
fn cache_marker(with_label: bool, legacy_focus: bool) -> String {
    let mut h: u64 = 0xcbf2_9ce4_8422_2325;
    let mut feed = |s: &str| {
        for b in s.as_bytes() {
            h ^= *b as u64;
            h = h.wrapping_mul(0x0000_0100_0000_01b3);
        }
    };
    for q in Q.iter() {
        feed(q);
    }
    if legacy_focus {
        feed(FOCUSED_STACK_Q);
    }
    if with_label {
        feed(LABEL_Q);
    }
    format!("#{:016x}", h)
}

/// The resolver output with the marker in front of it.
fn with_marker(text: &str, with_label: bool, legacy_focus: bool) -> String {
    format!("{}\n{}", cache_marker(with_label, legacy_focus), text)
}

/// True when the cache file was written with the same queries.
fn cache_is_current(text: &str, with_label: bool, legacy_focus: bool) -> bool {
    text.lines().next().map(|l| l.trim()) == Some(cache_marker(with_label, legacy_focus).as_str())
}

pub(crate) fn load_codes() -> Option<Codes> {
    let sdk = prop("ro.build.version.sdk");
    let inc: String = prop("ro.build.version.incremental").chars()
        .map(|c| if c.is_ascii_alphanumeric() { c } else { '_' }).collect();
    let cache = format!("{}/debug/codes.{sdk}.{inc}", crate::CFG_DIR);
    info!("device: sdk={sdk} incremental={inc}");

    // Android 16 dropped getApplicationLabel from the AIDL entirely.
    let want_label = sdk.parse::<u32>().map(|v| v < 36).unwrap_or(true);
    // Android 10-11 call the focused task getFocusedStackInfo; Android 12
    // renamed it to getFocusedRootTaskInfo. Only ask for the one that exists.
    let legacy_focus = sdk.parse::<u32>().map(|v| v < 31).unwrap_or(false);
    let mut queries: Vec<&'static str> = Q.to_vec();
    if legacy_focus { queries.push(FOCUSED_STACK_Q); }
    if want_label { queries.push(LABEL_Q); }

    if let Some(t) = fs::read_to_string(&cache).ok()
        && cache_is_current(&t, want_label, legacy_focus)
        && let Some(c) = parse_codes(&t, want_label)
    {
        info!("transaction codes from cache: {cache}");
        log_codes(&c);
        return Some(c);
    }

    info!("cache missing/invalid, resolving transaction codes natively from VDEX/DEX");
    let t0 = std::time::Instant::now();
    let out = crate::dex::resolve_queries(&queries);
    debug!("native resolver finished in {} ms, output:\n{}", t0.elapsed().as_millis(), out.trim_end());

    let Some(c) = parse_codes(&out, want_label) else {
        error!("native VDEX/DEX resolver output incomplete, required codes not found");
        return None;
    };
    match fs::write(&cache, with_marker(&out, want_label, legacy_focus)) {
        Ok(()) => info!("transaction codes saved to cache: {cache}"),
        Err(e) => warn!("failed to save cache {cache}: {e}"),
    }
    log_codes(&c);
    if c.bat_prop == 0 {
        warn!("getProperty code not found, battery field not monitored");
    }
    if c.proc_started == 0 {
        warn!("onProcessStarted code not found, the process table only learns about new pids from the /proc scan");
    }
    if c.focused_task == 0 {
        warn!("focused-task code not found, a missed foreground callback cannot be corrected");
    }
    if c.app_label == 0 {
        warn!("getApplicationLabel is not available, app labels are read from the APK resources");
    }
    Some(c)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn resolver_output(focused_root: u32, focused_stack: u32) -> String {
        let mut s = String::new();
        // The required subset; the optional queries are allowed to be absent.
        for (i, q) in [Q[0], Q[1], Q[3], Q[4], Q[5], Q[6], Q[7], Q[8]].iter().enumerate() {
            s.push_str(&format!("{q} {}\n", i + 1));
        }
        if focused_root != 0 { s.push_str(&format!("{} {focused_root}\n", Q[14])); }
        if focused_stack != 0 { s.push_str(&format!("{FOCUSED_STACK_Q} {focused_stack}\n")); }
        s
    }

    #[test]
    fn focused_task_falls_back_to_the_legacy_transaction() {
        let c = parse_codes(&resolver_output(0, 42), false).unwrap();
        assert_eq!(c.focused_task, 42);
    }

    #[test]
    fn focused_root_task_wins_when_both_exist() {
        let c = parse_codes(&resolver_output(41, 42), false).unwrap();
        assert_eq!(c.focused_task, 41);
    }

    #[test]
    fn the_legacy_query_changes_the_cache_marker() {
        assert_ne!(cache_marker(false, false), cache_marker(false, true));
    }
}
