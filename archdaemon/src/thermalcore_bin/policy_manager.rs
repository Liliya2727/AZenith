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

use super::bandit::ContextualBandit;
use super::constants::*;

// ============================================================================
// PID CONTROLLER
// ============================================================================

pub struct PidController {
    pub kp: f32,
    pub ki: f32,
    pub kd: f32,

    integral: f32,
    prev_error: f32,
}

impl PidController {
    pub fn new(kp: f32, ki: f32, kd: f32) -> Self {
        PidController {
            kp,
            ki,
            kd,
            integral: 0.0,
            prev_error: 0.0,
        }
    }

    pub fn reset(&mut self) {
        self.integral = 0.0;
        self.prev_error = 0.0;
    }

    fn sanitize_params(&mut self) {
        self.kp = sanitize_gain(self.kp, PID_KP, PID_KP_MIN, PID_KP_MAX);
        self.ki = sanitize_gain(self.ki, PID_KI, PID_KI_MIN, PID_KI_MAX);
        self.kd = sanitize_gain(self.kd, PID_KD, PID_KD_MIN, PID_KD_MAX);
    }

    pub fn compute(&mut self, current_temp: i32, target_temp: i32, dt_seconds: f32) -> f32 {
        self.sanitize_params();
        if !dt_seconds.is_finite() || dt_seconds <= 0.0 {
            return 0.0;
        }

        let error = (current_temp - target_temp) as f32;
        if !error.is_finite() {
            self.reset();
            return 0.0;
        }

        // Deadband: when we're at or below the target (idle/cool), force
        // full release and clear all PID state so throttle can never stick.
        // This is the key fix for the "throttles forever at 20-36C" bug.
        if current_temp <= target_temp {
            self.reset();
            return 0.0;
        }

        // Hysteresis: below the target plus a small margin, also release.
        if error.abs() < PID_DEADBAND_RAW {
            self.integral = 0.0;
            self.prev_error = 0.0;
            return 0.0;
        }

        let p_term = self.kp * error;

        let integral = self.integral + error * dt_seconds;
        self.integral = if integral.is_finite() {
            integral.clamp(-PID_INTEGRAL_LIMIT, PID_INTEGRAL_LIMIT)
        } else {
            0.0
        };
        let i_term = self.ki * self.integral;

        let derivative = (error - self.prev_error) / dt_seconds;
        let d_term = self.kd * derivative;

        self.prev_error = error;

        let output = p_term + i_term + d_term;
        if !output.is_finite() {
            self.reset();
            return 0.0;
        }
        output.clamp(0.0, 1.0)
    }
}

fn sanitize_gain(value: f32, default: f32, min: f32, max: f32) -> f32 {
    if value.is_finite() {
        value.clamp(min, max)
    } else {
        default
    }
}

// ============================================================================
// BOUNDED ADAPTIVE POLICY
// ============================================================================
//
// The adaptive layer never replaces the PID. It only nudges three bounded
// knobs using hysteresis and a minimum dwell time:
//   - target offset (performance when cool, more aggressive when pressured)
//   - discrete PID gain scale (kept inside PID min/max after scaling)
//   - predictor bias weight (more trust when mitigation proved effective)
// If effectiveness data is missing/invalid, it keeps neutral defaults.

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct AdaptiveOutput {
    pub target_offset_deg10: i32,
    pub gain_scale: f32,
    pub bias_weight: f32,
    pub level: u8,
    pub effectiveness_score: f32,
    pub pressure: f32,
}

pub struct AdaptivePolicy {
    level: u8,
    candidate_level: u8,
    candidate_ticks: u32,
    bias_weight: f32,
    pressure_ema: f32,
    effectiveness_ema: f32,
}

impl AdaptivePolicy {
    pub fn new() -> Self {
        AdaptivePolicy {
            level: 1,
            candidate_level: 1,
            candidate_ticks: 0,
            bias_weight: PREDICT_BIAS_WEIGHT.clamp(ADAPTIVE_BIAS_MIN, ADAPTIVE_BIAS_MAX),
            pressure_ema: 0.0,
            effectiveness_ema: 0.5,
        }
    }

    pub fn update(
        &mut self,
        control_temp: i32,
        base_target: i32,
        effectiveness: Option<f32>,
    ) -> AdaptiveOutput {
        // Pressure is how far control temp is above the base target, scaled
        // into 0..1. Below target means no urgency.
        let error = (control_temp as f32) - (base_target as f32);
        let pressure = if error.is_finite() {
            (error / ADAPTIVE_ERROR_SCALE_DEG10).clamp(0.0, 1.0)
        } else {
            0.0
        };
        let alpha = ADAPTIVE_EMA_ALPHA.clamp(0.01, 0.5);
        self.pressure_ema = ((1.0 - alpha) * self.pressure_ema + alpha * pressure)
            .clamp(0.0, 1.0);

        if let Some(score) = effectiveness {
            if score.is_finite() {
                let score = score.clamp(0.0, 1.0);
                self.effectiveness_ema =
                    ((1.0 - alpha) * self.effectiveness_ema + alpha * score).clamp(0.0, 1.0);
            }
        }
        if !self.effectiveness_ema.is_finite() {
            self.effectiveness_ema = 0.5;
        }

        let desired_level = if self.pressure_ema >= ADAPTIVE_PRESSURE_HIGH {
            2
        } else if self.pressure_ema >= ADAPTIVE_PRESSURE_MID {
            1
        } else {
            0
        };

        if desired_level != self.candidate_level {
            self.candidate_level = desired_level;
            self.candidate_ticks = 1;
        } else {
            self.candidate_ticks = self.candidate_ticks.saturating_add(1);
        }
        if self.candidate_level == self.level {
            self.candidate_ticks = 0;
        } else if self.candidate_ticks >= ADAPTIVE_DWELL_TICKS {
            self.level = self.candidate_level;
            self.candidate_ticks = 0;
        }
        let level = (self.level as usize).min(ADAPTIVE_GAIN_SCALES.len() - 1);
        let level_u8 = level as u8;

        let target_offset_deg10 = ADAPTIVE_TARGET_OFFSETS[level];
        let gain_scale = ADAPTIVE_GAIN_SCALES[level]
            .clamp(ADAPTIVE_GAIN_MIN, ADAPTIVE_GAIN_MAX);

        let desired_bias = (PREDICT_BIAS_WEIGHT
            + (self.effectiveness_ema - 0.5) * ADAPTIVE_BIAS_SPAN)
            .clamp(ADAPTIVE_BIAS_MIN, ADAPTIVE_BIAS_MAX);
        let step = (desired_bias - self.bias_weight).clamp(
            -ADAPTIVE_BIAS_STEP,
            ADAPTIVE_BIAS_STEP
        );
        self.bias_weight = (self.bias_weight + step).clamp(
            ADAPTIVE_BIAS_MIN,
            ADAPTIVE_BIAS_MAX
        );
        if !self.bias_weight.is_finite() {
            self.bias_weight = PREDICT_BIAS_WEIGHT;
        }

        AdaptiveOutput {
            target_offset_deg10,
            gain_scale,
            bias_weight: self.bias_weight,
            level: level_u8,
            effectiveness_score: self.effectiveness_ema,
            pressure: self.pressure_ema,
        }
    }
}

pub struct PolicyManager {
    pub pid: PidController,
    pub adaptive: AdaptivePolicy,
    pub bandit: ContextualBandit,
    base_kp: f32,
    base_ki: f32,
    base_kd: f32,
}

impl PolicyManager {
    pub fn new() -> Self {
        PolicyManager {
            pid: PidController::new(PID_KP, PID_KI, PID_KD),
            adaptive: AdaptivePolicy::new(),
            bandit: ContextualBandit::new(),
            base_kp: PID_KP,
            base_ki: PID_KI,
            base_kd: PID_KD,
        }
    }

    pub fn update_params(&mut self, kp: f32, ki: f32, kd: f32) {
        self.base_kp = sanitize_gain(kp, PID_KP, PID_KP_MIN, PID_KP_MAX);
        self.base_ki = sanitize_gain(ki, PID_KI, PID_KI_MIN, PID_KI_MAX);
        self.base_kd = sanitize_gain(kd, PID_KD, PID_KD_MIN, PID_KD_MAX);
        self.apply_gain_scale(1.0);
    }

    /// Apply the bounded adaptive multiplier on top of the last base gains.
    pub fn apply_gain_scale(&mut self, scale: f32) {
        let scale = if scale.is_finite() {
            scale.clamp(ADAPTIVE_GAIN_MIN, ADAPTIVE_GAIN_MAX)
        } else {
            1.0
        };
        self.pid.kp = sanitize_gain(
            self.base_kp * scale,
            PID_KP,
            PID_KP_MIN,
            PID_KP_MAX
        );
        self.pid.ki = sanitize_gain(
            self.base_ki * scale,
            PID_KI,
            PID_KI_MIN,
            PID_KI_MAX
        );
        self.pid.kd = sanitize_gain(
            self.base_kd * scale,
            PID_KD,
            PID_KD_MIN,
            PID_KD_MAX
        );
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn below_target_or_deadband_releases_and_resets() {
        let mut pid = PidController::new(PID_KP, PID_KI, PID_KD);
        assert_eq!(pid.compute(360, 360, 1.0), 0.0);
        assert_eq!(pid.compute(380, 360, 1.0), 0.0);
        // Above deadband produces finite throttling in 0..1.
        let out = pid.compute(450, 360, 1.0);
        assert!(out.is_finite() && (0.0..=1.0).contains(&out));
        assert_eq!(pid.compute(360, 360, 1.0), 0.0);
        assert_eq!(pid.integral, 0.0);
    }

    #[test]
    fn invalid_dt_returns_zero() {
        let mut pid = PidController::new(PID_KP, PID_KI, PID_KD);
        assert_eq!(pid.compute(450, 360, 0.0), 0.0);
        assert_eq!(pid.compute(450, 360, -1.0), 0.0);
        assert_eq!(pid.compute(450, 360, f32::NAN), 0.0);
        assert_eq!(pid.compute(450, 360, f32::INFINITY), 0.0);
    }

    #[test]
    fn update_params_sanitizes_non_finite_and_out_of_range_gains() {
        let mut policy = PolicyManager::new();
        policy.update_params(f32::NAN, 999.0, f32::INFINITY);
        assert_eq!(policy.pid.kp, PID_KP);
        assert_eq!(policy.pid.ki, PID_KI_MAX);
        assert_eq!(policy.pid.kd, PID_KD);
        policy.update_params(-1.0, -1.0, -1.0);
        assert_eq!(policy.pid.kp, PID_KP_MIN);
        assert_eq!(policy.pid.ki, PID_KI_MIN);
        assert_eq!(policy.pid.kd, PID_KD_MIN);
    }

    #[test]
    fn compute_output_stays_finite_and_clamped() {
        let mut pid = PidController::new(PID_KP_MAX, PID_KI_MAX, PID_KD_MAX);
        let mut output = 0.0;
        for _ in 0..100 {
            output = pid.compute(480, 360, 1.0);
            assert!(output.is_finite());
            assert!((0.0..=1.0).contains(&output));
        }
        assert_eq!(output, 1.0);
    }

    #[test]
    fn gain_scale_is_bounded_and_applied_on_top_of_base_gains() {
        let mut policy = PolicyManager::new();
        policy.update_params(PID_KP_MAX, PID_KI_MAX, PID_KD_MAX);
        policy.apply_gain_scale(100.0);
        assert_eq!(policy.pid.kp, PID_KP_MAX);
        assert_eq!(policy.pid.ki, PID_KI_MAX);
        assert_eq!(policy.pid.kd, PID_KD_MAX);
        policy.apply_gain_scale(f32::NAN);
        assert_eq!(policy.pid.kp, PID_KP_MAX);
        assert_eq!(policy.pid.ki, PID_KI_MAX);
        assert_eq!(policy.pid.kd, PID_KD_MAX);
    }

    #[test]
    fn adaptive_policy_requires_dwell_and_stays_bounded() {
        let mut policy = AdaptivePolicy::new();
        let first = policy.update(500, 400, Some(0.4));
        assert_eq!(first.level, 1);
        for _ in 0..20 {
            let out = policy.update(500, 400, Some(0.4));
            assert!(out.gain_scale >= ADAPTIVE_GAIN_MIN && out.gain_scale <= ADAPTIVE_GAIN_MAX);
            assert!(out.bias_weight >= ADAPTIVE_BIAS_MIN && out.bias_weight <= ADAPTIVE_BIAS_MAX);
            assert!(out.target_offset_deg10 >= -20 && out.target_offset_deg10 <= 10);
            assert!((0.0..=1.0).contains(&out.pressure));
            assert!((0.0..=1.0).contains(&out.effectiveness_score));
        }
        let high = policy.update(500, 400, Some(0.4));
        assert_eq!(high.level, 2);
        assert_eq!(high.target_offset_deg10, -20);

        for _ in 0..30 {
            policy.update(350, 400, Some(0.8));
        }
        let low = policy.update(350, 400, Some(0.8));
        assert_eq!(low.level, 0);
        assert_eq!(low.target_offset_deg10, 10);
    }

    #[test]
    fn adaptive_policy_ignores_nonfinite_effectiveness() {
        let mut policy = AdaptivePolicy::new();
        let out = policy.update(400, 400, Some(f32::NAN));
        assert!(out.effectiveness_score.is_finite());
        assert!((0.0..=1.0).contains(&out.effectiveness_score));
        assert!(out.bias_weight.is_finite());
    }
}
