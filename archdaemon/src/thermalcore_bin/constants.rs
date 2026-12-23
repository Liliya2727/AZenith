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

// Hardcoded thermalcore configuration (no runtime system properties).
pub const DEFAULT_DATA_PATH: &str = "/data/adb/.config/AZenith/debug";
pub const THERMAL_DEBUG: bool = false;
/// Previous-brand data dirs. On first run with an empty new dir, a readable
/// `learning.dat` found here is copied over (one-time migration).
pub const LEGACY_DATA_PATHS: &[&str] = &[
    "/data/vendor/rianixia_thermal_data",
    "/data/local/tmp/rianixia_thermal_data",
];
pub const LEARNING_DATA_FILENAME: &str = "learning.dat";

// ============================================================================
// CONTEXT AWARENESS & AI CONSTANTS
// ============================================================================

pub const VAR_HIGH_THRESHOLD: f32 = 0.15;

pub const TARGET_TEMP_IDLE: i32 = 360;
pub const TARGET_TEMP_SUSTAINED: i32 = 400;
pub const TARGET_TEMP_BOOST: i32 = 440;
pub const TARGET_TEMP_SOFT_MAX: i32 = 465; // 46.5C ceiling keeping >= 1.5C margin below Critical
pub const TARGET_TEMP_CRITICAL: i32 = 480;

// AZenith profile-aware thermal envelope (applied outside Idle/Critical).
pub const PROFILE_PERF_TARGET_OFFSET_DEG10: i32 = 15; // +1.5C gaming headroom
pub const PROFILE_ECO_TARGET_OFFSET_DEG10: i32 = -20; // -2.0C cooler/eco
pub const PROFILE_PERF_GAIN_MULTIPLIER: f32 = 0.90;
pub const PROFILE_ECO_GAIN_MULTIPLIER: f32 = 1.10;

pub const PID_KP: f32 = 0.008;
pub const PID_KI: f32 = 0.0005;
pub const PID_KD: f32 = 0.02;
pub const PID_KP_MIN: f32 = 0.001;
pub const PID_KP_MAX: f32 = 0.02;
pub const PID_KI_MIN: f32 = 0.0001;
pub const PID_KI_MAX: f32 = 0.002;
pub const PID_KD_MIN: f32 = 0.001;
pub const PID_KD_MAX: f32 = 0.05;
pub const PID_INTEGRAL_LIMIT: f32 = 100.0;
pub const PID_DEADBAND_RAW: f32 = 30.0; // 3.0C hysteresis below target before throttling
pub const COOLING_FLOOR: f32 = 0.02; // below this intensity, force full release

// ============================================================================
// SYSTEM CONSTANTS
// ============================================================================

pub const HISTORY_WINDOW: usize = 200;
pub const CPU_LOAD_WINDOW: usize = 10;
pub const BATTERY_TEMP_PATH: &str = "/sys/class/power_supply/battery/temp";
pub const SAVE_INTERVAL_EVENTS: usize = 50;
pub const SAVE_INTERVAL_SECS: u64 = 600;
pub const SMOOTHING_ALPHA: f32 = 0.3;

pub const LOG_RATE_LIMIT_NORMAL_SECS: u64 = 15;
pub const PREDICT_HISTORY: usize = 60;
pub const PREDICT_MIN_SAMPLES: usize = 5;
pub const PREDICT_BIAS_WEIGHT: f32 = 0.5;
pub const PREDICT_BIAS_HORIZON_SECS: u64 = 45;
pub const PREDICT_STATS_LOG_INTERVAL: usize = 50;
pub const PREDICT_DT_MIN_SECS: f32 = 0.2;
pub const PREDICT_DT_MAX_SECS: f32 = 30.0;
pub const PREDICT_SCHEMA_VERSION: u16 = 2;

// Direct-horizon (45 s) physics-inspired RC Huber-SGD predictor:
// delta_45s = w_load*load + w_cool*(T_ref-T)/100 + w_charge*charging
//             + w_current*|I|/10 + w_action*intensity
// Trained directly on matured 45 s pairs (strided to avoid autocorrelation
// windup) with no free drift bias term.
pub const PREDICT_FEATURE_COUNT: usize = 5;
pub const PREDICT_AMBIENT_REF_DEG10: f32 = 300.0; // 30.0C reference ambient
pub const PREDICT_DELTA_LIMIT: f32 = 80.0; // +/-8.0C max training target delta
pub const PREDICT_FORECAST_DELTA_LIMIT: f32 = 60.0; // +/-6.0C max forecast offset
pub const PREDICT_TRAIN_STRIDE_SECS: u64 = 15;
pub const PREDICT_HUBER_DELTA: f32 = 10.0; // 1.0C Huber transition
pub const PREDICT_HUBER_LR: f32 = 0.6;
pub const PREDICT_WEIGHT_DECAY: f32 = 0.996;
pub const PREDICT_CONFIDENCE_SAMPLES: f32 = 10.0;
pub const PREDICT_MAE_REFERENCE: f32 = 30.0; // 3.0C over 45s horizon
pub const PREDICT_MIN_BIAS_CONFIDENCE: f32 = 0.60;
pub const PREDICT_FORECAST_AVG_SAMPLES: usize = 8;
pub const PREDICT_FORECAST_MAX_STEPS: u64 = 120;
pub const PREDICT_FORECAST_QUEUE_LIMIT: usize = 256;
pub const PREDICT_FORECAST_MIN_PAIRS: u32 = 10;
pub const PREDICT_FORECAST_ERROR_TOLERANCE_MS: u64 = 5000;
pub const PREDICT_FORECAST_ERROR_ALPHA: f32 = 0.2;
pub const PREDICT_FORECAST_TRUST_GOOD_RATIO: f32 = 0.85;
pub const PREDICT_FORECAST_TRUST_BAD_RATIO: f32 = 1.0;
pub const PREDICT_WEIGHT_MIN: [f32; PREDICT_FEATURE_COUNT] = [0.0, 0.0, 0.0, -2.0, -40.0];
pub const PREDICT_WEIGHT_MAX: [f32; PREDICT_FEATURE_COUNT] = [40.0, 40.0, 30.0, 10.0, 0.0];

// Adaptive policy (bounded feedback around the deterministic PID baseline).
pub const MODE_DWELL_TICKS: u32 = 3;
pub const ADAPTIVE_DWELL_TICKS: u32 = 5;
pub const ADAPTIVE_ERROR_SCALE_DEG10: f32 = 40.0;
pub const ADAPTIVE_PRESSURE_MID: f32 = 0.25;
pub const ADAPTIVE_PRESSURE_HIGH: f32 = 0.55;
pub const ADAPTIVE_EMA_ALPHA: f32 = 0.15;
pub const ADAPTIVE_GAIN_SCALES: [f32; 3] = [0.85, 1.0, 1.15];
pub const ADAPTIVE_GAIN_MIN: f32 = 0.85;
pub const ADAPTIVE_GAIN_MAX: f32 = 1.15;
pub const ADAPTIVE_TARGET_OFFSETS: [i32; 3] = [10, 0, -20];
pub const ADAPTIVE_BIAS_MIN: f32 = 0.25;
pub const ADAPTIVE_BIAS_MAX: f32 = 0.75;
pub const ADAPTIVE_BIAS_SPAN: f32 = 0.4;
pub const ADAPTIVE_BIAS_STEP: f32 = 0.02;

// Mitigation outcome summary used by the adaptive policy.
pub const EFFECTIVENESS_EMA_ALPHA: f32 = 0.2;
pub const EFFECTIVENESS_GAIN_SCALE: f32 = 4.0;
pub const EFFECTIVENESS_PERF_PENALTY: f32 = 0.5;

// Bounded residual contextual bandit (discrete arm selection only).
pub const BANDIT_DATA_FILENAME: &str = "bandit.dat";
pub const BANDIT_SCHEMA_VERSION: u16 = 1;
pub const BANDIT_ARM_COUNT: usize = 3;
pub const BANDIT_REWARD_WINDOW_TICKS: u32 = 10;
pub const BANDIT_MIN_OUTCOMES: u64 = 5;
pub const BANDIT_UCB_EXPLORATION: f32 = 0.35;
pub const BANDIT_PERF_WEIGHT: f32 = 0.3;
pub const BANDIT_OSC_THRESHOLD: f32 = 0.2;
pub const BANDIT_OSC_PENALTY: f32 = 0.2;
pub const BANDIT_ARM_TARGET_DELTA: [i32; BANDIT_ARM_COUNT] = [-5, 0, 5];
pub const BANDIT_ARM_GAIN_DELTA: [f32; BANDIT_ARM_COUNT] = [-0.03, 0.0, 0.03];
pub const BANDIT_ARM_BIAS_DELTA: [f32; BANDIT_ARM_COUNT] = [-0.03, 0.0, 0.03];

pub const SOC_TEMP_OFFSET_DEG10: i32 = 350; // 35.0C silicon-to-battery offset (75C->40C, 83C->48C Critical)
pub const SOC_TEMP_HARD_GUARD_DEG10: i32 = 850; // 85.0C SoC hard guard engages broad CPU cooling devices
pub const SOC_TEMP_MAX_STEP_DEG10: i32 = 100; // 10.0C max single-tick slew on SoC zone spikes

// Controller decision log (JSONL, bounded rotation: active + one backup).
pub const DECISION_LOG_FILENAME: &str = "thermal-decisions.jsonl";
pub const DECISION_LOG_MAX_BYTES: u64 = 4 * 1024 * 1024;

// DVFSRC actuation
pub const DVFSRC_SYSFS_PATH: &str = "/sys/kernel/helio-dvfsrc";
pub const DVFSRC_FLOOR: f32 = 0.05; // below this intensity, release (OPP 0)
