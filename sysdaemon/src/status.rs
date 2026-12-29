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
// ---------------- system status (screen, battery saver, zen, battery level & charging) ----------------
// Adapted from BinderMonitor.cpp in encore, but with no shell forking at all.
use std::sync::atomic::{AtomicU32, Ordering};
use std::sync::OnceLock;
use std::{thread, time::Duration};

use rsbinder::SIBinder;

use crate::codes::codes;
use crate::log::{debug, error, info, warn};
use crate::rbinder;
use crate::state::{sys_update, write_atomic};

const RR_MODES_PATH: &str = "/data/adb/.config/AZenith/rr_modes.json";
const RR_MODES_MAX: usize = 32;

// Binder query cycle interval for zen/saver/battery (pure transact, no fork).
// 500ms: the values change rarely (zen mode, battery saver) and the battery
// level moves in steps of 1%, but the module reacts on them, so a short cycle
// keeps system_status in sync. Each transact takes tens of microseconds.
// Android has no push event for these three values; see the note in
// watch_status().
const STATUS_POLL: Duration = Duration::from_millis(500);
const PROP_CAPACITY: i32 = 4; // BatteryManager.BATTERY_PROPERTY_CAPACITY
const PROP_STATUS: i32 = 6;   // BatteryManager.BATTERY_PROPERTY_STATUS

static SVC_POWER: OnceLock<Option<SIBinder>> = OnceLock::new();     // android.os.IPowerManager
static SVC_NOTIFY: OnceLock<Option<SIBinder>> = OnceLock::new();    // android.app.INotificationManager
static SVC_BATPROP: OnceLock<Option<SIBinder>> = OnceLock::new();   // android.os.IBatteryPropertiesRegistrar
static DISPLAY_CB: OnceLock<SIBinder> = OnceLock::new();    // IDisplayManagerCallback (kept alive)

// IPowerManager.isInteractive -> screen on/off. Called from the display callback & at startup.
fn refresh_screen(why: &str) {
    let Some(Some(binder)) = SVC_POWER.get() else { return };
    match rbinder::call_i32("power", binder, codes().is_interactive) {
        Some(v) => sys_update(why, |s| s.screen_awake = v != 0),
        None => warn!("isInteractive failed ({why})"),
    }
}

// IPowerManager.isPowerSaveMode -> battery saver on/off
fn refresh_saver(why: &str) {
    let Some(Some(binder)) = SVC_POWER.get() else { return };
    match rbinder::call_i32("power", binder, codes().is_saver) {
        Some(v) => sys_update(why, |s| s.battery_saver = v != 0),
        None => warn!("isPowerSaveMode failed ({why})"),
    }
}

// INotificationManager.getZenMode -> 0=off, 1=priority, 2=none, 3=alarms
fn refresh_zen(why: &str) {
    let Some(Some(binder)) = SVC_NOTIFY.get() else { return };
    match rbinder::call_i32("notification", binder, codes().get_zen) {
        Some(v) => sys_update(why, |s| s.zen_mode = v),
        None => warn!("getZenMode failed ({why})"),
    }
}

// BatteryPropertiesRegistrar.getProperty(id) word layout after
// transact() strips the exception header:
//   [result][presence][lo][hi][string8 len]   API 35+ (BatteryProperty
//                                              gained a String field)
//   [result][presence][lo][hi]                API 29-34
// result 0 = OK; presence 1 = out parcelable present. The value is the
// int64 (lo,hi); Long.MIN_VALUE is the "property unavailable" sentinel.
fn parse_bat_words(w: &[i32]) -> Option<i64> {
    if w.first().copied() != Some(0) {
        return None;
    }
    let (lo, hi) = if w.get(1).copied() == Some(1) {
        (*w.get(2)?, w.get(3).copied().unwrap_or(0))
    } else {
        (*w.get(1)?, w.get(2).copied().unwrap_or(0))
    };
    let v = ((hi as i64) << 32) | (lo as u32 as i64);
    if v == i64::MIN {
        None
    } else {
        Some(v)
    }
}

fn bat_prop(id: i32) -> Option<i32> {
    let binder = SVC_BATPROP.get()?.as_ref()?;
    let mut reply = rbinder::transact("batteryproperties", binder, codes().bat_prop, |p| {
        let _ = p.write_i32(id);
    })?;
    let mut w = Vec::new();
    while w.len() < 8 {
        match reply.read_i32() {
            Ok(v) => w.push(v),
            Err(_) => break,
        }
    }
    i32::try_from(parse_bat_words(&w)?).ok()
}

/// sysfs fallback for ROMs where getProperty is unusable: the kernel
/// capacity/status nodes exist on every Android version.
fn battery_level_sysfs() -> Option<i32> {
    std::fs::read_to_string("/sys/class/power_supply/battery/capacity")
        .ok()?
        .trim()
        .parse::<i32>()
        .ok()
        .filter(|v| (0..=100).contains(v))
}

fn battery_charging_sysfs() -> Option<bool> {
    match std::fs::read_to_string("/sys/class/power_supply/battery/status")
        .ok()?
        .trim()
    {
        "Charging" | "Full" => Some(true),
        "Discharging" | "Not charging" => Some(false),
        _ => None,
    }
}

// getProperty(BATTERY_PROPERTY_CAPACITY) -> 0..100
fn battery_level() -> Option<i32> {
    bat_prop(PROP_CAPACITY).filter(|v| (0..=100).contains(v))
}

// getProperty(BATTERY_PROPERTY_STATUS) -> BatteryManager.BATTERY_STATUS_*
// 2=CHARGING, 5=FULL -> charging; 3=DISCHARGING, 4=NOT_CHARGING -> not charging.
// IMPORTANT NOTE: do not use IBatteryStats.isCharging() for this. It is not a plug
// state, but BatteryStatsImpl's ACTION_CHARGING broadcast heuristic
// (setChargingLocked: only true if the level ROSE or >=90%) -> returns false even when
// the charger is plugged in. Proven live: "service call batterystats 17" = 0 while
// sysfs status=Charging / dumpsys status:2, whereas getProperty(6) = 2 (CHARGING).
fn battery_charging() -> Option<bool> {
    match bat_prop(PROP_STATUS)? {
        2 | 5 => Some(true),
        3 | 4 => Some(false),
        _ => None, // 0/1 = unknown, keep the old value
    }
}

fn refresh_battery(why: &str) {
    let lvl = battery_level().or_else(battery_level_sysfs);
    let chg = battery_charging().or_else(battery_charging_sysfs);
    if lvl.is_none() && chg.is_none() { return; } // service missing, do not overwrite with unknown
    sys_update(why, |s| {
        if let Some(l) = lvl { s.battery_level = l; }
        if let Some(c) = chg { s.is_charging = c; }
    });
}

// ---------------- binder callbacks ----------------
// IDisplayManagerCallback.onDisplayEvent: oneway, packet contents do not matter (displayId, event).
// It is just a "display changed" marker -> re-query isInteractive over binder.
struct DisplayCallbackStub;

impl rsbinder::Remotable for DisplayCallbackStub {
    fn descriptor() -> &'static str {
        "android.hardware.display.IDisplayManagerCallback"
    }

    fn on_transact(
        &self,
        _code: rsbinder::TransactionCode,
        _reader: &mut rsbinder::Parcel,
        _reply: &mut rsbinder::Parcel,
    ) -> rsbinder::Result<()> {
        refresh_screen("display event");
        refresh_rates("display event");
        Ok(())
    }

    fn on_dump(&self, _writer: &mut dyn std::io::Write, _args: &[String]) -> rsbinder::Result<()> {
        Ok(())
    }
}

// Status query cycle: battery saver, zen_mode, battery — all pure binder
// transacts (2-4 calls per cycle), with no process forking whatsoever.
// Why not events: IContentService.registerContentObserver calls
// ActivityManagerInternal.checkContentProviderAccess(), which REQUIRES a ProcessRecord
// for the caller PID (mPidsSelfLocked). A forked native process (this root daemon /
// app_process) never has a ProcessRecord — only Zygote apps do — so the server rejects
// it with EX_SECURITY 'Failed to find PID' (verified live on Android 16).
// IPowerManager & INotificationManager themselves have no register-listener method at
// all for power-save / zen, so this light binder polling is the only way to get these
// three values. A 500ms cycle is plenty: these values change very rarely.
//
// Refresh rate is polled less often (every 5s): it changes only when the user or a
// game switches the panel mode, and reading it forks `cmd settings`, which is too
// expensive for every 500ms cycle. It is also re-read on every display event.
fn watch_status() {
    thread::spawn(|| loop {
        refresh_saver("status cycle");
        refresh_zen("status cycle");
        refresh_battery("status cycle");
        static RATE_TICKS: AtomicU32 = AtomicU32::new(0);
        let ticks = RATE_TICKS.fetch_add(1, Ordering::Relaxed);
        if ticks % 10 == 0 {
            refresh_rates("status cycle");
        }
        thread::sleep(STATUS_POLL);
    });
}

pub(crate) fn init_status() {
    let c = codes();

    let power = rbinder::service("power");
    if power.is_none() { warn!("power service missing, screen/battery saver not monitored"); }
    let _ = SVC_POWER.set(power);

    let notif = rbinder::service("notification");
    if notif.is_none() { warn!("notification service missing, zen_mode not monitored"); }
    let _ = SVC_NOTIFY.set(notif);

    // optional: if missing, the battery field stays "unknown"
    let batp = rbinder::service("batteryproperties");
    if batp.is_none() { warn!("batteryproperties missing, battery level & charging not monitored"); }
    let _ = SVC_BATPROP.set(batp);

    // ---------------- status listener setup ----------------
    // Note: a ContentObserver for settings/global (zen_mode, low_power) cannot be used
    // from a native process: registerContentObserver goes through
    // checkContentProviderAccess(), which requires a ProcessRecord for the caller PID.
    // zen/saver values are read via binder queries in watch_status().

    // display: screen on/off events (callback -> re-query isInteractive)
    match rbinder::service("display") {
        Some(disp) => {
            let binder = rsbinder::Binder::new(DisplayCallbackStub);
            let sibinder = rsbinder::Interface::as_binder(&binder);
            let registered = rbinder::transact("display", &disp, c.disp_reg, |p| {
                let _ = p.write(&sibinder);
            })
            .is_some();
            if registered {
                let _ = DISPLAY_CB.set(sibinder);
                info!("IDisplayManagerCallback registered with display");
            } else {
                error!("display registerCallback denied, screen not monitored");
            }
        }
        None => warn!("display service missing, screen not monitored"),
    }

    // initial values, then start the status query cycle
    refresh_screen("startup");
    refresh_saver("startup");
    refresh_zen("startup");
    refresh_battery("startup");
    refresh_rates("startup");
    dump_refresh_rate_modes();
    watch_status();
}

// The two refresh rate fields are only used by the service: it saves the
// current rate before applying a per-app (game) rate and restores it later, and
// caps the requested rate to the display maximum. DisplayManager's getDisplayInfo
// (DisplayInfo + DisplayDeviceInfo parcel) is huge and version fragile, so the
// user visible rate settings are read instead, once per start:
//   peak_refresh_rate     -> maximum the user allows (= panel max by default)
//   display_refresh_rate  -> current rate (kept up to date by the module)
// The values of the previous run are used when a setting is missing/unknown.
// Read the *actual* current refresh rate from DisplayInfo via binder (no shell).
// Scans the parcel words as f32 looking for a plausible refresh rate (20-300 Hz).
// Other int fields (width, height, density, displayId) reinterpreted as f32 won't
// land in that range, so this mostly isolates refreshRate from the DisplayInfo parcel.
fn display_info_bytes() -> Option<Vec<u8>> {
    let code = codes().get_display_info;
    if code == 0 { return None; }
    let binder = rbinder::service("display")?;

    let mut reply = rbinder::transact("display", &binder, code, |p| {
        let _ = p.write_i32(0); // displayId = 0 (default)
    })?;

    // Reassemble the parcel payload word by word (same scan as the old
    // parcel_words helper): read_i32 until the parcel runs out.
    let mut bytes: Vec<u8> = Vec::new();
    loop {
        match reply.read_i32() {
            Ok(v) => bytes.extend_from_slice(&v.to_le_bytes()),
            Err(_) => break,
        }
    }
    Some(bytes)
}

fn scan_first_refresh_rate(bytes: &[u8]) -> Option<i32> {
    for chunk in bytes.chunks_exact(4) {
        let bits = u32::from_le_bytes([chunk[0], chunk[1], chunk[2], chunk[3]]);
        let f = f32::from_bits(bits);
        if f.is_finite() && f >= 20.0 && f <= 300.0 {
            return Some(f.round() as i32);
        }
    }
    None
}

fn display_info_refresh_rate() -> Option<i32> {
    scan_first_refresh_rate(&display_info_bytes()?)
}

/// Supported-mode rates from a DisplayInfo parcel. The parcel carries
/// `supportedModes` ([len][id,w,h,rate]...) on every API level, unlike
/// the SurfaceFlinger dump which only enumerates modes on API 31+.
/// Scan for exact common panel rates; the caller sanity-gates on the
/// result containing the currently active rate.
fn display_mode_rates_from_bytes(bytes: &[u8]) -> Vec<i32> {
    const RATES: [i32; 10] = [24, 30, 48, 60, 90, 120, 144, 165, 240, 300];
    let mut out: Vec<i32> = Vec::new();
    for chunk in bytes.chunks_exact(4) {
        let bits = u32::from_le_bytes([chunk[0], chunk[1], chunk[2], chunk[3]]);
        let f = f32::from_bits(bits);
        if !f.is_finite() {
            continue;
        }
        let r = f.round() as i32;
        if (f - r as f32).abs() < 0.01 && RATES.contains(&r) && !out.contains(&r) {
            out.push(r);
        }
    }
    out.sort_unstable();
    out
}

fn refresh_rates(why: &str) {
    let prev_cur = crate::state::previous_refresh();

    // Actual refresh rate from DisplayInfo binder (no shell fallback)
    let cur = display_info_refresh_rate().unwrap_or(prev_cur);

    // Only publish & log when the rate actually changed; polling every 5s is
    // cheap, but a refresh rate that stays at 120 Hz does not need a log line
    // every tick.
    if cur != prev_cur {
        sys_update(why, |s| {
            s.refresh_rate = cur;
        });
        debug!("refresh rate: current {cur}Hz");
    }
}

/// Extracts `(width, height)` from a SurfaceFlinger mode block span, supporting
/// both `resolution=WxH` (Android 12+) and `width=W, height=H` formats.
fn parse_sf_resolution(span: &str) -> Option<(u32, u32)> {
    if let Some(pos) = span.find("resolution=") {
        let rest = &span[pos + "resolution=".len()..];
        let token = rest
            .split(|c: char| c.is_whitespace() || c == ',' || c == '}')
            .next()?;
        let (w_s, h_s) = token.split_once('x').or_else(|| token.split_once('X'))?;
        let (w, h) = (w_s.parse::<u32>().ok()?, h_s.parse::<u32>().ok()?);
        if w > 0 && h > 0 {
            return Some((w, h));
        }
    }
    let w_pos = span.find("width=")?;
    let h_pos = span.find("height=")?;
    let w_tok = span[w_pos + "width=".len()..]
        .split(|c: char| !c.is_ascii_digit())
        .next()?;
    let h_tok = span[h_pos + "height=".len()..]
        .split(|c: char| !c.is_ascii_digit())
        .next()?;
    let (w, h) = (w_tok.parse::<u32>().ok()?, h_tok.parse::<u32>().ok()?);
    if w > 0 && h > 0 { Some((w, h)) } else { None }
}

/// Extracts an integer active mode/config ID from lines like `activeConfig=0`,
/// `activeModeId=0`, or `activeMode=0` (ignoring `activeMode={...}`).
fn parse_active_mode_id(line: &str) -> Option<i32> {
    for pat in ["activeConfig=", "activeModeId=", "activeMode="] {
        if let Some(pos) = line.find(pat) {
            let rest = line[pos + pat.len()..].trim_start();
            let digits = rest.split(|c: char| !c.is_ascii_digit()).next()?;
            if !digits.is_empty() {
                if let Ok(id) = digits.parse::<i32>() {
                    return Some(id);
                }
            }
        }
    }
    None
}

/// Parses `(mode_id, hz)` pairs from a `SurfaceFlinger` `AIBinder_dump` text blob.
///
/// On multi-resolution panels (e.g. QHD+ and FHD+ modes exposed in the same
/// dump), filters modes to the active display resolution so switching refresh
/// rates never changes the physical resolution and stretches the screen.
fn parse_sf_rr_modes(sf_out: &str) -> Vec<(i32, i32)> {
    let mut raw: Vec<(i32, i32, Option<(u32, u32)>)> = Vec::new();
    let mut active_res: Option<(u32, u32)> = None;
    let mut active_id: Option<i32> = None;

    // Pattern 1: "id=X, ... vsyncRate=Y" within the same "{...}" block
    for line in sf_out.lines() {
        if active_id.is_none() {
            active_id = parse_active_mode_id(line);
        }
        let line_lower = line.to_ascii_lowercase();
        let is_active_line = line_lower.contains("activemode") || line_lower.contains("active mode");

        let mut search_from = line;
        while let Some(pos) = search_from.find("id=") {
            if pos > 0 && search_from.as_bytes()[pos - 1].is_ascii_alphanumeric() {
                search_from = &search_from[pos + 3..];
                continue;
            }
            let after_id = &search_from[pos + 3..];
            let Some(id_end) = after_id.find(',') else {
                search_from = &search_from[pos + 3..];
                continue;
            };
            let Ok(id) = after_id[..id_end].parse::<i32>() else {
                search_from = &after_id[id_end..];
                continue;
            };
            let span_end = after_id[id_end..]
                .find('}')
                .map(|e| id_end + e)
                .unwrap_or(after_id.len());
            let span = &after_id[id_end..span_end];

            let res = parse_sf_resolution(span);
            if is_active_line && active_res.is_none() && res.is_some() {
                active_res = res;
            }

            let mut hz: Option<i32> = None;
            for pat in ["vsyncRate=", "refreshRate=", "Hz="] {
                if let Some(vp) = span.find(pat) {
                    if let Some(first) = span[vp + pat.len()..].split_whitespace().next() {
                        if let Ok(h) = first.parse::<f32>() {
                            if h > 0.0 {
                                hz = Some(h as i32);
                                break;
                            }
                        }
                    }
                }
            }
            if let Some(hz) = hz {
                raw.push((id, hz, res));
            }
            search_from = &after_id[span_end..];
        }
    }

    let target_res = active_res
        .or_else(|| {
            active_id.and_then(|aid| {
                raw.iter()
                    .find(|&&(id, _, _)| id == aid)
                    .and_then(|&(_, _, res)| res)
            })
        })
        .or_else(|| raw.iter().find_map(|&(_, _, res)| res));

    let has_matching_res = target_res
        .map(|tr| raw.iter().any(|&(_, _, res)| res == Some(tr)))
        .unwrap_or(false);

    let mut modes: Vec<(i32, i32)> = Vec::new();
    for &(id, hz, res) in &raw {
        if has_matching_res && res != target_res {
            continue;
        }
        if !modes.iter().any(|&(_, existing)| existing == hz) && modes.len() < RR_MODES_MAX {
            modes.push((id, hz));
        }
    }

    // Pattern 2: standalone vsyncRate=/refreshRate= fallback
    if modes.is_empty() {
        for line in sf_out.lines() {
            for pat in ["vsyncRate=", "refreshRate="] {
                if let Some(pos) = line.find(pat) {
                    if let Some(first) = line[pos + pat.len()..].split_whitespace().next() {
                        if let Ok(hz_f) = first.parse::<f32>() {
                            let hz = hz_f as i32;
                            if hz > 0
                                && !modes.iter().any(|&(_, existing)| existing == hz)
                                && modes.len() < RR_MODES_MAX
                            {
                                modes.push((modes.len() as i32, hz));
                            }
                        }
                    }
                }
            }
        }
    }

    modes.sort_by_key(|&(_, hz)| hz);
    modes
}

/// Dumps supported display refresh-rate modes to `rr_modes.json` via direct
/// `AIBinder_dump("SurfaceFlinger")` (zero shell fork).
fn dump_refresh_rate_modes() {
    let Some(sf_out) = rbinder::dump_service("SurfaceFlinger", &[]) else {
        warn!("rr_modes: SurfaceFlinger AIBinder_dump failed");
        return;
    };
    let mut modes = parse_sf_rr_modes(&sf_out);
    if modes.is_empty() {
        // API <=30: the framework SF dump carries no mode list (only
        // activeConfig + the vendor HWC debug blob). The DisplayInfo
        // parcel does carry supportedModes on every level — extract
        // rates from it, gated on containing the active rate so a
        // coincidental float match cannot fabricate a mode list.
        if let Some(bytes) = display_info_bytes() {
            let active = scan_first_refresh_rate(&bytes);
            let rates = display_mode_rates_from_bytes(&bytes);
            if let Some(active) = active {
                if rates.contains(&active) {
                    modes = rates
                        .iter()
                        .enumerate()
                        .map(|(i, hz)| (i as i32, *hz))
                        .collect();
                    info!("rr_modes: modes recovered from DisplayInfo parcel count={}", modes.len());
                }
            }
        }
    }
    if modes.is_empty() {
        warn!("rr_modes: no display modes found in SurfaceFlinger dump");
        return;
    }

    let mut json = String::from("[");
    for (i, &(id, hz)) in modes.iter().enumerate() {
        if i > 0 {
            json.push(',');
        }
        json.push_str(&format!("{{\"id\":{id},\"hz\":{hz}}}"));
    }
    json.push_str("]\n");

    if write_atomic(RR_MODES_PATH, &json) {
        crate::binder_ipc::notify_rr_modes(&json);
        info!("rr_modes written via binder count={}", modes.len());
    } else {
        warn!("rr_modes: failed to write {RR_MODES_PATH}");
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn bat_words_new_layout_with_string() {
        // API 35+: [result][presence][lo][hi][string8 len]
        assert_eq!(parse_bat_words(&[0, 1, 87, 0, -1]), Some(87));
        assert_eq!(parse_bat_words(&[0, 1, 2, 0, -1]), Some(2));
    }

    #[test]
    fn bat_words_old_layout_without_string() {
        // API 29-34: [result][presence][lo][hi] (the A13-below bug:
        // a fixed 5-word read made this always None)
        assert_eq!(parse_bat_words(&[0, 1, 42, 0]), Some(42));
        assert_eq!(parse_bat_words(&[0, 1, 5, 0]), Some(5));
    }

    #[test]
    fn bat_words_sentinel_and_errors() {
        // Long.MIN_VALUE = property unavailable
        assert_eq!(parse_bat_words(&[0, 1, 0, i32::MIN, -1]), None);
        // non-zero result = failure
        assert_eq!(parse_bat_words(&[1, 1, 87, 0]), None);
        assert_eq!(parse_bat_words(&[]), None);
        assert_eq!(parse_bat_words(&[0]), None);
    }

    #[test]
    fn display_mode_rates_whitelist_and_dedup() {
        let mut bytes = Vec::new();
        for f in [60.0f32, 120.0, 420.0, 90.0, 60.0, 2.625] {
            bytes.extend_from_slice(&f.to_ne_bytes());
        }
        // density-like and dpi-like floats are not panel rates
        assert_eq!(display_mode_rates_from_bytes(&bytes), vec![60, 90, 120]);
    }

    #[test]
    fn parses_sf_display_modes_and_sorts_by_hz() {
        let sample = "\
            {id=0, hwcId=0, resolution=1080x2400, vsyncRate=120.00 Hz, dpi=400}\n\
            {id=1, hwcId=1, resolution=1080x2400, vsyncRate=60.00 Hz, dpi=400}\n\
            {id=2, hwcId=2, resolution=1080x2400, vsyncRate=90.00 Hz, dpi=400}\n";
        assert_eq!(parse_sf_rr_modes(sample), vec![(1, 60), (2, 90), (0, 120)]);
    }

    #[test]
    fn filters_multi_resolution_modes_to_active_resolution() {
        let sample = "\
            activeMode={id=0, hwcId=0, resolution=1440x3136, vsyncRate=120.00 Hz, dpi=510}\n\
            {id=0, hwcId=0, resolution=1440x3136, vsyncRate=120.00 Hz, dpi=510}\n\
            {id=1, hwcId=1, resolution=1080x2352, vsyncRate=60.00 Hz, dpi=382}\n\
            {id=2, hwcId=2, resolution=1080x2352, vsyncRate=90.00 Hz, dpi=382}\n\
            {id=3, hwcId=3, resolution=1440x3136, vsyncRate=60.00 Hz, dpi=510}\n\
            {id=4, hwcId=4, resolution=1080x2352, vsyncRate=144.00 Hz, dpi=382}\n\
            {id=5, hwcId=5, resolution=1440x3136, vsyncRate=90.00 Hz, dpi=510}\n\
            {id=6, hwcId=6, resolution=1440x3136, vsyncRate=144.00 Hz, dpi=510}\n";
        assert_eq!(
            parse_sf_rr_modes(sample),
            vec![(3, 60), (5, 90), (0, 120), (6, 144)]
        );
    }

    #[test]
    fn filters_multi_resolution_modes_using_active_config_id() {
        let sample = "\
            activeConfig=1\n\
            {id=0, hwcId=0, resolution=1440x3136, vsyncRate=120.00 Hz}\n\
            {id=1, hwcId=1, resolution=1080x2352, vsyncRate=60.00 Hz}\n\
            {id=2, hwcId=2, resolution=1080x2352, vsyncRate=120.00 Hz}\n\
            {id=3, hwcId=3, resolution=1440x3136, vsyncRate=60.00 Hz}\n";
        assert_eq!(parse_sf_rr_modes(sample), vec![(1, 60), (2, 120)]);
    }
}
