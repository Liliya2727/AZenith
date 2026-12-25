// Copyright (C) 2026-2027 Zexshia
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


use crate::core::BypassNode;
use crate::fileops;

use super::*;
use super::battery::BATTERY_CURRENT_PATHS;
use super::guard::{install_test_signal_handlers, sleep_interruptible};

// ---------------------------------------------------------------------------
// Node testing (shared by -cbc and -tb)
// ---------------------------------------------------------------------------

/// Seconds the node is held in its ON state before it is restored.
pub const TEST_DURATION_SECS: u32 = 10;
const TEST_SAMPLE_MS: u64 = 500;
/// Seconds ignored after switching the node ON: the charger needs a moment to
/// renegotiate, and the first samples are the noisiest.
const TEST_SETTLE_SECS: u32 = 2;
const RECOVERY_MAX_SECS: u32 = 5;
const RECOVERY_SAMPLE_MS: u64 = 250;

/// Battery current below this counts as "not charging".
const LOW_CURRENT_MA: i32 = 50;
/// How many consecutive low samples prove a drop. One sample can be a charger
/// pulse or a rounding artefact; a real bypass holds for every sample.
const LOW_WINDOW_SAMPLES: usize = 3;
/// A test is meaningless when the battery already draws less than this.
pub(super) const MIN_TESTABLE_CURRENT_MA: i32 = 100;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum NodeVerdict {
    Pass,
    Aborted,
    WriteFailed,
    UnreadableCurrent,
    CurrentNotDropped { ma: i32 },
    NodeReverted { ma: i32 },
    BatteryDischarging { ma: i32 },
    InputCurrentLost { battery_ma: i32, input_ma: i32 },
    RestoreFailed { ma: i32 },
    NoRecovery { ma: i32 },
    NoBaseline { ma: i32 },
}

impl NodeVerdict {
    pub fn describe(self) -> String {
        match self {
            NodeVerdict::Pass => "bypass verified".to_string(),
            NodeVerdict::Aborted => "aborted by signal, node restored".to_string(),
            NodeVerdict::WriteFailed => "could not write to node".to_string(),
            NodeVerdict::UnreadableCurrent => "battery current unreadable".to_string(),
            NodeVerdict::CurrentNotDropped { ma } => format!("current did not drop ({ma} mA)"),
            NodeVerdict::NodeReverted { ma } => format!(
                "node was reset to its OFF value while testing ({ma} mA): the charger HAL or kernel overrides it"
            ),
            NodeVerdict::BatteryDischarging { ma } => format!(
                "battery is discharging during the test ({ma} mA): charging was killed, not bypassed"
            ),
            NodeVerdict::InputCurrentLost { battery_ma, input_ma } => format!(
                "charger input collapsed too ({input_ma} mA in, {battery_ma} mA to battery): charging was killed, not bypassed"
            ),
            NodeVerdict::RestoreFailed { ma } => format!(
                "restore write failed while current was {ma} mA: node may still be latched, reboot if charging does not resume"
            ),
            NodeVerdict::NoRecovery { ma } => format!(
                "current did not recover after restore ({ma} mA): node may still be latched"
            ),
            NodeVerdict::NoBaseline { ma } => format!(
                "battery was already at {ma} mA before the test: nothing to measure, node left untouched"
            ),
        }
    }
}

#[derive(Debug, Clone)]
pub struct NodeTestOutcome {
    pub verdict: NodeVerdict,
    pub baseline_ma: i32,
    pub battery_ma: i32,
    pub input_ma: Option<i32>,
    pub samples: usize,
    /// Samples below `LOW_CURRENT_MA` after the settling window.
    pub steady_low: usize,
    /// Samples taken after the settling window.
    pub settled_samples: usize,
    /// Battery current measured after the restore (0 when never measured).
    pub recovered_ma: i32,
}

impl NodeTestOutcome {
    fn none(verdict: NodeVerdict, baseline_ma: i32, battery_ma: i32) -> Self {
        Self {
            verdict,
            baseline_ma,
            battery_ma,
            input_ma: None,
            samples: 0,
            steady_low: 0,
            settled_samples: 0,
            recovered_ma: 0,
        }
    }
}

/// Rank a passing node with what the test actually measured.
///
/// There is no static list of "real bypass" paths that holds across ROMs, so
/// the order is derived from the run itself: how much of the observation window
/// stayed at zero current (steadiness) and how much of the charge rate came back
/// afterwards (clean restore). A node that only pulses the current down scores
/// lower than one that holds it at zero, and a clean restore breaks ties.
pub(super) fn node_quality(outcome: &NodeTestOutcome) -> (i32, i32) {
    let steady = if outcome.settled_samples == 0 {
        0
    } else {
        (outcome.steady_low * 100 / outcome.settled_samples) as i32
    };
    let restored = if outcome.baseline_ma > 0 {
        outcome.recovered_ma * 100 / outcome.baseline_ma
    } else {
        0
    };
    (steady, restored)
}

pub(super) fn median_ma(values: &mut [i32]) -> i32 {
    values.sort_unstable();
    values[values.len() / 2]
}

/// Longest run of consecutive samples below `LOW_CURRENT_MA`, skipping the
/// settling window. A real bypass holds low for every sample; a charge pulse
/// only produces isolated zeros.
pub(super) fn longest_low_run(samples: &[i32], skip: usize) -> usize {
    let mut best = 0;
    let mut run = 0;
    for &v in samples.iter().skip(skip) {
        if v < LOW_CURRENT_MA {
            run += 1;
            best = best.max(run);
        } else {
            run = 0;
        }
    }
    best
}

pub(super) fn value_or_unknown(v: Option<i32>) -> String {
    v.map(|ma| ma.to_string()).unwrap_or_else(|| "?".to_string())
}

/// Current value of the node itself, `?` when the node is write-only.
pub(super) fn node_value(node: &BypassNode) -> String {
    fileops::read_first_line(node.path)
        .map(|v| v.trim().to_string())
        .filter(|v| !v.is_empty())
        .unwrap_or_else(|| "?".to_string())
}

/// True when the node is readable and has fallen back to its OFF value while
/// the test was running, i.e. something else (charger HAL, kernel, another
/// app) reverted our write.
pub(super) fn node_fell_back(node: &BypassNode) -> bool {
    match fileops::read_first_line(node.path) {
        Some(v) => {
            let v = v.trim();
            v == node.off_val.trim() && v != node.on_val.trim()
        }
        None => false,
    }
}

/// Pre-flight shared by every node test.
///
/// Refuses to test when a result cannot mean anything: no charger, unreadable
/// current, or a battery that already draws almost nothing (full, or a charge
/// switch left latched by an earlier run).
pub fn test_preflight() -> Result<i32, String> {
    if !is_plugged() {
        return Err("charger not detected, plug in first".to_string());
    }
    let baseline = read_current_ma_checked()
        .ok_or_else(|| "cannot read battery current".to_string())?;
    if baseline < MIN_TESTABLE_CURRENT_MA {
        return Err(format!(
            "battery current is only {baseline} mA while plugged in: battery is full, or a charge switch is already latched. Restore the node first (or reboot) before testing"
        ));
    }
    Ok(baseline)
}

/// Current that proves charging resumed.
///
/// A latched node leaves the battery at ~0 mA, so any reading near the normal
/// charge rate is enough. Halving the baseline was too strict: after a bypass
/// the phone renegotiates the charger contract and often resumes at a third of
/// the original rate.
pub(super) fn recovery_target(baseline_ma: i32) -> i32 {
    std::cmp::max(MIN_TESTABLE_CURRENT_MA, baseline_ma / 4)
}

/// Let the charger settle after the previous node was toggled.
///
/// A node test cuts charging for about twelve seconds. When it ends the charger
/// renegotiates its contract and the current climbs back over several seconds,
/// so testing again immediately would judge the next node against a battery
/// that is still recovering (347 mA instead of 2258 mA). Wait a short pause and
/// then for the current to be readable and steady again.
pub(super) fn wait_for_settled_baseline() -> i32 {
    const PAUSE_MS: u64 = 3_000;
    const WAIT_MS: u64 = 15_000;
    const STEP_MS: u64 = 500;
    if sleep_interruptible(PAUSE_MS) {
        return -1;
    }
    let mut previous: Option<i32> = None;
    let mut waited = 0;
    while waited <= WAIT_MS {
        let current = read_current_ma_checked();
        if let (Some(prev), Some(now)) = (previous, current) {
            if reading_is_settled(prev, now) {
                return now;
            }
        }
        previous = current;
        if sleep_interruptible(STEP_MS) {
            return -1;
        }
        waited += STEP_MS;
    }
    read_current_ma_checked().unwrap_or(-1)
}

/// Two consecutive readings are settled when both are measurable and within
/// 15% of each other, i.e. the charger is no longer ramping back up.
pub(super) fn reading_is_settled(prev: i32, now: i32) -> bool {
    if prev < MIN_TESTABLE_CURRENT_MA || now < MIN_TESTABLE_CURRENT_MA {
        return false;
    }
    (now - prev).abs() * 100 <= prev.max(now) * 15
}

/// After the node is restored, charging must come back. Without this the test
/// cannot tell "the node controls this current" from "current happened to be
/// low", and it also catches a restore that silently failed.
pub(super) fn verify_recovery(baseline_ma: i32) -> (NodeVerdict, i32) {
    let target = recovery_target(baseline_ma);
    let mut best = 0;
    for _ in 0..(RECOVERY_MAX_SECS as u64 * 1000 / RECOVERY_SAMPLE_MS) {
        if sleep_interruptible(RECOVERY_SAMPLE_MS) {
            return (NodeVerdict::Aborted, best);
        }
        if let Some(v) = read_current_ma_checked() {
            best = best.max(v);
            if v >= target {
                return (NodeVerdict::Pass, best);
            }
        }
    }
    (NodeVerdict::NoRecovery { ma: best }, best)
}

/// Hold a node in its ON state and decide whether it produced a usable bypass.
///
/// A node passes only when all of these hold:
///   1. battery current drops below 50 mA (median of the samples),
///   2. the charger still feeds the system: input current stays >= 50 mA, or,
///      when input current is unreadable, the battery is not discharging,
///   3. current recovers after the node is restored.
pub fn test_node(node: &BypassNode, verbose: bool) -> NodeTestOutcome {
    install_test_signal_handlers();
    let baseline = read_current_ma_checked();
    let baseline_ma = baseline.unwrap_or(-1);

    // With no charge current there is nothing to drop, so a low reading after
    // the write proves nothing. Leaving the node untouched keeps a scan from
    // reporting fake bypasses - and from cutting a charge session for nothing.
    if baseline.is_none() {
        return NodeTestOutcome::none(NodeVerdict::UnreadableCurrent, baseline_ma, baseline_ma);
    }
    if baseline_ma < MIN_TESTABLE_CURRENT_MA {
        return NodeTestOutcome::none(
            NodeVerdict::NoBaseline { ma: baseline_ma },
            baseline_ma,
            baseline_ma,
        );
    }

    let mut guard = match BypassGuard::arm(node) {
        Ok(guard) => guard,
        Err(_) => {
            return NodeTestOutcome::none(NodeVerdict::WriteFailed, baseline_ma, baseline_ma);
        }
    };

    let total_samples = (TEST_DURATION_SECS as u64 * 1000 / TEST_SAMPLE_MS) as usize;
    let settle_samples = (TEST_SETTLE_SECS as u64 * 1000 / TEST_SAMPLE_MS) as usize;
    let mut battery: Vec<i32> = Vec::with_capacity(total_samples);
    let mut input: Vec<i32> = Vec::with_capacity(total_samples);
    let mut saw_discharging = false;
    let mut fell_back = false;
    let mut aborted = false;

    for i in 1..=total_samples {
        if sleep_interruptible(TEST_SAMPLE_MS) {
            aborted = true;
            break;
        }
        let battery_now = read_current_ma_checked();
        if let Some(v) = battery_now {
            battery.push(v);
        }
        let input_now = read_input_current_ma();
        if let Some(v) = input_now {
            input.push(v);
        }
        let discharging = is_discharging();
        saw_discharging |= discharging;
        if node_fell_back(node) {
            fell_back = true;
        }

        if verbose && i % 2 == 0 {
            println!(
                "    Checking current ({}/{}s): {} mA | avg {} mA | input {} mA | node \"{}\" | {}",
                i / 2,
                TEST_DURATION_SECS,
                value_or_unknown(battery_now),
                value_or_unknown(
                    read_ma(BATTERY_CURRENT_PATHS[1]).or_else(|| read_ma(BATTERY_CURRENT_PATHS[2]))
                ),
                value_or_unknown(input_now),
                node_value(node),
                read_battery_status().unwrap_or_else(|| "?".to_string())
            );
        }
    }

    let restored = guard.restore();

    if aborted {
        return NodeTestOutcome {
            verdict: NodeVerdict::Aborted,
            baseline_ma,
            battery_ma: battery.last().copied().unwrap_or(-1),
            input_ma: input.last().copied(),
            samples: battery.len(),
            steady_low: 0,
            settled_samples: 0,
            recovered_ma: 0,
        };
    }

    if battery.is_empty() {
        return NodeTestOutcome::none(NodeVerdict::UnreadableCurrent, baseline_ma, -1);
    }

    let samples = battery.len();
    let lowest = battery.iter().copied().min().unwrap_or(-1);
    let highest = battery.iter().copied().max().unwrap_or(-1);
    // Clamp the settling window: if only a few samples arrived (unreadable
    // node), skipping all of them would make the test impossible to pass.
    let skip = settle_samples.min(samples.saturating_sub(1));
    let low_run = longest_low_run(&battery, skip);
    let needed_low_run = LOW_WINDOW_SAMPLES.min(samples - skip);
    let bypass_seen = low_run >= needed_low_run;
    let steady_low = battery.iter().skip(skip).filter(|v| **v < LOW_CURRENT_MA).count();
    let battery_ma = median_ma(&mut battery);
    let input_ma = if input.is_empty() {
        None
    } else {
        Some(median_ma(&mut input))
    };

    if verbose {
        println!(
            "    Summary: min {} mA | median {} mA | max {} mA | longest drop {} sample(s) (need {} after {}s) | steady {}% | unit {}",
            lowest,
            battery_ma,
            highest,
            low_run,
            needed_low_run,
            TEST_SETTLE_SECS,
            if samples > skip {
                steady_low * 100 / (samples - skip)
            } else {
                0
            },
            current_unit_label()
        );
    }

    let (verdict, recovered_ma) = if !bypass_seen {
        if fell_back {
            (NodeVerdict::NodeReverted { ma: battery_ma }, 0)
        } else {
            (NodeVerdict::CurrentNotDropped { ma: battery_ma }, 0)
        }
    } else if !restored {
        (NodeVerdict::RestoreFailed { ma: battery_ma }, 0)
    } else if let Some(input_ma) = input_ma {
        if input_ma < LOW_CURRENT_MA {
            (NodeVerdict::InputCurrentLost { battery_ma, input_ma }, 0)
        } else {
            verify_recovery(baseline_ma)
        }
    } else if saw_discharging {
        (NodeVerdict::BatteryDischarging { ma: battery_ma }, 0)
    } else {
        verify_recovery(baseline_ma)
    };

    NodeTestOutcome {
        verdict,
        baseline_ma,
        battery_ma,
        input_ma,
        samples,
        steady_low,
        settled_samples: samples - skip,
        recovered_ma,
    }
}

