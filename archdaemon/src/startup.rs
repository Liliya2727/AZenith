// Copyright (C) 2026-2027 Zexshia
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
// http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

//! Startup logic.

use crate::android_ffi::{__system_property_foreach, system_property_read_callback};
use crate::core::{
    DaemonContext, GAMELIST, BINDER_COMPANION_LOCK_PATH,
};
use crate::io::{check_running_state, is_binder_companion_lock_held};
use crate::{log_error, log_fatal, log_info, log_warn};
use crate::module::{check_module_version, is_kanged};
use crate::profile::init_screenstate_fn;
use crate::sysprop::{get, set};
use crate::fileops;
use crate::util::notify;

use archconfig::{AZenithConfig, CONFIG_PATH, parse_bool_flexible};
use std::ffi::CStr;
use std::os::raw::{c_char, c_void};
use std::path::Path;
use std::thread;
use std::time::Duration;

// ---------------------------------------------------------------------------
// validateprop & migrate_props_to_json_once
// ---------------------------------------------------------------------------

const AZENITH_PROPERTIES: &str = "persist.sys.azenith";

const VALID_AZENITH_PROPS: [&str; 48] = [
    "persist.sys.azenith.custom_default_balanced_IO",
    "persist.sys.azenith.custom_default_cpu_gov",
    "persist.sys.azenith.custom_default_maligpu_gov",
    "persist.sys.azenith.custom_performance_IO",
    "persist.sys.azenith.custom_performance_cpu_gov",
    "persist.sys.azenith.custom_performance_maligpu_gov",
    "persist.sys.azenith.custom_powersave_IO",
    "persist.sys.azenith.custom_powersave_cpu_gov",
    "persist.sys.azenith.custom_powersave_maligpu_gov",
    "persist.sys.azenith.debugmode",
    "persist.sys.azenith.default_balanced_IO",
    "persist.sys.azenith.default_cpu_gov",
    "persist.sys.azenith.default_maligpu_gov",
    "persist.sys.azenith.disabletweak",
    "persist.sys.azenith.service",
    "persist.sys.azenith.soctype",
    "persist.sys.azenith.state",
    "persist.sys.azenith.profilenotifications",
    "persist.sys.azenith.dropforeground",
    "persist.sys.azenith.force_sidepanel",
    "persist.sys.azenithconf.AIenabled",
    "persist.sys.azenithconf.APreload",
    "persist.sys.azenithconf.DThermal",
    "persist.sys.azenithconf.SFL",
    "persist.sys.azenithconf.bypasschg",
    "persist.sys.azenithconf.bypasschgthreshold",
    "persist.sys.azenithconf.renderer",
    "persist.sys.azenithconf.bypasspath",
    "persist.sys.azenithconf.clearbg",
    "persist.sys.azenithconf.cpulimit",
    "persist.sys.azenithconf.disabletrace",
    "persist.sys.azenithconf.dnd",
    "persist.sys.azenithconf.fpsged",
    "persist.sys.azenithconf.freqoffset",
    "persist.sys.azenithconf.fstrim",
    "persist.sys.azenithconf.iosched",
    "persist.sys.azenithconf.justintime",
    "persist.sys.azenithconf.litemode",
    "persist.sys.azenithconf.logd",
    "persist.sys.azenithconf.malisched",
    "persist.sys.azenithconf.preloadbudget",
    "persist.sys.azenithconf.schedtunes",
    "persist.sys.azenithconf.schemeconfig",
    "persist.sys.azenithconf.showtoast",
    "persist.sys.azenithconf.thermalcore",
    "persist.sys.azenithconf.usefpsgo",
    "persist.sys.azenithconf.walttunes",
    "persist.sys.azenithdebug.soctype",
];

const LEGACY_STALE_PROPS: [&str; 2] = [
    "persist.sys.rianixia.learning_enabled",
    "persist.sys.rianixia.thermalcore-bigdata.path",
];

extern "C" fn collect_all_azenith_props_read_cb(
    cookie: *mut c_void,
    name: *const c_char,
    value: *const c_char,
    _serial: u32,
) {
    if cookie.is_null() || name.is_null() {
        return;
    }
    let pending: &mut Vec<(String, String)> = unsafe { &mut *(cookie as *mut Vec<(String, String)>) };
    let name_str = unsafe { CStr::from_ptr(name) }.to_string_lossy();
    if !name_str.starts_with(AZENITH_PROPERTIES) {
        return;
    }
    let val_str = if value.is_null() {
        String::new()
    } else {
        unsafe { CStr::from_ptr(value) }.to_string_lossy().into_owned()
    };
    pending.push((name_str.into_owned(), val_str));
}

extern "C" fn collect_all_azenith_props_foreach_cb(pi: *const c_void, cookie: *mut c_void) {
    if pi.is_null() || cookie.is_null() {
        return;
    }
    unsafe {
        system_property_read_callback(pi, collect_all_azenith_props_read_cb as *mut c_void, cookie);
    }
}

/// Migrate all `persist.sys.azenith*` properties and legacy config files
/// (`freqoffset`, `bypasschgconfig/*`) into `/data/adb/.config/AZenith/config.json`
/// if `config.json` does not exist yet.
/// Also moves runtime props (`state`, `service`, `litemode`) to `sys.azenith.*`
/// and deletes every `persist.sys.azenith*` property via `resetprop -p --delete`.
pub fn migrate_props_to_json_once() {
    let config_exists = Path::new(CONFIG_PATH).exists();

    let mut collected: Vec<(String, String)> = Vec::new();
    let status = unsafe {
        __system_property_foreach(
            collect_all_azenith_props_foreach_cb as *mut c_void,
            &mut collected as *mut Vec<(String, String)> as *mut c_void,
        )
    };
    if status != 0 {
        log_warn!("prop", "prop foreach failed during migration status={}", status);
    }

    // Move runtime state/service/litemode from persist.sys.azenith* to sys.azenith.* if present
    for (name, val) in &collected {
        if val.is_empty() {
            continue;
        }
        match name.as_str() {
            "persist.sys.azenith.state" => {
                if get("sys.azenith.state").unwrap_or_default().is_empty() {
                    set("sys.azenith.state", val);
                }
            }
            "persist.sys.azenith.service" => {
                if get("sys.azenith.service").unwrap_or_default().is_empty() {
                    set("sys.azenith.service", val);
                }
            }
            "persist.sys.azenithconf.litemode" => {
                if get("sys.azenith.litemode").unwrap_or_default().is_empty() {
                    set("sys.azenith.litemode", val);
                }
            }
            _ => {}
        }
    }

    if !config_exists {
        let mut cfg = AZenithConfig::default();
        let mut imported_props = 0usize;

        for (name, val) in &collected {
            if cfg.apply_legacy_prop(name, val) {
                imported_props += 1;
            }
        }

        // Also check direct get() for VALID_AZENITH_PROPS in case foreach missed any
        for &prop in VALID_AZENITH_PROPS.iter() {
            if let Some(val) = get(prop) {
                if !collected.iter().any(|(n, _)| n == prop) && cfg.apply_legacy_prop(prop, &val) {
                    imported_props += 1;
                }
            }
        }

        // Import legacy file configs (authoritative if non-empty)
        if let Ok(s) = fileops::read_string_result("/data/adb/.config/AZenith/freqoffset") {
            let trimmed = s.trim();
            if !trimmed.is_empty() {
                cfg.freq_offset = trimmed.to_string();
            }
        }
        if let Ok(s) = fileops::read_string_result("/data/adb/.config/AZenith/bypasschgconfig/bypasspath") {
            let trimmed = s.trim();
            if !trimmed.is_empty() {
                cfg.standby_path = trimmed.to_string();
            }
        }
        if let Ok(s) = fileops::read_string_result("/data/adb/.config/AZenith/bypasschgconfig/bypasschg") {
            let trimmed = s.trim();
            if let Some(b) = parse_bool_flexible(trimmed) {
                cfg.standby_chg = b;
            }
        }

        match archconfig::save(&cfg) {
            Ok(_) => {
                log_info!(
                    "config",
                    "migrated props and legacy files to config.json imported_props={}",
                    imported_props
                );
            }
            Err(e) => {
                log_error!("config", "failed to write config.json during migration err={}", e);
                return;
            }
        }
    }

    // Delete all persist.sys.azenith* properties once config.json is in place
    let mut to_delete: Vec<String> = collected.into_iter().map(|(n, _)| n).collect();
    for &legacy in LEGACY_STALE_PROPS.iter() {
        if get(legacy).is_some() && !to_delete.iter().any(|n| n == legacy) {
            to_delete.push(legacy.to_string());
        }
    }

    if !to_delete.is_empty() {
        log_info!("prop", "deleting legacy persist.sys.azenith* props count={}", to_delete.len());
        for name in to_delete {
            let ok = std::process::Command::new("resetprop")
                .args(["-p", "--delete", &name])
                .status()
                .map(|s| s.success())
                .unwrap_or(false);
            if !ok {
                log_error!("prop", "failed to delete legacy prop name={}", name);
            } else {
                log_info!("prop", "deleted legacy prop name={}", name);
            }
        }
    }
}

pub fn validateprop() {
    migrate_props_to_json_once();
}

// ---------------------------------------------------------------------------
// verify_system_integrity
// ---------------------------------------------------------------------------
pub fn verify_system_integrity() {
    if !check_running_state() {
        eprintln!("\u{1b}[31mERROR:\u{1b}[0m Daemon is already running!");
        std::process::exit(1);
    }

    if is_file_empty("/system/bin/dumpsys") == 1 {
        eprintln!("\u{1b}[31mFATAL ERROR:\u{1b}[0m /system/bin/dumpsys was tampered by kill logger module.");
        log_fatal!("startup", "dumpsys tampered path=/system/bin/dumpsys");
        notify("Daemon Error", "Please remove your stupid kill logger module.", false, 0, None);
        std::process::exit(1);
    }

    if fileops::size(GAMELIST).is_none() {
        crate::log_warn!(
            "startup",
            "gamelist missing at boot path={}, attempting regeneration",
            GAMELIST
        );
        match crate::gamelist::generate_game_list() {
            Ok(Some(count)) => {
                crate::log_info!("startup", "regenerated gamelist at boot count={count}");
            }
            Ok(None) => {}
            Err(e) => {
                crate::log_warn!(
                    "startup",
                    "gamelist regeneration failed ({e}), creating empty fallback"
                );
                let path = std::path::Path::new(GAMELIST);
                if let Some(parent) = path.parent() {
                    let _ = std::fs::create_dir_all(parent);
                }
                if archconfig::write_atomic_in_dir(path, b"{}\n", 0o644).is_ok() {
                    archconfig::mirror_to_app_api(
                        std::path::Path::new(crate::core::GAMELIST_APP),
                        b"{}\n",
                    );
                } else {
                    eprintln!("\u{1b}[31mFATAL ERROR:\u{1b}[0m Unable to create Gamelist.");
                    log_fatal!("startup", "critical file missing path={}", GAMELIST);
                    std::process::exit(1);
                }
            }
        }
    }

    is_kanged();
    check_module_version();
}

fn is_file_empty(path: &str) -> i32 {
    match std::fs::metadata(path) {
        Ok(m) if m.len() == 0 => 1,
        Ok(_) => 0,
        Err(_) => -1,
    }
}

// ---------------------------------------------------------------------------
// wait_for_binder_companion
// ---------------------------------------------------------------------------
pub fn wait_for_binder_companion(ctx: &mut DaemonContext) {
    log_info!("startup", "waiting for binder companion");
    let mut companion_check_retries = 0i32;
    const MAX_COMPANION_RETRIES: i32 = 120;

    let lock_path = BINDER_COMPANION_LOCK_PATH;
    ctx.binder_companion_lock_path = lock_path.to_string();

    while !is_binder_companion_lock_held(lock_path) {
        companion_check_retries += 1;
        if companion_check_retries > MAX_COMPANION_RETRIES {
            log_fatal!("startup", "binder companion absent retries={}", MAX_COMPANION_RETRIES);
            notify("Daemon Error", "Binder companion daemon crashed or failed to start.", false, 0, None);
            set("sys.azenith.service", "");
            set("sys.azenith.state", "stopped");
            std::process::exit(1);
        }
        if companion_check_retries <= 1 {
            log_warn!("startup", "binder companion lock not held retry={}", companion_check_retries);
        }
        thread::sleep(Duration::from_secs(1));
    }
    log_info!("startup", "binder companion detected");
}

// ---------------------------------------------------------------------------
// init_daemon_context
// ---------------------------------------------------------------------------
pub fn init_daemon_context(ctx: &mut DaemonContext) {
    *ctx = DaemonContext::new();
    init_screenstate_fn();
}

// ---------------------------------------------------------------------------
// load_initial_config_files
// ---------------------------------------------------------------------------
pub fn load_initial_config_files(ctx: &mut DaemonContext) {
    ctx.config = archconfig::load();
    crate::log::set_cached_debug_mode(ctx.config.debug_mode);

    log_info!(
        "config",
        "initial config.json loaded freq_offset={} standby_path={} standby_chg={}",
        ctx.config.freq_offset,
        ctx.config.standby_path,
        ctx.config.standby_chg
    );
}

