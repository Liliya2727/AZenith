//! System property access and user configuration flags (`config.json` via `archconfig`).
//!
//! `getprop` / `setprop` go through bionic directly (see `crate::sysprop`)
//! instead of spawning their binaries. `resetprop` still spawns, because only
//! the Magisk/KSU tool can delete properties and override `ro.*` ones.

use crate::profiles_bin::utils::logging::log_error;
use archconfig::AZenithConfig;
use std::fs;
use std::sync::RwLock;
use std::time::UNIX_EPOCH;

pub const CONFIG_PATH: &str = "/data/adb/.config/AZenith";

static CACHED_CFG: RwLock<Option<(u64, &'static AZenithConfig)>> = RwLock::new(None);

/// Access the cached `AZenithConfig`, reloaded when `config.json` changes.
/// (This code used to run as a one-shot binary, so a process-lifetime
/// `OnceLock` was fine; inside the daemon it must pick up manager edits.)
pub fn cfg() -> &'static AZenithConfig {
    let mtime = fs::metadata(archconfig::CONFIG_PATH)
        .and_then(|m| m.modified())
        .ok()
        .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
        .map(|d| d.as_nanos() as u64)
        .unwrap_or(0);
    if let Ok(guard) = CACHED_CFG.read() {
        if let Some((cached_mtime, cached)) = &*guard {
            if *cached_mtime == mtime {
                return cached;
            }
        }
    }
    // One small leak per config change; bounded by how often the manager
    // rewrites config.json, and it buys a stable &'static reference.
    let fresh: &'static AZenithConfig = Box::leak(Box::new(archconfig::load()));
    if let Ok(mut guard) = CACHED_CFG.write() {
        *guard = Some((mtime, fresh));
    }
    fresh
}

/// Returns the property value, or `""` when unset/empty.
pub fn getprop(key: &str) -> String {
    crate::sysprop::get(key).unwrap_or_default()
}

pub fn resetprop(key: &str, val: &str) {
    use std::process::Command;

    let status = if val.is_empty() {
        Command::new("resetprop").arg("--delete").arg(key).status()
    } else {
        Command::new("resetprop").arg(key).arg(val).status()
    };

    if let Err(e) = status {
        log_error("prop", &format!("resetprop failed key={} err={}", key, e));
    }
}

pub fn setprop(key: &str, val: &str) {
    if !crate::sysprop::set(key, val) {
        log_error("prop", &format!("setprop failed key={} value={}", key, val));
    }
}

/// Returns the first non-empty string slice from `values`.
pub fn first_non_empty<'a>(values: &[&'a str]) -> String {
    values
        .iter()
        .copied()
        .find(|v| !v.is_empty())
        .unwrap_or_default()
        .to_string()
}

/// Returns the first non-empty string slice from `values`, falling back to `default`.
pub fn first_or(values: &[&str], default: &str) -> String {
    values
        .iter()
        .copied()
        .find(|v| !v.is_empty())
        .unwrap_or(default)
        .to_string()
}

/// Frequency limit in percent. `Disabled` or empty means 100.
pub fn get_limiter() -> u64 {
    let val = cfg().freq_offset.trim();
    if val.eq_ignore_ascii_case("Disabled") || val.is_empty() {
        100
    } else {
        val.replace('%', "").parse().unwrap_or(100)
    }
}

pub fn get_debugmode() -> bool {
    cfg().debug_mode
}

pub fn get_clearapps() -> bool {
    cfg().clear_bg
}

pub fn get_litemode() -> bool {
    getprop("sys.azenith.litemode") == "1"
}

pub fn get_curprofile() -> String {
    fs::read_to_string(format!("{}/API/current_profile", CONFIG_PATH))
        .unwrap_or_default()
        .trim()
        .to_string()
}

/// Master switch: `disable_tweak = true` disables every tweak.
pub fn is_tweak_disabled() -> bool {
    cfg().disable_tweak
}
