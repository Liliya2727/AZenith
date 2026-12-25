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
use super::prediction::PredictorSnapshot;
use super::utils::get_monotonic_time;

// ============================================================================
// AI CONTEXT & TARGET SELECTOR
// ============================================================================

#[derive(Serialize, Deserialize, Clone, Copy, Debug, PartialEq, Eq)]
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
    pub predictor: PredictorSnapshot,

    // Runtime-only anti-flapping state; never persisted.
    #[serde(skip)]
    mode_candidate: Option<(OperationalMode, i32, u32)>,

    #[serde(skip)]
    data_path: PathBuf,
}

/// Previous `learning.dat` layout without the predictor snapshot. Used only
/// to migrate existing profiles in place on first load.
#[derive(Serialize, Deserialize)]
struct ThermalAILegacy {
    events: VecDeque<ThermalEvent>,
    kp: f32,
    ki: f32,
    kd: f32,
    current_mode: OperationalMode,
    last_target: i32,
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
            predictor: PredictorSnapshot::default(),
            mode_candidate: None,
            data_path,
        }
    }

    pub fn load(base_path: PathBuf) -> (Self, bool) {
        let file_path = base_path.join(LEARNING_DATA_FILENAME);
        if let Ok(mut file) = File::open(&file_path) {
            let mut bytes = Vec::new();
            if file.read_to_end(&mut bytes).is_ok() {
                if let Ok(mut data) = from_bytes::<ThermalAI>(&bytes) {
                    data.data_path = base_path.clone();
                    data.sanitize_gains();
                    return (data, false);
                }
                if let Ok(legacy) = from_bytes::<ThermalAILegacy>(&bytes) {
                    let mut data = Self::new(base_path.clone());
                    data.events = legacy.events;
                    data.kp = legacy.kp;
                    data.ki = legacy.ki;
                    data.kd = legacy.kd;
                    data.current_mode = legacy.current_mode;
                    data.last_target = legacy.last_target;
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
        let (desired_mode, desired_target) = Self::select_target(
            current_temp,
            load_variance,
            is_screen_on
        );

        // Critical and screen-off/idle transitions are immediate safety
        // actions. Other mode changes must persist for MODE_DWELL_TICKS to
        // avoid flapping between Boost and Sustained on noisy variance.
        let (new_mode, target) = match desired_mode {
            OperationalMode::Critical | OperationalMode::Idle => {
                self.mode_candidate = None;
                (desired_mode, desired_target)
            }
            _ if desired_mode == self.current_mode => {
                self.mode_candidate = None;
                (desired_mode, desired_target)
            }
            _ => {
                let candidate = self.mode_candidate.unwrap_or((
                    desired_mode,
                    desired_target,
                    0,
                ));
                let candidate = if candidate.0 != desired_mode {
                    (desired_mode, desired_target, 1)
                } else {
                    (
                        desired_mode,
                        desired_target,
                        candidate.2.saturating_add(1),
                    )
                };
                if candidate.2 >= MODE_DWELL_TICKS {
                    self.mode_candidate = None;
                    (desired_mode, desired_target)
                } else {
                    self.mode_candidate = Some(candidate);
                    (self.current_mode, self.last_target)
                }
            }
        };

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
    use std::ffi::CString;

    fn silent_logger() -> Logger {
        Logger {
            tag: CString::new("test").unwrap(),
            debug_enabled: false,
        }
    }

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
    fn mode_changes_require_dwell_except_safety_modes() {
        let logger = silent_logger();
        let mut ai = ThermalAI::new(PathBuf::from("/tmp"));
        let high_var = VAR_HIGH_THRESHOLD + 0.01;

        // Entering Boost waits for dwell; the current target is held.
        assert_eq!(ai.determine_target(380, high_var, true, &logger), TARGET_TEMP_IDLE);
        assert_eq!(ai.determine_target(380, high_var, true, &logger), TARGET_TEMP_IDLE);
        assert_eq!(ai.current_mode, OperationalMode::Idle);
        assert_eq!(ai.determine_target(380, high_var, true, &logger), TARGET_TEMP_BOOST);
        assert_eq!(ai.current_mode, OperationalMode::Boost);

        // Leaving Boost also waits, avoiding flapping on one quiet sample.
        assert_eq!(ai.determine_target(380, 0.01, true, &logger), TARGET_TEMP_BOOST);
        assert_eq!(ai.determine_target(380, 0.01, true, &logger), TARGET_TEMP_BOOST);
        assert_eq!(ai.determine_target(380, 0.01, true, &logger), TARGET_TEMP_SUSTAINED);
        assert_eq!(ai.current_mode, OperationalMode::Sustained);

        // Critical and screen-off are immediate.
        assert_eq!(ai.determine_target(480, 0.01, true, &logger), TARGET_TEMP_IDLE);
        assert_eq!(ai.current_mode, OperationalMode::Critical);
        assert_eq!(ai.last_target, TARGET_TEMP_IDLE);

        ai.current_mode = OperationalMode::Sustained;
        ai.last_target = TARGET_TEMP_SUSTAINED;
        ai.mode_candidate = None;
        assert_eq!(ai.determine_target(380, high_var, false, &logger), TARGET_TEMP_IDLE);
        assert_eq!(ai.current_mode, OperationalMode::Idle);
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

    fn temp_dir(label: &str) -> PathBuf {
        let nanos = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or(0);
        std::env::temp_dir().join(
            format!("azenith-learning-{}-{}-{}", label, std::process::id(), nanos)
        )
    }

    #[test]
    fn save_and_load_persists_predictor_snapshot() {
        let dir = temp_dir("snapshot");
        fs::create_dir_all(&dir).unwrap();
        let mut ai = ThermalAI::new(dir.clone());
        ai.last_target = TARGET_TEMP_BOOST;
        ai.predictor = PredictorSnapshot {
            schema_version: PREDICT_SCHEMA_VERSION,
            weights: [0.3, 0.1, 0.2, 0.03, -0.4],
            bias: 0.05,
            samples_trained: 12,
            mae_ema: 0.25,
        };
        ai.save().unwrap();

        let (loaded, is_new) = ThermalAI::load(dir.clone());
        assert!(!is_new);
        assert_eq!(loaded.last_target, TARGET_TEMP_BOOST);
        assert_eq!(loaded.predictor, ai.predictor);
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn load_migrates_legacy_profile_without_predictor() {
        let dir = temp_dir("legacy");
        fs::create_dir_all(&dir).unwrap();
        let legacy = ThermalAILegacy {
            events: VecDeque::new(),
            kp: PID_KP_MAX + 1.0,
            ki: PID_KI,
            kd: PID_KD,
            current_mode: OperationalMode::Sustained,
            last_target: TARGET_TEMP_SUSTAINED,
        };
        fs::write(
            dir.join(LEARNING_DATA_FILENAME),
            to_allocvec(&legacy).unwrap()
        ).unwrap();

        let (loaded, is_new) = ThermalAI::load(dir.clone());
        assert!(!is_new);
        assert_eq!(loaded.current_mode, OperationalMode::Sustained);
        assert_eq!(loaded.last_target, TARGET_TEMP_SUSTAINED);
        assert_eq!(loaded.kp, PID_KP_MAX);
        assert_eq!(loaded.predictor, PredictorSnapshot::default());
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn corrupt_profile_falls_back_to_new_profile() {
        let dir = temp_dir("corrupt");
        fs::create_dir_all(&dir).unwrap();
        fs::write(dir.join(LEARNING_DATA_FILENAME), b"not-postcard").unwrap();
        let (loaded, is_new) = ThermalAI::load(dir.clone());
        assert!(is_new);
        assert_eq!(loaded.predictor, PredictorSnapshot::default());
        let _ = fs::remove_dir_all(&dir);
    }
}
