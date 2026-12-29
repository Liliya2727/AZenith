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
use std::path::PathBuf;
use super::android_ffi::Logger;

// ============================================================================
// THERMAL ZONE FUSION
// ============================================================================

// Reject anything above 120C as a sentinel/alarm/uncalibrated sensor reading;
// smartphone hardware thermal shutdown triggers below this ceiling.
const MAX_VALID_ZONE_TEMP_MC: i32 = 120_000;
// A real silicon sensor at >= 95C always fluctuates; an identical reading for
// 10+ consecutive ticks indicates a stuck/stub/trip-point zone.
const STUCK_HIGH_TEMP_MC: i32 = 95_000;
const STUCK_HIGH_TICKS: u32 = 10;
// Cross-zone outlier guard: when >= 3 CPU/SoC zones report, reject any single
// zone reading >= 95C that is > 35C above the peer median.
const OUTLIER_HIGH_TEMP_MC: i32 = 95_000;
const OUTLIER_DELTA_OVER_MEDIAN_MC: i32 = 35_000;
// Battery-anchored plausibility guard: on a cool/normal battery (<= 42.0C),
// a silicon zone reading >= 100.0C and > 55.0C above battery is implausible
// (e.g. Qualcomm 105.0C sentinel/alarm zones at boot).
const BATT_COOL_MAX_DEG10: i32 = 420;
const IMPLAUSIBLE_HIGH_TEMP_MC: i32 = 100_000;
const MAX_SOC_OVER_COOL_BATT_DEG10: i32 = 550;

pub struct ThermalZone {
    pub path: PathBuf,
    pub zone_type: String,
    pub last_temp: Option<i32>,
    pub unchanged_ticks: u32,
}

impl ThermalZone {
    pub fn enumerate(logger: &Logger) -> Vec<Self> {
        let mut zones = Vec::new();
        if let Ok(entries) = fs::read_dir("/sys/class/thermal") {
            for entry in entries.flatten() {
                let path = entry.path();
                if entry.file_name().to_string_lossy().starts_with("thermal_zone") {
                    if let Ok(zone_type) = fs::read_to_string(path.join("type")) {
                        zones.push(ThermalZone {
                            path: path.clone(),
                            zone_type: zone_type.trim().to_string(),
                            last_temp: None,
                            unchanged_ticks: 0,
                        });
                    }
                }
            }
        }
        logger.info(&format!("Found {} thermal zones", zones.len()));
        zones
    }

    pub fn record_sample(&mut self, temp: i32) -> Option<i32> {
        // Reject non-physical or sentinel values (MTK returns ~-127000, PMIC
        // alarms / stub zones can return 125000+ or 0).
        if temp > MAX_VALID_ZONE_TEMP_MC || temp <= 0 {
            return None;
        }
        if self.last_temp == Some(temp) {
            self.unchanged_ticks = self.unchanged_ticks.saturating_add(1);
        } else {
            self.unchanged_ticks = 0;
        }
        self.last_temp = Some(temp);
        if temp >= STUCK_HIGH_TEMP_MC && self.unchanged_ticks >= STUCK_HIGH_TICKS {
            return None;
        }
        Some(temp)
    }

    pub fn read_temp(&mut self) -> Option<i32> {
        if let Ok(temp_str) = fs::read_to_string(self.path.join("temp")) {
            if let Ok(temp) = temp_str.trim().parse::<i32>() {
                return self.record_sample(temp);
            }
        }
        None
    }
}

pub struct ThermalFusion {
    pub zones: Vec<ThermalZone>,
    pub cpu_zone_indices: Vec<usize>,
}

impl ThermalFusion {
    pub fn is_cpu_zone_type(zone_type: &str) -> bool {
        let lower = zone_type.to_lowercase();

        // Exclude non-temperature, BCL/SoC-droop, PMIC alarm, hardware trip,
        // step-wise virtual, stub, and battery/skin zones. On Qualcomm SoCs
        // these can match "soc"/"cpu"/"tsens" while reporting constant
        // sentinel/alarm values (e.g. 105000 mC) that lock Critical mode.
        let excluded_substrings = [
            "bcl",
            "socd",
            "alarm",
            "trip",
            "step",
            "virt",
            "dummy",
            "stub",
            "test",
            "limit",
            "budget",
            "curr",
            "volt",
            "power",
            "batt",
            "chg",
            "usb",
            "skin",
            "shell",
        ];
        if excluded_substrings.iter().any(|ex| lower.contains(ex)) {
            return false;
        }

        // MTK: "mtktscpu"/"soc"/"gpu". Qualcomm: "cpu-*-usr"/"cpuss"/"gpuss"/"tsens".
        // Generic: "coretemp", "x86_pkg_temp", "cpu-thermal", "package-thermal".
        lower.contains("cpu")
            || lower.contains("soc")
            || lower.contains("gpu")
            || lower.contains("tsens")
            || lower.contains("coretemp")
            || lower.contains("pkg_temp")
            || lower.contains("cpu-thermal")
            || lower.contains("package-thermal")
    }

    pub fn new(logger: &Logger) -> Self {
        let zones = ThermalZone::enumerate(logger);
        let cpu_zone_indices: Vec<usize> = zones
            .iter()
            .enumerate()
            .filter_map(|(i, z)| {
                if Self::is_cpu_zone_type(&z.zone_type) {
                    Some(i)
                } else {
                    None
                }
            })
            .collect();

        logger.debug(&format!("CPU-related zones: {:?}", cpu_zone_indices));

        ThermalFusion {
            zones,
            cpu_zone_indices,
        }
    }

    pub fn select_max_plausible(
        readings: &[(usize, i32)],
        batt_temp_deg10: Option<i32>,
    ) -> Option<(usize, i32)> {
        if readings.is_empty() {
            return None;
        }

        let median_mc = if readings.len() >= 3 {
            let mut temps: Vec<i32> = readings.iter().map(|&(_, t)| t).collect();
            temps.sort_unstable();
            Some(temps[temps.len() / 2])
        } else {
            None
        };

        readings
            .iter()
            .copied()
            .filter(|&(_, temp_mc)| {
                if let Some(med) = median_mc {
                    if temp_mc >= OUTLIER_HIGH_TEMP_MC
                        && temp_mc > med.saturating_add(OUTLIER_DELTA_OVER_MEDIAN_MC)
                    {
                        return false;
                    }
                }
                if let Some(batt) = batt_temp_deg10 {
                    if batt <= BATT_COOL_MAX_DEG10
                        && temp_mc >= IMPLAUSIBLE_HIGH_TEMP_MC
                        && (temp_mc / 100) > batt.saturating_add(MAX_SOC_OVER_COOL_BATT_DEG10)
                    {
                        return false;
                    }
                }
                true
            })
            .max_by_key(|&(_, temp_mc)| temp_mc)
    }

    pub fn get_max_cpu_temp_bounded(&mut self, batt_temp_deg10: Option<i32>) -> Option<(i32, &str)> {
        let readings: Vec<(usize, i32)> = self
            .cpu_zone_indices
            .iter()
            .filter_map(|&i| {
                self.zones
                    .get_mut(i)
                    .and_then(|z| z.read_temp().map(|t| (i, t)))
            })
            .collect();

        let (idx, temp_mc) = Self::select_max_plausible(&readings, batt_temp_deg10)?;
        let zone_name = self
            .zones
            .get(idx)
            .map(|z| z.zone_type.as_str())
            .unwrap_or("unknown");
        Some((temp_mc, zone_name))
    }

    pub fn get_max_cpu_temp(&mut self) -> Option<i32> {
        self.get_max_cpu_temp_bounded(None).map(|(t, _)| t)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn zone_type_filter_excludes_qualcomm_non_temp_and_step_zones() {
        for rejected in [
            "bcl_soc",
            "bcl-soc",
            "socd",
            "cpu-0-0-step",
            "cpuss-0-step",
            "gpuss-0-step",
            "tsens_alarm",
            "cpu-hw-trip",
            "soc-virt-therm",
            "cpu-power-limit",
            "battery-soc",
            "shell-cpu",
            "skin-cpu-therm",
        ] {
            assert!(
                !ThermalFusion::is_cpu_zone_type(rejected),
                "expected '{}' to be excluded",
                rejected
            );
        }

        for accepted in [
            "cpu-0-0-usr",
            "cpuss-0-usr",
            "gpuss-0-usr",
            "tsens_tz_sensor0",
            "mtktscpu",
            "soc_max",
            "cpu-thermal",
            "package-thermal",
        ] {
            assert!(
                ThermalFusion::is_cpu_zone_type(accepted),
                "expected '{}' to be accepted",
                accepted
            );
        }
    }

    #[test]
    fn record_sample_rejects_out_of_range_and_stuck_high_sentinels() {
        let mut zone = ThermalZone {
            path: PathBuf::new(),
            zone_type: "tsens_tz_sensor0".to_string(),
            last_temp: None,
            unchanged_ticks: 0,
        };

        assert_eq!(zone.record_sample(-127_000), None);
        assert_eq!(zone.record_sample(0), None);
        assert_eq!(zone.record_sample(125_000), None);
        assert_eq!(zone.record_sample(45_000), Some(45_000));

        // Stuck constant 105.0C sentinel is suppressed after STUCK_HIGH_TICKS.
        for _ in 0..STUCK_HIGH_TICKS {
            assert_eq!(zone.record_sample(105_000), Some(105_000));
        }
        assert_eq!(zone.record_sample(105_000), None);
        assert_eq!(zone.record_sample(105_000), None);

        // Once the reading actually moves, the zone becomes trusted again.
        assert_eq!(zone.record_sample(104_500), Some(104_500));
    }

    #[test]
    fn select_max_plausible_rejects_cross_zone_and_cool_battery_outliers() {
        // Cross-zone outlier: one 105C bogus zone among normal 45-52C zones.
        let readings = [(0, 45_000), (1, 48_000), (2, 52_000), (3, 105_000)];
        assert_eq!(
            ThermalFusion::select_max_plausible(&readings, Some(390)),
            Some((2, 52_000))
        );

        // Issue #78 repro: single 105C sentinel while battery is 38.7C.
        let single_bogus = [(0, 105_000)];
        assert_eq!(
            ThermalFusion::select_max_plausible(&single_bogus, Some(387)),
            None
        );

        // Legitimate gaming spike (88C SoC on 35C battery) is preserved.
        let gaming = [(0, 88_000)];
        assert_eq!(
            ThermalFusion::select_max_plausible(&gaming, Some(350)),
            Some((0, 88_000))
        );

        // Legitimate severe overheating (102C SoC on 44C battery) is preserved.
        let real_overheat = [(0, 94_000), (1, 96_000), (2, 102_000)];
        assert_eq!(
            ThermalFusion::select_max_plausible(&real_overheat, Some(440)),
            Some((2, 102_000))
        );
    }
}
