// Copyright (C) 2026-2027 rianixia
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

use std::fs::{ self, File };
use std::io::{ self, Read };
use std::path::PathBuf;
use std::collections::VecDeque;
use serde::{ Deserialize, Serialize };
use postcard::{ from_bytes, to_allocvec };

use super::android_ffi::Logger;
use super::constants::*;
use super::utils::get_monotonic_time;

// ============================================================================
// AI CONTEXT & TARGET SELECTOR
// ============================================================================

#[derive(Serialize, Deserialize, Clone, Debug, PartialEq)]
pub enum OperationalMode {
    Idle, // Screen off or low load
    Sustained, // Consistent load (Gaming/Video)
    Boost, // High Variance (UI Interaction)
    Critical, // Overheating
}

#[derive(Serialize, Deserialize, Clone)]
pub struct ThermalEvent {
    pub timestamp: u64,
    pub temperature: i16,
    pub load_variance: f32,
    pub target_temp: i16,
    pub pid_output: f32,
}

#[derive(Serialize, Deserialize, Clone)]
pub struct ThermalAI {
    pub events: VecDeque<ThermalEvent>,

    pub kp: f32,
    pub ki: f32,
    pub kd: f32,

    pub current_mode: OperationalMode,
    pub last_target: i32,

    #[serde(skip)]
    data_path: PathBuf,
}

impl ThermalAI {
    pub fn new(data_path: PathBuf) -> Self {
        ThermalAI {
            events: VecDeque::with_capacity(HISTORY_WINDOW),
            kp: PID_KP,
            ki: PID_KI,
            kd: PID_KD,
            current_mode: OperationalMode::Idle,
            last_target: TARGET_TEMP_IDLE,
            data_path,
        }
    }

    pub fn load(base_path: PathBuf) -> (Self, bool) {
        let file_path = base_path.join(LEARNING_DATA_FILENAME);
        if let Ok(mut file) = File::open(&file_path) {
            let mut bytes = Vec::new();
            if file.read_to_end(&mut bytes).is_ok() {
                if let Ok(mut data) = from_bytes::<ThermalAI>(&bytes) {
                    data.data_path = base_path;
                    data.sanitize_gains();
                    return (data, false);
                }
            }
        }
        (Self::new(base_path), true)
    }

    fn sanitize_gains(&mut self) {
        self.kp = sanitize_gain(self.kp, PID_KP, PID_KP_MIN, PID_KP_MAX);
        self.ki = sanitize_gain(self.ki, PID_KI, PID_KI_MIN, PID_KI_MAX);
        self.kd = sanitize_gain(self.kd, PID_KD, PID_KD_MIN, PID_KD_MAX);
    }

    fn select_target(
        current_temp: i32,
        load_variance: f32,
        is_screen_on: bool,
    ) -> (OperationalMode, i32) {
        let variance = if load_variance.is_finite() {
            load_variance
        } else {
            0.0
        };
        if current_temp >= TARGET_TEMP_CRITICAL {
            (OperationalMode::Critical, TARGET_TEMP_IDLE)
        } else if !is_screen_on {
            (OperationalMode::Idle, TARGET_TEMP_IDLE)
        } else if variance > VAR_HIGH_THRESHOLD {
            (OperationalMode::Boost, TARGET_TEMP_BOOST)
        } else {
            (OperationalMode::Sustained, TARGET_TEMP_SUSTAINED)
        }
    }

    pub fn save(&self) -> io::Result<()> {
        let bytes = to_allocvec(self).map_err(|e|
            io::Error::new(io::ErrorKind::Other, e.to_string())
        )?;

        let file_path = self.data_path.join(LEARNING_DATA_FILENAME);
        let tmp_path = file_path.with_extension("dat.tmp");

        fs::write(&tmp_path, &bytes)?;
        fs::rename(&tmp_path, file_path)?;
        Ok(())
    }

    pub fn determine_target(
        &mut self,
        current_temp: i32,
        load_variance: f32,
        is_screen_on: bool,
        logger: &Logger
    ) -> i32 {
        let (new_mode, target) = Self::select_target(current_temp, load_variance, is_screen_on);
        if self.current_mode != new_mode {
            let variance = if load_variance.is_finite() {
                load_variance
            } else {
                0.0
            };
            logger.info(
                &format!(
                    "AI Mode Change: {:?} -> {:?} (Var: {:.3}) Target: {} -> {}",
                    self.current_mode,
                    new_mode,
                    variance,
                    self.last_target,
                    target
                )
            );
            self.current_mode = new_mode;
        }

        self.last_target = target;
        target
    }

    pub fn record_event(&mut self, temp: i32, variance: f32, target: i32, pid_out: f32) {
        if !variance.is_finite() || !pid_out.is_finite() {
            return;
        }
        if self.events.len() >= HISTORY_WINDOW {
            self.events.pop_front();
        }
        self.events.push_back(ThermalEvent {
            timestamp: get_monotonic_time(),
            temperature: temp as i16,
            load_variance: variance,
            target_temp: target as i16,
            pid_output: pid_out,
        });
    }
}

fn sanitize_gain(value: f32, default: f32, min: f32, max: f32) -> f32 {
    if value.is_finite() {
        value.clamp(min, max)
    } else {
        default
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn target_selection_modes() {
        assert_eq!(
            ThermalAI::select_target(480, 0.5, true),
            (OperationalMode::Critical, TARGET_TEMP_IDLE)
        );
        assert_eq!(
            ThermalAI::select_target(380, 0.5, false),
            (OperationalMode::Idle, TARGET_TEMP_IDLE)
        );
        assert_eq!(
            ThermalAI::select_target(380, VAR_HIGH_THRESHOLD + 0.01, true),
            (OperationalMode::Boost, TARGET_TEMP_BOOST)
        );
        assert_eq!(
            ThermalAI::select_target(380, 0.05, true),
            (OperationalMode::Sustained, TARGET_TEMP_SUSTAINED)
        );
        assert_eq!(
            ThermalAI::select_target(380, f32::NAN, true),
            (OperationalMode::Sustained, TARGET_TEMP_SUSTAINED)
        );
    }

    #[test]
    fn sanitize_gains_clamps_and_replaces_non_finite() {
        let mut ai = ThermalAI::new(PathBuf::from("/tmp"));
        ai.kp = f32::NAN;
        ai.ki = 10.0;
        ai.kd = f32::NEG_INFINITY;
        ai.sanitize_gains();
        assert_eq!(ai.kp, PID_KP);
        assert_eq!(ai.ki, PID_KI_MAX);
        assert_eq!(ai.kd, PID_KD);
    }

    #[test]
    fn record_event_ignores_non_finite_and_bounds_history() {
        let mut ai = ThermalAI::new(PathBuf::from("/tmp"));
        ai.record_event(400, f32::NAN, 400, 0.2);
        assert!(ai.events.is_empty());
        for i in 0..(HISTORY_WINDOW + 5) {
            ai.record_event(400 + (i as i32 % 5), 0.1, 400, 0.2);
        }
        assert_eq!(ai.events.len(), HISTORY_WINDOW);
    }
}
