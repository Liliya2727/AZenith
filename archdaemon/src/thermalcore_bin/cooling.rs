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
use std::io;
use std::path::{ Path, PathBuf };
use std::time::Duration;
use super::android_ffi::Logger;
use super::constants::{ SMOOTHING_ALPHA, COOLING_FLOOR };

// ============================================================================
// COOLING DEVICES
// ============================================================================

#[derive(Debug, Clone)]
pub struct CoolingDevice {
    pub path: PathBuf,
    pub device_type: String,
    pub max_state: i32,
    pub current_blended_intensity: f32,
    /// Soft-safe actuators (thermal-devfreq / cpu_adaptive / gpu / vcore).
    /// These cooperate with the MTK HAL rather than racing per-core actors.
    pub is_soft: bool,
}

impl CoolingDevice {
    pub fn enumerate(logger: &Logger) -> Vec<Self> {
        let mut devices = Vec::new();
        if let Ok(entries) = fs::read_dir("/sys/class/thermal") {
            for entry in entries.flatten() {
                let path = entry.path();
                if entry.file_name().to_string_lossy().starts_with("cooling_device") {
                    if let Some(device) = Self::load_device(&path, logger) {
                        devices.push(device);
                    }
                }
            }
        }
        logger.info(&format!("Found {} cooling devices", devices.len()));
        devices
    }

    pub fn is_acceptable_type(device_type: &str) -> bool {
        let lower = device_type.to_lowercase();

        let acceptable_types = [
            "cpu",
            "thermal-devfreq",
            "gpu",
            "devfreq",
            "vcore",
            "thermal-cpufreq",
            // Generic / non-MTK fallbacks (mainline cpufreq cooling, Qualcomm
            // BCL). "cpufreq"/"Processor" is the standard Linux CPU throttle.
            "processor",
            "cpufreq",
            "bcl_perf",
            "bcl_virtual",
            "freq_qos",
            "freq-qos",
        ];
        let unacceptable_sub_strings = [
            "backlight",
            "cam",
            "tx-pwr",
            "shutdown",
            "sysrst",
            "mdoff",
            // Qualcomm / Android core-isolation and hotplug cooling devices
            // (e.g. cpu-isolate*, thermal-pause-cpu*, cpu-hotplug*). Driving
            // these to max_state pauses or offlines CPU cores and freezes UI.
            "isolate",
            "pause",
            "hotplug",
            "offline",
            "halt",
            "reset",
        ];

        let is_acceptable = acceptable_types.iter().any(|t| lower.contains(t));
        let is_unacceptable = unacceptable_sub_strings.iter().any(|s| lower.contains(s));

        is_acceptable && !is_unacceptable
    }

    pub fn load_device(path: &Path, logger: &Logger) -> Option<Self> {
        let device_type = fs::read_to_string(path.join("type")).ok()?.trim().to_string();
        let max_state: i32 = fs::read_to_string(path.join("max_state")).ok()?.trim().parse().ok()?;

        if max_state <= 0 || !Self::is_acceptable_type(&device_type) {
            return None;
        }

        let lower = device_type.to_lowercase();

        // Soft-safe: a device that gently limits frequency/voltage without
        // hotplugging individual cores or racing the vendor HAL. Bare "cpuNN"
        // actors on MTK are per-core hotplug/freq switches controlled by the
        // stock stack, so we treat ONLY the coordinated knobs as soft.
        let soft_markers = [
            "cpu_adaptive",
            "thermal-devfreq",
            "gpu",
            "vcore",
            "thermal-cpufreq",
            "devfreq",
            // Generic soft-safe knobs: standard kernel CPU freq limiter and
            // Qualcomm BCL are sanctioned throttle points, not hotplug races.
            "cpufreq",
            "processor",
            "bcl_perf",
            "bcl_virtual",
        ];
        let is_soft = soft_markers.iter().any(|m| lower.contains(m));

        let initial_intensity = fs
            ::read_to_string(path.join("cur_state"))
            .ok()
            .and_then(|s| s.trim().parse::<i32>().ok())
            .map(|s| if max_state > 0 { (s as f32) / (max_state as f32) } else { 0.0 })
            .unwrap_or(0.0);

        logger.debug(
            &format!(
                "Loaded: {} (max: {}, initial: {:.2})",
                device_type,
                max_state,
                initial_intensity
            )
        );
        Some(CoolingDevice {
            path: path.to_path_buf(),
            device_type,
            max_state,
            current_blended_intensity: initial_intensity,
            is_soft,
        })
    }

    pub fn apply_intensity(&mut self, target_intensity: f32, logger: &Logger) -> io::Result<()> {
        // Hard floor: negligible requests always map to full release. This
        // guarantees the device returns to cur_state=0 at idle even if the
        // controller output is slightly non-zero.
        let target_intensity = if target_intensity < COOLING_FLOOR {
            0.0
        } else {
            target_intensity
        };

        let diff = target_intensity - self.current_blended_intensity;
        self.current_blended_intensity += diff * SMOOTHING_ALPHA;

        if (self.current_blended_intensity - target_intensity).abs() < 0.01 {
            self.current_blended_intensity = target_intensity;
        }

        let target_state = (
            (self.max_state as f32) * self.current_blended_intensity
        ).round() as i32;
        let cur_state_path = self.path.join("cur_state");

        if let Ok(state_str) = fs::read_to_string(&cur_state_path) {
            if let Ok(current_state) = state_str.trim().parse::<i32>() {
                if current_state == target_state {
                    return Ok(());
                }
            }
        }

        for attempt in 0..3 {
            match fs::write(&cur_state_path, format!("{}", target_state)) {
                Ok(_) => {
                    return Ok(());
                }
                Err(_e) if attempt < 2 => {
                    std::thread::sleep(Duration::from_millis(10));
                }
                Err(e) => {
                    logger.error(&format!("Failed to write {}: {}", self.device_type, e));
                    return Err(e);
                }
            }
        }

        Ok(())
    }

    /// Immediately release this cooling device to `cur_state = 0` without EWMA
    /// smoothing so binary (`max_state = 1`) actors like `cpuXX` never stay stuck.
    pub fn release_immediate(&mut self) -> io::Result<()> {
        self.current_blended_intensity = 0.0;
        let cur_state_path = self.path.join("cur_state");
        if let Ok(state_str) = fs::read_to_string(&cur_state_path) {
            if state_str.trim() == "0" {
                return Ok(());
            }
        }
        fs::write(&cur_state_path, "0")
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn release_immediate_clears_binary_cooling_device_without_ewma() {
        let dir = std::env::temp_dir().join(format!(
            "azenith-cooling-release-{}",
            std::process::id()
        ));
        let _ = fs::remove_dir_all(&dir);
        fs::create_dir_all(&dir).unwrap();
        let cur_path = dir.join("cur_state");
        fs::write(&cur_path, "1").unwrap();

        let mut device = CoolingDevice {
            path: dir.clone(),
            device_type: "cpu00".to_string(),
            max_state: 1,
            current_blended_intensity: 1.0,
            is_soft: false,
        };

        device.release_immediate().unwrap();
        assert_eq!(device.current_blended_intensity, 0.0);
        assert_eq!(fs::read_to_string(&cur_path).unwrap().trim(), "0");

        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn rejects_destructive_cpu_isolation_and_hotplug_cooling_devices() {
        for rejected in [
            "cpu-isolate0",
            "cpu-isolate7",
            "thermal-pause-cpu0",
            "cpu-pause-1",
            "cpu-hotplug-0",
            "cpu_hotplug",
            "cpu-offline",
            "cpu-halt",
            "gpu-reset",
            "backlight",
            "sysrst",
            "shutdown",
        ] {
            assert!(
                !CoolingDevice::is_acceptable_type(rejected),
                "expected '{}' to be rejected",
                rejected
            );
        }

        for accepted in [
            "thermal-cpufreq-0",
            "cpufreq-cpu0",
            "thermal-devfreq-0",
            "gpu",
            "cpu_adaptive",
            "vcore",
            "bcl_perf",
            "Processor",
            "cpu00",
        ] {
            assert!(
                CoolingDevice::is_acceptable_type(accepted),
                "expected '{}' to be accepted",
                accepted
            );
        }
    }
}
