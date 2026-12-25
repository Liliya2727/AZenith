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
// Transaction codes for the binder-first shell replacements, resolved
// natively from VDEX/DEX at first use (`dex.rs`) and cached on disk —
// same scheme as sysdaemon's `codes.rs`, with the smaller query list
// this daemon needs. A missing code is 0; every caller treats 0 as
// "unavailable" and falls back to spawning the tool it replaces.

use crate::{log_info};
use std::collections::HashMap;
use std::fs;
use std::sync::OnceLock;

pub(crate) const Q_NOTIF_SET_DND: &str =
    "android.app.INotificationManager.Stub::TRANSACTION_setInterruptionFilter";
pub(crate) const Q_PM_GRANT: &str =
    "android.content.pm.IPackageManager.Stub::TRANSACTION_grantRuntimePermission";
pub(crate) const Q_APPOPS_SETMODE: &str =
    "com.android.internal.app.IAppOpsService.Stub::TRANSACTION_setMode";
pub(crate) const Q_DEVICEIDLE_WL: &str =
    "android.os.IDeviceIdleController.Stub::TRANSACTION_addPowerSaveWhitelistApps";
/// Pre-rename name; queried alongside the current one, first hit wins.
pub(crate) const Q_DEVICEIDLE_WL_LEGACY: &str =
    "android.os.IDeviceIdleController.Stub::TRANSACTION_addPowerSaveWhitelist";
pub(crate) const Q_AM_FORCESTOP: &str =
    "android.app.IActivityManager.Stub::TRANSACTION_forceStopPackage";
pub(crate) const Q_DISPLAY_SET_BRIGHTNESS: &str =
    "android.hardware.display.IDisplayManager.Stub::TRANSACTION_setBrightness";

/// `AppOpsManager` op-code fields, keyed by the op string `appops set`
/// accepts. Queried as static ints from the same VDEX/DEX resolver.
pub(crate) const OP_QUERIES: [(&str, &str); 8] = [
    ("SYSTEM_ALERT_WINDOW", "android.app.AppOpsManager::OP_SYSTEM_ALERT_WINDOW"),
    ("WRITE_SETTINGS", "android.app.AppOpsManager::OP_WRITE_SETTINGS"),
    ("GET_USAGE_STATS", "android.app.AppOpsManager::OP_GET_USAGE_STATS"),
    ("RUN_IN_BACKGROUND", "android.app.AppOpsManager::OP_RUN_IN_BACKGROUND"),
    ("RUN_ANY_IN_BACKGROUND", "android.app.AppOpsManager::OP_RUN_ANY_IN_BACKGROUND"),
    ("ACCESS_RESTRICTED_SETTINGS", "android.app.AppOpsManager::OP_ACCESS_RESTRICTED_SETTINGS"),
    ("android:query_all_packages", "android.app.AppOpsManager::OP_QUERY_ALL_PACKAGES"),
    ("android:get_installed_apps", "android.app.AppOpsManager::OP_GET_INSTALLED_APPS"),
];

const CORE_QUERIES: [&str; 7] = [
    Q_NOTIF_SET_DND,
    Q_PM_GRANT,
    Q_APPOPS_SETMODE,
    Q_DEVICEIDLE_WL,
    Q_DEVICEIDLE_WL_LEGACY,
    Q_AM_FORCESTOP,
    Q_DISPLAY_SET_BRIGHTNESS,
];

static CODES: OnceLock<HashMap<&'static str, u32>> = OnceLock::new();

fn all_queries() -> Vec<&'static str> {
    let mut v: Vec<&'static str> = CORE_QUERIES.to_vec();
    v.extend(OP_QUERIES.iter().map(|(_, q)| *q));
    v
}

/// Marker = FNV-1a hash of the query list (same idea as sysdaemon): a
/// changed wanted-list invalidates the on-disk cache.
fn cache_marker() -> String {
    let mut h: u64 = 0xcbf2_9ce4_8422_2325;
    for q in all_queries() {
        for b in q.as_bytes() {
            h ^= *b as u64;
            h = h.wrapping_mul(0x0000_0100_0000_01b3);
        }
    }
    format!("#{h:016x}")
}

fn parse_map(text: &str) -> HashMap<&'static str, u32> {
    let mut map = HashMap::new();
    for q in all_queries() {
        if let Some(v) = text.lines().find_map(|l| {
            let (k, val) = l.rsplit_once(' ')?;
            if k == q {
                val.trim().parse::<u32>().ok()
            } else {
                None
            }
        }) {
            map.insert(q, v);
        }
    }
    map
}

fn load_inner() -> HashMap<&'static str, u32> {
    let sdk = crate::sysprop::get("ro.build.version.sdk").unwrap_or_default();
    let inc: String = crate::sysprop::get("ro.build.version.incremental")
        .unwrap_or_default()
        .chars()
        .map(|c| if c.is_ascii_alphanumeric() { c } else { '_' })
        .collect();
    let cache = format!("/data/adb/.config/AZenith/debug/archcodes.{sdk}.{inc}");
    let marker = cache_marker();

    if let Ok(t) = fs::read_to_string(&cache) {
        if t.lines().next().map(|l| l.trim()) == Some(marker.as_str()) {
            let map = parse_map(&t);
            if !map.is_empty() {
                log_info!("binder", "transaction codes from cache: {cache}");
                return map;
            }
        }
    }

    log_info!("binder", "resolving transaction codes natively from VDEX/DEX");
    let out = crate::dex::resolve_queries(&all_queries());
    let map = parse_map(&out);
    if let Some(parent) = std::path::Path::new(&cache).parent() {
        let _ = fs::create_dir_all(parent);
    }
    let mut cached = String::new();
    for (q, v) in &map {
        cached.push_str(&format!("{q} {v}\n"));
    }
    let _ = fs::write(&cache, format!("{marker}\n{cached}"));
    log_info!("binder", "transaction codes resolved count={}", map.len());
    map
}

/// Resolve (once, lazily) and return the code/field value for a query,
/// or 0 when unavailable on this ROM.
pub(crate) fn code(query: &'static str) -> u32 {
    CODES
        .get_or_init(load_inner)
        .get(query)
        .copied()
        .unwrap_or(0)
}
