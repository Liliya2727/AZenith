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


use crate::fileops;

use std::sync::atomic::{AtomicBool, Ordering};

// ---------------------------------------------------------------------------
// parse_atol — mimic C atol(): parse leading numeric prefix, stop at non-digit
// ---------------------------------------------------------------------------
pub(super) fn parse_atol(s: &str) -> i64 {
    let trimmed = s.trim();
    let mut result: i64 = 0;
    let mut sign = 1i64;
    let mut chars = trimmed.chars().peekable();

    // Optional sign
    if let Some(&c) = chars.peek() {
        if c == '-' {
            sign = -1;
            chars.next();
        } else if c == '+' {
            chars.next();
        }
    }

    // Parse digits
    for c in chars {
        if let Some(d) = c.to_digit(10) {
            result = result * 10 + d as i64;
        } else {
            break;
        }
    }

    sign * result
}

// ---------------------------------------------------------------------------
// Battery / charger state
// ---------------------------------------------------------------------------
pub(super) const CHARGER_ONLINE_PATHS: [&str; 5] = [
    "/sys/class/power_supply/charger/online",
    "/sys/class/power_supply/usb/online",
    "/sys/class/power_supply/usb_switch/online",
    "/sys/class/power_supply/ac/online",
    "/sys/class/power_supply/dc/online",
];

pub(super) const BATTERY_CURRENT_PATHS: [&str; 3] = [
    "/sys/class/power_supply/battery/current_now",
    "/sys/class/power_supply/battery/current_avg",
    "/sys/class/power_supply/battery/BatteryAverageCurrent",
];

pub(super) const INPUT_CURRENT_PATHS: [&str; 3] = [
    "/sys/class/power_supply/usb/current_now",
    "/sys/class/power_supply/ac/current_now",
    "/sys/class/power_supply/dc/current_now",
];

/// True when a raw reading can only be microamps.
///
/// 10_000 mA (10 A) never flows through a phone battery, while 10_000 uA
/// (10 mA) is an everyday reading, so the magnitude alone is conclusive.
pub(super) fn unit_from_magnitude(raw_abs: i64) -> bool {
    raw_abs >= 10_000
}

/// Normalise a raw sysfs current reading to mA with a known unit.
///
/// Returns `None` when the content is missing or not numeric, which lets
/// callers tell "unreadable" apart from a genuine 0 mA reading.
pub(super) fn parse_current_ma(raw: &str, micro: bool) -> Option<i32> {
    let raw = raw.trim();
    if !raw
        .trim_start_matches(['+', '-'])
        .chars()
        .next()
        .is_some_and(|c| c.is_ascii_digit())
    {
        return None;
    }
    let val = parse_atol(raw).abs();
    Some(if micro { (val / 1000) as i32 } else { val as i32 })
}

/// Unit this device reports battery current in, learned once per process.
///
/// Judging every sample on its own magnitude breaks exactly the case that
/// matters: a working bypass reads a few thousand uA, which the ">= 10_000 is
/// uA" rule would report as thousands of mA. Learning the unit from a known
/// charging sample keeps small readings small for the rest of the run.
static CURRENT_IN_MICROAMPS: AtomicBool = AtomicBool::new(false);

/// Read a current value from sysfs and normalise it to mA.
///
/// Android exposes `current_now` either in uA or in mA depending on the
/// driver. The first reading large enough to be unambiguous fixes the unit for
/// the rest of the process (see `CURRENT_IN_MICROAMPS`).
pub fn read_ma(path: &str) -> Option<i32> {
    let raw = fileops::read_first_line(path)?;
    if unit_from_magnitude(parse_atol(raw.trim()).abs()) {
        CURRENT_IN_MICROAMPS.store(true, Ordering::Relaxed);
    }
    parse_current_ma(&raw, CURRENT_IN_MICROAMPS.load(Ordering::Relaxed))
}

/// Unit the driver was last seen reporting, for diagnostics.
pub fn current_unit_label() -> &'static str {
    if CURRENT_IN_MICROAMPS.load(Ordering::Relaxed) {
        "uA"
    } else {
        "mA"
    }
}

/// Battery current in mA, or `None` when no path is readable.
pub fn read_current_ma_checked() -> Option<i32> {
    BATTERY_CURRENT_PATHS.iter().find_map(|p| read_ma(p))
}

/// Charger input current in mA, or `None` when no path is readable.
pub fn read_input_current_ma() -> Option<i32> {
    INPUT_CURRENT_PATHS.iter().find_map(|p| read_ma(p))
}

/// Battery current in mA, with the historical `9999` sentinel on failure.
pub fn read_current_ma() -> i32 {
    read_current_ma_checked().unwrap_or(9999)
}

pub fn read_battery_status() -> Option<String> {
    fileops::read_first_line("/sys/class/power_supply/battery/status")
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
}

/// True when the battery is powering the system.
pub fn is_discharging() -> bool {
    read_battery_status()
        .map(|s| s.eq_ignore_ascii_case("Discharging"))
        .unwrap_or(false)
}

/// True when a charger is attached.
///
/// Kept separate from `is_charging()` on purpose: a phone in bypass reports
/// "Not charging" (and sometimes "Discharging") while still being plugged in,
/// and treating that as "no charger" makes callers disable bypass again on the
/// next tick.
pub fn is_plugged() -> bool {
    for path in CHARGER_ONLINE_PATHS {
        if fileops::read_int(path) == Some(1) {
            return true;
        }
    }
    match read_battery_status() {
        Some(s) => !s.eq_ignore_ascii_case("Discharging"),
        None => false,
    }
}

