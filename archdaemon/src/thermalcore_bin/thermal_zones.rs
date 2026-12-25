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

pub struct ThermalZone {
    pub path: PathBuf,
    pub zone_type: String,
    pub last_temp: Option<i32>,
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
                        });
                    }
                }
            }
        }
        logger.info(&format!("Found {} thermal zones", zones.len()));
        zones
    }

    pub fn read_temp(&mut self) -> Option<i32> {
        if let Ok(temp_str) = fs::read_to_string(self.path.join("temp")) {
            if let Ok(temp) = temp_str.trim().parse::<i32>() {
                // MTK returns 0xFFFF... (~-127000) as a "sensor absent/invalid"
                // sentinel. Reject anything non-physical so zombie zones never
                // drag down the fused max or poison the predictor's gradient.
                if temp > 200000 || temp <= 0 {
                    return None;
                }
                self.last_temp = Some(temp);
                return Some(temp);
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
    pub fn new(logger: &Logger) -> Self {
        let zones = ThermalZone::enumerate(logger);
        let cpu_zone_indices: Vec<usize> = zones
            .iter()
            .enumerate()
            .filter_map(|(i, z)| {
                let lower = z.zone_type.to_lowercase();
                // MTK: "mtktscpu"/"soc"/"gpu". Generic: "tsens","coretemp",
                // "x86_pkg_temp","cpu-thermal","package-thermal".
                if lower.contains("cpu")
                    || lower.contains("soc")
                    || lower.contains("gpu")
                    || lower.contains("tsens")
                    || lower.contains("coretemp")
                    || lower.contains("pkg_temp")
                    || lower.contains("cpu-thermal")
                    || lower.contains("package-thermal")
                {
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

    pub fn get_max_cpu_temp(&mut self) -> Option<i32> {
        self.cpu_zone_indices
            .iter()
            .filter_map(|&i| self.zones.get_mut(i).and_then(|z| z.read_temp()))
            .max()
    }
}
