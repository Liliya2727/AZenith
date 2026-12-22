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

pub struct PolicyManager {
    pub pid: PidController,
}

impl PolicyManager {
    pub fn new() -> Self {
        PolicyManager {
            pid: PidController::new(PID_KP, PID_KI, PID_KD),
        }
    }

    pub fn update_params(&mut self, kp: f32, ki: f32, kd: f32) {
        self.pid.kp = sanitize_gain(kp, PID_KP, PID_KP_MIN, PID_KP_MAX);
        self.pid.ki = sanitize_gain(ki, PID_KI, PID_KI_MIN, PID_KI_MAX);
        self.pid.kd = sanitize_gain(kd, PID_KD, PID_KD_MIN, PID_KD_MAX);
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
}
