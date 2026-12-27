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


use crate::core::DaemonContext;
use crate::{IS_FALSE, IS_TRUE, log_info};

use super::*;

// ---------------------------------------------------------------------------
// handle_dynamic_bypass
// ---------------------------------------------------------------------------
/// Command file written by `binder_ipc` (`TX_SET_SESSION_BYPASS`) and watched via inotify.
pub const BYPASS_CMD_PATH: &str = "/data/adb/.config/AZenith/API/bypass_cmd";

/// Hardcoded minimum battery level below which Standby Charge never pauses charging.
pub const STANDBY_CHARGE_FLOOR_PCT: i32 = 20;
/// Hysteresis window (in battery percentage points) below the locked session target
/// before charging resumes.
pub const STANDBY_CHARGE_HYSTERESIS_PCT: i32 = 2;

/// Effective standby-charge toggle state for the current session:
/// 1. Temporary session override from Sidepanel (only while in the same game package)
/// 2. Per-app override (`applist.json` `bypass_charging`)
/// 3. Global `config.standby_chg`
pub fn effective_standby_enabled(ctx: &DaemonContext) -> bool {
    if let Some(ref pkg) = ctx.game.gamestart {
        if let Some(ov) = ctx.bypass.session_override {
            if ctx.bypass.session_pkg.as_deref() == Some(pkg.as_str()) {
                return ov;
            }
        }
        if IS_FALSE!(ctx.opts_bypass_charging()) {
            return false;
        } else if IS_TRUE!(ctx.opts_bypass_charging()) {
            return true;
        }
    }
    ctx.config.standby_chg
}

pub(super) fn standby_charge_allowed_for_session(ctx: &DaemonContext) -> bool {
    if ctx.game.gamestart.is_none() || !ctx.power.effective_screen_on {
        return false;
    }
    effective_standby_enabled(ctx)
}

/// Apply or clear a temporary session-only standby charge override (from Sidepanel).
/// Never mutates global `config.json` or per-app `applist.json`.
pub fn set_session_bypass_override(ctx: &mut DaemonContext, value: Option<bool>) {
    if ctx.game.gamestart.is_none() {
        ctx.bypass.session_override = None;
        ctx.bypass.session_pkg = None;
    } else {
        ctx.bypass.session_override = value;
        ctx.bypass.session_pkg = if value.is_some() {
            ctx.game.gamestart.clone()
        } else {
            None
        };
        log_info!(
            "bypass",
            "session standby charge override={:?} pkg={}",
            ctx.bypass.session_override,
            ctx.game.gamestart.as_deref().unwrap_or("")
        );
    }
    handle_dynamic_bypass(ctx);
}

pub fn handle_dynamic_bypass(ctx: &mut DaemonContext) {
    // Automatically drop any temporary session override once we exit or switch games.
    if ctx.bypass.session_override.is_some() && ctx.bypass.session_pkg != ctx.game.gamestart {
        ctx.bypass.session_override = None;
        ctx.bypass.session_pkg = None;
    }

    let bypass_before = ctx.bypass.bypass_applied;
    let target_before = ctx.bypass.target_level;

    if ctx.config_bypasspath_str() != "UNSUPPORTED" && !ctx.config_bypasspath_str().is_empty() {
        let current_battery = ctx.current_system_cache.battery_level;
        let is_device_charging = ctx.current_system_cache.is_charging != 0;

        if standby_charge_allowed_for_session(ctx) && current_battery >= 0 && is_device_charging {
            if ctx.bypass.target_level < 0 {
                ctx.bypass.target_level = current_battery.max(STANDBY_CHARGE_FLOOR_PCT);
                log_info!(
                    "bypass",
                    "standby charge target locked battery={} target={} floor={}",
                    current_battery,
                    ctx.bypass.target_level,
                    STANDBY_CHARGE_FLOOR_PCT
                );
            }
            let target = ctx.bypass.target_level.max(STANDBY_CHARGE_FLOOR_PCT);

            if current_battery < STANDBY_CHARGE_FLOOR_PCT {
                // Never pause charging below the hardcoded 20% safety floor.
                if ctx.bypass.bypass_applied {
                    log_info!(
                        "bypass",
                        "standby charge resumed (below {}% floor) battery={} target={}",
                        STANDBY_CHARGE_FLOOR_PCT,
                        current_battery,
                        target
                    );
                    disable_bypass(ctx);
                    ctx.bypass.bypass_applied = false;
                }
            } else if !ctx.bypass.bypass_applied {
                if current_battery >= target && read_current_ma() > 50 && enable_bypass(ctx) == 0 {
                    log_info!(
                        "bypass",
                        "standby charge paused charging battery={} target={}",
                        current_battery,
                        target
                    );
                    ctx.bypass.bypass_applied = true;
                }
            } else if current_battery <= target - STANDBY_CHARGE_HYSTERESIS_PCT {
                log_info!(
                    "bypass",
                    "standby charge resumed charging battery={} target={} resume_at={}",
                    current_battery,
                    target,
                    target - STANDBY_CHARGE_HYSTERESIS_PCT
                );
                disable_bypass(ctx);
                ctx.bypass.bypass_applied = false;
            }
        } else {
            if ctx.bypass.bypass_applied {
                disable_bypass(ctx);
                ctx.bypass.bypass_applied = false;
            }
            ctx.bypass.target_level = -1;
        }
    }

    if (bypass_before != ctx.bypass.bypass_applied || target_before != ctx.bypass.target_level)
        && ctx.game.gamestart.is_some()
    {
        crate::config::state::save_daemon_state(ctx);
    }

    crate::binder_ipc::notify_bypass_state_changed(effective_standby_enabled(ctx));
}

#[cfg(test)]
mod tests {
    use super::*;
    use super::super::battery::{parse_current_ma, unit_from_magnitude};
    use super::super::nodetest::{
        longest_low_run, median_ma, node_quality, reading_is_settled, recovery_target,
        MIN_TESTABLE_CURRENT_MA,
    };
    use super::super::pending::{PendingRestore, replay_pending_at};
    use std::sync::atomic::{AtomicU32, Ordering};

    static SEQ: AtomicU32 = AtomicU32::new(0);

    fn tmp_file(tag: &str, content: &str) -> std::path::PathBuf {
        let n = SEQ.fetch_add(1, Ordering::Relaxed);
        let p = std::env::temp_dir().join(format!(
            "azenith_test_{}_{}_{}",
            std::process::id(),
            tag,
            n
        ));
        std::fs::write(&p, content).unwrap();
        p
    }

    fn ctx_with_game() -> DaemonContext {
        let mut ctx = DaemonContext::new();
        crate::core::init_globals();
        ctx.game.gamestart = Some("com.test.game".to_string());
        ctx.game.active_app_name = Some("Test Game".to_string());
        ctx.game.game_pid_count = 1;
        ctx.game.game_pids[0] = 4242;
        ctx
    }

    // -----------------------------------------------------------------------
    // current unit normalisation (detection accuracy)
    // -----------------------------------------------------------------------

    // Drivers disagree on the unit: some report mA, some uA.
    #[test]
    fn read_ma_normalises_milliamp_drivers() {
        assert_eq!(parse_current_ma("2500\n", false), Some(2500));
        assert_eq!(parse_current_ma("-1500\n", false), Some(1500));
        assert_eq!(parse_current_ma("0\n", false), Some(0));
    }

    // A bypass on a uA driver reads a few thousand uA. That must stay a few
    // mA: reporting 3600 mA made a working node look like a failed one.
    #[test]
    fn read_ma_normalises_microamp_drivers() {
        assert_eq!(parse_current_ma("2500000\n", true), Some(2500));
        assert_eq!(parse_current_ma("5227000\n", true), Some(5227));
        assert_eq!(parse_current_ma("3600\n", true), Some(3));
        assert_eq!(parse_current_ma("-3600\n", true), Some(3));
        assert_eq!(parse_current_ma("0\n", true), Some(0));
    }

    // The unit is learned from unambiguous magnitudes only, so a bypass reading
    // cannot flip an already known uA device back to mA.
    #[test]
    fn current_unit_is_learned_from_large_readings() {
        assert!(unit_from_magnitude(10_000));
        assert!(unit_from_magnitude(5_227_000));
        assert!(!unit_from_magnitude(9_999));
        assert!(!unit_from_magnitude(3_600));
        assert!(!unit_from_magnitude(0));
    }

    // Unreadable must stay distinguishable from a real 0 mA reading, otherwise
    // "cannot read current" is indistinguishable from "bypass works".
    #[test]
    fn read_ma_reports_unreadable_as_none() {
        assert_eq!(parse_current_ma("nonsense\n", false), None);
        assert_eq!(parse_current_ma("", false), None);
        assert_eq!(
            read_ma("/sys/class/power_supply/battery/does_not_exist"),
            None
        );
    }

    #[test]
    fn median_ignores_order() {
        let mut a = [3000, 0, 40];
        assert_eq!(median_ma(&mut a), 40);
        let mut b = [0, 10, 20, 30];
        assert_eq!(median_ma(&mut b), 20);
    }

    // A bypass makes the charger renegotiate, so recovery often lands well
    // below the original rate - still far above the ~0 mA of a latched node.
    #[test]
    fn recovery_target_tolerates_renegotiated_rate() {
        assert_eq!(recovery_target(2500), 625);
        assert_eq!(recovery_target(400), MIN_TESTABLE_CURRENT_MA);
        assert_eq!(recovery_target(0), MIN_TESTABLE_CURRENT_MA);
    }

    // Between two node tests the charger ramps back up. Only two readings that
    // are both measurable and close to each other count as settled.
    #[test]
    fn settle_requires_measurable_steady_current() {
        assert!(reading_is_settled(2000, 2100));
        assert!(reading_is_settled(500, 480));
        assert!(!reading_is_settled(50, 60));
        assert!(!reading_is_settled(200, 900));
    }

    // The scan has no static table of "real bypass" paths, so the ranking comes
    // from the run: a node that holds zero current for the whole window beats
    // one that only pulses down, and a clean restore breaks ties.
    #[test]
    fn quality_prefers_steady_bypass_and_clean_restore() {
        let steady = |low: usize, settled: usize, recovered: i32| NodeTestOutcome {
            verdict: NodeVerdict::Pass,
            baseline_ma: 1000,
            battery_ma: 2,
            input_ma: None,
            samples: settled,
            steady_low: low,
            settled_samples: settled,
            recovered_ma: recovered,
        };

        assert_eq!(node_quality(&steady(18, 18, 1000)), (100, 100));
        assert_eq!(node_quality(&steady(9, 18, 250)), (50, 25));
        assert_eq!(node_quality(&steady(0, 0, 0)), (0, 0));

        let mut ranked = [("pulse", steady(9, 18, 1000)), ("hold", steady(18, 18, 100))];
        ranked.sort_by(|a, b| node_quality(&b.1).cmp(&node_quality(&a.1)));
        assert_eq!(ranked[0].0, "hold");

        let mut tie = [("first", steady(18, 18, 500)), ("second", steady(18, 18, 500))];
        tie.sort_by(|a, b| node_quality(&b.1).cmp(&node_quality(&a.1)));
        assert_eq!(tie[0].0, "first");
    }

    // -----------------------------------------------------------------------
    // write-ahead restore record
    // -----------------------------------------------------------------------

    fn sample_record(path: &str, off_val: &str) -> PendingRestore {
        PendingRestore {
            name: "MTK_CURRENT_CMD".to_string(),
            path: path.to_string(),
            off_val: off_val.to_string(),
            orig: Some("0 1".to_string()),
            pid: 4242,
        }
    }

    #[test]
    fn pending_record_roundtrip() {
        let record = sample_record("/proc/mtk_battery_cmd/current_cmd", "0 0");
        assert_eq!(PendingRestore::parse(&record.render()), Some(record));
    }

    #[test]
    fn pending_record_tolerates_missing_orig() {
        let text = "name=NODE\npath=/sys/x\noff=1\norig=\npid=7\n";
        let parsed = PendingRestore::parse(text).unwrap();
        assert_eq!(parsed.orig, None);
        assert_eq!(parsed.pid, 7);
    }

    #[test]
    fn pending_record_requires_path_and_off() {
        assert_eq!(PendingRestore::parse("name=NODE\npid=7\n"), None);
    }

    // Replay must actually write the OFF value, not just delete the record.
    #[test]
    fn replay_restores_node_and_clears_record() {
        let node = tmp_file("node", "0 1");
        let pending = tmp_file("pending", &sample_record(node.to_str().unwrap(), "0 0").render());

        assert_eq!(replay_pending_at(pending.to_str().unwrap()), Ok(true));
        assert_eq!(std::fs::read_to_string(&node).unwrap(), "0 0\n");
        assert!(!pending.exists());
    }

    // If the write fails the record has to survive, otherwise the only memory
    // of what needs restoring is gone.
    #[test]
    fn replay_keeps_record_when_write_fails() {
        use std::os::unix::fs::PermissionsExt;

        // Unwritable target: a directory. It lives in its own subdir because
        // replay chmods the target, and that must not hit the shared temp dir.
        let dir = std::env::temp_dir().join(format!("azenith_restore_{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        let pending = tmp_file(
            "pending",
            &sample_record(dir.to_str().unwrap(), "0 0").render(),
        );

        assert!(replay_pending_at(pending.to_str().unwrap()).is_err());
        assert!(pending.exists());

        let _ = std::fs::set_permissions(&dir, std::fs::Permissions::from_mode(0o755));
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn replay_drops_corrupt_record() {
        let pending = tmp_file("pending", "not a record");
        assert!(replay_pending_at(pending.to_str().unwrap()).is_err());
        assert!(!pending.exists());
    }

    #[test]
    fn replay_without_record_is_a_noop() {
        let missing = std::env::temp_dir().join("azenith_pending_missing");
        assert_eq!(replay_pending_at(missing.to_str().unwrap()), Ok(false));
    }

    // A single low sample is a charge pulse; only a window counts as a drop.
    #[test]
    fn longest_low_run_needs_consecutive_samples() {
        assert_eq!(longest_low_run(&[0, 2400, 0, 1200, 0], 0), 1);
        assert_eq!(longest_low_run(&[2400, 0, 0, 0, 1200], 0), 3);
        assert_eq!(longest_low_run(&[0, 0, 0, 0], 0), 4);
        assert_eq!(longest_low_run(&[2400; 10], 0), 0);
    }

    #[test]
    fn longest_low_run_skips_settling_samples() {
        // High current at the start is the charger renegotiating, not a result.
        assert_eq!(longest_low_run(&[3600, 2400, 0, 0, 0], 2), 3);
        assert_eq!(longest_low_run(&[0, 0, 1200, 1200], 2), 0);
    }

    // A verdict must never claim success without the charger still feeding the
    // system; these are the cases that used to be reported as "working node".
    #[test]
    fn verdicts_describe_the_failure() {
        assert!(NodeVerdict::BatteryDischarging { ma: 0 }.describe().contains("discharging"));
        assert!(NodeVerdict::InputCurrentLost { battery_ma: 0, input_ma: 0 }
            .describe()
            .contains("collapsed"));
        assert!(NodeVerdict::NoRecovery { ma: 0 }.describe().contains("latched"));
        assert!(NodeVerdict::RestoreFailed { ma: 0 }.describe().contains("restore write failed"));
        assert!(NodeVerdict::NodeReverted { ma: 0 }.describe().contains("reset to its OFF value"));
        assert!(NodeVerdict::NoBaseline { ma: 3 }.describe().contains("already at 3 mA"));
        assert_eq!(NodeVerdict::Pass.describe(), "bypass verified");
    }

    #[test]
    fn standby_charge_depends_on_active_app_not_performance_profile() {
        use crate::core::{GameConfig, ProfileMode};

        // Active app + global standby_chg=true works even in Balanced/Eco mode.
        let mut ctx = ctx_with_game();
        ctx.profile.cur_mode = ProfileMode::BalancedProfile;
        ctx.config.standby_chg = true;
        GameConfig::set_field(&mut ctx.opts.bypass_charging, "default");
        assert!(standby_charge_allowed_for_session(&ctx));

        ctx.profile.cur_mode = ProfileMode::EcoMode;
        assert!(standby_charge_allowed_for_session(&ctx));

        // Per-app false overrides global true.
        GameConfig::set_field(&mut ctx.opts.bypass_charging, "false");
        assert!(!standby_charge_allowed_for_session(&ctx));

        // Per-app true overrides global false.
        ctx.config.standby_chg = false;
        GameConfig::set_field(&mut ctx.opts.bypass_charging, "true");
        assert!(standby_charge_allowed_for_session(&ctx));

        // Without an active AZenith app, PerformanceProfile alone does NOT enable it.
        ctx.game.gamestart = None;
        ctx.profile.cur_mode = ProfileMode::PerformanceProfile;
        ctx.config.standby_chg = true;
        GameConfig::set_field(&mut ctx.opts.bypass_charging, "true");
        assert!(!standby_charge_allowed_for_session(&ctx));

        // Screen off (after 10s grace) disables Standby Charge even with an active app.
        let mut ctx = ctx_with_game();
        ctx.config.standby_chg = true;
        GameConfig::set_field(&mut ctx.opts.bypass_charging, "default");
        assert!(standby_charge_allowed_for_session(&ctx));
        ctx.power.effective_screen_on = false;
        assert!(!standby_charge_allowed_for_session(&ctx));
    }

    #[test]
    fn session_override_wins_without_mutating_per_app_and_resets_on_game_change() {
        use crate::core::GameConfig;

        let mut ctx = ctx_with_game();
        ctx.config.standby_chg = true;
        // Game has per-app override OFF -> standby is OFF.
        GameConfig::set_field(&mut ctx.opts.bypass_charging, "false");
        assert!(!effective_standby_enabled(&ctx));
        assert!(!standby_charge_allowed_for_session(&ctx));

        // User turns standby ON from Sidepanel during session -> active for this session only.
        set_session_bypass_override(&mut ctx, Some(true));
        assert!(effective_standby_enabled(&ctx));
        assert!(standby_charge_allowed_for_session(&ctx));
        // Per-app override & global remain untouched.
        assert_eq!(ctx.opts_bypass_charging(), "false");
        assert!(ctx.config.standby_chg);

        // Switching to another game or exiting clears the session override.
        ctx.game.gamestart = Some("com.other.game".to_string());
        handle_dynamic_bypass(&mut ctx);
        assert!(ctx.bypass.session_override.is_none());
        assert!(!effective_standby_enabled(&ctx));
    }
}
