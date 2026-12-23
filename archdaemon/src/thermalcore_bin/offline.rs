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

use std::collections::BTreeMap;
use std::fs;
use std::path::Path;
use serde::Deserialize;

use super::bandit::ContextualBandit;
use super::constants::*;

// ============================================================================
// OFFLINE DECISION-LOG REPLAY
// ============================================================================
//
// Read-only evaluator for `thermal-decisions.jsonl`. It tolerates both the
// pre-bandit and current schemas, evaluates the logged 45 s forecast against
// the actual future control temperature (persistence baseline), and
// re-groups residual-bandit rewards into contiguous arm windows. It never
// writes `bandit.dat` or touches the live policy.

#[allow(dead_code)]
#[derive(Debug, Clone, Default, Deserialize)]
#[serde(default)]
struct ReplayRecord {
    t_mono_ms: Option<u64>,
    t_wall_s: Option<u64>,
    raw_temp_deg10: Option<i32>,
    filtered_temp_deg10: Option<i32>,
    soc_temp_deg10: Option<i32>,
    control_temp_deg10: Option<i32>,
    base_target_temp_deg10: Option<i32>,
    adaptive_target_offset_deg10: Option<i32>,
    target_temp_deg10: Option<i32>,
    adaptive_gain_scale: Option<f32>,
    adaptive_level: Option<u8>,
    effectiveness_score: Option<f32>,
    mode: Option<String>,
    screen_on: Option<bool>,
    cpu_load: Option<f32>,
    load_variance: Option<f32>,
    is_charging: Option<f32>,
    current_now_abs: Option<f32>,
    temp_gradient_deg10: Option<f32>,
    pid_output: Option<f32>,
    predict_bias: Option<f32>,
    predict_bias_weight: Option<f32>,
    predictor_confidence: Option<f32>,
    predictor_trust: Option<f32>,
    predictor_samples: Option<u32>,
    predictor_forecast_deg10: Option<i32>,
    bandit_arm: Option<u8>,
    bandit_context: Option<u16>,
    bandit_active: Option<bool>,
    bandit_shielded: Option<bool>,
    bandit_arm_pulls: Option<u32>,
    bandit_arm_mean_reward: Option<f32>,
    blended_intensity: Option<f32>,
    actuator_mode: Option<String>,
    azenith_profile: Option<String>,
}

#[derive(Debug, Default)]
struct ReplayReport {
    total_lines: usize,
    parsed: usize,
    usable: usize,
    skipped: usize,
    sessions: usize,

    duration_s: f32,
    control_min: Option<i32>,
    control_max: Option<i32>,
    target_min: Option<i32>,
    target_max: Option<i32>,

    over_sustained_s: f32,
    over_critical_s: f32,
    oscillation_changes: usize,
    mode_counts: BTreeMap<String, usize>,
    profile_counts: BTreeMap<String, usize>,
    adaptive_level_counts: BTreeMap<u8, usize>,

    forecast_pairs: usize,
    forecast_error_sum: f32,
    persistence_error_sum: f32,
    bias_rows: usize,
    forecast_trust_rows: usize,
    forecast_trust_sum: f32,

    bandit_rows: usize,
    bandit_active_rows: usize,
    bandit_shielded_rows: usize,
    bandit_arm_counts: [usize; BANDIT_ARM_COUNT],
    bandit_window_counts: [usize; BANDIT_ARM_COUNT],
    bandit_window_reward_sum: [f32; BANDIT_ARM_COUNT],
    bandit_samples: Vec<(usize, usize, f32)>,
}

fn update_min_max(slot: &mut Option<i32>, value: i32) {
    *slot = Some(match *slot {
        Some(current) => current.min(value),
        None => value,
    });
}

fn update_max(slot: &mut Option<i32>, value: i32) {
    *slot = Some(match *slot {
        Some(current) => current.max(value),
        None => value,
    });
}

/// Keep in sync with the bandit reward in `bandit.rs`.
fn reward_for_tick(control_temp: i32, target_temp: i32, intensity: f32, previous: f32) -> f32 {
    let intensity = if intensity.is_finite() {
        intensity.clamp(0.0, 1.0)
    } else {
        0.0
    };
    let previous = if previous.is_finite() {
        previous.clamp(0.0, 1.0)
    } else {
        0.0
    };
    let over_target = ((control_temp - target_temp).max(0) as f32) / 10.0;
    let safety = 1.0 / (1.0 + over_target);
    let perf = (1.0 - BANDIT_PERF_WEIGHT * intensity).clamp(0.0, 1.0);
    let stability = if (intensity - previous).abs() > BANDIT_OSC_THRESHOLD {
        1.0 - BANDIT_OSC_PENALTY
    } else {
        1.0
    };
    let critical_factor = if control_temp >= TARGET_TEMP_CRITICAL { 0.25 } else { 1.0 };
    ((0.5 * safety + 0.3 * perf + 0.2 * stability) * critical_factor).clamp(0.0, 1.0)
}

impl ReplayReport {
    fn from_jsonl(content: &str) -> Self {
        let mut report = ReplayReport::default();
        let mut records = Vec::new();
        for line in content.lines() {
            report.total_lines += 1;
            let line = line.trim();
            if line.is_empty() {
                continue;
            }
            match serde_json::from_str::<ReplayRecord>(line) {
                Ok(record) => {
                    report.parsed += 1;
                    if record.t_mono_ms.is_some() && record.control_temp_deg10.is_some() {
                        records.push(record);
                    } else {
                        report.skipped += 1;
                    }
                }
                Err(_) => report.skipped += 1,
            }
        }
        report.usable = records.len();
        report.evaluate(&records);
        report
    }

    fn split_monotonic_sessions<'a>(records: &'a [ReplayRecord]) -> Vec<&'a [ReplayRecord]> {
        let mut sessions = Vec::new();
        let mut start = 0usize;
        let mut prev_t: Option<u64> = None;
        for (idx, record) in records.iter().enumerate() {
            let Some(t) = record.t_mono_ms else {
                continue;
            };
            if let Some(prev) = prev_t {
                if t < prev {
                    if idx > start {
                        sessions.push(&records[start..idx]);
                    }
                    start = idx;
                }
            }
            prev_t = Some(t);
        }
        if start < records.len() {
            sessions.push(&records[start..]);
        }
        sessions
    }

    fn evaluate(&mut self, records: &[ReplayRecord]) {
        let sessions = Self::split_monotonic_sessions(records);
        self.sessions = sessions.len();

        for session in &sessions {
            let mut first_t: Option<u64> = None;
            let mut last_t: Option<u64> = None;
            let mut previous_t: Option<u64> = None;
            let mut previous_intensity: Option<f32> = None;

            for record in *session {
                let (Some(t), Some(control)) = (record.t_mono_ms, record.control_temp_deg10) else {
                    continue;
                };
                if first_t.is_none() {
                    first_t = Some(t);
                }
                last_t = Some(t);
                update_min_max(&mut self.control_min, control);
                update_max(&mut self.control_max, control);
                if let Some(target) = record.target_temp_deg10 {
                    update_min_max(&mut self.target_min, target);
                    update_max(&mut self.target_max, target);
                }
                if let Some(mode) = &record.mode {
                    *self.mode_counts.entry(mode.clone()).or_insert(0) += 1;
                }
                if let Some(profile) = &record.azenith_profile {
                    *self.profile_counts.entry(profile.clone()).or_insert(0) += 1;
                }
                if let Some(level) = record.adaptive_level {
                    *self.adaptive_level_counts.entry(level).or_insert(0) += 1;
                }
                if record.bandit_arm.is_some() {
                    self.bandit_rows += 1;
                }
                if record.bandit_active == Some(true) {
                    self.bandit_active_rows += 1;
                }
                if record.bandit_shielded == Some(true) {
                    self.bandit_shielded_rows += 1;
                }
                if let Some(arm) = record.bandit_arm {
                    let arm = (arm as usize).min(BANDIT_ARM_COUNT - 1);
                    self.bandit_arm_counts[arm] += 1;
                }
                if let Some(bias) = record.predict_bias {
                    if bias.is_finite() && bias > 0.0 {
                        self.bias_rows += 1;
                    }
                }
                if let Some(trust) = record.predictor_trust {
                    if trust.is_finite() {
                        self.forecast_trust_rows += 1;
                        self.forecast_trust_sum += trust.clamp(0.0, 1.0);
                    }
                }

                if let Some(prev_t) = previous_t {
                    let dt = ((t.saturating_sub(prev_t)) as f32 / 1000.0).clamp(0.0, 5.0);
                    if control >= TARGET_TEMP_SUSTAINED {
                        self.over_sustained_s += dt;
                    }
                    if control >= TARGET_TEMP_CRITICAL {
                        self.over_critical_s += dt;
                    }
                }
                if let (Some(current), Some(prev)) = (record.blended_intensity, previous_intensity) {
                    if current.is_finite()
                        && prev.is_finite()
                        && (current - prev).abs() > BANDIT_OSC_THRESHOLD
                    {
                        self.oscillation_changes += 1;
                    }
                }
                previous_intensity = record.blended_intensity;
                previous_t = Some(t);
            }

            if let (Some(first), Some(last)) = (first_t, last_t) {
                self.duration_s += last.saturating_sub(first) as f32 / 1000.0;
            }

            self.evaluate_forecast(session);
            self.evaluate_bandit_windows(session);
        }
    }

    fn evaluate_forecast(&mut self, records: &[ReplayRecord]) {
        let horizon_ms = PREDICT_BIAS_HORIZON_SECS * 1000;
        let tolerance_ms = 5000;
        for (i, record) in records.iter().enumerate() {
            let (Some(t), Some(current), Some(forecast)) = (
                record.t_mono_ms,
                record.control_temp_deg10,
                record.predictor_forecast_deg10,
            ) else {
                continue;
            };
            let target_time = t.saturating_add(horizon_ms);
            let mut best: Option<(u64, i32)> = None;
            for future in records.iter().skip(i + 1) {
                let Some(future_t) = future.t_mono_ms else {
                    continue;
                };
                if future_t < t {
                    break;
                }
                if future_t > target_time.saturating_add(tolerance_ms) {
                    break;
                }
                let Some(actual) = future.control_temp_deg10 else {
                    continue;
                };
                let distance = future_t.abs_diff(target_time);
                if distance <= tolerance_ms
                    && best.map_or(true, |(best_distance, _)| distance < best_distance)
                {
                    best = Some((distance, actual));
                }
            }
            if let Some((_, actual)) = best {
                self.forecast_pairs += 1;
                self.forecast_error_sum += (forecast - actual).abs() as f32;
                self.persistence_error_sum += (current - actual).abs() as f32;
            }
        }
    }

    fn evaluate_bandit_windows(&mut self, records: &[ReplayRecord]) {
        let window = BANDIT_REWARD_WINDOW_TICKS as usize;
        let max_gap_ms = (PREDICT_DT_MAX_SECS as u64) * 1000;
        let mut i = 0;
        while i < records.len() {
            let Some(arm_raw) = records[i].bandit_arm else {
                i += 1;
                continue;
            };
            let arm = (arm_raw as usize).min(BANDIT_ARM_COUNT - 1);
            let mut reward_sum = 0.0;
            let mut count = 0;
            let mut previous = if i > 0 {
                records[i - 1].blended_intensity.unwrap_or(0.0)
            } else {
                0.0
            };
            let mut prev_t = records[i].t_mono_ms;
            let mut j = i;
            while j < records.len() && count < window {
                if j > i {
                    if records[j].bandit_arm != Some(arm_raw) {
                        break;
                    }
                    if let (Some(pt), Some(ct)) = (prev_t, records[j].t_mono_ms) {
                        if ct < pt || ct.saturating_sub(pt) > max_gap_ms {
                            break;
                        }
                    }
                }
                let Some(control) = records[j].control_temp_deg10 else {
                    j += 1;
                    continue;
                };
                let target = records[j].target_temp_deg10.unwrap_or(TARGET_TEMP_SUSTAINED);
                let intensity = records[j].blended_intensity.unwrap_or(0.0);
                reward_sum += reward_for_tick(control, target, intensity, previous);
                previous = intensity;
                prev_t = records[j].t_mono_ms;
                count += 1;
                j += 1;
            }
            if count > 0 {
                let mean = reward_sum / count as f32;
                self.bandit_window_counts[arm] += 1;
                self.bandit_window_reward_sum[arm] += mean;
                if let Some(context) = records[i].bandit_context {
                    self.bandit_samples.push((context as usize, arm, mean));
                }
            }
            i = j.max(i + 1);
        }
    }

    fn print(&self, path: &str) {
        println!("Thermal replay: {}", path);
        println!(
            "  rows: lines={} parsed={} usable={} skipped={} sessions={}",
            self.total_lines, self.parsed, self.usable, self.skipped, self.sessions
        );
        println!(
            "  duration: {:.1}s control={} target={}",
            self.duration_s,
            range(self.control_min, self.control_max),
            range(self.target_min, self.target_max)
        );
        println!("  modes: {:?}", self.mode_counts);
        if !self.profile_counts.is_empty() {
            println!("  profiles: {:?}", self.profile_counts);
        }
        println!("  adaptive levels: {:?}", self.adaptive_level_counts);
        println!(
            "  safety: over_sustained={:.1}s over_critical={:.1}s oscillation_changes={}",
            self.over_sustained_s, self.over_critical_s, self.oscillation_changes
        );
        let forecast_mae = if self.forecast_pairs > 0 {
            self.forecast_error_sum / self.forecast_pairs as f32
        } else {
            0.0
        };
        let persistence_mae = if self.forecast_pairs > 0 {
            self.persistence_error_sum / self.forecast_pairs as f32
        } else {
            0.0
        };
        println!(
            "  forecast{}s: pairs={} predictor_mae={:.3} persistence_mae={:.3} delta={:+.3}",
            PREDICT_BIAS_HORIZON_SECS,
            self.forecast_pairs,
            forecast_mae,
            persistence_mae,
            forecast_mae - persistence_mae
        );
        let trust_avg = if self.forecast_trust_rows > 0 {
            self.forecast_trust_sum / self.forecast_trust_rows as f32
        } else {
            0.0
        };
        println!(
            "  predictor gate: bias_rows={} trust_rows={} trust_avg={:.3}",
            self.bias_rows, self.forecast_trust_rows, trust_avg
        );
        let means: Vec<String> = (0..BANDIT_ARM_COUNT)
            .map(|arm| {
                if self.bandit_window_counts[arm] > 0 {
                    format!(
                        "{:.3}",
                        self.bandit_window_reward_sum[arm]
                            / self.bandit_window_counts[arm] as f32
                    )
                } else {
                    "n/a".to_string()
                }
            })
            .collect();
        println!(
            "  bandit: rows={} active={} shielded={} arms={:?} windows={:?} mean_reward=[{}]",
            self.bandit_rows,
            self.bandit_active_rows,
            self.bandit_shielded_rows,
            self.bandit_arm_counts,
            self.bandit_window_counts,
            means.join(", ")
        );
    }
}

fn range(min: Option<i32>, max: Option<i32>) -> String {
    match (min, max) {
        (Some(min), Some(max)) => format!("{}..{}", min, max),
        _ => "n/a".to_string(),
    }
}

/// Entry point for `--thermal-replay <thermal-decisions.jsonl>`.
pub fn run(path: &str) -> i32 {
    match fs::read_to_string(path) {
        Ok(content) => {
            let report = ReplayReport::from_jsonl(&content);
            report.print(path);
            0
        }
        Err(e) => {
            eprintln!("Failed to read replay file {}: {}", path, e);
            1
        }
    }
}

const TRAIN_MIN_WINDOWS: usize = (BANDIT_MIN_OUTCOMES as usize) * 2;

/// Entry point for `--thermal-train-bandit <decisions.jsonl> <out.dat>`.
/// Writes only the explicit output path, never the live policy implicitly.
pub fn train_bandit(input: &str, output: &str) -> i32 {
    let content = match fs::read_to_string(input) {
        Ok(content) => content,
        Err(e) => {
            eprintln!("Failed to read training file {}: {}", input, e);
            return 1;
        }
    };
    let report = ReplayReport::from_jsonl(&content);
    if report.bandit_samples.len() < TRAIN_MIN_WINDOWS {
        eprintln!(
            "Not enough valid bandit windows: {} (need {})",
            report.bandit_samples.len(),
            TRAIN_MIN_WINDOWS
        );
        return 1;
    }

    let mut bandit = ContextualBandit::new();
    let applied = bandit.replace_from_samples(&report.bandit_samples);
    if applied < TRAIN_MIN_WINDOWS {
        eprintln!(
            "Not enough applicable bandit windows: {} (need {})",
            applied,
            TRAIN_MIN_WINDOWS
        );
        return 1;
    }
    if let Err(e) = bandit.save_to_path(Path::new(output)) {
        eprintln!("Failed to write bandit policy {}: {}", output, e);
        return 1;
    }

    let mut arm_windows = [0usize; BANDIT_ARM_COUNT];
    for &(_, arm, _) in &report.bandit_samples {
        if arm < BANDIT_ARM_COUNT {
            arm_windows[arm] += 1;
        }
    }
    println!(
        "Bandit training: input={} output={} rows={} windows={} applied={} arm_windows={:?}",
        input,
        output,
        report.usable,
        report.bandit_samples.len(),
        applied,
        arm_windows
    );
    0
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_old_and_new_schema_and_skips_bad_lines() {
        let content = concat!(
            "{\"t_mono_ms\":1000,\"control_temp_deg10\":400,\"target_temp_deg10\":400}\n",
            "{\"t_mono_ms\":2000,\"control_temp_deg10\":405,\"bandit_arm\":1,\"bandit_active\":true,\"azenith_profile\":\"performance\"}\n",
            "not-json\n",
            "\n"
        );
        let report = ReplayReport::from_jsonl(content);
        assert_eq!(report.parsed, 2);
        assert_eq!(report.usable, 2);
        assert_eq!(report.skipped, 1);
        assert_eq!(report.bandit_rows, 1);
        assert_eq!(report.bandit_active_rows, 1);
        assert_eq!(report.profile_counts.get("performance"), Some(&1));
    }

    #[test]
    fn predictor_gate_counts_bias_and_trust_rows() {
        let content = concat!(
            "{\"t_mono_ms\":0,\"control_temp_deg10\":400,\"predict_bias\":0.0,\"predictor_trust\":0.0}\n",
            "{\"t_mono_ms\":1000,\"control_temp_deg10\":401,\"predict_bias\":0.2,\"predictor_trust\":0.5}\n",
            "{\"t_mono_ms\":2000,\"control_temp_deg10\":402,\"predict_bias\":0.3,\"predictor_trust\":1.0}\n"
        );
        let report = ReplayReport::from_jsonl(content);
        assert_eq!(report.bias_rows, 2);
        assert_eq!(report.forecast_trust_rows, 3);
        assert!((report.forecast_trust_sum - 1.5).abs() < 1e-5);
    }

    #[test]
    fn forecast_mae_compares_against_persistence() {
        let content = concat!(
            "{\"t_mono_ms\":0,\"control_temp_deg10\":400,\"predictor_forecast_deg10\":410}\n",
            "{\"t_mono_ms\":45000,\"control_temp_deg10\":420}\n"
        );
        let report = ReplayReport::from_jsonl(content);
        assert_eq!(report.forecast_pairs, 1);
        assert!((report.forecast_error_sum - 10.0).abs() < 1e-5);
        assert!((report.persistence_error_sum - 20.0).abs() < 1e-5);
    }

    #[test]
    fn over_target_duration_uses_monotonic_dt() {
        let content = concat!(
            "{\"t_mono_ms\":0,\"control_temp_deg10\":410}\n",
            "{\"t_mono_ms\":1000,\"control_temp_deg10\":410}\n",
            "{\"t_mono_ms\":2000,\"control_temp_deg10\":410}\n"
        );
        let report = ReplayReport::from_jsonl(content);
        assert!((report.over_sustained_s - 2.0).abs() < 1e-5);
        assert_eq!(report.over_critical_s, 0.0);
    }

    #[test]
    fn bandit_windows_are_grouped_by_contiguous_arm() {
        let mut content = String::new();
        for i in 0..20 {
            let arm = if i < 10 { 0 } else { 2 };
            content.push_str(
                &format!(
                    "{{\"t_mono_ms\":{},\"control_temp_deg10\":400,\"target_temp_deg10\":400,\"blended_intensity\":0.2,\"bandit_arm\":{},\"bandit_context\":5}}\n",
                    i * 1000,
                    arm
                )
            );
        }
        let report = ReplayReport::from_jsonl(&content);
        assert_eq!(report.bandit_window_counts[0], 1);
        assert_eq!(report.bandit_window_counts[2], 1);
        assert_eq!(report.bandit_window_counts[1], 0);
        assert!(report.bandit_window_reward_sum[0] > 0.0);
        assert_eq!(report.bandit_samples.len(), 2);
        assert_eq!(report.bandit_samples[0].0, 5);
        assert_eq!(report.bandit_samples[0].1, 0);
    }

    fn temp_dir(label: &str) -> std::path::PathBuf {
        let nanos = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or(0);
        std::env::temp_dir().join(
            format!("azenith-offline-{}-{}-{}", label, std::process::id(), nanos)
        )
    }

    fn append_windows(content: &mut String, windows: usize) {
        let mut row = 0u64;
        for window in 0..windows {
            let arm = (window % BANDIT_ARM_COUNT) as u8;
            for _ in 0..BANDIT_REWARD_WINDOW_TICKS {
                content.push_str(
                    &format!(
                        "{{\"t_mono_ms\":{},\"control_temp_deg10\":400,\"target_temp_deg10\":400,\"blended_intensity\":0.2,\"bandit_arm\":{},\"bandit_context\":5}}\n",
                        row * 1000,
                        arm
                    )
                );
                row += 1;
            }
        }
    }

    #[test]
    fn train_bandit_writes_loadable_prior() {
        let dir = temp_dir("train");
        std::fs::create_dir_all(&dir).unwrap();
        let input = dir.join("decisions.jsonl");
        let output = dir.join("bandit.dat");
        let mut content = String::new();
        append_windows(&mut content, TRAIN_MIN_WINDOWS);
        std::fs::write(&input, content).unwrap();

        let rc = train_bandit(
            input.to_str().unwrap(),
            output.to_str().unwrap()
        );
        assert_eq!(rc, 0);
        assert!(output.exists());
        let (loaded, ok) = ContextualBandit::load(&dir);
        assert!(ok);
        assert_eq!(loaded.total_updates(), TRAIN_MIN_WINDOWS as u64);
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn train_bandit_rejects_insufficient_windows() {
        let dir = temp_dir("insufficient");
        std::fs::create_dir_all(&dir).unwrap();
        let input = dir.join("decisions.jsonl");
        let output = dir.join("bandit.dat");
        let mut content = String::new();
        append_windows(&mut content, 1);
        std::fs::write(&input, content).unwrap();

        let rc = train_bandit(
            input.to_str().unwrap(),
            output.to_str().unwrap()
        );
        assert_eq!(rc, 1);
        assert!(!output.exists());
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn reward_is_bounded_and_penalizes_critical() {
        let normal = reward_for_tick(400, 400, 0.2, 0.2);
        let critical = reward_for_tick(TARGET_TEMP_CRITICAL, 400, 1.0, 0.2);
        assert!((0.0..=1.0).contains(&normal));
        assert!((0.0..=1.0).contains(&critical));
        assert!(critical < normal);
        assert_eq!(reward_for_tick(400, 400, f32::NAN, f32::NAN), reward_for_tick(400, 400, 0.0, 0.0));
    }

    #[test]
    fn monotonic_reset_splits_sessions_and_prevents_cross_reboot_pairs() {
        let content = concat!(
            // Session 1: 100s..110s with forecast targeting 145s
            "{\"t_mono_ms\":100000,\"control_temp_deg10\":400,\"predictor_forecast_deg10\":420,\"bandit_arm\":1,\"bandit_context\":3}\n",
            "{\"t_mono_ms\":110000,\"control_temp_deg10\":405,\"bandit_arm\":1,\"bandit_context\":3}\n",
            // Reboot -> Session 2: 5s..145s (145s must NOT pair with Session 1's 100s!)
            "{\"t_mono_ms\":5000,\"control_temp_deg10\":380,\"bandit_arm\":1,\"bandit_context\":3}\n",
            "{\"t_mono_ms\":145000,\"control_temp_deg10\":450,\"bandit_arm\":1,\"bandit_context\":3}\n"
        );
        let report = ReplayReport::from_jsonl(content);
        assert_eq!(report.sessions, 2);
        assert!((report.duration_s - 150.0).abs() < 1e-5);
        assert_eq!(report.forecast_pairs, 0);
        // Bandit arm=1 is split across the reboot AND across the 140s gap in session 2.
        assert_eq!(report.bandit_window_counts[1], 3);
    }
}
