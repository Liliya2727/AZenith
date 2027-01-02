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

//! Main daemon loop.

use crate::sysprop::set;
use crate::fileops;use crate::bypass::handle_dynamic_bypass;
use crate::config::resolution::{
    apply_resolution_target, probe_game_capability, restore_resolution_target,
};
use crate::config::rendering::apply_smart_renderer;
use crate::core::{
    DaemonContext, ProfileMode,
    DAEMON_MODES, BINDER_COMPANION_LOCK_PIPE_WRITE, BINDER_COMPANION_LOCK_PIPE_READ,
};
use crate::ipc::{process_inotify_events, setup_inotify_watchers};
use crate::{log_debug, log_error, log_fatal, log_info, log_warn};
use crate::module::{
    check_module_version, is_kanged, restore_module_prop, runthermalcore, update_module_description,
};
use crate::monitor::{read_system_status, reload_gamelist_cache};
use crate::config::state::{restore_daemon_state, save_daemon_state};
use crate::profile::{
    apply_balanced_profile, apply_eco_profile, apply_performance_profile_inner,
    apply_per_app_overrides, clear_session_gesture_lock_if_needed, get_low_power_state,
    get_screenstate, profile_mode_name, restore_per_app_overrides, restore_saved_renderer,
    run_profiler, show_sidepanel,
};
use crate::proc::{set_priority, setspid};
use crate::startup::{
    init_daemon_context, load_initial_config_files, validateprop, wait_for_binder_companion,
};
use crate::util::{checkstate, notify, sighandler};
use crate::{IS_DEFAULT, IS_FALSE, IS_TRUE};

use std::os::raw::c_int;
use std::thread;
use std::time::Duration;

// ---------------------------------------------------------------------------
// main_daemon
// ---------------------------------------------------------------------------
pub fn main_daemon() -> c_int {
    crate::startup::verify_system_integrity();

    // Daemonize
    unsafe {
        if libc::daemon(0, 0) != 0 {
            log_fatal!("daemon", "daemonize failed errno={}", std::io::Error::last_os_error());
            set("sys.azenith.service", "");
            set("sys.azenith.state", "stopped");
            return 1;
        }
    }

    // daemon(3) forks and POSIX record locks are not inherited by the child.
    // Take ownership of LOCK_FILE again before starting any threads or helpers.
    if !crate::io::reacquire_running_state_lock() {
        log_fatal!("daemon", "failed to reacquire daemon lock after daemonize");
        set("sys.azenith.service", "");
        set("sys.azenith.state", "stopped");
        return 1;
    }

    // Signal handlers
    unsafe {
        libc::signal(libc::SIGINT, sighandler as *const () as usize);
        libc::signal(libc::SIGTERM, sighandler as *const () as usize);
    }

    let mut ctx = DaemonContext::new();
    init_daemon_context(&mut ctx);
    restore_daemon_state(&mut ctx);
    probe_game_capability();

    // A previous run may have been killed between switching a charge node ON
    // and restoring it. Clear that before anything else touches bypass state.
    crate::bypass::replay_pending_restore();

    let mut recorder = crate::recorder::Recorder::new();
    recorder.recover(&ctx);
    crate::screenrec::recover();
    wait_for_binder_companion(&mut ctx);

    // Binder companion lock pipe
    let mut binder_companion_lock_pipe: [i32; 2] = [-1, -1];
    unsafe {
        if libc::pipe(binder_companion_lock_pipe.as_mut_ptr()) != 0 {
            log_error!("daemon", "binder companion lock pipe create failed errno={}", std::io::Error::last_os_error());
        } else {
            BINDER_COMPANION_LOCK_PIPE_WRITE
                .get()
                .unwrap()
                .store(binder_companion_lock_pipe[1], std::sync::atomic::Ordering::Relaxed);
            BINDER_COMPANION_LOCK_PIPE_READ
                .get()
                .unwrap()
                .store(binder_companion_lock_pipe[0], std::sync::atomic::Ordering::Relaxed);

            let lock_path = ctx.binder_companion_lock_path.clone();
            let pipe_write = binder_companion_lock_pipe[1];
            thread::spawn(move || {
                binder_companion_lock_watcher(lock_path, pipe_write);
            });
        }
    }

    // Read initial app status cache
    log_debug!("apploader", "reading initial app status cache");
    read_system_status(&mut ctx.current_system_cache);
    reload_gamelist_cache(&mut ctx);
    log_info!("apploader", "gamelist cache primed count={}", crate::core::game_cache_count());

    // Initiate PID
    log_info!("daemon", "daemon started pid={}", std::process::id());
    set("sys.azenith.state", "running");
    notify("Initializing...", "Starting AZenith service...", false, 0, None);
    setspid();

    // Migrate legacy persist.sys.azenith* props and files to config.json once,
    // then load initial config into ctx.config.
    validateprop();
    load_initial_config_files(&mut ctx);

    // Read AI state (fall back to ctx.config.auto_mode when the modes file is
    // missing or empty).
    let mut ai_state_loaded = false;
    if let Ok(fp) = std::fs::File::open(DAEMON_MODES) {
        use std::io::BufRead;
        if let Some(line) = std::io::BufReader::new(fp).lines().next() {
            if let Ok(s) = line {
                let trimmed = s.trim().to_string();
                if !trimmed.is_empty() {
                    let bytes = trimmed.as_bytes();
                    let n = bytes.len().min(ctx.prev_ai_state.len() - 1);
                    ctx.prev_ai_state[..n].copy_from_slice(&bytes[..n]);
                    ctx.prev_ai_state[n] = 0;
                    ai_state_loaded = true;
                }
            }
        }
    }
    if !ai_state_loaded {
        let ai_str = if ctx.config.auto_mode { "1" } else { "0" };
        let bytes = ai_str.as_bytes();
        let n = bytes.len().min(ctx.prev_ai_state.len() - 1);
        ctx.prev_ai_state[..n].copy_from_slice(&bytes[..n]);
        ctx.prev_ai_state[n] = 0;
    }

    // Setup inotify watchers
    let inotify_fd = setup_inotify_watchers();
    crate::binder_ipc::start();
    crate::gamelist::start_package_install_watcher();

    checkstate();
    is_kanged();
    check_module_version();
    log_debug!("integrity", "module integrity passed");

    log_info!("daemon", "daemon ready pid={} mode={} profile={}", std::process::id(),
        if ctx.prev_ai_state_str() == "0" { "manual" } else { "auto" },
        profile_mode_name(ctx.profile.cur_mode));
    ctx.need_profile_checkup = true;
    let mut need_loop = true;
    runthermalcore();
    run_profiler(0, &ctx); // PERFCOMMON
    update_module_description(std::process::id() as i32);
    fileops::remove_file_best_effort("/dev/.azenithSingleInstance");

    /* Main Daemon Loop */
    loop {
        let mut poll_timeout = -1i32;
        if need_loop {
            poll_timeout = 0;
        } else if ctx.power.grace_period_active {
            let now = std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .unwrap_or_default()
                .as_secs_f64();
            let elapsed = now - ctx.power.screen_off_timer as f64;
            if elapsed < 10.0 {
                poll_timeout = ((10.0 - elapsed) * 1000.0) as i32;
            } else {
                poll_timeout = 0;
            }
        }
        // Prelaunch grace deadline: wake when the 12s grace window expires so
        // an unlaunched or non-gamelist prelaunch does not linger in Performance.
        if !need_loop && ctx.game.prelaunch_until_ms > 0 {
            let now_ms = std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_millis() as u64)
                .unwrap_or(0);
            let rem = ctx.game.prelaunch_until_ms.saturating_sub(now_ms).min(i32::MAX as u64) as i32;
            if poll_timeout < 0 || poll_timeout > rem {
                poll_timeout = rem;
            }
        }
        // Recorder sampling: wake exactly at the next sample deadline. A
        // fixed 1000 ms poll plus loop work drifts ~10 ms/tick and every
        // ~95 ticks tick() has to write two rows from one snapshot.
        if let Some(ms) = recorder.ms_until_next_tick() {
            if poll_timeout < 0 || poll_timeout > ms {
                poll_timeout = ms;
            }
        }
        // Upper bound of the idle poll interval (poll would otherwise block
        // forever and delay the SIGTERM/SIGINT finalize until the next
        // inotify event).
        if !need_loop && (poll_timeout < 0 || poll_timeout > 5000) {
            poll_timeout = 5000;
        }

        let should_exit = process_inotify_events(inotify_fd, &mut ctx, &mut recorder, poll_timeout);
        need_loop = false;

        log_debug!("daemon", "tick focused={} screen={} mode={} game={} need_checkup={} poll_timeout={}",
            ctx.current_system_cache.focused_app_str(),
            ctx.display.prev_screen_state,
            profile_mode_name(ctx.profile.cur_mode),
            ctx.game.gamestart.as_deref().unwrap_or("-"),
            ctx.need_profile_checkup,
            poll_timeout
        );

        if crate::core::binder_companion_died() {
            log_fatal!("daemon", "binder companion lock released, stopping daemon");
            recorder.finalize(&mut ctx, crate::recorder::StopReason::DaemonStop);
            notify("Daemon Error", "Binder companion daemon crashed. Stopping AZenith.", false, 0, None);
            set("sys.azenith.service", "");
            set("sys.azenith.state", "stopped");
            break;
        }

        if should_exit {
            recorder.finalize(&mut ctx, crate::recorder::StopReason::DaemonStop);
            break;
        }

        if crate::util::exit_signal() {
            log_info!("daemon", "shutdown signal received, finalizing recorder");
            recorder.finalize(&mut ctx, crate::recorder::StopReason::DaemonStop);
            crate::screenrec::shutdown();
            set("sys.azenith.service", "");
            set("sys.azenith.state", "stopped");
            break;
        }

        // Recorder sampling tick: runs before any `continue` path below so
        // profile logic can never starve it. Flushes/stops are driven from
        // here; sampling cadence comes from the 1s poll cap while active.
        recorder.tick(&mut ctx);
        crate::screenrec::tick();

        let real_screen_state = get_screenstate(&ctx.current_system_cache);

        // Re-apply the frequency balance only when its inputs change, never on
        // a steady-state tick. `systemv()` forks a shell (fork + execle +
        // waitpid), so the old Balanced/Eco branch spawned one every loop
        // iteration. Profile application already honours the current limiter,
        // so a standalone re-balance is only needed on a transition.
        let freqoffset = ctx.config_freqoffset_str();
        let balance_sig = format!(
            "{}|{}|{}",
            freqoffset,
            real_screen_state as u8,
            ctx.profile.cur_mode as i32,
        );
        if balance_sig != ctx.last_balance_sig {
            let in_balance_or_eco = real_screen_state
                && (ctx.profile.cur_mode == ProfileMode::BalancedProfile
                    || ctx.profile.cur_mode == ProfileMode::EcoMode);
            let should_apply = if freqoffset == "Disabled" {
                // Preserve the original transition-only semantics here, gated
                // to Balanced/Eco so toggling freqoffset to Disabled mid-game
                // or on initial startup never clobbers Performance freq locks.
                in_balance_or_eco
                    && ctx.last_freqoffset_str() != "Disabled"
                    && ctx.last_freqoffset_str() != "Initial"
            } else {
                in_balance_or_eco
            };
            if should_apply {
                crate::profiles_bin::run_detached(&["applyfreqbalance"]);
            }
            ctx.last_balance_sig = balance_sig;
        }
        // strcpy(ctx.last_freqoffset, ctx.config_freqoffset)
        let freq = ctx.config_freqoffset_str().to_string();
        let bytes = freq.as_bytes();
        let n = bytes.len().min(ctx.last_freqoffset.len() - 1);
        ctx.last_freqoffset[..n].copy_from_slice(&bytes[..n]);
        ctx.last_freqoffset[n] = 0;

        // Manual mode (AIenabled == "0" / current_modes == "0"): keep the
        // loop running so games are still detected and gameinfo stays
        // current, but skip automatic profile application below.
        let is_manual_mode = ctx.prev_ai_state_str() == "0";

        if ctx.game.prelaunch_until_ms > 0 {
            let now_ms = std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_millis() as u64)
                .unwrap_or(0);
            if now_ms >= ctx.game.prelaunch_until_ms {
                ctx.game.prelaunch_until_ms = 0;
                ctx.game.prelaunched_pkg = None;
                ctx.need_profile_checkup = true;
            }
        }

        if ctx.need_profile_checkup {
            let now_ms = std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_millis() as u64)
                .unwrap_or(0);
            let in_prelaunch_grace = now_ms < ctx.game.prelaunch_until_ms;
            let prelaunched_pkg = ctx.game.prelaunched_pkg.clone();
            // The session is owned by sysdaemon (single active pid,
            // Encore-style): gameinfo names it, we only consume it.
            // Prelaunch stays the local fallback until the game window
            // focuses and sysdaemon latches the session.
            let session = crate::profile::read_gameinfo_session();
            let current_game: Option<(String, i32)> = match &session {
                Some((pkg, pid, _uid)) => {
                    crate::profile::load_game_config_for_pkg(pkg, &mut ctx.opts);
                    Some((pkg.clone(), *pid))
                }
                None if in_prelaunch_grace => prelaunched_pkg.clone().map(|p| (p, 0)),
                None => None,
            };
            if let Some((current_focused_game, session_pid)) = current_game {
                if ctx.game.gamestart.as_deref() == Some(&current_focused_game) {
                    ctx.game.active_app_name = Some(crate::label::label_of(&current_focused_game));
                    if session_pid > 0 && ctx.game.session_pid != session_pid {
                        // Foreground switched to another process of the same game
                        // (e.g. prelaunch -> wrapper -> Unity): follow the new pid
                        // and apply per-pid priority without re-applying the whole
                        // package profile or renderer/downscale.
                        ctx.game.session_pid = session_pid;
                        ctx.game.game_pids = [0; crate::core::MAX_GAME_PIDS];
                        ctx.game.game_pids[0] = session_pid;
                        ctx.game.game_pid_count = 1;
                        ctx.game.prelaunch_until_ms = 0;
                        ctx.game.prelaunched_pkg = None;
                        if IS_TRUE!(ctx.opts_app_priority())
                            || (!IS_FALSE!(ctx.opts_app_priority()) && ctx.config.app_priority)
                        {
                            set_priority(session_pid);
                        }
                    }
                    ctx.need_profile_checkup = false;
                } else {
                    let old_gs = ctx.game.gamestart.clone();
                    if let Some(gs) = old_gs.as_deref() {
                        if ctx.render.resolution_applied {
                            restore_resolution_target(&mut ctx, gs);
                        }
                    }
                    ctx.game.gamestart = Some(current_focused_game.clone());
                    ctx.game.session_pid = session_pid;
                    ctx.game.active_app_name = Some(crate::label::label_of(&current_focused_game));
                    ctx.game.prelaunch_until_ms = 0;
                    log_info!("profile", "game detected pkg={} name={}",
                        ctx.game.gamestart.as_deref().unwrap_or(""),
                        ctx.game.active_app_name.as_deref().unwrap_or("unknown")
                    );
                    ctx.game.game_pids = [0; crate::core::MAX_GAME_PIDS];
                    ctx.game.game_pid_count = 0;
                    ctx.pid_retries = 0;
                    ctx.render.has_applied_renderer = false;
                    ctx.render.manual_sidepanel_shown = false;
                    ctx.need_profile_checkup = true;
                }
            } else if in_prelaunch_grace {
                // GameSpace prelaunch is still transitioning into `am start`; keep
                // the pre-applied game state intact until the game focuses.
                ctx.need_profile_checkup = false;
            } else if ctx.game.gamestart.is_some() {
                // Session ended in sysdaemon (its pid died, or the
                // drop_foreground timeout expired there): close locally
                // and let the idle branch below re-apply the profile.
                let gs = ctx.game.gamestart.clone().unwrap();
                log_info!("profile", "game session ended pkg={} action={}",
                    gs,
                    if is_manual_mode { "manual_close" } else { "exit_performance" });
                if ctx.render.resolution_applied {
                    restore_resolution_target(&mut ctx, &gs);
                }
                if is_manual_mode {
                    restore_per_app_overrides(&mut ctx);
                }
                ctx.game.gamestart = None;
                ctx.game.active_app_name = None;
                ctx.game.session_pid = 0;
                ctx.game.game_pids = [0; crate::core::MAX_GAME_PIDS];
                ctx.game.game_pid_count = 0;
                ctx.power.fg_away_active = false;
                ctx.power.fg_away_timer = 0;
                ctx.render.manual_sidepanel_shown = false;
                ctx.need_profile_checkup = true;
            } else if is_manual_mode || (ctx.profile.cur_mode != ProfileMode::BalancedProfile && ctx.profile.cur_mode != ProfileMode::EcoMode) {
                ctx.need_profile_checkup = false;
            }
        }

        let mut effective_screen_state: i32 = if real_screen_state { 1 } else { 0 };
        // Handle initial -1 (unknown) as different from any state
        let prev_is_on = ctx.display.prev_screen_state == 1;
        let prev_is_off = ctx.display.prev_screen_state == 0;
        let state_changed = (real_screen_state && !prev_is_on) || (!real_screen_state && !prev_is_off);
        if state_changed {
            log_info!("power", "screen state changed from={} to={}",
                if ctx.display.prev_screen_state == 1 { "on" } else if ctx.display.prev_screen_state == 0 { "off" } else { "unknown" },
                if real_screen_state { "on" } else { "off" }
            );
            if !real_screen_state {
                clear_session_gesture_lock_if_needed(false);
                if ctx.profile.cur_mode == ProfileMode::PerformanceProfile
                    || ctx.game.gamestart.is_some()
                {
                    ctx.power.screen_off_timer = std::time::SystemTime::now()
                        .duration_since(std::time::UNIX_EPOCH)
                        .unwrap_or_default()
                        .as_secs() as i64;
                    ctx.power.grace_period_active = true;
                    log_info!("power", "grace period started timeout=10s keep_mode={}", profile_mode_name(ctx.profile.cur_mode));
                }
            } else {
                if ctx.power.grace_period_active {
                    log_info!("power", "grace period aborted action=keep_state");
                    ctx.power.grace_period_active = false;
                }
                ctx.power.screen_off_timer = 0;
                if ctx.power.manual_screen_off_dropped_perf {
                    ctx.power.manual_screen_off_dropped_perf = false;
                    if is_manual_mode && ctx.profile.cur_mode == ProfileMode::BalancedProfile {
                        log_info!("power", "screen on action=manual_restore_performance");
                        ctx.profile.cur_mode = ProfileMode::PerformanceProfile;
                        run_profiler(1, &ctx);
                    }
                }
            }
            ctx.display.prev_screen_state = if real_screen_state { 1 } else { 0 };
        }

        if ctx.power.grace_period_active {
            let now = std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .unwrap_or_default()
                .as_secs() as i64;
            if now - ctx.power.screen_off_timer < 10 {
                effective_screen_state = 1;
            } else {
                ctx.power.grace_period_active = false;
                ctx.power.screen_off_timer = 0;
                effective_screen_state = 0;
                if is_manual_mode {
                    if ctx.profile.cur_mode == ProfileMode::PerformanceProfile {
                        log_info!("power", "grace period expired action=manual_drop_to_balanced");
                        ctx.profile.cur_mode = ProfileMode::BalancedProfile;
                        ctx.power.manual_screen_off_dropped_perf = true;
                        run_profiler(2, &ctx);
                    } else {
                        log_info!(
                            "power",
                            "grace period expired action=keep_manual_profile mode={}",
                            profile_mode_name(ctx.profile.cur_mode)
                        );
                    }
                } else {
                    log_info!("power", "grace period expired action=drop_performance");
                    ctx.need_profile_checkup = true;
                }
            }
        }
        ctx.power.effective_screen_on = effective_screen_state != 0;

        handle_dynamic_bypass(&mut ctx);

        if ctx.is_initialize_complete
            && !is_manual_mode
            && ctx.profile.cur_mode != ProfileMode::PerformanceProfile
            && ctx.game.gamestart.is_none()
            && !ctx.need_profile_checkup
        {
            let is_low_power = get_low_power_state(&ctx.current_system_cache);

            if is_low_power && ctx.profile.cur_mode != ProfileMode::EcoMode {
                apply_eco_profile(&mut ctx);
            } else if !is_low_power && ctx.profile.cur_mode == ProfileMode::EcoMode {
                apply_balanced_profile(&mut ctx);
            } else {
                continue;
            }
        }

        if ctx.is_initialize_complete
            && ctx.game.gamestart.is_some()
            && effective_screen_state != 0
        {
            let gs = ctx.game.gamestart.as_deref().unwrap().to_string();
            if !ctx.need_profile_checkup
                && ctx.profile.cur_mode == ProfileMode::PerformanceProfile
                && ctx.render.has_applied_renderer
                && ctx.game.game_pid_count > 0
            {
                continue;
            }

            if !ctx.render.has_applied_renderer {
                ctx.render.applied_renderer_by_pid.retain(|p, _| {
                    std::path::Path::new(&format!("/proc/{p}")).exists()
                });
                let live_pid = if ctx.game.session_pid > 0 {
                    ctx.game.session_pid
                } else if ctx.current_system_cache.focused_app_str() == &gs {
                    ctx.current_system_cache.focused_pid
                } else {
                    0
                };

                let mut renderer_changed = false;
                if !IS_DEFAULT!(ctx.opts_renderer()) {
                    let renderer = ctx.opts_renderer().to_string();
                    renderer_changed = apply_smart_renderer(
                        &renderer,
                        &mut ctx.profile.saved_renderer,
                        &mut ctx.profile.saved_sys_renderer,
                    );
                } else if !ctx.saved_renderer_str().is_empty()
                    || !ctx.saved_sys_renderer_str().is_empty()
                {
                    // Switching directly from a game with a per-app renderer to a game
                    // configured as "default": restore the global renderer prop.
                    restore_saved_renderer(&mut ctx);
                }

                let pid_already_has_renderer = live_pid > 0
                    && !IS_DEFAULT!(ctx.opts_renderer())
                    && ctx
                        .render
                        .applied_renderer_by_pid
                        .get(&live_pid)
                        .is_some_and(|r| r.eq_ignore_ascii_case(ctx.opts_renderer()));
                if renderer_changed && pid_already_has_renderer {
                    log_info!(
                        "render",
                        "skip restart pkg={} pid={} renderer={} reason=pid_already_applied",
                        gs,
                        live_pid,
                        ctx.opts_renderer()
                    );
                }
                let needs_renderer_restart = renderer_changed && !pid_already_has_renderer;

                let mut reso_changed = false;
                if !IS_DEFAULT!(ctx.opts_resolution_downscale()) {
                    let downscale = ctx.opts_resolution_downscale().to_string();
                    let fps = ctx.opts_resolution_fps().to_string();
                    reso_changed = apply_resolution_target(
                        &mut ctx,
                        &gs,
                        &downscale,
                        &fps,
                    );
                }

                if needs_renderer_restart || reso_changed {
                    if live_pid > 0 {
                        ctx.render.applied_renderer_by_pid.remove(&live_pid);
                    }
                    ctx.render.is_restarting_renderer = true;
                    restart_target_app_inner(&gs);
                    ctx.render.is_restarting_renderer = false;
                    ctx.game.session_pid = 0;
                    ctx.game.game_pids = [0; crate::core::MAX_GAME_PIDS];
                    ctx.game.game_pid_count = 0;
                    ctx.pid_retries = 0;
                }

                ctx.render.has_applied_renderer = true;
            }

            if ctx.game.game_pid_count == 0 {
                // The tracked pid is the session pid from gameinfo
                // (single-pid Encore model); during prelaunch there is
                // no session yet, so fall back to the focused pid.
                let pid = if ctx.game.session_pid > 0 {
                    ctx.game.session_pid
                } else if ctx.current_system_cache.focused_app_str() == &gs {
                    ctx.game.prelaunch_until_ms = 0;
                    if ctx.game.active_app_name.is_none() {
                        ctx.game.active_app_name = Some(crate::label::label_of(&gs));
                    }
                    ctx.current_system_cache.focused_pid
                } else {
                    0
                };
                if pid > 0 {
                    ctx.game.game_pids[0] = pid;
                    ctx.game.game_pid_count = 1;
                    let active_renderer = if !IS_DEFAULT!(ctx.opts_renderer()) {
                        ctx.opts_renderer().to_string()
                    } else if !ctx.config.renderer.is_empty() {
                        ctx.config.renderer.clone()
                    } else {
                        "default".to_string()
                    };
                    ctx.render.applied_renderer_by_pid.insert(pid, active_renderer);
                }
                if ctx.game.game_pid_count == 0 {
                    let now_ms = std::time::SystemTime::now()
                        .duration_since(std::time::UNIX_EPOCH)
                        .map(|d| d.as_millis() as u64)
                        .unwrap_or(0);
                    if now_ms < ctx.game.prelaunch_until_ms {
                        // Still waiting for GameSpace `am start` to bring the prelaunched
                        // game into focus; do not consume pid_retries yet.
                        continue;
                    }
                    if ctx.pid_retries < 5 {
                        ctx.pid_retries += 1;
                        log_warn!("profile", "game app={} not spawned yet retry={}/5",
                            ctx.game.active_app_name.as_deref().unwrap_or(&gs), ctx.pid_retries);
                        thread::sleep(Duration::from_millis(200));
                        need_loop = true;
                        continue;
                    } else {
                        log_error!("profile", "no pid found app={} after retries=5 action=drop",
                            ctx.game.active_app_name.as_deref().unwrap_or(&gs));
                        ctx.game.gamestart = None;
                        ctx.game.active_app_name = None;
                        ctx.game.session_pid = 0;
                        ctx.game.prelaunched_pkg = None;
                        ctx.game.prelaunch_until_ms = 0;
                        ctx.pid_retries = 0;
                        ctx.render.manual_sidepanel_shown = false;
                        ctx.need_profile_checkup = true;
                        continue;
                    }
                }
                ctx.pid_retries = 0;
                for i in 0..ctx.game.game_pid_count {
                    if IS_TRUE!(ctx.opts_app_priority()) {
                        set_priority(ctx.game.game_pids[i as usize]);
                    } else if !IS_FALSE!(ctx.opts_app_priority()) && ctx.config.app_priority {
                        set_priority(ctx.game.game_pids[i as usize]);
                    }
                }
            }
            if !is_manual_mode {
                apply_performance_profile_inner(&mut ctx);
            } else {
                // Manual mode: per-app options (lite mode, DND on gaming,
                // per-game refresh rate, preload) still apply - only the
                // profile itself is not auto-applied, so the user's manually
                // selected profile stays untouched.
                if !ctx.render.manual_sidepanel_shown {
                    apply_per_app_overrides(&mut ctx);
                    save_daemon_state(&ctx);
                    // Show the sidepanel directly for the detected game: no
                    // profile application, no profile notification.
                    show_sidepanel(ctx.game.active_app_name.as_deref().unwrap_or(gs.as_str()));
                    ctx.render.manual_sidepanel_shown = true;
                }
            }
        } else if !is_manual_mode && ctx.is_initialize_complete && get_low_power_state(&ctx.current_system_cache) {
            apply_eco_profile(&mut ctx);
        } else if !is_manual_mode || !ctx.is_initialize_complete {
            // Manual mode startup: complete initialization once so the
            // "Initializing..." notification gets replaced, then never
            // auto-execute a profile again while manual mode stays on.
            apply_balanced_profile(&mut ctx);
        } else if ctx.game.gamestart.is_none() {
            // Manual mode idle: never auto-execute a profile. Only restore
            // per-app overrides (refresh rate, DND, renderer) left behind by
            // the game session so the user's manual state stays clean.
            restore_per_app_overrides(&mut ctx);
        }
    }

    clear_session_gesture_lock_if_needed(false);
    restore_module_prop();
    if inotify_fd >= 0 {
        unsafe { libc::close(inotify_fd) };
    }
    0
}

fn restart_target_app_inner(pkg: &str) {
    crate::util::restart_target_app(pkg);
    // Note: util::restart_target_app already sleeps 700ms, no additional sleep needed
}

fn binder_companion_lock_watcher(lock_path: String, pipe_write: i32) {
    let c_path = match std::ffi::CString::new(lock_path.as_str()) {
        Ok(p) => p,
        Err(_) => return,
    };
    let fd = unsafe { libc::open(c_path.as_ptr(), libc::O_RDWR | libc::O_CREAT, 0o600) };
    if fd >= 0 {
        unsafe {
            let mut fl = std::mem::zeroed::<libc::flock>();
            fl.l_type = libc::F_WRLCK as i16;
            fl.l_whence = libc::SEEK_SET as i16;
            if libc::fcntl(fd, libc::F_SETLKW, &mut fl as *mut libc::flock) != -1 {
                fl.l_type = libc::F_UNLCK as i16;
                libc::fcntl(fd, libc::F_SETLK, &mut fl as *mut libc::flock);
            }
            libc::close(fd);
        }
    }

    let signal_byte: u8 = 1;
    unsafe {
        libc::write(pipe_write, &signal_byte as *const u8 as *const _, 1);
    }
}
