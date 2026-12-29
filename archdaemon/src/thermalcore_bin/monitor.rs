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

use std::io::{ self };
use std::os::unix::io::{ AsRawFd, BorrowedFd };
use std::path::{ Path, PathBuf };
use std::sync::{ atomic::{ AtomicBool, Ordering }, Arc };
use std::time::Duration;
use nix::poll::{ poll, PollFd, PollFlags, PollTimeout };
use inotify::{ Inotify, WatchMask };

use crate::thermalcore_bin::android_ffi::Logger;
use crate::thermalcore_bin::bandit::ContextualBandit;
use crate::thermalcore_bin::cooling::CoolingDevice;
use crate::thermalcore_bin::dvfsrc::DvfsrcActuator;
use crate::thermalcore_bin::decision_log::{ DecisionLogger, DecisionRecord };
use crate::thermalcore_bin::learning::{ OperationalMode, ThermalAI };
use crate::thermalcore_bin::policy_manager::PolicyManager;
use crate::thermalcore_bin::prediction::PredictiveModel;
use crate::thermalcore_bin::thermal_zones::ThermalFusion;
use crate::thermalcore_bin::utils::{
    TemperatureFilter,
    get_data_path,
    get_monotonic_time_ms,
    get_thermal_path,
    get_wall_time,
};
use crate::thermalcore_bin::cpu::CpuMonitor;
use crate::thermalcore_bin::context::{ AZenithProfile, ExternalContext, ScreenState };
use crate::thermalcore_bin::effectiveness::EffectivenessTracker;
use crate::thermalcore_bin::constants::*;

// ============================================================================
// THERMAL MONITOR
// ============================================================================

enum RunMode {
    Inotify,
    Poll,
}

#[derive(Debug, Clone, Copy, PartialEq)]
enum ActuatorMode {
    Dvfsrc,
    Soft,
}

pub struct ThermalMonitor {
    pub logger: Logger,
    pub learning_data: ThermalAI,
    soft_devices: Vec<CoolingDevice>,
    broad_devices: Vec<CoolingDevice>,
    temp_filter: TemperatureFilter,
    soc_temp_filter: TemperatureFilter,
    last_soc_temp: Option<i32>,
    cpu_monitor: CpuMonitor,
    last_temp: i32,
    last_loop_time_ms: u64,
    last_log_time_ms: u64,
    battery_temp_path: String,
    data_path: PathBuf,
    events_since_last_save: usize,
    last_save_time_ms: u64,
    decision_logger: Option<DecisionLogger>,

    current_intensity: f32,

    external_context: ExternalContext,
    effectiveness_tracker: EffectivenessTracker,
    policy_manager: PolicyManager,

    predictive_model: PredictiveModel,
    predict_log_counter: usize,

    thermal_fusion: ThermalFusion,

    dvfsrc_actuator: DvfsrcActuator,
    actuator_mode: ActuatorMode,
    broad_guard_active: bool,
}

impl ThermalMonitor {
    pub fn new() -> Self {
        let logger = Logger::new();
        logger.info("Rynx Thermal Core v3.1 [PID-Predictive+DVFSRC] - Initializing");

        let data_path = get_data_path();
        let thermal_path = get_thermal_path();

        // Split cooling devices into soft-safe (DVFSRC-compatible) and broad.
        // Soft = thermal-devfreq, cpu_adaptive, gpu, devfreq, vcore.
        // Broad = everything else accepted (cpuNN, mutt, etc.) — only used in
        // soft mode as fallback, never in dvfsrc mode.
        let all_devices = CoolingDevice::enumerate(&logger);
        let mut soft_devices = Vec::new();
        let mut broad_devices = Vec::new();
        for d in all_devices {
            if d.is_soft {
                soft_devices.push(d);
            } else {
                let mut d = d;
                // Clear any stale cur_state left by a previous daemon crash/restart.
                let _ = d.release_immediate();
                broad_devices.push(d);
            }
        }

        let dvfsrc_actuator = DvfsrcActuator::new(&logger);
        logger.info(
            &format!(
                "Cooling devices: {} soft-safe, {} broad (MTK HAL-compatible)",
                soft_devices.len(),
                broad_devices.len()
            )
        );

        // Actuator configuration is hardcoded: auto-detect the best available
        // backend (DVFSRC first, then soft-safe cooling devices, then broad).
        let actuator_mode = if dvfsrc_actuator.available {
            logger.info("Actuator: auto-detected DVFSRC (coordinated SoC OPP)");
            ActuatorMode::Dvfsrc
        } else if !soft_devices.is_empty() {
            logger.warn("DVFSRC not found, using SOFT fallback");
            ActuatorMode::Soft
        } else {
            logger.warn(
                "DVFSRC and soft cooling devices not found, using generic fallback"
            );
            ActuatorMode::Soft
        };
        let (mut learning_data, is_new) = ThermalAI::load(data_path.clone());

        if is_new {
            logger.info("New AI Context Profile created.");
        }

        let mut predictive_model = PredictiveModel::new();
        if predictive_model.restore(&learning_data.predictor) {
            if predictive_model.samples_trained() > 0 {
                logger.info(
                    &format!(
                        "Predictor snapshot restored: samples={} mae={:.3} confidence={:.2}",
                        predictive_model.samples_trained(),
                        learning_data.predictor.mae_ema,
                        predictive_model.confidence()
                    )
                );
            }
        } else {
            logger.warn("Predictor snapshot invalid or unsupported; starting fresh model");
            learning_data.predictor = predictive_model.snapshot();
        }

        let (bandit, bandit_loaded) = ContextualBandit::load(&data_path);
        if bandit_loaded {
            logger.info(
                &format!("Bandit policy loaded: updates={}", bandit.total_updates())
            );
        }

        let decision_logger = match DecisionLogger::new(&data_path) {
            Ok(l) => Some(l),
            Err(e) => {
                logger.warn(&format!("Decision log disabled: {}", e));
                None
            }
        };

        let external_context = ExternalContext::new();
        let thermal_fusion = ThermalFusion::new(&logger);
        let mut policy_manager = PolicyManager::new();

        // Clamp persisted gains to sane bounds. learning.dat can carry a
        // pathological PID state from a previous session; never trust it
        // blindly or the daemon will permanently over-react.
        let kp = learning_data.kp.clamp(PID_KP_MIN, PID_KP_MAX);
        let ki = learning_data.ki.clamp(PID_KI_MIN, PID_KI_MAX);
        let kd = learning_data.kd.clamp(PID_KD_MIN, PID_KD_MAX);
        policy_manager.update_params(kp, ki, kd);
        policy_manager.bandit = bandit;

        let now_ms = get_monotonic_time_ms();

        ThermalMonitor {
            logger,
            soft_devices,
            broad_devices,
            learning_data,
            temp_filter: TemperatureFilter::new(5),
            soc_temp_filter: TemperatureFilter::new(5),
            last_soc_temp: None,
            cpu_monitor: CpuMonitor::new(),
            last_temp: 0,
            last_loop_time_ms: now_ms,
            last_log_time_ms: 0,
            battery_temp_path: thermal_path,
            data_path,
            events_since_last_save: 0,
            last_save_time_ms: now_ms,
            decision_logger,
            current_intensity: 0.0,
            external_context,
            effectiveness_tracker: EffectivenessTracker::new(),
            policy_manager,

            predictive_model,
            predict_log_counter: 0,

            thermal_fusion,

            dvfsrc_actuator,
            actuator_mode,
            broad_guard_active: false,
        }
    }

    fn read_temperature(&self) -> io::Result<i32> {
        std::fs
            ::read_to_string(&self.battery_temp_path)?
            .trim()
            .parse()
            .map_err(|e| io::Error::new(io::ErrorKind::InvalidData, format!("{}", e)))
    }

    fn estimate_temp_gradient(&self) -> f32 {
        // Rolling slope proxy: EWMA of per-sample temperature deltas over the
        // filter window. Used as the "gradient" feature for the predictor.
        if self.temp_filter.values.len() < 2 {
            return 0.0;
        }
        let mut delta_sum = 0.0;
        let mut count = 0;
        let mut prev = *self.temp_filter.values.front().unwrap();
        for &v in self.temp_filter.values.iter().skip(1) {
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

    fn apply_intensity(
        &mut self,
        intensity: f32,
        control_temp: i32,
        soc_temp_deg10: i32,
        cpu_load: f32,
    ) {
        let intensity = if intensity.is_finite() {
            intensity.clamp(0.0, 1.0)
        } else {
            0.0
        };
        if intensity > 0.1 && self.current_intensity <= 0.1 {
            self.effectiveness_tracker.start_mitigation(intensity, control_temp, cpu_load);
        } else if intensity <= 0.1 && self.current_intensity > 0.1 {
            self.effectiveness_tracker.end_mitigation(control_temp, cpu_load, &self.logger);
        }

        self.current_intensity = intensity;

        let engage_broad_guard = self.learning_data.current_mode == OperationalMode::Critical
            || soc_temp_deg10 >= SOC_TEMP_HARD_GUARD_DEG10;
        let release_broad_guard = self.learning_data.current_mode != OperationalMode::Critical
            && soc_temp_deg10 <= SOC_TEMP_HARD_GUARD_DEG10.saturating_sub(50);

        match self.actuator_mode {
            ActuatorMode::Dvfsrc => {
                // Primary lever: coordinated SoC OPP via DVFSRC.
                if let Err(e) = self.dvfsrc_actuator.apply(intensity, &self.logger) {
                    self.logger.warn(&format!("DVFSRC apply failed: {}", e));
                }
                // Also tick soft devices (gpu devfreq, cpu_adaptive) for
                // secondary knobs that DVFSRC alone doesn't cover.
                for device in &mut self.soft_devices {
                    if let Err(e) = device.apply_intensity(intensity, &self.logger) {
                        self.logger.warn(&format!("Cooling device apply failed: {}", e));
                    }
                }
                self.update_broad_guard(engage_broad_guard, release_broad_guard, intensity);
            }
            ActuatorMode::Soft => {
                // Prefer soft-safe knobs that don't race the vendor thermal
                // stack. Fall back to broad devices (cpuNN etc.) if soft is empty
                // or when the hard silicon safety guard triggers.
                let targets = if self.soft_devices.is_empty() {
                    &mut self.broad_devices
                } else {
                    &mut self.soft_devices
                };
                for device in targets {
                    if let Err(e) = device.apply_intensity(intensity, &self.logger) {
                        self.logger.warn(&format!("Cooling device apply failed: {}", e));
                    }
                }
                if !self.soft_devices.is_empty() {
                    self.update_broad_guard(engage_broad_guard, release_broad_guard, intensity);
                }
            }
        }
    }

    /// Hard safety guard: when vendor thermal HAL is stopped and silicon
    /// approaches critical heat (>=85C or Critical mode), engage broad CPU
    /// cooling devices. Release immediately (bypassing EWMA) once cool (<=80C)
    /// so binary `cpuXX` nodes never stay stuck at `cur_state = 1`.
    fn update_broad_guard(&mut self, engage: bool, release: bool, intensity: f32) {
        if engage {
            let guard_intensity = intensity.max(0.75);
            for device in &mut self.broad_devices {
                if let Err(e) = device.apply_intensity(guard_intensity, &self.logger) {
                    self.logger.warn(&format!("Broad guard cooling failed: {}", e));
                }
            }
            self.broad_guard_active = true;
        } else if self.broad_guard_active && release {
            self.release_broad_devices();
        }
    }

    fn release_broad_devices(&mut self) {
        for device in &mut self.broad_devices {
            if let Err(e) = device.release_immediate() {
                self.logger.warn(&format!("Broad cooling release failed ({}): {}", device.device_type, e));
            }
        }
        self.broad_guard_active = false;
    }

    fn release_all_actuators(&mut self) {
        self.release_broad_devices();
        for device in &mut self.soft_devices {
            if let Err(e) = device.release_immediate() {
                self.logger.warn(&format!("Soft cooling release failed ({}): {}", device.device_type, e));
            }
        }
        if self.dvfsrc_actuator.available {
            if let Err(e) = self.dvfsrc_actuator.apply(0.0, &self.logger) {
                self.logger.warn(&format!("DVFSRC release failed: {}", e));
            }
        }
        self.current_intensity = 0.0;
    }

    fn save_bandit(&self) {
        if let Err(e) = self.policy_manager.bandit.save(&self.data_path) {
            self.logger.error(&format!("Failed to save bandit data: {}", e));
        }
    }

    fn handle_temperature_change(&mut self) {
        if let Ok(raw_temp) = self.read_temperature() {
            let now_ms = get_monotonic_time_ms();

            let dt = now_ms.saturating_sub(self.last_loop_time_ms) as f32 / 1000.0;
            let dt = if !dt.is_finite() || dt < 0.1 {
                1.0
            } else {
                dt.min(PREDICT_DT_MAX_SECS)
            };
            self.last_loop_time_ms = now_ms;

            self.temp_filter.add(raw_temp);
            let temp = self.temp_filter.get_ewma(0.3);

            self.external_context.update(&self.logger);
            let cpu_features = self.cpu_monitor.get_features(&self.logger);
            let is_screen_on = self.external_context.screen_state == ScreenState::On;

            // Fuse CPU/SoC zone temp so we react to raw silicon heat, which
            // lags battery temp by a wide margin on MTK (e.g. ~11C on MT6893).
            // Slew-clamp + EWMA the raw SoC reading first so transient silicon
            // spikes or single-tick sensor glitches cannot whip control_temp,
            // PID output, or predictor training.
            //
            // NOTE units: battery/temp (power_supply) is deci-degrees (310 =
            // 31.0C) matching our control targets (360 = 36.0C), while
            // thermal_zone*/temp is millidegrees (31000 = 31.0C). Normalize
            // the zone reading to deci-degrees before smoothing and blending.
            let (soc_temp_deg10, soc_zone_name) = match self
                .thermal_fusion
                .get_max_cpu_temp_bounded(Some(temp))
            {
                Some((raw_soc_mc, zone_name)) => (
                    smooth_soc_temp(
                        raw_soc_mc / 100,
                        &mut self.last_soc_temp,
                        &mut self.soc_temp_filter,
                    ),
                    Some(zone_name.to_string()),
                ),
                None => {
                    self.last_soc_temp = None;
                    self.soc_temp_filter.values.clear();
                    (temp, None)
                }
            };
            if soc_temp_deg10 >= SOC_TEMP_HARD_GUARD_DEG10 && !self.broad_guard_active {
                if let Some(ref zone) = soc_zone_name {
                    self.logger.warn(&format!(
                        "High SoC temp {:.1}C from zone '{}' (batt {:.1}C)",
                        soc_temp_deg10 as f32 / 10.0,
                        zone,
                        temp as f32 / 10.0
                    ));
                }
            }
            let control_temp = compute_control_temp(temp, soc_temp_deg10);

            let mode_base_target = self.learning_data.determine_target(
                control_temp,
                cpu_features.load_variance,
                is_screen_on,
                &self.logger
            );
            let azenith_profile = self.external_context.azenith_profile;
            let (base_target_temp, profile_gain_mult) = apply_profile_envelope(
                self.learning_data.current_mode,
                mode_base_target,
                azenith_profile
            );

            // Bounded adaptive layer: nudge target/gain/bias weight based on
            // thermal pressure and measured mitigation effectiveness. It
            // never bypasses the PID or the hard target envelope.
            let effectiveness_score = self.effectiveness_tracker.score();
            let adaptive = self.policy_manager.adaptive.update(
                control_temp,
                base_target_temp,
                effectiveness_score
            );
            let adaptive_target_offset = match self.learning_data.current_mode {
                OperationalMode::Idle | OperationalMode::Critical => 0,
                _ => adaptive.target_offset_deg10,
            };
            let adaptive_target = (base_target_temp + adaptive_target_offset)
                .clamp(TARGET_TEMP_IDLE, TARGET_TEMP_SOFT_MAX);

            // Residual contextual bandit: it only nudges the bounded
            // adaptive/PID knobs. Warmup is neutral and critical temperatures
            // trigger the safety shield (conservative arm, no exploration).
            let bandit_decision = self.policy_manager.bandit.decide(
                control_temp,
                adaptive_target,
                adaptive.pressure,
                effectiveness_score,
                is_screen_on,
                self.external_context.power_features.is_charging,
                cpu_features.load_variance
            );
            let bandit_arm = bandit_decision.arm.min(BANDIT_ARM_COUNT - 1);
            let adaptive_target_offset_deg10 = match self.learning_data.current_mode {
                OperationalMode::Idle | OperationalMode::Critical => 0,
                _ => adaptive_target_offset + BANDIT_ARM_TARGET_DELTA[bandit_arm],
            };
            let target_temp = (base_target_temp + adaptive_target_offset_deg10)
                .clamp(TARGET_TEMP_IDLE, TARGET_TEMP_SOFT_MAX);
            let gain_scale = ((adaptive.gain_scale + BANDIT_ARM_GAIN_DELTA[bandit_arm])
                * profile_gain_mult)
                .clamp(ADAPTIVE_GAIN_MIN, ADAPTIVE_GAIN_MAX);
            self.policy_manager.apply_gain_scale(gain_scale);
            let (bandit_arm_pulls, bandit_arm_mean_reward) = self.policy_manager.bandit
                .arm_pulls_and_mean(bandit_decision.context, bandit_arm);

            let throttle_intensity = self.policy_manager.pid.compute(
                control_temp,
                target_temp,
                dt
            );

            // Feed the predictive model with current state and the action held
            // over the elapsed interval, then blend its proactive bias into
            // the throttle so we act before temp climbs.
            let gradient_proxy = self.estimate_temp_gradient();
            let action_intensity = self.current_intensity;
            self.predictive_model.observe(
                now_ms,
                control_temp as f32,
                cpu_features.cpu_load,
                cpu_features.load_variance,
                self.external_context.power_features.is_charging,
                self.external_context.power_features.current_now_abs,
                gradient_proxy,
                action_intensity,
            );

            let predict_bias = self.predictive_model.predictive_bias(PREDICT_BIAS_HORIZON_SECS);
            let predictor_forecast_deg10 = self.predictive_model.predict_future_temp(
                PREDICT_BIAS_HORIZON_SECS
            );
            let predictor_confidence = self.predictive_model.confidence();
            let predictor_trust = self.predictive_model.forecast_trust();
            let predictor_samples = self.predictive_model.samples_trained();
            // Keep the in-memory profile snapshot current so every save path
            // (periodic, clean exit, fatal exit) persists the latest model.
            self.learning_data.predictor = self.predictive_model.snapshot();
            let predict_bias_weight = (adaptive.bias_weight + BANDIT_ARM_BIAS_DELTA[bandit_arm])
                .clamp(ADAPTIVE_BIAS_MIN, ADAPTIVE_BIAS_MAX);
            let blended_raw = throttle_intensity + predict_bias_weight * predict_bias;
            let blended_intensity = if blended_raw.is_finite() {
                blended_raw.clamp(0.0, 1.0)
            } else {
                0.0
            };

            self.apply_intensity(
                blended_intensity,
                control_temp,
                soc_temp_deg10,
                cpu_features.cpu_load
            );
            let _ = self.policy_manager.bandit.observe(
                control_temp,
                blended_intensity,
                action_intensity
            );

            self.learning_data.record_event(
                temp,
                cpu_features.load_variance,
                target_temp,
                blended_intensity
            );

            if let Some(decision_logger) = self.decision_logger.as_mut() {
                let record = DecisionRecord {
                    t_mono_ms: now_ms,
                    t_wall_s: get_wall_time(),
                    raw_temp_deg10: raw_temp,
                    filtered_temp_deg10: temp,
                    soc_temp_deg10,
                    control_temp_deg10: control_temp,
                    base_target_temp_deg10: base_target_temp,
                    adaptive_target_offset_deg10,
                    target_temp_deg10: target_temp,
                    adaptive_gain_scale: gain_scale,
                    adaptive_level: adaptive.level,
                    effectiveness_score: adaptive.effectiveness_score,
                    mode: format!("{:?}", self.learning_data.current_mode),
                    screen_on: is_screen_on,
                    cpu_load: cpu_features.cpu_load,
                    load_variance: cpu_features.load_variance,
                    is_charging: self.external_context.power_features.is_charging,
                    current_now_abs: self.external_context.power_features.current_now_abs,
                    temp_gradient_deg10: gradient_proxy,
                    pid_output: throttle_intensity,
                    predict_bias,
                    predict_bias_weight,
                    predictor_confidence,
                    predictor_trust,
                    predictor_samples,
                    predictor_forecast_deg10,
                    bandit_arm: bandit_arm as u8,
                    bandit_context: bandit_decision.context as u16,
                    bandit_active: bandit_decision.active,
                    bandit_shielded: bandit_decision.shielded,
                    bandit_arm_pulls,
                    bandit_arm_mean_reward,
                    blended_intensity,
                    actuator_mode: match self.actuator_mode {
                        ActuatorMode::Dvfsrc => "dvfsrc".to_string(),
                        ActuatorMode::Soft => "soft".to_string(),
                    },
                    azenith_profile: azenith_profile.as_str().to_string(),
                };
                decision_logger.log(&record);
            }

            self.predict_log_counter += 1;
            if self.predict_log_counter >= PREDICT_STATS_LOG_INTERVAL {
                self.predict_log_counter = 0;
                self.predictive_model.log_stats(&self.logger);
            }

            self.events_since_last_save += 1;
            if
                self.events_since_last_save >= SAVE_INTERVAL_EVENTS ||
                now_ms.saturating_sub(self.last_save_time_ms) >= SAVE_INTERVAL_SECS * 1000
            {
                if let Err(e) = self.learning_data.save() {
                    self.logger.error(&format!("Failed to save AI data: {}", e));
                }
                self.save_bandit();
                self.events_since_last_save = 0;
                self.last_save_time_ms = now_ms;
            }

            if now_ms.saturating_sub(self.last_log_time_ms) >= LOG_RATE_LIMIT_NORMAL_SECS * 1000 {
                self.logger.debug(
                    &format!(
                        "Batt:{}°C SoC:{}°C Ctrl:{}°C | Tgt:{}°C (base:{} off:{:+}) | {:?} L{} G{:.2} B:{} | Var:{:.3} | PID:{:.2} Bias:{:.2}×{:.2} Conf:{:.2} Out:{:.2}",
                        temp / 10,
                        soc_temp_deg10 / 10,
                        control_temp / 10,
                        target_temp / 10,
                        base_target_temp / 10,
                        adaptive_target_offset_deg10,
                        self.learning_data.current_mode,
                        adaptive.level,
                        gain_scale,
                        bandit_decision.arm_name(),
                        cpu_features.load_variance,
                        throttle_intensity,
                        predict_bias,
                        predict_bias_weight,
                        predictor_confidence,
                        blended_intensity
                    )
                );
                self.last_log_time_ms = now_ms;
            }

            self.last_temp = temp;
        } else {
            self.logger.error("Failed to read temperature");
        }
    }

    fn setup_inotify(&self) -> io::Result<Inotify> {
        let inotify = Inotify::init()?;
        inotify.watches().add(&self.battery_temp_path, WatchMask::MODIFY | WatchMask::ATTRIB)?;
        self.logger.info(&format!("Monitoring: {}", self.battery_temp_path));
        Ok(inotify)
    }

    pub fn run(&mut self, term_flag: Arc<AtomicBool>) -> io::Result<()> {
        let mut mode = if Path::new(&self.battery_temp_path).exists() {
            RunMode::Inotify
        } else {
            RunMode::Poll
        };

        let mut inotify: Option<Inotify> = None;
        if let RunMode::Inotify = mode {
            inotify = Some(self.setup_inotify()?);
        }

        let mut buffer = [0u8; 4096];
        let poll_delay = Duration::from_secs(3);

        self.handle_temperature_change();

        loop {
            if term_flag.load(Ordering::Relaxed) {
                self.release_all_actuators();
                self.save_bandit();
                return Ok(());
            }

            match mode {
                RunMode::Inotify => {
                    let inotify_ref = inotify.as_mut().unwrap();
                    let fd = inotify_ref.as_raw_fd();
                    let borrowed_fd = unsafe { BorrowedFd::borrow_raw(fd) };
                    let poll_fd = PollFd::new(borrowed_fd, PollFlags::POLLIN);

                    match poll(&mut [poll_fd], PollTimeout::from(1000u16)) {
                        Ok(0) => {
                            self.handle_temperature_change();
                            continue;
                        }
                        Ok(n) if n > 0 => {
                            if let Ok(events) = inotify_ref.read_events(&mut buffer) {
                                if events.count() > 0 {
                                    self.handle_temperature_change();
                                }
                            }
                        }
                        Err(_) => {
                            mode = RunMode::Poll;
                            inotify = None;
                        }
                        _ => {}
                    }
                }
                RunMode::Poll => {
                    self.handle_temperature_change();
                    std::thread::sleep(poll_delay);

                    if Path::new(&self.battery_temp_path).exists() {
                        if let Ok(new_inotify) = self.setup_inotify() {
                            inotify = Some(new_inotify);
                            mode = RunMode::Inotify;
                        }
                    }
                }
            }
        }
    }
}

/// Map raw SoC silicon temperature onto the battery-equivalent control scale
/// (`soc - SOC_TEMP_OFFSET_DEG10`) and take `max(batt, soc_equiv)`.
/// Keeps normal silicon load (55..74C) from tripping battery-scale Critical
/// (48C) while escalating to Critical once SoC reaches >= 83C.
fn compute_control_temp(batt_temp_deg10: i32, soc_temp_deg10: i32) -> i32 {
    let soc_equiv = soc_temp_deg10.saturating_sub(SOC_TEMP_OFFSET_DEG10);
    batt_temp_deg10.max(soc_equiv)
}

/// Apply AZenith profile thermal envelope (target offset + PID gain scale).
/// Idle and Critical modes bypass profile shifts so safety ceilings stay fixed.
fn apply_profile_envelope(
    mode: OperationalMode,
    mode_base_target: i32,
    profile: AZenithProfile,
) -> (i32, f32) {
    match mode {
        OperationalMode::Idle | OperationalMode::Critical => (mode_base_target, 1.0),
        OperationalMode::Sustained | OperationalMode::Boost => (
            (mode_base_target + profile.target_offset_deg10())
                .clamp(TARGET_TEMP_IDLE, TARGET_TEMP_SOFT_MAX),
            profile.gain_multiplier(),
        ),
    }
}

/// Slew-clamp + EWMA filter for raw CPU/SoC thermal zone readings (deci-C) so
/// transient silicon spikes or single-tick sensor glitches do not destabilize
/// control_temp, PID output, or predictor training.
fn smooth_soc_temp(
    raw_soc_deg10: i32,
    last_soc: &mut Option<i32>,
    filter: &mut TemperatureFilter,
) -> i32 {
    let clamped = match *last_soc {
        Some(prev) => raw_soc_deg10.clamp(
            prev.saturating_sub(SOC_TEMP_MAX_STEP_DEG10),
            prev.saturating_add(SOC_TEMP_MAX_STEP_DEG10),
        ),
        None => raw_soc_deg10,
    };
    filter.add(clamped);
    let smoothed = filter.get_ewma(SMOOTHING_ALPHA);
    *last_soc = Some(smoothed);
    smoothed
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn smooth_soc_temp_dampens_single_tick_glitches() {
        let mut filter = TemperatureFilter::new(5);
        let mut last = None;

        let t0 = smooth_soc_temp(400, &mut last, &mut filter);
        assert_eq!(t0, 400);

        // Single-tick +36C spike (e.g. 40.0C -> 76.0C) is slew-clamped (+10C)
        // and EWMA-smoothed rather than jumping straight to 76.0C.
        let t1 = smooth_soc_temp(760, &mut last, &mut filter);
        assert!(t1 > 400 && t1 <= 440, "unexpected t1={}", t1);

        // Single-tick downward glitch (e.g. -> 26.0C) is similarly damped.
        let t2 = smooth_soc_temp(260, &mut last, &mut filter);
        assert!(t2 >= 360 && t2 <= 430, "unexpected t2={}", t2);
    }

    #[test]
    fn profile_envelope_shifts_sustained_and_boost_but_keeps_safety_modes_fixed() {
        assert_eq!(
            apply_profile_envelope(OperationalMode::Sustained, TARGET_TEMP_SUSTAINED, AZenithProfile::Performance),
            (415, PROFILE_PERF_GAIN_MULTIPLIER)
        );
        assert_eq!(
            apply_profile_envelope(OperationalMode::Boost, TARGET_TEMP_BOOST, AZenithProfile::Performance),
            (455, PROFILE_PERF_GAIN_MULTIPLIER)
        );
        // Combined Performance + adaptive (+10) + bandit (+5) clamps at TARGET_TEMP_SOFT_MAX (465),
        // keeping at least 1.5C safety headroom below Critical (480).
        let (boost_base, _) = apply_profile_envelope(
            OperationalMode::Boost,
            TARGET_TEMP_BOOST,
            AZenithProfile::Performance
        );
        let max_combined = (boost_base + 10 + 5).clamp(TARGET_TEMP_IDLE, TARGET_TEMP_SOFT_MAX);
        assert_eq!(max_combined, TARGET_TEMP_SOFT_MAX);
        assert!(TARGET_TEMP_CRITICAL - max_combined >= 15);
        assert_eq!(
            apply_profile_envelope(OperationalMode::Sustained, TARGET_TEMP_SUSTAINED, AZenithProfile::Eco),
            (380, PROFILE_ECO_GAIN_MULTIPLIER)
        );
        assert_eq!(
            apply_profile_envelope(OperationalMode::Sustained, TARGET_TEMP_SUSTAINED, AZenithProfile::Balanced),
            (TARGET_TEMP_SUSTAINED, 1.0)
        );
        // Idle and Critical never shift regardless of profile.
        assert_eq!(
            apply_profile_envelope(OperationalMode::Critical, TARGET_TEMP_IDLE, AZenithProfile::Performance),
            (TARGET_TEMP_IDLE, 1.0)
        );
        assert_eq!(
            apply_profile_envelope(OperationalMode::Idle, TARGET_TEMP_IDLE, AZenithProfile::Performance),
            (TARGET_TEMP_IDLE, 1.0)
        );
    }

    #[test]
    fn compute_control_temp_keeps_normal_soc_on_battery_scale_and_guards_hot_soc() {
        // Normal gaming SoC 68.0C with Battery 38.0C -> soc_equiv 33.0C < 38.0C -> Battery leads.
        assert_eq!(compute_control_temp(380, 680), 380);
        // Warm SoC 76.0C with Battery 39.0C -> soc_equiv 41.0C leads smoothly (Sustained).
        assert_eq!(compute_control_temp(390, 760), 410);
        // Hot SoC 83.0C with cool Battery 38.0C -> soc_equiv 48.0C trips Critical immediately.
        assert_eq!(compute_control_temp(380, 830), TARGET_TEMP_CRITICAL);
        // Very hot SoC 94.8C with Battery 44.0C -> 59.8C (still Critical, not diluted).
        assert_eq!(compute_control_temp(440, 948), 598);
    }
}
