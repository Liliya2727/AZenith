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

use std::fs;
use super::android_ffi::Logger;
use super::constants::{
    PROFILE_ECO_GAIN_MULTIPLIER,
    PROFILE_ECO_TARGET_OFFSET_DEG10,
    PROFILE_PERF_GAIN_MULTIPLIER,
    PROFILE_PERF_TARGET_OFFSET_DEG10,
};

// ============================================================================
// EXTERNAL CONTEXT AWARENESS
// ============================================================================

const CURRENT_NOW_PATH: &str = "/sys/class/power_supply/battery/current_now";
const BATTERY_STATUS_PATH: &str = "/sys/class/power_supply/battery/status";
const CHARGER_TYPE_PATH: &str = "/sys/class/power_supply/charger/type";
const CHARGER_ONLINE_PATH: &str = "/sys/class/power_supply/charger/online";
const SYSTEM_STATUS_PATH: &str = "/data/adb/.config/AZenith/API/system_status";
const CURRENT_PROFILE_PATH: &str = "/data/adb/.config/AZenith/API/current_profile";

#[derive(Debug, Default, Clone, Copy, PartialEq, Eq)]
struct SystemStatusContext {
    screen_awake: Option<bool>,
    is_charging: Option<bool>,
}

fn parse_system_status(content: &str) -> SystemStatusContext {
    let mut out = SystemStatusContext::default();
    for line in content.lines() {
        let mut parts = line.split_whitespace();
        let Some(key) = parts.next() else { continue };
        let Some(val) = parts.next() else { continue };
        match key {
            "screen_awake" => {
                if val == "1" {
                    out.screen_awake = Some(true);
                } else if val == "0" {
                    out.screen_awake = Some(false);
                }
            }
            "is_charging" => {
                if val == "1" {
                    out.is_charging = Some(true);
                } else if val == "0" {
                    out.is_charging = Some(false);
                }
            }
            _ => {}
        }
    }
    out
}

fn read_system_status() -> SystemStatusContext {
    fs::read_to_string(SYSTEM_STATUS_PATH)
        .map(|s| parse_system_status(&s))
        .unwrap_or_default()
}

fn parse_battery_status_charging(status: &str) -> Option<bool> {
    let normalized = status.trim().to_ascii_lowercase();
    match normalized.as_str() {
        "charging" | "full" => Some(true),
        "discharging" | "not charging" => Some(false),
        _ => None,
    }
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub enum ChargerState {
    None,
    USB,
    AC,
    Wireless,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ScreenState {
    Off,
    On,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum AZenithProfile {
    Common,
    Performance,
    Balanced,
    Eco,
}

impl AZenithProfile {
    pub fn from_str_raw(raw: &str) -> Self {
        match raw.trim().to_ascii_lowercase().as_str() {
            "1" | "performance" => AZenithProfile::Performance,
            "2" | "balanced" => AZenithProfile::Balanced,
            "3" | "eco" => AZenithProfile::Eco,
            _ => AZenithProfile::Common,
        }
    }

    pub fn as_str(self) -> &'static str {
        match self {
            AZenithProfile::Common => "common",
            AZenithProfile::Performance => "performance",
            AZenithProfile::Balanced => "balanced",
            AZenithProfile::Eco => "eco",
        }
    }

    pub fn target_offset_deg10(self) -> i32 {
        match self {
            AZenithProfile::Performance => PROFILE_PERF_TARGET_OFFSET_DEG10,
            AZenithProfile::Eco => PROFILE_ECO_TARGET_OFFSET_DEG10,
            AZenithProfile::Balanced | AZenithProfile::Common => 0,
        }
    }

    pub fn gain_multiplier(self) -> f32 {
        match self {
            AZenithProfile::Performance => PROFILE_PERF_GAIN_MULTIPLIER,
            AZenithProfile::Eco => PROFILE_ECO_GAIN_MULTIPLIER,
            AZenithProfile::Balanced | AZenithProfile::Common => 1.0,
        }
    }
}

#[derive(Debug, Default, Clone, Copy)]
pub struct PowerFeatures {
    pub is_charging: f32,
    pub current_now_abs: f32,
}

#[derive(Clone)]
pub struct ExternalContext {
    pub charger_state: ChargerState,
    pub screen_state: ScreenState,
    pub power_features: PowerFeatures,
    pub azenith_profile: AZenithProfile,
}

impl ExternalContext {
    pub fn new() -> Self {
        ExternalContext {
            charger_state: ChargerState::None,
            screen_state: ScreenState::Off,
            power_features: PowerFeatures::default(),
            azenith_profile: AZenithProfile::Common,
        }
    }

    pub fn update(&mut self, logger: &Logger) {
        let sys_status = read_system_status();
        self.charger_state = Self::detect_charger();
        self.screen_state = Self::detect_screen_with_status(sys_status.screen_awake);
        self.power_features = self.get_power_features_with_status(logger, sys_status.is_charging);
        self.azenith_profile = Self::detect_profile();
    }

    pub fn detect_profile() -> AZenithProfile {
        fs::read_to_string(CURRENT_PROFILE_PATH)
            .map(|s| AZenithProfile::from_str_raw(&s))
            .unwrap_or(AZenithProfile::Common)
    }

    #[allow(dead_code)]
    pub fn get_power_features(&self, logger: &Logger) -> PowerFeatures {
        let sys_status = read_system_status();
        self.get_power_features_with_status(logger, sys_status.is_charging)
    }

    fn get_power_features_with_status(
        &self,
        logger: &Logger,
        sys_charging: Option<bool>,
    ) -> PowerFeatures {
        let (current_ua, current_now_abs) = match fs::read_to_string(CURRENT_NOW_PATH) {
            Ok(current_str) => match current_str.trim().parse::<i64>() {
                Ok(ua) => (Some(ua), (ua.abs() as f32) / 1_000_000.0),
                Err(e) => {
                    logger.debug(&format!("Failed to parse {}: {}", CURRENT_NOW_PATH, e));
                    (None, 0.0)
                }
            },
            Err(_) => {
                logger.debug(
                    &format!("{} not found, falling back to charger/online", CURRENT_NOW_PATH)
                );
                (None, 0.0)
            }
        };

        // Prefer authoritative charging state over current_now sign, because
        // kernel sign conventions vary across SoCs/OEMs (e.g., negative while
        // discharging on MTK/Oplus, inverted on some QCOM fuel gauges).
        let is_charging = sys_charging
            .or_else(|| {
                fs::read_to_string(BATTERY_STATUS_PATH)
                    .ok()
                    .and_then(|s| parse_battery_status_charging(&s))
            })
            .or_else(|| Self::any_charger_online())
            .or_else(|| current_ua.map(|ua| ua > 0))
            .unwrap_or(false);

        PowerFeatures {
            is_charging: if is_charging { 1.0 } else { 0.0 },
            current_now_abs,
        }
    }

    fn any_charger_online() -> Option<bool> {
        let mut saw_any = false;
        for path in [
            CHARGER_ONLINE_PATH,
            "/sys/class/power_supply/ac/online",
            "/sys/class/power_supply/usb/online",
            "/sys/class/power_supply/wireless/online",
        ] {
            if let Ok(status) = fs::read_to_string(path) {
                saw_any = true;
                if status.trim() == "1" {
                    return Some(true);
                }
            }
        }
        if saw_any { Some(false) } else { None }
    }

    pub fn detect_charger() -> ChargerState {
        if let Ok(status) = fs::read_to_string(CHARGER_TYPE_PATH) {
            let status = status.trim().to_lowercase();
            if status.contains("usb_dcp") || status.contains("usb_pd") {
                return ChargerState::AC;
            }
            if status.contains("usb") {
                return ChargerState::USB;
            }
        }

        if let Ok(status) = fs::read_to_string("/sys/class/power_supply/usb/type") {
            let status = status.trim().to_lowercase();
            if status.contains("usb_dcp") || status.contains("usb_pd") {
                return ChargerState::AC;
            }
            if status.contains("usb") {
                return ChargerState::USB;
            }
        }

        if let Ok(status) = fs::read_to_string("/sys/class/power_supply/wireless/online") {
            if status.trim() == "1" {
                return ChargerState::Wireless;
            }
        }

        if let Ok(status) = fs::read_to_string("/sys/class/power_supply/ac/online") {
            if status.trim() == "1" {
                return ChargerState::AC;
            }
        }

        ChargerState::None
    }

    #[allow(dead_code)]
    pub fn detect_screen() -> ScreenState {
        let sys_status = read_system_status();
        Self::detect_screen_with_status(sys_status.screen_awake)
    }

    fn detect_screen_with_status(sys_screen_awake: Option<bool>) -> ScreenState {
        if let Some(awake) = sys_screen_awake {
            return if awake { ScreenState::On } else { ScreenState::Off };
        }

        if let Ok(state) = fs::read_to_string("/sys/class/leds/lcd-backlight/brightness") {
            if let Ok(brightness) = state.trim().parse::<i32>() {
                return if brightness > 0 { ScreenState::On } else { ScreenState::Off };
            }
        }

        if
            let Ok(state) = fs::read_to_string(
                "/sys/class/backlight/panel0-backlight/actual_brightness"
            )
        {
            if let Ok(brightness) = state.trim().parse::<i32>() {
                return if brightness > 0 { ScreenState::On } else { ScreenState::Off };
            }
        }

        if let Ok(entries) = fs::read_dir("/sys/class/backlight") {
            for entry in entries.flatten() {
                for node in ["actual_brightness", "brightness"] {
                    if let Ok(state) = fs::read_to_string(entry.path().join(node)) {
                        if let Ok(brightness) = state.trim().parse::<i32>() {
                            return if brightness > 0 {
                                ScreenState::On
                            } else {
                                ScreenState::Off
                            };
                        }
                    }
                }
            }
        }

        if let Ok(state) = fs::read_to_string("/sys/class/graphics/fb0/show_blank_event") {
            return if state.trim() == "1" { ScreenState::Off } else { ScreenState::On };
        }

        ScreenState::On
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parse_system_status_reads_screen_and_charging() {
        let content = "focused_app com.example 123 1000\nscreen_awake 0\nis_charging 1\n";
        let parsed = parse_system_status(content);
        assert_eq!(parsed.screen_awake, Some(false));
        assert_eq!(parsed.is_charging, Some(true));

        let awake = parse_system_status("screen_awake 1\nis_charging 0\n");
        assert_eq!(awake.screen_awake, Some(true));
        assert_eq!(awake.is_charging, Some(false));

        let empty = parse_system_status("focused_app foo\n");
        assert_eq!(empty.screen_awake, None);
        assert_eq!(empty.is_charging, None);
    }

    #[test]
    fn parse_battery_status_charging_maps_known_values() {
        assert_eq!(parse_battery_status_charging("Charging\n"), Some(true));
        assert_eq!(parse_battery_status_charging("Full"), Some(true));
        assert_eq!(parse_battery_status_charging("Discharging"), Some(false));
        assert_eq!(parse_battery_status_charging("Not charging"), Some(false));
        assert_eq!(parse_battery_status_charging("Unknown"), None);
    }

    #[test]
    fn detect_screen_prefers_system_status_flag() {
        assert_eq!(ExternalContext::detect_screen_with_status(Some(false)), ScreenState::Off);
        assert_eq!(ExternalContext::detect_screen_with_status(Some(true)), ScreenState::On);
    }

    #[test]
    fn azenith_profile_parses_codes_and_maps_envelopes() {
        assert_eq!(AZenithProfile::from_str_raw("1\n"), AZenithProfile::Performance);
        assert_eq!(AZenithProfile::from_str_raw("2"), AZenithProfile::Balanced);
        assert_eq!(AZenithProfile::from_str_raw("3"), AZenithProfile::Eco);
        assert_eq!(AZenithProfile::from_str_raw("0"), AZenithProfile::Common);
        assert_eq!(AZenithProfile::from_str_raw("unknown"), AZenithProfile::Common);

        assert_eq!(AZenithProfile::Performance.target_offset_deg10(), PROFILE_PERF_TARGET_OFFSET_DEG10);
        assert_eq!(AZenithProfile::Eco.target_offset_deg10(), PROFILE_ECO_TARGET_OFFSET_DEG10);
        assert_eq!(AZenithProfile::Balanced.target_offset_deg10(), 0);
        assert_eq!(AZenithProfile::Performance.as_str(), "performance");
        assert_eq!(AZenithProfile::Eco.as_str(), "eco");
    }
}
