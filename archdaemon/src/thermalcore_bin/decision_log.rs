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

use std::fs::{ self, File, OpenOptions };
use std::io::{ self, Write };
use std::path::{ Path, PathBuf };
use serde::Serialize;

use super::constants::{ DECISION_LOG_FILENAME, DECISION_LOG_MAX_BYTES };

/// One controller decision, written as a JSONL line at every control tick.
/// Units are deci-degrees Celsius (`*_deg10`) except `t_wall_s` (epoch sec).
#[derive(Debug, Clone, Serialize)]
pub struct DecisionRecord {
    pub t_mono_ms: u64,
    pub t_wall_s: u64,
    pub raw_temp_deg10: i32,
    pub filtered_temp_deg10: i32,
    pub soc_temp_deg10: i32,
    pub control_temp_deg10: i32,
    pub base_target_temp_deg10: i32,
    pub adaptive_target_offset_deg10: i32,
    pub target_temp_deg10: i32,
    pub adaptive_gain_scale: f32,
    pub adaptive_level: u8,
    pub effectiveness_score: f32,
    pub mode: String,
    pub screen_on: bool,
    pub cpu_load: f32,
    pub load_variance: f32,
    pub is_charging: f32,
    pub current_now_abs: f32,
    pub temp_gradient_deg10: f32,
    pub pid_output: f32,
    pub predict_bias: f32,
    pub predict_bias_weight: f32,
    pub predictor_confidence: f32,
    pub predictor_trust: f32,
    pub predictor_samples: u32,
    pub predictor_forecast_deg10: Option<i32>,
    pub bandit_arm: u8,
    pub bandit_context: u16,
    pub bandit_active: bool,
    pub bandit_shielded: bool,
    pub bandit_arm_pulls: u32,
    pub bandit_arm_mean_reward: f32,
    pub blended_intensity: f32,
    pub actuator_mode: String,
    pub azenith_profile: String,
}

/// Bounded JSONL writer: active file plus one `.1` backup.
/// The file is flushed per line (1 Hz in normal operation) for crash resilience.
pub struct DecisionLogger {
    path: PathBuf,
    backup_path: PathBuf,
    file: File,
    bytes: u64,
}

impl DecisionLogger {
    pub fn new(data_dir: &Path) -> io::Result<Self> {
        fs::create_dir_all(data_dir)?;
        let path = data_dir.join(DECISION_LOG_FILENAME);
        let backup_path = data_dir.join(format!("{}.1", DECISION_LOG_FILENAME));
        let file = OpenOptions::new().create(true).append(true).open(&path)?;
        let bytes = file.metadata().map(|m| m.len()).unwrap_or(0);
        let mut logger = DecisionLogger {
            path,
            backup_path,
            file,
            bytes,
        };
        if logger.bytes >= DECISION_LOG_MAX_BYTES {
            logger.rotate()?;
        }
        Ok(logger)
    }

    pub fn log(&mut self, record: &DecisionRecord) {
        let Ok(mut line) = serde_json::to_string(record) else {
            return;
        };
        line.push('\n');
        let line_len = line.len() as u64;
        if self.bytes > 0
            && self.bytes.saturating_add(line_len) > DECISION_LOG_MAX_BYTES
        {
            if self.rotate().is_err() {
                return;
            }
        }
        let ok = self.file
            .write_all(line.as_bytes())
            .and_then(|_| self.file.flush())
            .is_ok();
        if ok {
            self.bytes = self.bytes.saturating_add(line_len);
        }
    }

    fn rotate(&mut self) -> io::Result<()> {
        let _ = self.file.flush();
        if self.backup_path.exists() {
            fs::remove_file(&self.backup_path)?;
        }
        if self.path.exists() {
            fs::rename(&self.path, &self.backup_path)?;
        }
        self.file = OpenOptions::new().create(true).append(true).open(&self.path)?;
        self.bytes = 0;
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::{ SystemTime, UNIX_EPOCH };

    fn sample_record() -> DecisionRecord {
        DecisionRecord {
            t_mono_ms: 123_456,
            t_wall_s: 1_700_000_000,
            raw_temp_deg10: 390,
            filtered_temp_deg10: 388,
            soc_temp_deg10: 420,
            control_temp_deg10: 404,
            base_target_temp_deg10: 400,
            adaptive_target_offset_deg10: -10,
            target_temp_deg10: 390,
            adaptive_gain_scale: 1.15,
            adaptive_level: 2,
            effectiveness_score: 0.62,
            mode: "Sustained".to_string(),
            screen_on: true,
            cpu_load: 0.8,
            load_variance: 0.03,
            is_charging: 1.0,
            current_now_abs: 1.5,
            temp_gradient_deg10: 2.0,
            pid_output: 0.25,
            predict_bias: 0.1,
            predict_bias_weight: 0.5,
            predictor_confidence: 0.42,
            predictor_trust: 0.65,
            predictor_samples: 12,
            predictor_forecast_deg10: Some(412),
            bandit_arm: 1,
            bandit_context: 27,
            bandit_active: true,
            bandit_shielded: false,
            bandit_arm_pulls: 8,
            bandit_arm_mean_reward: 0.73,
            blended_intensity: 0.3,
            actuator_mode: "Dvfsrc".to_string(),
            azenith_profile: "performance".to_string(),
        }
    }

    fn temp_dir() -> PathBuf {
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or(0);
        std::env::temp_dir().join(
            format!("azenith-decision-log-{}-{}", std::process::id(), nanos)
        )
    }

    #[test]
    fn writes_valid_jsonl_and_rotates() {
        let dir = temp_dir();
        {
            let mut logger = DecisionLogger::new(&dir).expect("create logger");
            logger.log(&sample_record());
            // Force the next line to cross the rotation threshold.
            logger.bytes = DECISION_LOG_MAX_BYTES - 1;
            logger.log(&sample_record());
        }

        let active = std::fs::read_to_string(dir.join(DECISION_LOG_FILENAME)).unwrap();
        let backup = std::fs::read_to_string(
            dir.join(format!("{}.1", DECISION_LOG_FILENAME))
        ).unwrap();
        assert_eq!(active.lines().count(), 1);
        assert_eq!(backup.lines().count(), 1);
        let value: serde_json::Value = serde_json::from_str(active.lines().next().unwrap()).unwrap();
        assert_eq!(value["control_temp_deg10"], 404);
        assert_eq!(value["mode"], "Sustained");
        assert_eq!(value["base_target_temp_deg10"], 400);
        assert_eq!(value["adaptive_target_offset_deg10"], -10);
        assert_eq!(value["adaptive_level"], 2);
        assert_eq!(value["predictor_samples"], 12);
        assert_eq!(value["predictor_trust"], 0.65);
        assert_eq!(value["predictor_forecast_deg10"], 412);
        assert_eq!(value["bandit_arm"], 1);
        assert_eq!(value["bandit_context"], 27);
        assert_eq!(value["bandit_active"], true);
        assert_eq!(value["azenith_profile"], "performance");
        let _ = std::fs::remove_dir_all(&dir);
    }
}
