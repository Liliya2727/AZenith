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
use super::android_ffi::Logger;
use super::constants::*;

// ============================================================================
// PREDICTIVE THERMAL MODEL
// ============================================================================
//
// Learns a mapping from observed features to the *temperature change* (delta)
// over one sample. Using delta instead of absolute temperature keeps the model
// from memorizing an absolute offset and lets it model "where the temperature
// is heading". Predictions are used to bias the controller forward so the
// daemon reacts before the temperature actually climbs.

#[derive(Clone, Debug)]
pub struct PredictiveSample {
    pub last_temp: f32,      // temperature at previous sample (deg C * 10)
    pub load: f32,           // cpu load 0..1
    pub load_variance: f32,  // recent load variance
    pub is_charging: f32,    // 0 or 1
    pub current_now: f32,    // battery current in A
    pub avg_gradient: f32,   // internal-batt gradient (deg C * 10)
    pub dt: f32,             // seconds since last sample
    pub temp_delta: f32,     // measured change in temp over this sample
}

pub struct PredictiveModel {
    pub history: VecDeque<PredictiveSample>,

    // weights over [temp, load, load_variance, charging, current, gradient]
    weights: [f32; 6],
    bias: f32,
    learning_rate: f32,

    last_temp: Option<f32>,
    last_time: Option<u64>,
}

impl Default for PredictiveModel {
    fn default() -> Self {
        Self::new()
    }
}

impl PredictiveModel {
    pub fn new() -> Self {
        PredictiveModel {
            history: VecDeque::with_capacity(PREDICT_HISTORY),
            // Initial weights: temperature itself dominates short-term change
            // (feedback - warmer tends to relax), load drives it up, etc.
            weights: [
                0.001,   // temp (deg C*10 -> 1C)
                6.0,     // cpu load
                0.1,     // load variance
                0.8,     // is_charging
                0.1,     // battery current
                0.01,    // avg gradient
            ],
            bias: 0.0,
            learning_rate: PREDICT_LEARNING_RATE,
            last_temp: None,
            last_time: None,
        }
    }

    /// Called every loop with a millisecond monotonic timestamp. Feeds a new
    /// observation (current features) and the current temperature, computing
    /// the delta against the previous accepted sample.
    pub fn observe(
        &mut self,
        now_ms: u64,
        temp: f32,
        load: f32,
        load_variance: f32,
        is_charging: f32,
        current_now: f32,
        avg_gradient: f32,
    ) {
        if !temp.is_finite()
            || !load.is_finite()
            || !load_variance.is_finite()
            || !is_charging.is_finite()
            || !current_now.is_finite()
            || !avg_gradient.is_finite()
        {
            return;
        }

        let load = load.clamp(0.0, 1.0);
        let load_variance = load_variance.clamp(0.0, 1.0);
        let is_charging = is_charging.clamp(0.0, 1.0);
        let current_now = current_now.clamp(-100.0, 100.0);
        let avg_gradient = avg_gradient.clamp(-200.0, 200.0);

        let (Some(last_time), Some(prev_temp)) = (self.last_time, self.last_temp) else {
            // First valid sample: seed baseline only.
            self.last_temp = Some(temp);
            self.last_time = Some(now_ms);
            return;
        };

        if now_ms <= last_time {
            return;
        }

        let dt = (now_ms - last_time) as f32 / 1000.0;
        if !dt.is_finite() || dt < PREDICT_DT_MIN_SECS {
            // Too close/duplicate inotify event: keep the previous baseline so
            // the next accepted interval spans the real elapsed time.
            return;
        }
        if dt > PREDICT_DT_MAX_SECS {
            // Long suspension/gap: resync without training on a stale jump.
            self.last_temp = Some(temp);
            self.last_time = Some(now_ms);
            return;
        }

        let temp_delta = temp - prev_temp;
        if !temp_delta.is_finite() {
            return;
        }

        self.history.push_back(PredictiveSample {
            last_temp: prev_temp,
            load,
            load_variance,
            is_charging,
            current_now,
            avg_gradient,
            dt,
            temp_delta,
        });

        if self.history.len() > PREDICT_HISTORY {
            self.history.pop_front();
        }

        self.last_temp = Some(temp);
        self.last_time = Some(now_ms);

        // Train incrementally on the sample we just completed.
        self.train_on_last();
    }

    fn features(&self, s: &PredictiveSample) -> [f32; 6] {
        [
            s.last_temp,
            s.load,
            s.load_variance,
            s.is_charging,
            s.current_now,
            s.avg_gradient,
        ]
    }

    fn predict_delta_for(&self, s: &PredictiveSample) -> f32 {
        if !s.dt.is_finite() || s.dt <= 0.0 {
            return 0.0;
        }
        let f = self.features(s);
        if f.iter().any(|v| !v.is_finite()) {
            return 0.0;
        }
        let mut pred = self.bias;
        for i in 0..f.len() {
            pred += f[i] * self.weights[i];
        }
        let rate = pred / s.dt;
        if rate.is_finite() { rate } else { 0.0 }
    }

    fn bound_model(&mut self) {
        for w in &mut self.weights {
            *w = if w.is_finite() {
                w.clamp(-PREDICT_WEIGHT_LIMIT, PREDICT_WEIGHT_LIMIT)
            } else {
                0.0
            };
        }
        self.bias = if self.bias.is_finite() {
            self.bias.clamp(-PREDICT_BIAS_LIMIT, PREDICT_BIAS_LIMIT)
        } else {
            0.0
        };
    }

    fn train_on_last(&mut self) {
        if self.history.len() < 2 {
            return;
        }
        let prev_idx = self.history.len() - 2;
        let actual_idx = self.history.len() - 1;

        let prev = self.history[prev_idx].clone();
        let actual = self.history[actual_idx].clone();

        if !prev.dt.is_finite() || prev.dt <= 0.0
            || !actual.dt.is_finite() || actual.dt <= 0.0
        {
            return;
        }

        let pred_delta = self.predict_delta_for(&prev);
        // Actual observed per-second delta.
        let actual_delta = actual.temp_delta / actual.dt;
        let error = pred_delta - actual_delta;
        if !error.is_finite() || !self.learning_rate.is_finite() {
            return;
        }

        let f = self.features(&prev);
        for i in 0..self.weights.len() {
            // weight -= lr * error * feature / dt scale
            let step = self.learning_rate * error * f[i] * (1.0 / prev.dt);
            if step.is_finite() {
                self.weights[i] -= step;
            } else {
                self.weights[i] = 0.0;
            }
        }
        let bias_step = self.learning_rate * error * (1.0 / prev.dt);
        if bias_step.is_finite() {
            self.bias -= bias_step;
        } else {
            self.bias = 0.0;
        }
        self.bound_model();
    }

    /// Predict temperature `horizon_secs` into the future using the latest
    /// learned trend. Returns None if not enough data yet.
    pub fn predict_future_temp(&self, horizon_secs: u64) -> Option<i32> {
        if self.history.len() < PREDICT_MIN_SAMPLES {
            return None;
        }
        let last = self.history.back()?;
        let current = last.last_temp + last.temp_delta;
        if !current.is_finite() {
            return None;
        }
        // A more stable rate estimate: average delta over the recent window,
        // weighted toward the newest. This avoids trusting a single noisy step.
        let mut weighted_delta = 0.0;
        let mut total_w = 0.0;
        for (i, s) in self.history.iter().rev().take(PREDICT_AVG_WINDOW).enumerate() {
            let w = (i as f32 + 1.0) / (PREDICT_AVG_WINDOW as f32);
            weighted_delta += self.predict_delta_for(s) * w;
            total_w += w;
        }
        let rate = if total_w > 0.0 { weighted_delta / total_w } else { 0.0 };
        if !rate.is_finite() {
            return None;
        }

        // Dampen long-horizon extrapolation so we don't over-react.
        let damp = 1.0 / (1.0 + horizon_secs as f32 * PREDICT_DAMP);
        let future = current + rate * (horizon_secs as f32) * damp;
        if !future.is_finite() || !(-1000.0..=2000.0).contains(&future) {
            return None;
        }

        Some(future as i32)
    }

    /// Produce a proactive throttle bias (0..1) from the predicted future
    /// temperature. Bias grows the closer the forecast is to the critical
    /// threshold, and is zero below the sustained comfort target so idle
    /// prediction never causes throttling.
    pub fn predictive_bias(&self, horizon_secs: u64) -> f32 {
        let Some(future) = self.predict_future_temp(horizon_secs).map(|t| t as f32) else {
            return 0.0;
        };

        // Only act if the forecast exceeds where we'd already start caring.
        let floor = TARGET_TEMP_SUSTAINED as f32; // 400
        if future <= floor {
            return 0.0;
        }

        // Ramp to 1.0 approaching critical.
        let span = (TARGET_TEMP_CRITICAL - TARGET_TEMP_SUSTAINED) as f32; // 80
        let raw = (future - floor) / span;
        if !raw.is_finite() {
            return 0.0;
        }
        raw.clamp(0.0, 1.0)
    }

    pub fn log_stats(&self, logger: &Logger) {
        logger.debug(&format!(
            "PredictiveModel n={} w=[{:.3},{:.2},{:.2},{:.2},{:.2},{:.2}] b={:.2}",
            self.history.len(),
            self.weights[0],
            self.weights[1],
            self.weights[2],
            self.weights[3],
            self.weights[4],
            self.weights[5],
            self.bias
        ));
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn prediction_needs_minimum_samples() {
        let model = PredictiveModel::new();
        assert_eq!(model.predict_future_temp(PREDICT_BIAS_HORIZON_SECS), None);
        assert_eq!(model.predictive_bias(PREDICT_BIAS_HORIZON_SECS), 0.0);
    }

    #[test]
    fn observe_uses_millisecond_dt_and_skips_tiny_intervals() {
        let mut model = PredictiveModel::new();
        model.observe(1000, 400.0, 0.5, 0.1, 0.0, 0.0, 0.0);
        // Same/too-close event is skipped without replacing the baseline.
        model.observe(1100, 450.0, 0.5, 0.1, 0.0, 0.0, 0.0);
        assert!(model.history.is_empty());
        assert_eq!(model.last_time, Some(1000));
        assert_eq!(model.last_temp, Some(400.0));

        model.observe(1500, 401.0, 0.5, 0.1, 0.0, 0.0, 0.0);
        assert_eq!(model.history.len(), 1);
        assert!((model.history.back().unwrap().dt - 0.5).abs() < 1e-5);
    }

    #[test]
    fn observe_ignores_non_finite_inputs() {
        let mut model = PredictiveModel::new();
        model.observe(1000, 400.0, 0.5, 0.1, 0.0, 0.0, 0.0);
        model.observe(2000, f32::NAN, 0.5, 0.1, 0.0, 0.0, 0.0);
        assert!(model.history.is_empty());
        assert_eq!(model.last_temp, Some(400.0));
        assert_eq!(model.last_time, Some(1000));

        model.observe(2000, 405.0, 0.6, 0.1, 0.0, 0.0, 0.0);
        assert_eq!(model.history.len(), 1);
        assert_eq!(model.history.back().unwrap().last_temp, 400.0);
    }

    #[test]
    fn observe_resyncs_after_long_gap_without_training() {
        let mut model = PredictiveModel::new();
        model.observe(1000, 400.0, 0.5, 0.1, 0.0, 0.0, 0.0);
        model.observe(1000 + (PREDICT_DT_MAX_SECS as u64 + 10) * 1000, 420.0, 0.5, 0.1, 0.0, 0.0, 0.0);
        assert!(model.history.is_empty());
        assert_eq!(model.last_temp, Some(420.0));
    }

    #[test]
    fn model_weights_and_bias_stay_bounded_under_extreme_inputs() {
        let mut model = PredictiveModel::new();
        model.observe(1000, 400.0, 1.0, 1.0, 1.0, 50.0, 200.0);
        for step in 1..=80u64 {
            let temp = 400.0 + (step as f32) * 50.0;
            model.observe(1000 + step * 1000, temp, 1.0, 1.0, 1.0, 50.0, 200.0);
        }
        for w in model.weights {
            assert!(w.is_finite());
            assert!(w.abs() <= PREDICT_WEIGHT_LIMIT);
        }
        assert!(model.bias.is_finite());
        assert!(model.bias.abs() <= PREDICT_BIAS_LIMIT);
        let bias = model.predictive_bias(PREDICT_BIAS_HORIZON_SECS);
        assert!(bias.is_finite() && (0.0..=1.0).contains(&bias));
    }
}
