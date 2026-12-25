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

use std::collections::VecDeque;
use std::fs;
use std::io;
use serde::{ Deserialize, Serialize };

use super::android_ffi::Logger;
use super::bandit::ContextualBandit;
use super::constants::*;
use super::effectiveness::EffectivenessTracker;
use super::learning::{ OperationalMode, ThermalAI };
use super::policy_manager::PolicyManager;
use super::prediction::PredictiveModel;
use super::utils::TemperatureFilter;

// ============================================================================
// SIMULATOR FOR TESTING
// ============================================================================

/// Input trace entry. `timestamp` is seconds, `temperature` is deci-degrees.
/// Optional fields allow replaying the full pipeline; legacy traces with only
/// timestamp/temperature/cpu_load keep working via defaults.
#[derive(Debug, Clone, Serialize, Deserialize)]
struct SimulationTrace {
    timestamp: u64,
    temperature: i32,
    cpu_load: f32,
    #[serde(default)]
    load_variance: Option<f32>,
    #[serde(default)]
    is_charging: Option<f32>,
    #[serde(default)]
    current_now_abs: Option<f32>,
    #[serde(default)]
    screen_on: Option<bool>,
}

#[derive(Debug, Default, Clone)]
struct SimulationMetrics {
    samples: usize,
    max_filtered_temp_deg10: i32,
    over_sustained_s: f32,
    over_critical_s: f32,
    intensity_sum: f32,
    max_intensity: f32,
    intensity_changes: usize,
    effectiveness_samples: usize,
    prediction_error_sum: f32,
    persistence_error_sum: f32,
    prediction_samples: usize,
    forecast45_error_sum: f32,
    persistence45_error_sum: f32,
    forecast45_samples: usize,
    adaptive_level_changes: usize,
    adaptive_target_changes: usize,
    bias_weight_sum: f32,
    bandit_arm_counts: [usize; BANDIT_ARM_COUNT],
    bandit_updates: usize,
    bandit_reward_sum: f32,
    bandit_active_ticks: usize,
    bandit_shielded_ticks: usize,
}

/// Accumulate one-step prediction error (deg10) against a persistence
/// baseline (previous smoothed temperature) on the same samples.
fn record_prediction_errors(
    metrics: &mut SimulationMetrics,
    predicted: Option<f32>,
    persistence: Option<f32>,
    actual: i32,
) {
    let (Some(predicted), Some(persistence)) = (predicted, persistence) else {
        return;
    };
    if !predicted.is_finite() || !persistence.is_finite() {
        return;
    }
    let actual_f = actual as f32;
    let pred_err = (predicted - actual_f).abs();
    let pers_err = (persistence - actual_f).abs();
    if !pred_err.is_finite() || !pers_err.is_finite() {
        return;
    }
    metrics.prediction_error_sum += pred_err;
    metrics.persistence_error_sum += pers_err;
    metrics.prediction_samples += 1;
}

pub struct ThermalSimulator {
    traces: VecDeque<SimulationTrace>,
    learning_data: ThermalAI,
    logger: Logger,
}

fn estimate_temp_gradient(filter: &TemperatureFilter) -> f32 {
    if filter.values.len() < 2 {
        return 0.0;
    }
    let mut delta_sum = 0.0;
    let mut count = 0;
    let mut prev = *filter.values.front().unwrap();
    for &v in filter.values.iter().skip(1) {
        delta_sum += (v - prev) as f32;
        prev = v;
        count += 1;
    }
    if count == 0 {
        0.0
    } else {
        delta_sum / count as f32
    }
}

impl ThermalSimulator {
    pub fn new(trace_file: &str) -> io::Result<Self> {
        let logger = Logger::new();
        logger.info(&format!("Loading simulation traces from {}", trace_file));

        let content = fs::read_to_string(trace_file)?;
        let traces: VecDeque<SimulationTrace> = serde_json
            ::from_str(&content)
            .map_err(|e| io::Error::new(io::ErrorKind::InvalidData, e))?;

        logger.info(&format!("Loaded {} trace entries", traces.len()));

        Ok(ThermalSimulator {
            traces,
            learning_data: ThermalAI::new(std::env::temp_dir()),
            logger,
        })
    }

    pub fn run_simulation(&mut self) {
        self.logger.info("Starting deterministic full-pipeline simulation");
        let mut temp_filter = TemperatureFilter::new(5);
        let mut policy_manager = PolicyManager::new();
        policy_manager.update_params(
            self.learning_data.kp,
            self.learning_data.ki,
            self.learning_data.kd
        );
        let mut predictive_model = PredictiveModel::new();
        let mut effectiveness_tracker = EffectivenessTracker::new();
        let mut bandit = ContextualBandit::new();
        let mut metrics = SimulationMetrics::default();

        let mut last_timestamp_ms: Option<u64> = None;
        let mut last_intensity = 0.0f32;
        let mut last_smoothed_temp: Option<i32> = None;
        let mut last_adaptive_level: Option<u8> = None;
        let mut last_target: Option<i32> = None;
        let mut pending_45s: VecDeque<(u64, f32, f32)> = VecDeque::new();

        for trace in &self.traces {
            if !trace.cpu_load.is_finite() {
                self.logger.warn("Skipping trace entry with non-finite cpu_load");
                continue;
            }
            let cpu_load = trace.cpu_load.clamp(0.0, 1.0);
            let fallback_variance = if cpu_load > 0.8 { 0.02 } else { 0.2 };
            let variance = trace.load_variance
                .filter(|v| v.is_finite())
                .map(|v| v.clamp(0.0, 1.0))
                .unwrap_or(fallback_variance);
            let is_charging = trace.is_charging
                .filter(|v| v.is_finite())
                .map(|v| v.clamp(0.0, 1.0))
                .unwrap_or(0.0);
            let current_now_abs = trace.current_now_abs
                .filter(|v| v.is_finite())
                .map(|v| v.abs().clamp(0.0, 100.0))
                .unwrap_or(0.0);
            let screen_on = trace.screen_on.unwrap_or(true);

            let now_ms = trace.timestamp.saturating_mul(1000);
            let elapsed_s = last_timestamp_ms
                .map(|prev| now_ms.saturating_sub(prev) as f32 / 1000.0)
                .unwrap_or(0.0);
            let dt_secs = if elapsed_s >= 0.1 {
                elapsed_s.min(PREDICT_DT_MAX_SECS)
            } else {
                1.0
            };

            let predicted_next = predictive_model.predict_future_temp(1).map(|t| t as f32);
            let persistence_prediction = last_smoothed_temp.map(|t| t as f32);

            temp_filter.add(trace.temperature);
            let smoothed_temp = temp_filter.get_ewma(0.3);
            let gradient_proxy = estimate_temp_gradient(&temp_filter);

            let base_target = self.learning_data.determine_target(
                smoothed_temp,
                variance,
                screen_on,
                &self.logger
            );
            let effectiveness_score = effectiveness_tracker.score();
            let adaptive = policy_manager.adaptive.update(
                smoothed_temp,
                base_target,
                effectiveness_score
            );
            let adaptive_offset = match self.learning_data.current_mode {
                OperationalMode::Idle | OperationalMode::Critical => 0,
                _ => adaptive.target_offset_deg10,
            };
            let adaptive_target = (base_target + adaptive_offset)
                .clamp(TARGET_TEMP_IDLE, TARGET_TEMP_CRITICAL);
            let bandit_decision = bandit.decide(
                smoothed_temp,
                adaptive_target,
                adaptive.pressure,
                effectiveness_score,
                screen_on,
                is_charging,
                variance
            );
            let bandit_arm = bandit_decision.arm.min(BANDIT_ARM_COUNT - 1);
            metrics.bandit_arm_counts[bandit_arm] += 1;
            if bandit_decision.active {
                metrics.bandit_active_ticks += 1;
            }
            if bandit_decision.shielded {
                metrics.bandit_shielded_ticks += 1;
            }

            let target_offset = match self.learning_data.current_mode {
                OperationalMode::Idle | OperationalMode::Critical => 0,
                _ => adaptive_offset + BANDIT_ARM_TARGET_DELTA[bandit_arm],
            };
            let target = (base_target + target_offset)
                .clamp(TARGET_TEMP_IDLE, TARGET_TEMP_CRITICAL);
            let gain_scale = (adaptive.gain_scale + BANDIT_ARM_GAIN_DELTA[bandit_arm])
                .clamp(ADAPTIVE_GAIN_MIN, ADAPTIVE_GAIN_MAX);
            policy_manager.apply_gain_scale(gain_scale);
            let bias_weight = (adaptive.bias_weight + BANDIT_ARM_BIAS_DELTA[bandit_arm])
                .clamp(ADAPTIVE_BIAS_MIN, ADAPTIVE_BIAS_MAX);

            if let Some(prev) = last_adaptive_level {
                if prev != adaptive.level {
                    metrics.adaptive_level_changes += 1;
                }
            }
            last_adaptive_level = Some(adaptive.level);
            if let Some(prev) = last_target {
                if prev != target {
                    metrics.adaptive_target_changes += 1;
                }
            }
            last_target = Some(target);
            metrics.bias_weight_sum += bias_weight;

            let pid_output = policy_manager.pid.compute(smoothed_temp, target, dt_secs);
            predictive_model.observe(
                now_ms,
                smoothed_temp as f32,
                cpu_load,
                variance,
                is_charging,
                current_now_abs,
                gradient_proxy,
                last_intensity
            );
            record_prediction_errors(
                &mut metrics,
                predicted_next,
                persistence_prediction,
                smoothed_temp
            );
            while let Some(&(target_ms, pred_45, base_45)) = pending_45s.front() {
                if now_ms < target_ms {
                    break;
                }
                pending_45s.pop_front();
                if now_ms <= target_ms.saturating_add(PREDICT_FORECAST_ERROR_TOLERANCE_MS) {
                    let actual_f = smoothed_temp as f32;
                    metrics.forecast45_error_sum += (pred_45 - actual_f).abs();
                    metrics.persistence45_error_sum += (base_45 - actual_f).abs();
                    metrics.forecast45_samples += 1;
                }
            }
            if let Some(pred_45) = predictive_model.predict_future_temp(PREDICT_BIAS_HORIZON_SECS) {
                pending_45s.push_back((
                    now_ms.saturating_add(PREDICT_BIAS_HORIZON_SECS * 1000),
                    pred_45 as f32,
                    smoothed_temp as f32,
                ));
            }
            let predict_bias = predictive_model.predictive_bias(PREDICT_BIAS_HORIZON_SECS);
            let raw_blend = pid_output + bias_weight * predict_bias;
            let blended_intensity = if raw_blend.is_finite() {
                raw_blend.clamp(0.0, 1.0)
            } else {
                0.0
            };
            if let Some(reward) = bandit.observe(
                smoothed_temp,
                blended_intensity,
                last_intensity
            ) {
                metrics.bandit_updates += 1;
                metrics.bandit_reward_sum += reward;
            }

            if blended_intensity > 0.1 && last_intensity <= 0.1 {
                effectiveness_tracker.start_mitigation(
                    blended_intensity,
                    smoothed_temp,
                    cpu_load
                );
            } else if blended_intensity <= 0.1 && last_intensity > 0.1 {
                effectiveness_tracker.end_mitigation(
                    smoothed_temp,
                    cpu_load,
                    &self.logger
                );
            }
            if (blended_intensity - last_intensity).abs() > 0.05 {
                metrics.intensity_changes += 1;
            }
            self.learning_data.record_event(
                smoothed_temp,
                variance,
                target,
                blended_intensity
            );

            metrics.samples += 1;
            if smoothed_temp > metrics.max_filtered_temp_deg10 {
                metrics.max_filtered_temp_deg10 = smoothed_temp;
            }
            if smoothed_temp >= TARGET_TEMP_SUSTAINED {
                metrics.over_sustained_s += elapsed_s;
            }
            if smoothed_temp >= TARGET_TEMP_CRITICAL {
                metrics.over_critical_s += elapsed_s;
            }
            metrics.intensity_sum += blended_intensity;
            if blended_intensity > metrics.max_intensity {
                metrics.max_intensity = blended_intensity;
            }

            if last_timestamp_ms.map_or(true, |prev| now_ms > prev) {
                self.logger.info(
                    &format!(
                        "[Sim {}s] T:{} Target:{} PID:{:.2} Bias:{:.2} Out:{:.2}",
                        trace.timestamp,
                        smoothed_temp,
                        target,
                        pid_output,
                        predict_bias,
                        blended_intensity
                    )
                );
            }

            last_timestamp_ms = Some(now_ms);
            last_intensity = blended_intensity;
            last_smoothed_temp = Some(smoothed_temp);
        }

        metrics.effectiveness_samples = effectiveness_tracker.history.len();
        let mean_intensity = if metrics.samples > 0 {
            metrics.intensity_sum / metrics.samples as f32
        } else {
            0.0
        };
        let pred_mae = if metrics.prediction_samples > 0 {
            metrics.prediction_error_sum / metrics.prediction_samples as f32
        } else {
            0.0
        };
        let persistence_mae = if metrics.prediction_samples > 0 {
            metrics.persistence_error_sum / metrics.prediction_samples as f32
        } else {
            0.0
        };
        let forecast45_mae = if metrics.forecast45_samples > 0 {
            metrics.forecast45_error_sum / metrics.forecast45_samples as f32
        } else {
            0.0
        };
        let persistence45_mae = if metrics.forecast45_samples > 0 {
            metrics.persistence45_error_sum / metrics.forecast45_samples as f32
        } else {
            0.0
        };
        let mean_bias_weight = if metrics.samples > 0 {
            metrics.bias_weight_sum / metrics.samples as f32
        } else {
            0.0
        };
        let bandit_mean_reward = if metrics.bandit_updates > 0 {
            metrics.bandit_reward_sum / metrics.bandit_updates as f32
        } else {
            0.0
        };
        self.logger.info(
            &format!(
                "Simulation summary: samples={} max_temp={} over_sustained={:.1}s over_critical={:.1}s mean_intensity={:.3} max_intensity={:.3} intensity_changes={} effectiveness_samples={} pred_mae={:.3} persistence_mae={:.3} pred_samples={} forecast45_mae={:.3} persistence45_mae={:.3} forecast45_samples={} adaptive_level_changes={} adaptive_target_changes={} mean_bias_weight={:.3} bandit_updates={} bandit_mean_reward={:.3} bandit_arms=[{}, {}, {}] bandit_active_ticks={} bandit_shielded_ticks={}",
                metrics.samples,
                metrics.max_filtered_temp_deg10,
                metrics.over_sustained_s,
                metrics.over_critical_s,
                mean_intensity,
                metrics.max_intensity,
                metrics.intensity_changes,
                metrics.effectiveness_samples,
                pred_mae,
                persistence_mae,
                metrics.prediction_samples,
                forecast45_mae,
                persistence45_mae,
                metrics.forecast45_samples,
                metrics.adaptive_level_changes,
                metrics.adaptive_target_changes,
                mean_bias_weight,
                metrics.bandit_updates,
                bandit_mean_reward,
                metrics.bandit_arm_counts[0],
                metrics.bandit_arm_counts[1],
                metrics.bandit_arm_counts[2],
                metrics.bandit_active_ticks,
                metrics.bandit_shielded_ticks
            )
        );
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn legacy_trace_json_defaults_optional_fields() {
        let input = r#"[{"timestamp":0,"temperature":400,"cpu_load":0.5}]"#;
        let traces: Vec<SimulationTrace> = serde_json::from_str(input).unwrap();
        assert_eq!(traces.len(), 1);
        assert_eq!(traces[0].timestamp, 0);
        assert!(traces[0].load_variance.is_none());
        assert!(traces[0].is_charging.is_none());
        assert!(traces[0].current_now_abs.is_none());
        assert!(traces[0].screen_on.is_none());
    }

    #[test]
    fn gradient_proxy_is_average_delta() {
        let mut filter = TemperatureFilter::new(5);
        assert_eq!(estimate_temp_gradient(&filter), 0.0);
        filter.add(400);
        filter.add(410);
        filter.add(430);
        let gradient = estimate_temp_gradient(&filter);
        assert!((gradient - 15.0).abs() < 1e-5);
    }

    #[test]
    fn prediction_metrics_compare_against_persistence_baseline() {
        let mut metrics = SimulationMetrics::default();
        record_prediction_errors(&mut metrics, Some(402.0), Some(399.0), 401);
        record_prediction_errors(&mut metrics, None, Some(399.0), 401);
        record_prediction_errors(&mut metrics, Some(f32::NAN), Some(399.0), 401);
        assert_eq!(metrics.prediction_samples, 1);
        assert!((metrics.prediction_error_sum - 1.0).abs() < 1e-5);
        assert!((metrics.persistence_error_sum - 2.0).abs() < 1e-5);
    }
}
