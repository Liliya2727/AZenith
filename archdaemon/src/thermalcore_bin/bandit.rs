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
use std::path::Path;
use serde::{ Deserialize, Serialize };
use postcard::{ from_bytes, to_allocvec };

use super::constants::*;

// ============================================================================
// BOUNDED RESIDUAL CONTEXTUAL BANDIT
// ============================================================================
//
// Discretized-context UCB1 over three residual arms. It never chooses the
// throttle directly: the monitor maps the arm to tiny deltas around the
// already-bounded adaptive policy. Safety shield forces the conservative arm
// during critical temperatures, and the bandit only starts exploring after a
// warmup of neutral outcomes.

pub const BANDIT_ARM_NAMES: [&str; BANDIT_ARM_COUNT] = [
    "Conservative",
    "Neutral",
    "Assertive",
];

const TEMP_BUCKETS: usize = 3;
const PRESSURE_BUCKETS: usize = 2;
const EFFECTIVENESS_BUCKETS: usize = 3;
const SCREEN_BUCKETS: usize = 2;
const CHARGING_BUCKETS: usize = 2;
const VARIANCE_BUCKETS: usize = 2;
const CONTEXT_BUCKETS: usize =
    TEMP_BUCKETS
    * PRESSURE_BUCKETS
    * EFFECTIVENESS_BUCKETS
    * SCREEN_BUCKETS
    * CHARGING_BUCKETS
    * VARIANCE_BUCKETS;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct BanditDecision {
    pub arm: usize,
    pub context: usize,
    pub active: bool,
    pub shielded: bool,
}

impl BanditDecision {
    pub fn arm_name(&self) -> &'static str {
        BANDIT_ARM_NAMES.get(self.arm).copied().unwrap_or("Unknown")
    }
}

#[derive(Clone, Copy, Debug, Default, Serialize, Deserialize, PartialEq)]
struct ArmStats {
    pulls: u32,
    mean_reward: f32,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
struct BanditSnapshot {
    schema_version: u16,
    total_updates: u64,
    stats: Vec<ArmStats>,
}

impl Default for BanditSnapshot {
    fn default() -> Self {
        BanditSnapshot {
            schema_version: BANDIT_SCHEMA_VERSION,
            total_updates: 0,
            stats: vec![ArmStats::default(); CONTEXT_BUCKETS * BANDIT_ARM_COUNT],
        }
    }
}

impl BanditSnapshot {
    fn sanitized(&self) -> Option<Self> {
        if self.schema_version != BANDIT_SCHEMA_VERSION
            || self.stats.len() != CONTEXT_BUCKETS * BANDIT_ARM_COUNT
        {
            return None;
        }
        let mut stats = Vec::with_capacity(self.stats.len());
        for s in &self.stats {
            if !s.mean_reward.is_finite() {
                return None;
            }
            stats.push(ArmStats {
                pulls: s.pulls.min(10_000_000),
                mean_reward: s.mean_reward.clamp(0.0, 1.0),
            });
        }
        let pulls: u64 = stats.iter().map(|s| s.pulls as u64).sum();
        Some(BanditSnapshot {
            schema_version: BANDIT_SCHEMA_VERSION,
            // Each completed reward window contributes exactly one pull.
            total_updates: pulls.min(self.total_updates),
            stats,
        })
    }
}

struct PendingOutcome {
    context: usize,
    arm: usize,
    target_temp: i32,
    ticks: u32,
    reward_sum: f32,
}

pub struct ContextualBandit {
    stats: Vec<ArmStats>,
    total_updates: u64,
    pending: Option<PendingOutcome>,
}

impl Default for ContextualBandit {
    fn default() -> Self {
        Self::new()
    }
}

impl ContextualBandit {
    pub fn new() -> Self {
        ContextualBandit {
            stats: vec![ArmStats::default(); CONTEXT_BUCKETS * BANDIT_ARM_COUNT],
            total_updates: 0,
            pending: None,
        }
    }

    pub fn total_updates(&self) -> u64 {
        self.total_updates
    }

    pub fn arm_pulls_and_mean(&self, context: usize, arm: usize) -> (u32, f32) {
        if context >= CONTEXT_BUCKETS || arm >= BANDIT_ARM_COUNT {
            return (0, 0.0);
        }
        let s = self.stats[context * BANDIT_ARM_COUNT + arm];
        (s.pulls, s.mean_reward)
    }

    fn context_bucket(
        &self,
        control_temp: i32,
        reference_target: i32,
        pressure: f32,
        effectiveness: Option<f32>,
        screen_on: bool,
        charging: f32,
        load_variance: f32,
    ) -> usize {
        let margin = control_temp.saturating_sub(reference_target);
        let temp_bucket = if margin <= 0 {
            0
        } else if margin <= 30 {
            1
        } else {
            2
        };
        let pressure = if pressure.is_finite() {
            pressure.clamp(0.0, 1.0)
        } else {
            0.0
        };
        let pressure_bucket = if pressure >= ADAPTIVE_PRESSURE_MID { 1 } else { 0 };
        let effectiveness = effectiveness.filter(|v| v.is_finite()).unwrap_or(0.5).clamp(0.0, 1.0);
        let effectiveness_bucket = if effectiveness < 0.4 {
            0
        } else if effectiveness < 0.65 {
            1
        } else {
            2
        };
        let screen_bucket = if screen_on { 1 } else { 0 };
        let charging_bucket = if charging.is_finite() && charging > 0.5 { 1 } else { 0 };
        let variance_bucket = if load_variance.is_finite() && load_variance > VAR_HIGH_THRESHOLD {
            1
        } else {
            0
        };

        let mut index = temp_bucket;
        index = index * PRESSURE_BUCKETS + pressure_bucket;
        index = index * EFFECTIVENESS_BUCKETS + effectiveness_bucket;
        index = index * SCREEN_BUCKETS + screen_bucket;
        index = index * CHARGING_BUCKETS + charging_bucket;
        index = index * VARIANCE_BUCKETS + variance_bucket;
        index.min(CONTEXT_BUCKETS - 1)
    }

    fn select_ucb(&self, context: usize) -> usize {
        let base = context * BANDIT_ARM_COUNT;
        let context_pulls: u64 = self.stats[base..base + BANDIT_ARM_COUNT]
            .iter()
            .map(|s| s.pulls as u64)
            .sum();
        let log_term = ((context_pulls as f32) + 1.0).ln();
        let mut best_arm = 1;
        let mut best_score = f32::NEG_INFINITY;
        for arm in 0..BANDIT_ARM_COUNT {
            let s = self.stats[base + arm];
            let score = if s.pulls == 0 {
                // Untried arms get priority; lower index wins ties.
                1_000_000.0 - arm as f32
            } else {
                let bonus = BANDIT_UCB_EXPLORATION
                    * ((2.0 * log_term / s.pulls as f32).max(0.0)).sqrt();
                s.mean_reward + bonus
            };
            if score.is_finite() && score > best_score {
                best_score = score;
                best_arm = arm;
            }
        }
        best_arm.min(BANDIT_ARM_COUNT - 1)
    }

    pub fn decide(
        &mut self,
        control_temp: i32,
        reference_target: i32,
        pressure: f32,
        effectiveness: Option<f32>,
        screen_on: bool,
        charging: f32,
        load_variance: f32,
    ) -> BanditDecision {
        let context = self.context_bucket(
            control_temp,
            reference_target,
            pressure,
            effectiveness,
            screen_on,
            charging,
            load_variance,
        );
        // Shield: never explore while critically hot or with an implausible
        // reading. Cancel any partial attribution window.
        let shielded = control_temp >= TARGET_TEMP_CRITICAL || control_temp <= 0;
        if shielded {
            self.pending = None;
            return BanditDecision {
                arm: 0,
                context,
                active: self.total_updates >= BANDIT_MIN_OUTCOMES,
                shielded: true,
            };
        }

        if let Some(pending) = &self.pending {
            return BanditDecision {
                arm: pending.arm,
                context: pending.context,
                active: self.total_updates >= BANDIT_MIN_OUTCOMES,
                shielded: false,
            };
        }

        let active = self.total_updates >= BANDIT_MIN_OUTCOMES;
        let arm = if active { self.select_ucb(context) } else { 1 };
        self.pending = Some(PendingOutcome {
            context,
            arm,
            target_temp: reference_target,
            ticks: 0,
            reward_sum: 0.0,
        });
        BanditDecision {
            arm,
            context,
            active,
            shielded: false,
        }
    }

    /// Feed one tick of the outcome window. Returns the completed window mean
    /// reward when an arm update is committed.
    pub fn observe(
        &mut self,
        control_temp: i32,
        intensity: f32,
        previous_intensity: f32,
    ) -> Option<f32> {
        let intensity = if intensity.is_finite() {
            intensity.clamp(0.0, 1.0)
        } else {
            0.0
        };
        let previous = if previous_intensity.is_finite() {
            previous_intensity.clamp(0.0, 1.0)
        } else {
            0.0
        };
        let pending = self.pending.as_mut()?;
        let over_target = ((control_temp - pending.target_temp).max(0) as f32) / 10.0;
        let safety = 1.0 / (1.0 + over_target);
        let perf = (1.0 - BANDIT_PERF_WEIGHT * intensity).clamp(0.0, 1.0);
        let stability = if (intensity - previous).abs() > BANDIT_OSC_THRESHOLD {
            1.0 - BANDIT_OSC_PENALTY
        } else {
            1.0
        };
        let critical_factor = if control_temp >= TARGET_TEMP_CRITICAL { 0.25 } else { 1.0 };
        let reward = ((0.5 * safety + 0.3 * perf + 0.2 * stability) * critical_factor)
            .clamp(0.0, 1.0);
        pending.reward_sum += reward;
        pending.ticks = pending.ticks.saturating_add(1);

        if pending.ticks < BANDIT_REWARD_WINDOW_TICKS {
            return None;
        }
        let finished = self.pending.take()?;
        let mean = (finished.reward_sum / finished.ticks.max(1) as f32).clamp(0.0, 1.0);
        if !mean.is_finite() {
            return None;
        }
        let index = finished.context * BANDIT_ARM_COUNT + finished.arm;
        let s = &mut self.stats[index];
        let old_pulls = s.pulls as f32;
        s.mean_reward = if s.pulls == 0 || !s.mean_reward.is_finite() {
            mean
        } else {
            (s.mean_reward * old_pulls + mean) / (old_pulls + 1.0)
        };
        if !s.mean_reward.is_finite() {
            s.mean_reward = mean;
        }
        s.mean_reward = s.mean_reward.clamp(0.0, 1.0);
        s.pulls = s.pulls.saturating_add(1);
        self.total_updates = self.total_updates.saturating_add(1);
        Some(mean)
    }

    /// Replace the current statistics with an offline prior. Each tuple is
    /// `(context, arm, window_mean_reward)`; invalid entries are ignored.
    /// Returns the number of valid windows applied.
    pub fn replace_from_samples(&mut self, samples: &[(usize, usize, f32)]) -> usize {
        let mut sums = vec![(0u64, 0f64); CONTEXT_BUCKETS * BANDIT_ARM_COUNT];
        let mut applied = 0usize;
        for &(context, arm, reward) in samples {
            if context >= CONTEXT_BUCKETS
                || arm >= BANDIT_ARM_COUNT
                || !reward.is_finite()
            {
                continue;
            }
            let reward = reward.clamp(0.0, 1.0);
            let slot = &mut sums[context * BANDIT_ARM_COUNT + arm];
            slot.0 = slot.0.saturating_add(1);
            slot.1 += reward as f64;
            applied = applied.saturating_add(1);
        }
        self.stats = vec![ArmStats::default(); CONTEXT_BUCKETS * BANDIT_ARM_COUNT];
        self.total_updates = 0;
        for (index, (count, sum)) in sums.into_iter().enumerate() {
            if count == 0 {
                continue;
            }
            let pulls = count.min(u32::MAX as u64) as u32;
            self.stats[index] = ArmStats {
                pulls,
                mean_reward: ((sum / count as f64) as f32).clamp(0.0, 1.0),
            };
            self.total_updates = self.total_updates.saturating_add(pulls as u64);
        }
        self.pending = None;
        applied
    }

    fn snapshot(&self) -> BanditSnapshot {
        BanditSnapshot {
            schema_version: BANDIT_SCHEMA_VERSION,
            total_updates: self.total_updates,
            stats: self.stats.clone(),
        }
    }

    fn restore(&mut self, snapshot: &BanditSnapshot) -> bool {
        let Some(clean) = snapshot.sanitized() else {
            return false;
        };
        self.stats = clean.stats;
        self.total_updates = clean.total_updates;
        self.pending = None;
        true
    }

    pub fn load(base_path: &Path) -> (Self, bool) {
        let path = base_path.join(BANDIT_DATA_FILENAME);
        if let Ok(mut file) = File::open(path) {
            let mut bytes = Vec::new();
            if file.read_to_end(&mut bytes).is_ok() {
                if let Ok(snapshot) = from_bytes::<BanditSnapshot>(&bytes) {
                    let mut bandit = Self::new();
                    if bandit.restore(&snapshot) {
                        return (bandit, true);
                    }
                }
            }
        }
        (Self::new(), false)
    }

    pub fn save(&self, base_path: &Path) -> io::Result<()> {
        self.save_to_path(&base_path.join(BANDIT_DATA_FILENAME))
    }

    /// Atomically write the policy to an explicit file path.
    pub fn save_to_path(&self, path: &Path) -> io::Result<()> {
        if let Some(parent) = path.parent() {
            if !parent.as_os_str().is_empty() {
                fs::create_dir_all(parent)?;
            }
        }
        let bytes = to_allocvec(&self.snapshot()).map_err(|e| {
            io::Error::new(io::ErrorKind::Other, e.to_string())
        })?;
        let tmp = path.with_extension("dat.tmp");
        fs::write(&tmp, &bytes)?;
        fs::rename(&tmp, path)?;
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn complete_window(bandit: &mut ContextualBandit, temp: i32, intensity: f32) {
        bandit.decide(temp, 400.0 as i32, 0.2, Some(0.5), true, 0.0, 0.05);
        for _ in 0..BANDIT_REWARD_WINDOW_TICKS {
            bandit.observe(temp, intensity, intensity);
        }
    }

    #[test]
    fn context_bucket_is_bounded_and_stable() {
        let bandit = ContextualBandit::new();
        let a = bandit.context_bucket(380, 400, 0.0, Some(0.5), true, 0.0, 0.01);
        let b = bandit.context_bucket(380, 400, 0.0, Some(0.5), true, 0.0, 0.01);
        assert_eq!(a, b);
        assert!(a < CONTEXT_BUCKETS);
        let hot = bandit.context_bucket(520, 400, 1.0, Some(0.1), false, 1.0, 0.9);
        assert!(hot < CONTEXT_BUCKETS);
    }

    #[test]
    fn warmup_is_neutral_then_ucb_explores() {
        let mut bandit = ContextualBandit::new();
        for _ in 0..BANDIT_MIN_OUTCOMES {
            let decision = bandit.decide(380, 400, 0.1, Some(0.5), true, 0.0, 0.01);
            assert_eq!(decision.arm, 1);
            assert!(!decision.active);
            for _ in 0..BANDIT_REWARD_WINDOW_TICKS {
                bandit.observe(380, 0.2, 0.2);
            }
        }
        assert_eq!(bandit.total_updates(), BANDIT_MIN_OUTCOMES);
        let decision = bandit.decide(380, 400, 0.1, Some(0.5), true, 0.0, 0.01);
        assert!(decision.active);
        assert!(decision.arm < BANDIT_ARM_COUNT);
        assert_eq!(
            bandit.arm_pulls_and_mean(decision.context, 1).0,
            BANDIT_MIN_OUTCOMES as u32
        );
    }

    #[test]
    fn shield_forces_conservative_and_cancels_pending() {
        let mut bandit = ContextualBandit::new();
        let normal = bandit.decide(380, 400, 0.1, Some(0.5), true, 0.0, 0.01);
        assert!(!normal.shielded);
        let hot = bandit.decide(TARGET_TEMP_CRITICAL, 400, 0.9, Some(0.2), true, 0.0, 0.01);
        assert!(hot.shielded);
        assert_eq!(hot.arm, 0);
        assert_eq!(bandit.observe(TARGET_TEMP_CRITICAL, 1.0, 0.5), None);
        assert_eq!(bandit.total_updates(), 0);
    }

    #[test]
    fn snapshot_roundtrip_and_invalid_rejection() {
        let mut bandit = ContextualBandit::new();
        complete_window(&mut bandit, 390, 0.3);
        complete_window(&mut bandit, 420, 0.6);
        let snapshot = bandit.snapshot();
        let mut restored = ContextualBandit::new();
        assert!(restored.restore(&snapshot));
        assert_eq!(restored.total_updates(), bandit.total_updates());
        assert_eq!(restored.arm_pulls_and_mean(0, 1), bandit.arm_pulls_and_mean(0, 1));

        let mut bad_schema = snapshot.clone();
        bad_schema.schema_version = BANDIT_SCHEMA_VERSION + 1;
        assert!(!ContextualBandit::new().restore(&bad_schema));

        let mut bad_len = snapshot.clone();
        bad_len.stats.pop();
        assert!(!ContextualBandit::new().restore(&bad_len));

        let mut bad_mean = snapshot;
        bad_mean.stats[0].mean_reward = f32::NAN;
        assert!(!ContextualBandit::new().restore(&bad_mean));
    }

    #[test]
    fn replace_from_samples_aggregates_and_rejects_invalid() {
        let mut bandit = ContextualBandit::new();
        let applied = bandit.replace_from_samples(&[
            (2, 1, 0.5),
            (2, 1, 0.7),
            (1, 0, 0.2),
            (999, 0, 0.5),
            (0, 9, 0.5),
            (0, 0, f32::NAN),
        ]);
        assert_eq!(applied, 3);
        assert_eq!(bandit.total_updates(), 3);
        let (pulls, mean) = bandit.arm_pulls_and_mean(2, 1);
        assert_eq!(pulls, 2);
        assert!((mean - 0.6).abs() < 1e-5);
    }

    #[test]
    fn save_to_explicit_path_roundtrips() {
        let dir = std::env::temp_dir().join(
            format!("azenith-bandit-path-{}-{}", std::process::id(), std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_nanos())
                .unwrap_or(0))
        );
        let mut bandit = ContextualBandit::new();
        complete_window(&mut bandit, 390, 0.3);
        let path = dir.join(BANDIT_DATA_FILENAME);
        bandit.save_to_path(&path).unwrap();
        assert!(path.exists());
        let (loaded, ok) = ContextualBandit::load(&dir);
        assert!(ok);
        assert_eq!(loaded.total_updates(), bandit.total_updates());
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn save_and_load_roundtrip() {
        let dir = std::env::temp_dir().join(
            format!("azenith-bandit-{}-{}", std::process::id(), std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_nanos())
                .unwrap_or(0))
        );
        let mut bandit = ContextualBandit::new();
        complete_window(&mut bandit, 390, 0.3);
        bandit.save(&dir).unwrap();
        let (loaded, ok) = ContextualBandit::load(&dir);
        assert!(ok);
        assert_eq!(loaded.total_updates(), bandit.total_updates());
        let _ = fs::remove_dir_all(&dir);
    }
}
