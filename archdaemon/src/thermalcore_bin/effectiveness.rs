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

// ============================================================================
// MITIGATION EFFECTIVENESS TRACKER
// ============================================================================

pub struct MitigationMetrics {
    pub start_temp: i32,
    pub start_cpu_load: f32,
    pub intensity: f32,
}

pub struct EffectivenessTracker {
    pub current_mitigation: Option<MitigationMetrics>,
    pub history: VecDeque<(f32, f32)>, // (thermal_gain, perf_loss)
}

impl EffectivenessTracker {
    pub fn new() -> Self {
        EffectivenessTracker {
            current_mitigation: None,
            history: VecDeque::with_capacity(20),
        }
    }

    pub fn start_mitigation(&mut self, intensity: f32, temp: i32, cpu_load: f32) {
        if intensity.is_finite() && cpu_load.is_finite() && intensity > 0.05 {
            self.current_mitigation = Some(MitigationMetrics {
                start_temp: temp,
                start_cpu_load: cpu_load,
                intensity: intensity.clamp(0.0, 1.0),
            });
        }
    }

    pub fn end_mitigation(&mut self, end_temp: i32, end_cpu_load: f32, logger: &Logger) {
        if !end_cpu_load.is_finite() {
            return;
        }
        if let Some(metrics) = self.current_mitigation.take() {
            let thermal_gain =
                ((metrics.start_temp as f32) - (end_temp as f32)) / 10.0;
            let perf_loss = (metrics.start_cpu_load - end_cpu_load).abs();
            if !thermal_gain.is_finite() || !perf_loss.is_finite() {
                return;
            }

            if self.history.len() >= 20 {
                self.history.pop_front();
            }
            self.history.push_back((thermal_gain, perf_loss));

            if thermal_gain > 1.0 {
                logger.debug(
                    &format!(
                        "Mitigation (Int: {:.2}) ended: ΔT={:.1}°C, ΔCPU={:.2}",
                        metrics.intensity,
                        thermal_gain,
                        perf_loss
                    )
                );
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::ffi::CString;

    fn silent_logger() -> Logger {
        Logger {
            tag: CString::new("test").unwrap(),
            debug_enabled: false,
        }
    }

    #[test]
    fn records_finite_mitigation_pair() {
        let mut tracker = EffectivenessTracker::new();
        let logger = silent_logger();
        tracker.start_mitigation(0.5, 420, 0.8);
        tracker.end_mitigation(380, 0.5, &logger);
        assert_eq!(tracker.history.len(), 1);
        let (gain, loss) = tracker.history.back().copied().unwrap();
        assert!((gain - 4.0).abs() < 1e-5);
        assert!((loss - 0.3).abs() < 1e-5);
        assert!(tracker.current_mitigation.is_none());
    }

    #[test]
    fn ignores_non_finite_inputs() {
        let mut tracker = EffectivenessTracker::new();
        let logger = silent_logger();
        tracker.start_mitigation(f32::NAN, 420, 0.8);
        assert!(tracker.current_mitigation.is_none());
        tracker.start_mitigation(0.5, 420, 0.8);
        tracker.end_mitigation(400, f32::INFINITY, &logger);
        assert!(tracker.history.is_empty());
        tracker.end_mitigation(400, 0.4, &logger);
        assert_eq!(tracker.history.len(), 1);
    }

    #[test]
    fn history_is_bounded_to_twenty_entries() {
        let mut tracker = EffectivenessTracker::new();
        let logger = silent_logger();
        for _ in 0..25 {
            tracker.start_mitigation(0.5, 420, 0.8);
            tracker.end_mitigation(400, 0.4, &logger);
        }
        assert_eq!(tracker.history.len(), 20);
    }
}
