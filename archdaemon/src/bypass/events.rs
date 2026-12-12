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


use crate::config::resolution::restore_resolution_target;
use crate::core::DaemonContext;
use crate::proc::{get_pids_of_at, set_priority};
use crate::profile::{is_manual_mode, restore_per_app_overrides, update_game_info};
use crate::{IS_FALSE, IS_TRUE, log_info};

use super::*;

/// Returns true when `pid` is still alive in `/proc` and its argv[0] still
/// belongs to `pkg` (or a `pkg:<proc>` subprocess). Used to avoid treating a
/// partial `background_apps` snapshot (e.g. when a floating window opens and
/// `getRecentTasks` temporarily omits the game) as a game exit.
pub(super) fn is_tracked_game_pid_alive(pid: i32, pkg: &str) -> bool {
    if pid <= 0 {
        return false;
    }
    let Ok(bytes) = std::fs::read(format!("/proc/{pid}/cmdline")) else {
        return false;
    };
    let proc_name = bytes.split(|&b| b == 0).next().unwrap_or(&[]);
    let Ok(name) = std::str::from_utf8(proc_name) else {
        return false;
    };
    name == pkg || name.starts_with(&format!("{pkg}:"))
}

// ---------------------------------------------------------------------------
// handle_background_apps_event
// ---------------------------------------------------------------------------
pub fn handle_background_apps_event(ctx: &mut DaemonContext) {
    handle_background_apps_event_at(ctx, "/data/adb/.config/AZenith/background_apps")
}

pub fn handle_background_apps_event_at(ctx: &mut DaemonContext, path: &str) {
    let gamestart = match ctx.game.gamestart.clone() {
        Some(g) => g,
        None => return,
    };

    let mut new_pids = [0i32; 2];
    let max_track_pids = 2;
    let new_count = get_pids_of_at(&gamestart, path, &mut new_pids, max_track_pids);

    let new_count = if new_count == 0 && ctx.game.game_pid_count > 0 {
        if let Ok(st) = std::fs::metadata(path) {
            if st.len() == 0 {
                // C copies the old PIDs so the diff below sees "unchanged".
                for i in 0..ctx.game.game_pid_count as usize {
                    new_pids[i] = ctx.game.game_pids[i];
                }
                ctx.game.game_pid_count
            } else {
                // A floating window / freeform overlay can cause Android's
                // recents snapshot to drop the game temporarily even though
                // its process is still running. Keep any tracked PID that is
                // still alive and matches the game package so we don't exit
                // performance and immediately reapply it when focus returns —
                // but only within the grace window: while the game is (or
                // very recently was) focused. A merely cached secondary
                // process of the game package stays alive indefinitely
                // after the user leaves, and resurrecting it forever would
                // hold the game (and Performance) open long past the real
                // exit. The 30s window mirrors the fg-away timeout in
                // daemon.rs.
                let still_focused = ctx.current_system_cache.focused_app_str() == gamestart.as_str();
                let now_secs = std::time::SystemTime::now()
                    .duration_since(std::time::UNIX_EPOCH)
                    .unwrap_or_default()
                    .as_secs() as i64;
                let within_grace = !ctx.power.fg_away_active
                    || now_secs - ctx.power.fg_away_timer < 30;
                let may_resurrect = still_focused || within_grace;
                let mut alive_count = 0i32;
                for i in 0..ctx.game.game_pid_count as usize {
                    let pid = ctx.game.game_pids[i];
                    if may_resurrect && is_tracked_game_pid_alive(pid, &gamestart) {
                        new_pids[alive_count as usize] = pid;
                        alive_count += 1;
                    }
                }
                alive_count
            }
        } else {
            0
        }
    } else {
        new_count
    };

    let mut pids_changed = false;
    if new_count != ctx.game.game_pid_count {
        pids_changed = true;
    } else {
        for i in 0..new_count {
            let mut found = false;
            for j in 0..ctx.game.game_pid_count {
                if new_pids[i as usize] == ctx.game.game_pids[j as usize] {
                    found = true;
                    break;
                }
            }
            if !found {
                pids_changed = true;
                break;
            }
        }
    }

    if pids_changed {
        if new_count > 0 {
            log_info!("inotify", "tracking pids count={} game={}", new_count, ctx.game.active_app_name.as_deref().unwrap_or(gamestart.as_str()));
        } else {
            log_info!("inotify", "game pids cleared game={}", ctx.game.active_app_name.as_deref().unwrap_or(gamestart.as_str()));
        }

        ctx.game.game_pid_count = new_count;
        for i in 0..new_count as usize {
            ctx.game.game_pids[i] = new_pids[i];
            if IS_TRUE!(ctx.opts_app_priority()) {
                set_priority(ctx.game.game_pids[i]);
            } else if !IS_FALSE!(ctx.opts_app_priority()) && ctx.config.app_priority {
                set_priority(ctx.game.game_pids[i]);
            }
        }

        if new_count == 0 {
            let focused = ctx.current_system_cache.focused_app_str();
            let now_ms = std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_millis() as u64)
                .unwrap_or(0);
            let in_prelaunch = now_ms < ctx.game.prelaunch_until_ms;
            if focused == gamestart.as_str() || ctx.render.is_restarting_renderer || in_prelaunch {
                log_info!("inotify", "game pids dropped reason={} game={}",
                    if ctx.render.is_restarting_renderer { "renderer_restart" } else if in_prelaunch { "prelaunch_grace" } else { "still_focused" }, gamestart);
            } else {
                let manual = is_manual_mode(ctx);
                log_info!("inotify", "game closed action={} game={}",
                    if manual { "manual_close" } else { "exit_performance" }, gamestart);
                restore_resolution_target(ctx, &gamestart);
                if manual {
                    // Manual mode has no auto profile switch to clean up, so
                    // restore the per-app overrides (refresh rate, DND,
                    // renderer) directly here.
                    restore_per_app_overrides(ctx);
                }
                ctx.game.gamestart = None;
                ctx.game.active_app_name = None;
                ctx.game.prelaunched_pkg = None;
                ctx.game.prelaunch_until_ms = 0;
                ctx.power.fg_away_active = false;
                ctx.render.manual_sidepanel_shown = false;
                ctx.power.fg_away_timer = 0;
                handle_dynamic_bypass(ctx);
            }
        }

        update_game_info(ctx);
    }
}

