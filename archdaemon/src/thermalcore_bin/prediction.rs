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
use serde::{ Deserialize, Serialize };
use super::android_ffi::Logger;
use super::constants::*;

const PARAM_COUNT: usize = PREDICT_FEATURE_COUNT + 1;

// Conservative initial weights: the model starts from a simple RC-like prior
// (load/charging heat up, warmer temperature cools toward reference ambient,
// throttling action cools) and RLS adapts from there within hard bounds.
const INITIAL_WEIGHTS: [f32; PREDICT_FEATURE_COUNT] = [0.2, 0.05, 0.2, 0.02, -0.2];

// ============================================================================
// PREDICTIVE THERMAL MODEL
// ============================================================================
//
// Lightweight physics-inspired RC/RLS model. It learns one-step temperature
// rate (deg C * 10 per second) from normalized features:
//
//   load, (T_ref - T)/100, charging, |current|/10, action_intensity, bias
//
// The RC cooling term lets extrapolation decay toward ambient instead of
// drifting linearly, while the action-intensity feature teaches the model how
// much the controller's own mitigation reduces heating. Predictions are only
// used after enough valid samples and with confidence scaling so noisy or
// immature models cannot trigger phantom throttling.

#[derive(Clone, Debug)]
pub struct PredictiveSample {
    pub last_temp: f32,      // temperature at start of interval (deg C * 10)
    pub load: f32,           // cpu load 0..1
    pub load_variance: f32,  // recent load variance
    pub is_charging: f32,    // 0 or 1
    pub current_now: f32,    // battery current in A
    pub avg_gradient: f32,   // internal-batt gradient (deg C * 10)
    pub intensity: f32,      // mitigation action during interval, 0..1
    pub dt: f32,             // seconds since last sample
    pub temp_delta: f32,     // measured change in temp over this sample
}

/// Persistent predictor state stored inside `learning.dat`.
#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct PredictorSnapshot {
    pub schema_version: u16,
    pub weights: [f32; PREDICT_FEATURE_COUNT],
    pub bias: f32,
    pub samples_trained: u32,
    pub mae_ema: f32,
}

impl Default for PredictorSnapshot {
    fn default() -> Self {
        PredictorSnapshot {
            schema_version: PREDICT_SCHEMA_VERSION,
            weights: INITIAL_WEIGHTS,
            bias: 0.0,
            samples_trained: 0,
            mae_ema: 0.0,
        }
    }
}

impl PredictorSnapshot {
    fn sanitized(&self) -> Option<Self> {
        if self.schema_version != PREDICT_SCHEMA_VERSION
            || !self.bias.is_finite()
            || !self.mae_ema.is_finite()
            || self.weights.iter().any(|w| !w.is_finite())
        {
            return None;
        }
        let mut weights = INITIAL_WEIGHTS;
        for i in 0..PREDICT_FEATURE_COUNT {
            weights[i] = self.weights[i].clamp(PREDICT_WEIGHT_MIN[i], PREDICT_WEIGHT_MAX[i]);
        }
        Some(PredictorSnapshot {
            schema_version: PREDICT_SCHEMA_VERSION,
            weights,
            bias: self.bias.clamp(-PREDICT_BIAS_LIMIT, PREDICT_BIAS_LIMIT),
            samples_trained: self.samples_trained.min(10_000_000),
            mae_ema: self.mae_ema.clamp(0.0, PREDICT_RATE_LIMIT * 2.0),
        })
    }
}

#[derive(Clone, Copy, Debug)]
struct PendingForecast {
    target_ms: u64,
    forecast_deg10: i32,
    baseline_deg10: f32,
}

pub struct PredictiveModel {
    pub history: VecDeque<PredictiveSample>,

    // params = [weights..., bias]
    params: [f32; PARAM_COUNT],
    cov: [[f32; PARAM_COUNT]; PARAM_COUNT],
    samples_trained: u32,
    mae_ema: f32,

    pending_forecasts: VecDeque<PendingForecast>,
    forecast_error_ema: f32,
    persistence_error_ema: f32,
    forecast_pairs: u32,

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
        let blank = PredictorSnapshot::default();
        let mut params = [0.0f32; PARAM_COUNT];
        params[..PREDICT_FEATURE_COUNT].copy_from_slice(&blank.weights);
        params[PREDICT_FEATURE_COUNT] = blank.bias;

        let mut cov = [[0.0f32; PARAM_COUNT]; PARAM_COUNT];
        for (i, row) in cov.iter_mut().enumerate() {
            row[i] = PREDICT_RLS_INIT_COVARIANCE;
        }

        PredictiveModel {
            history: VecDeque::with_capacity(PREDICT_HISTORY),
            params,
            cov,
            samples_trained: 0,
            mae_ema: 0.0,
            pending_forecasts: VecDeque::new(),
            forecast_error_ema: 0.0,
            persistence_error_ema: 0.0,
            forecast_pairs: 0,
            last_temp: None,
            last_time: None,
        }
    }

    fn reset_covariance(&mut self) {
        self.cov = [[0.0f32; PARAM_COUNT]; PARAM_COUNT];
        for (i, row) in self.cov.iter_mut().enumerate() {
            row[i] = PREDICT_RLS_INIT_COVARIANCE;
        }
    }

    /// Called every loop with a millisecond monotonic timestamp. Feeds a new
    /// observation and the currently applied mitigation intensity (the action
    /// held over the interval that just elapsed).
    pub fn observe(
        &mut self,
        now_ms: u64,
        temp: f32,
        load: f32,
        load_variance: f32,
        is_charging: f32,
        current_now: f32,
        avg_gradient: f32,
        intensity: f32,
    ) {
        if !temp.is_finite()
            || !load.is_finite()
            || !load_variance.is_finite()
            || !is_charging.is_finite()
            || !current_now.is_finite()
            || !avg_gradient.is_finite()
            || !intensity.is_finite()
        {
            return;
        }

        let load = load.clamp(0.0, 1.0);
        let load_variance = load_variance.clamp(0.0, 1.0);
        let is_charging = is_charging.clamp(0.0, 1.0);
        let current_now = current_now.clamp(-100.0, 100.0);
        let avg_gradient = avg_gradient.clamp(-200.0, 200.0);
        let intensity = intensity.clamp(0.0, 1.0);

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
            self.pending_forecasts.clear();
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
            intensity,
            dt,
            temp_delta,
        });

        if self.history.len() > PREDICT_HISTORY {
            self.history.pop_front();
        }

        self.last_temp = Some(temp);
        self.last_time = Some(now_ms);

        // Train incrementally on the interval that just completed.
        self.train_on_last();
        self.evaluate_pending_forecasts(now_ms, temp);
        self.record_forecast(now_ms, temp);
    }

    fn evaluate_pending_forecasts(&mut self, now_ms: u64, temp: f32) {
        if !temp.is_finite() {
            return;
        }
        while let Some(front) = self.pending_forecasts.front().copied() {
            if now_ms < front.target_ms {
                break;
            }
            self.pending_forecasts.pop_front();
            if now_ms > front.target_ms.saturating_add(PREDICT_FORECAST_ERROR_TOLERANCE_MS) {
                continue;
            }
            let forecast_err = (front.forecast_deg10 as f32 - temp).abs();
            let persistence_err = (front.baseline_deg10 - temp).abs();
            if !forecast_err.is_finite() || !persistence_err.is_finite() {
                continue;
            }
            if self.forecast_pairs == 0 {
                self.forecast_error_ema = forecast_err;
                self.persistence_error_ema = persistence_err;
            } else {
                let alpha = PREDICT_FORECAST_ERROR_ALPHA;
                self.forecast_error_ema =
                    alpha * forecast_err + (1.0 - alpha) * self.forecast_error_ema;
                self.persistence_error_ema =
                    alpha * persistence_err + (1.0 - alpha) * self.persistence_error_ema;
            }
            if !self.forecast_error_ema.is_finite()
                || !self.persistence_error_ema.is_finite()
            {
                self.forecast_error_ema = 0.0;
                self.persistence_error_ema = 0.0;
                self.forecast_pairs = 0;
                continue;
            }
            self.forecast_pairs = self.forecast_pairs.saturating_add(1);
        }
    }

    fn record_forecast(&mut self, now_ms: u64, temp: f32) {
        let Some(forecast) = self.predict_future_temp(PREDICT_BIAS_HORIZON_SECS) else {
            return;
        };
        if !temp.is_finite() {
            return;
        }
        self.pending_forecasts.push_back(PendingForecast {
            target_ms: now_ms.saturating_add(PREDICT_BIAS_HORIZON_SECS * 1000),
            forecast_deg10: forecast,
            baseline_deg10: temp,
        });
        while self.pending_forecasts.len() > PREDICT_FORECAST_QUEUE_LIMIT {
            self.pending_forecasts.pop_front();
        }
    }

    fn features_for(
        &self,
        temp: f32,
        load: f32,
        is_charging: f32,
        current_now: f32,
        intensity: f32,
    ) -> [f32; PREDICT_FEATURE_COUNT] {
        [
            load.clamp(0.0, 1.0),
            ((PREDICT_AMBIENT_REF_DEG10 - temp) / 100.0).clamp(-10.0, 10.0),
            is_charging.clamp(0.0, 1.0),
            (current_now.abs().clamp(0.0, 100.0)) / 10.0,
            intensity.clamp(0.0, 1.0),
        ]
    }

    fn rate_for_features(&self, features: &[f32; PREDICT_FEATURE_COUNT]) -> f32 {
        let mut rate = self.params[PREDICT_FEATURE_COUNT];
        for i in 0..PREDICT_FEATURE_COUNT {
            rate += self.params[i] * features[i];
        }
        if rate.is_finite() {
            rate.clamp(-PREDICT_RATE_LIMIT, PREDICT_RATE_LIMIT)
        } else {
            0.0
        }
    }

    fn rls_update(&mut self, features: &[f32; PREDICT_FEATURE_COUNT], actual_rate: f32) {
        if !actual_rate.is_finite() || features.iter().any(|v| !v.is_finite()) {
            return;
        }

        let mut x = [0.0f32; PARAM_COUNT];
        x[..PREDICT_FEATURE_COUNT].copy_from_slice(features);
        x[PREDICT_FEATURE_COUNT] = 1.0;

        let mut px = [0.0f32; PARAM_COUNT];
        for i in 0..PARAM_COUNT {
            let mut sum = 0.0;
            for j in 0..PARAM_COUNT {
                sum += self.cov[i][j] * x[j];
            }
            if !sum.is_finite() {
                self.reset_covariance();
                return;
            }
            px[i] = sum;
        }

        let mut denom = PREDICT_RLS_FORGETTING;
        for i in 0..PARAM_COUNT {
            denom += x[i] * px[i];
        }
        if !denom.is_finite() || denom <= 1e-6 {
            self.reset_covariance();
            return;
        }

        let mut gain = [0.0f32; PARAM_COUNT];
        for i in 0..PARAM_COUNT {
            gain[i] = px[i] / denom;
        }

        let prediction = self.rate_for_features(features);
        let error = actual_rate - prediction;
        if !error.is_finite() {
            return;
        }

        let mut params = self.params;
        for i in 0..PARAM_COUNT {
            params[i] += gain[i] * error;
        }
        if params.iter().any(|v| !v.is_finite()) {
            self.reset_covariance();
            return;
        }
        for i in 0..PREDICT_FEATURE_COUNT {
            params[i] = params[i].clamp(PREDICT_WEIGHT_MIN[i], PREDICT_WEIGHT_MAX[i]);
        }
        params[PREDICT_FEATURE_COUNT] = params[PREDICT_FEATURE_COUNT]
            .clamp(-PREDICT_BIAS_LIMIT, PREDICT_BIAS_LIMIT);

        let lambda = PREDICT_RLS_FORGETTING.clamp(0.9, 1.0);
        let mut new_cov = [[0.0f32; PARAM_COUNT]; PARAM_COUNT];
        for i in 0..PARAM_COUNT {
            for j in 0..PARAM_COUNT {
                let value = (self.cov[i][j] - gain[i] * px[j]) / lambda;
                new_cov[i][j] = if value.is_finite() {
                    value.clamp(-PREDICT_RLS_COV_MAX, PREDICT_RLS_COV_MAX)
                } else {
                    0.0
                };
            }
        }
        // Keep covariance symmetric and diagonally bounded against drift.
        for i in 0..PARAM_COUNT {
            for j in (i + 1)..PARAM_COUNT {
                let sym = 0.5 * (new_cov[i][j] + new_cov[j][i]);
                let sym = if sym.is_finite() {
                    sym.clamp(-PREDICT_RLS_COV_MAX, PREDICT_RLS_COV_MAX)
                } else {
                    0.0
                };
                new_cov[i][j] = sym;
                new_cov[j][i] = sym;
            }
            let diag = if new_cov[i][i].is_finite() {
                new_cov[i][i].clamp(PREDICT_RLS_COV_MIN, PREDICT_RLS_COV_MAX)
            } else {
                PREDICT_RLS_INIT_COVARIANCE
            };
            new_cov[i][i] = diag;
        }

        self.params = params;
        self.cov = new_cov;
        self.samples_trained = self.samples_trained.saturating_add(1);
        let abs_error = error.abs();
        self.mae_ema = if self.samples_trained <= 1 || !self.mae_ema.is_finite() {
            abs_error
        } else {
            0.95 * self.mae_ema + 0.05 * abs_error
        };
        if !self.mae_ema.is_finite() {
            self.mae_ema = 0.0;
        } else {
            self.mae_ema = self.mae_ema.clamp(0.0, PREDICT_RATE_LIMIT * 2.0);
        }
    }

    fn train_on_last(&mut self) {
        if self.history.len() < 2 {
            return;
        }
        let actual = self.history.back().cloned();
        let Some(actual) = actual else {
            return;
        };
        if !actual.dt.is_finite()
            || actual.dt <= 0.0
            || !actual.temp_delta.is_finite()
            || !actual.last_temp.is_finite()
            || !actual.load_variance.is_finite()
            || !actual.avg_gradient.is_finite()
        {
            return;
        }
        let actual_rate = (actual.temp_delta / actual.dt)
            .clamp(-PREDICT_RATE_LIMIT, PREDICT_RATE_LIMIT);
        if !actual_rate.is_finite() {
            return;
        }
        let features = self.features_for(
            actual.last_temp,
            actual.load,
            actual.is_charging,
            actual.current_now,
            actual.intensity,
        );
        self.rls_update(&features, actual_rate);
    }

    pub fn samples_trained(&self) -> u32 {
        self.samples_trained
    }

    /// Confidence in the current model (0..1): grows with sample count and
    /// decays when recent one-step error is high.
    pub fn confidence(&self) -> f32 {
        if (self.samples_trained as usize) < PREDICT_MIN_SAMPLES || !self.mae_ema.is_finite() {
            return 0.0;
        }
        let sample_factor = (self.samples_trained as f32 / PREDICT_CONFIDENCE_SAMPLES)
            .clamp(0.0, 1.0);
        let error_factor = 1.0 / (1.0 + self.mae_ema / PREDICT_MAE_REFERENCE);
        if !sample_factor.is_finite() || !error_factor.is_finite() {
            0.0
        } else {
            (sample_factor * error_factor).clamp(0.0, 1.0)
        }
    }

    /// Predict temperature `horizon_secs` into the future by integrating the
    /// learned RC rate at 1-second steps. Returns None until the model has
    /// enough history and trained samples.
    pub fn predict_future_temp(&self, horizon_secs: u64) -> Option<i32> {
        if self.history.len() < PREDICT_MIN_SAMPLES
            || (self.samples_trained as usize) < PREDICT_MIN_SAMPLES
        {
            return None;
        }
        let last = self.history.back()?;
        let mut temp = last.last_temp + last.temp_delta;
        if !temp.is_finite() {
            return None;
        }
        // Average exogenous features over recent samples so a single load or
        // charging spike cannot dominate the whole 45 s forecast. The applied
        // mitigation action stays tied to the latest sample.
        let window = self.history.len().min(PREDICT_FORECAST_AVG_SAMPLES).max(1);
        let mut load_sum = 0.0f32;
        let mut charging_sum = 0.0f32;
        let mut current_sum = 0.0f32;
        for sample in self.history.iter().rev().take(window) {
            load_sum += sample.load;
            charging_sum += sample.is_charging;
            current_sum += sample.current_now;
        }
        let inv = 1.0 / window as f32;
        let avg_load = load_sum * inv;
        let avg_charging = charging_sum * inv;
        let avg_current = current_sum * inv;
        if !avg_load.is_finite() || !avg_charging.is_finite() || !avg_current.is_finite() {
            return None;
        }
        let steps = horizon_secs.min(PREDICT_FORECAST_MAX_STEPS);
        for _ in 0..steps {
            let features = self.features_for(
                temp,
                avg_load,
                avg_charging,
                avg_current,
                last.intensity,
            );
            let rate = self.rate_for_features(&features);
            if !rate.is_finite() {
                return None;
            }
            temp += rate;
            if !temp.is_finite() || !(-1000.0..=2000.0).contains(&temp) {
                return None;
            }
        }
        Some(temp as i32)
    }

    /// Online trust (0..1) of the 45 s forecast relative to the persistence
    /// baseline. Stays zero during warmup and when the forecast is not better
    /// than persistence, so an immature or inaccurate model cannot add bias.
    pub fn forecast_trust(&self) -> f32 {
        if self.forecast_pairs < PREDICT_FORECAST_MIN_PAIRS
            || !self.forecast_error_ema.is_finite()
            || !self.persistence_error_ema.is_finite()
        {
            return 0.0;
        }
        if self.persistence_error_ema <= 1e-3 {
            return if self.forecast_error_ema <= 1e-3 { 1.0 } else { 0.0 };
        }
        let ratio = self.forecast_error_ema / self.persistence_error_ema;
        if !ratio.is_finite() {
            return 0.0;
        }
        let span = (PREDICT_FORECAST_TRUST_BAD_RATIO - PREDICT_FORECAST_TRUST_GOOD_RATIO)
            .max(1e-3);
        ((PREDICT_FORECAST_TRUST_BAD_RATIO - ratio) / span).clamp(0.0, 1.0)
    }

    /// Produce a proactive throttle bias (0..1) from the predicted future
    /// temperature. Bias is confidence- and trust-gated and scaled, and stays
    /// zero below the sustained comfort target so idle prediction never causes
    /// throttling.
    pub fn predictive_bias(&self, horizon_secs: u64) -> f32 {
        let confidence = self.confidence();
        if confidence < PREDICT_MIN_BIAS_CONFIDENCE {
            return 0.0;
        }
        let trust = self.forecast_trust();
        if trust <= 0.0 {
            return 0.0;
        }
        let Some(future) = self.predict_future_temp(horizon_secs).map(|t| t as f32) else {
            return 0.0;
        };

        // Only act if the forecast exceeds where we'd already start caring.
        let floor = TARGET_TEMP_SUSTAINED as f32; // 400
        if future <= floor {
            return 0.0;
        }

        // Ramp to 1.0 approaching critical, scaled by model confidence/trust.
        let span = (TARGET_TEMP_CRITICAL - TARGET_TEMP_SUSTAINED) as f32; // 80
        let raw = (future - floor) / span;
        if !raw.is_finite() {
            return 0.0;
        }
        raw.clamp(0.0, 1.0) * confidence * trust
    }

    pub fn snapshot(&self) -> PredictorSnapshot {
        let mut weights = INITIAL_WEIGHTS;
        weights.copy_from_slice(&self.params[..PREDICT_FEATURE_COUNT]);
        PredictorSnapshot {
            schema_version: PREDICT_SCHEMA_VERSION,
            weights,
            bias: self.params[PREDICT_FEATURE_COUNT],
            samples_trained: self.samples_trained,
            mae_ema: self.mae_ema,
        }
    }

    /// Restore persisted weights/bias after validating schema and finiteness.
    /// Returns false without modifying the model when the snapshot is invalid.
    pub fn restore(&mut self, snapshot: &PredictorSnapshot) -> bool {
        let Some(clean) = snapshot.sanitized() else {
            return false;
        };
        let mut model = Self::new();
        model.params[..PREDICT_FEATURE_COUNT].copy_from_slice(&clean.weights);
        model.params[PREDICT_FEATURE_COUNT] = clean.bias;
        model.samples_trained = clean.samples_trained;
        model.mae_ema = clean.mae_ema;
        *self = model;
        true
    }

    pub fn log_stats(&self, logger: &Logger) {
        logger.debug(&format!(
            "PredictiveModel rc/rls n={} trained={} conf={:.2} trust={:.2} pairs={} fmae={:.1} pmae={:.1} mae={:.3} w=[{:.3},{:.3},{:.3},{:.3},{:.3}] b={:.3}",
            self.history.len(),
            self.samples_trained,
            self.confidence(),
            self.forecast_trust(),
            self.forecast_pairs,
            self.forecast_error_ema,
            self.persistence_error_ema,
            self.mae_ema,
            self.params[0],
            self.params[1],
            self.params[2],
            self.params[3],
            self.params[4],
            self.params[5]
        ));
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn feed(
        model: &mut PredictiveModel,
        now_ms: u64,
        temp: f32,
        load: f32,
        intensity: f32,
    ) {
        model.observe(now_ms, temp, load, 0.05, 0.0, 0.0, 0.0, intensity);
    }

    #[test]
    fn prediction_needs_minimum_samples() {
        let model = PredictiveModel::new();
        assert_eq!(model.predict_future_temp(PREDICT_BIAS_HORIZON_SECS), None);
        assert_eq!(model.predictive_bias(PREDICT_BIAS_HORIZON_SECS), 0.0);
        assert_eq!(model.confidence(), 0.0);
    }

    #[test]
    fn observe_uses_millisecond_dt_and_skips_tiny_intervals() {
        let mut model = PredictiveModel::new();
        feed(&mut model, 1000, 400.0, 0.5, 0.0);
        // Same/too-close event is skipped without replacing the baseline.
        feed(&mut model, 1100, 450.0, 0.5, 0.0);
        assert!(model.history.is_empty());
        assert_eq!(model.last_time, Some(1000));
        assert_eq!(model.last_temp, Some(400.0));

        feed(&mut model, 1500, 401.0, 0.5, 0.0);
        assert_eq!(model.history.len(), 1);
        assert!((model.history.back().unwrap().dt - 0.5).abs() < 1e-5);
    }

    #[test]
    fn observe_ignores_non_finite_inputs() {
        let mut model = PredictiveModel::new();
        feed(&mut model, 1000, 400.0, 0.5, 0.0);
        feed(&mut model, 2000, f32::NAN, 0.5, 0.0);
        model.observe(2000, 405.0, 0.6, 0.1, 0.0, 0.0, 0.0, f32::NAN);
        assert!(model.history.is_empty());
        assert_eq!(model.last_temp, Some(400.0));
        assert_eq!(model.last_time, Some(1000));

        feed(&mut model, 2000, 405.0, 0.6, 0.0);
        assert_eq!(model.history.len(), 1);
        assert_eq!(model.history.back().unwrap().last_temp, 400.0);
    }

    #[test]
    fn observe_resyncs_after_long_gap_without_training() {
        let mut model = PredictiveModel::new();
        feed(&mut model, 1000, 400.0, 0.5, 0.0);
        feed(
            &mut model,
            1000 + (PREDICT_DT_MAX_SECS as u64 + 10) * 1000,
            420.0,
            0.5,
            0.0,
        );
        assert!(model.history.is_empty());
        assert_eq!(model.last_temp, Some(420.0));
    }

    #[test]
    fn model_parameters_and_covariance_stay_bounded_under_extreme_inputs() {
        let mut model = PredictiveModel::new();
        feed(&mut model, 1000, 400.0, 1.0, 1.0);
        for step in 1..=80u64 {
            let temp = 400.0 + (step as f32) * 50.0;
            model.observe(
                1000 + step * 1000,
                temp,
                1.0,
                1.0,
                1.0,
                50.0,
                200.0,
                1.0,
            );
        }
        for i in 0..PREDICT_FEATURE_COUNT {
            let w = model.params[i];
            assert!(w.is_finite());
            assert!(w >= PREDICT_WEIGHT_MIN[i] && w <= PREDICT_WEIGHT_MAX[i]);
        }
        let bias = model.params[PREDICT_FEATURE_COUNT];
        assert!(bias.is_finite());
        assert!(bias.abs() <= PREDICT_BIAS_LIMIT);
        for i in 0..PARAM_COUNT {
            for j in 0..PARAM_COUNT {
                assert!(model.cov[i][j].is_finite());
                assert!(model.cov[i][j].abs() <= PREDICT_RLS_COV_MAX);
            }
            assert!(model.cov[i][i] >= PREDICT_RLS_COV_MIN);
        }
        let bias = model.predictive_bias(PREDICT_BIAS_HORIZON_SECS);
        assert!(bias.is_finite() && (0.0..=1.0).contains(&bias));
    }

    #[test]
    fn features_are_normalized_and_include_action_intensity() {
        let model = PredictiveModel::new();
        let f = model.features_for(420.0, 0.75, 1.0, -20.0, 0.5);
        assert_eq!(f[0], 0.75);
        assert!((f[1] - (-1.2)).abs() < 1e-5);
        assert_eq!(f[2], 1.0);
        assert!((f[3] - 2.0).abs() < 1e-5);
        assert_eq!(f[4], 0.5);
    }

    #[test]
    fn restored_snapshot_predicts_learned_heating_and_cooling() {
        let heating = PredictorSnapshot {
            schema_version: PREDICT_SCHEMA_VERSION,
            weights: [1.0, 0.0, 0.0, 0.0, 0.0],
            bias: 0.0,
            samples_trained: 20,
            mae_ema: 0.0,
        };
        let mut model = PredictiveModel::new();
        assert!(model.restore(&heating));
        let mut temp = 420.0;
        feed(&mut model, 1000, temp, 1.0, 0.0);
        for step in 1..=6u64 {
            temp += 1.0;
            feed(&mut model, 1000 + step * 1000, temp, 1.0, 0.0);
        }
        assert!(model.confidence() > 0.9);
        // Current temp 426, learned rate +1 deg10/s for 10 seconds.
        assert_eq!(model.predict_future_temp(10), Some(436));

        let cooling = PredictorSnapshot {
            schema_version: PREDICT_SCHEMA_VERSION,
            weights: [0.0, 0.0, 0.0, 0.0, -1.0],
            bias: 0.0,
            samples_trained: 20,
            mae_ema: 0.0,
        };
        let mut model = PredictiveModel::new();
        assert!(model.restore(&cooling));
        let mut temp = 430.0;
        feed(&mut model, 1000, temp, 0.0, 1.0);
        for step in 1..=6u64 {
            temp -= 1.0;
            feed(&mut model, 1000 + step * 1000, temp, 0.0, 1.0);
        }
        assert_eq!(model.predict_future_temp(5), Some(419));
    }

    #[test]
    fn forecast_averages_recent_exogenous_features() {
        let heating = PredictorSnapshot {
            schema_version: PREDICT_SCHEMA_VERSION,
            weights: [1.0, 0.0, 0.0, 0.0, 0.0],
            bias: 0.0,
            samples_trained: 20,
            mae_ema: 0.0,
        };
        let mut model = PredictiveModel::new();
        assert!(model.restore(&heating));
        let window = PREDICT_FORECAST_AVG_SAMPLES;
        for i in 0..window {
            let load = if i + 1 == window { 0.0 } else { 1.0 };
            model.history.push_back(PredictiveSample {
                last_temp: 400.0,
                load,
                load_variance: 0.0,
                is_charging: 0.0,
                current_now: 0.0,
                avg_gradient: 0.0,
                intensity: 0.0,
                dt: 1.0,
                temp_delta: 0.0,
            });
        }
        let forecast = model.predict_future_temp(45).unwrap();
        // Average load = (window-1)/window, not the last sample's 0.
        let expected = 400.0 + 45.0 * ((window - 1) as f32 / window as f32);
        assert!(forecast >= expected as i32 - 1 && forecast <= expected as i32 + 1);
    }

    #[test]
    fn forecast_trust_requires_warmup_and_beats_persistence() {
        let mut model = PredictiveModel::new();
        model.forecast_pairs = PREDICT_FORECAST_MIN_PAIRS - 1;
        model.forecast_error_ema = 0.5;
        model.persistence_error_ema = 5.0;
        assert_eq!(model.forecast_trust(), 0.0);

        model.forecast_pairs = PREDICT_FORECAST_MIN_PAIRS;
        assert!(model.forecast_trust() > 0.9);

        model.forecast_error_ema = 4.5;
        model.persistence_error_ema = 5.0;
        let partial = model.forecast_trust();
        assert!(partial > 0.0 && partial < 1.0);

        model.forecast_error_ema = 5.0;
        assert_eq!(model.forecast_trust(), 0.0);

        model.forecast_error_ema = 0.0;
        model.persistence_error_ema = 1.0;
        assert_eq!(model.forecast_trust(), 1.0);
    }

    #[test]
    fn observe_tracks_forecast_vs_persistence_and_gates_bias() {
        let heating = PredictorSnapshot {
            schema_version: PREDICT_SCHEMA_VERSION,
            weights: [1.0, 0.0, 0.0, 0.0, 0.0],
            bias: 0.0,
            samples_trained: 20,
            mae_ema: 0.0,
        };
        let mut model = PredictiveModel::new();
        assert!(model.restore(&heating));
        let mut temp = 420.0;
        feed(&mut model, 1000, temp, 1.0, 0.0);
        assert_eq!(model.forecast_trust(), 0.0);
        for step in 1..=60u64 {
            temp += 1.0;
            feed(&mut model, 1000 + step * 1000, temp, 1.0, 0.0);
        }
        assert!(model.forecast_pairs >= PREDICT_FORECAST_MIN_PAIRS);
        assert!(model.forecast_trust() > 0.9);
        assert!(model.confidence() >= PREDICT_MIN_BIAS_CONFIDENCE);
        let bias = model.predictive_bias(PREDICT_BIAS_HORIZON_SECS);
        assert!(bias.is_finite() && bias > 0.0 && bias <= 1.0);

        // Low confidence alone keeps the bias at zero.
        let fresh = PredictiveModel::new();
        assert_eq!(fresh.predictive_bias(PREDICT_BIAS_HORIZON_SECS), 0.0);
    }

    #[test]
    fn snapshot_roundtrip_and_invalid_snapshot_rejection() {
        let mut model = PredictiveModel::new();
        feed(&mut model, 1000, 400.0, 0.5, 0.0);
        for step in 1..=10u64 {
            feed(&mut model, 1000 + step * 1000, 400.0 + step as f32, 0.5, 0.1);
        }
        let snapshot = model.snapshot();
        let mut restored = PredictiveModel::new();
        assert!(restored.restore(&snapshot));
        assert_eq!(restored.snapshot(), snapshot);

        let mut bad_schema = snapshot.clone();
        bad_schema.schema_version = PREDICT_SCHEMA_VERSION + 1;
        assert!(!PredictiveModel::new().restore(&bad_schema));

        let mut bad_weight = snapshot.clone();
        bad_weight.weights[0] = f32::NAN;
        assert!(!PredictiveModel::new().restore(&bad_weight));

        let mut bad_mae = snapshot.clone();
        bad_mae.mae_ema = f32::INFINITY;
        assert!(!PredictiveModel::new().restore(&bad_mae));
    }
}
