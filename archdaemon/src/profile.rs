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

//! Profile application.

use crate::sysprop::{get_into, set};
use crate::fileops;
use crate::config::refresh_rate::{apply_dynamic_refresh_rate, get_current_refresh_rate};
use crate::core::{
    DaemonContext, GameConfig, ProfileMode,
    SystemStateCache, GAME_INFO, DAEMON_STATE_FILE, PROFILE_MODE,
};
use crate::{IS_DEFAULT, IS_FALSE, IS_TRUE};
use crate::config::state::save_daemon_state;
use crate::io::write2file;
use crate::log_info;
#[cfg(test)]
use crate::monitor::get_visible_package;
use crate::preload::GamePreload;
use crate::util::{notify, toast};

use std::ffi::CString;
use std::sync::atomic::{AtomicBool, AtomicI8, Ordering};
use std::thread;

/// Tracks whether the Sidepanel Lock Gesture toggle wrote `zx_gaming_gesture_lock=1`
/// during the current session so game exit / screen off / idle always clears it cleanly.
static SESSION_GESTURE_LOCK_ACTIVE: AtomicBool = AtomicBool::new(false);

fn write_gesture_lock_namespace(ns: &str, val: &str) -> bool {
    crate::rbinder::shell_command("settings", &["put", ns, "zx_gaming_gesture_lock", val])
        || crate::shell::run_tool("settings", &["put", ns, "zx_gaming_gesture_lock", val])
}

pub fn set_gesture_lock_setting(enabled: bool) -> bool {
    let val = if enabled { "1" } else { "0" };
    let ok = write_gesture_lock_namespace("global", val);
    if !enabled {
        let _ = write_gesture_lock_namespace("secure", "0");
    }
    if ok {
        SESSION_GESTURE_LOCK_ACTIVE.store(enabled, Ordering::Release);
    } else {
        crate::log_warn!("profile", "failed to set zx_gaming_gesture_lock={val}");
    }
    ok
}

pub fn clear_session_gesture_lock_if_needed(force_boot_clear: bool) {
    let was_active = SESSION_GESTURE_LOCK_ACTIVE.swap(false, Ordering::AcqRel);
    if !was_active && !force_boot_clear {
        return;
    }
    let ok = write_gesture_lock_namespace("global", "0");
    if force_boot_clear {
        let _ = write_gesture_lock_namespace("secure", "0");
    }
    if !ok {
        crate::log_warn!("profile", "failed to clear zx_gaming_gesture_lock");
        if was_active {
            SESSION_GESTURE_LOCK_ACTIVE.store(true, Ordering::Release);
        }
    }
}

/// Tracks manual DND toggles sent via `TX_SET_DND` (e.g. SidePanel) during a
/// game session: `-1` = none, `0` = user turned OFF, `1` = user turned ON.
static SESSION_DND_OVERRIDE: AtomicI8 = AtomicI8::new(-1);

/// Written exclusively by `sysdaemon`'s `TX_SET_REFRESH_RATE` handler whenever
/// a refresh rate change is applied via SurfaceFlinger (e.g. Sidepanel switch).
const CURRENT_RR_PATH: &str = "/data/adb/.config/AZenith/current_rr.txt";

fn file_mtime_ns(path: &str) -> i64 {
    let Ok(meta) = std::fs::metadata(path) else {
        return 0;
    };
    let Ok(modified) = meta.modified() else {
        return 0;
    };
    let Ok(dur) = modified.duration_since(std::time::UNIX_EPOCH) else {
        return 0;
    };
    i64::try_from(dur.as_nanos()).unwrap_or(i64::MAX)
}

fn should_restore_refresh_rate(
    saved_rr: i32,
    rr_overridden: bool,
    saved_mtime_ns: i64,
    current_mtime_ns: i64,
) -> bool {
    if saved_rr <= 0 {
        return false;
    }
    if rr_overridden {
        return true;
    }
    // Legacy daemon_state files only recorded saved_refresh_rate when an override
    // was active (saved_mtime_ns stays -1), so honor them on restore.
    if saved_mtime_ns < 0 {
        return true;
    }
    current_mtime_ns != saved_mtime_ns
}

fn restore_refresh_rate(ctx: &mut DaemonContext) -> bool {
    let cur_mtime_ns = if ctx.display.saved_refresh_rate > 0 && !ctx.display.rr_overridden {
        file_mtime_ns(CURRENT_RR_PATH)
    } else {
        ctx.display.saved_rr_mtime_ns
    };
    let should_restore = should_restore_refresh_rate(
        ctx.display.saved_refresh_rate,
        ctx.display.rr_overridden,
        ctx.display.saved_rr_mtime_ns,
        cur_mtime_ns,
    );
    if should_restore {
        apply_dynamic_refresh_rate(ctx.display.saved_refresh_rate);
    }
    ctx.display.saved_refresh_rate = -1;
    ctx.display.rr_overridden = false;
    ctx.display.saved_rr_mtime_ns = -1;
    should_restore
}

pub fn note_session_dnd_toggle(enabled: bool) {
    SESSION_DND_OVERRIDE.store(if enabled { 1 } else { 0 }, Ordering::Release);
}

fn restore_dnd_state(ctx: &mut DaemonContext) -> bool {
    let manual_override = SESSION_DND_OVERRIDE.swap(-1, Ordering::AcqRel);
    let effective_dnd = match manual_override {
        1 => true,
        0 => false,
        _ => ctx.dnd_enabled,
    };
    let had_dnd = effective_dnd && ctx.display.saved_zen_mode >= 0;
    if had_dnd && ctx.display.saved_zen_mode == 0 {
        crate::profiles_bin::utility::disable_dnd();
    }
    ctx.dnd_enabled = false;
    ctx.display.saved_zen_mode = -1;
    had_dnd
}

// ---------------------------------------------------------------------------
// Function pointers (mirroring utility.c)
// ---------------------------------------------------------------------------
static GET_SCREENSTATE: std::sync::OnceLock<Box<dyn Fn(&SystemStateCache) -> bool + Send + Sync>> = std::sync::OnceLock::new();
static GET_LOW_POWER_STATE: std::sync::OnceLock<Box<dyn Fn(&SystemStateCache) -> bool + Send + Sync>> = std::sync::OnceLock::new();

pub fn init_screenstate_fn() {
    let _ = GET_SCREENSTATE.set(Box::new(get_screenstate_normal));
    let _ = GET_LOW_POWER_STATE.set(Box::new(get_low_power_state_normal));
}

pub fn get_screenstate(cache: &SystemStateCache) -> bool {
    GET_SCREENSTATE.get().map(|f| f(cache)).unwrap_or(true)
}

pub fn get_low_power_state(cache: &SystemStateCache) -> bool {
    GET_LOW_POWER_STATE.get().map(|f| f(cache)).unwrap_or(false)
}

fn get_screenstate_normal(cache: &SystemStateCache) -> bool {
    cache.screen_awake != 0
}

fn get_low_power_state_normal(cache: &SystemStateCache) -> bool {
    cache.battery_saver != 0
}

// ---------------------------------------------------------------------------
// profile_mode_name
// ---------------------------------------------------------------------------
pub fn profile_mode_name(mode: ProfileMode) -> &'static str {
    mode.name()
}

// ---------------------------------------------------------------------------
// run_profiler (takes ctx for gamestart/pids access)
// ---------------------------------------------------------------------------
pub fn run_profiler(profile: i32, _ctx: &DaemonContext) {
    crate::module::is_kanged();

    let _ = write2file(PROFILE_MODE, false, false, &format!("{profile}\n"));
    crate::binder_ipc::notify_profile_changed(profile);

    let profile_str = profile.to_string();
    crate::profiles_bin::run_detached(&[&profile_str]);
}

// ---------------------------------------------------------------------------
// gameinfo session (owned by sysdaemon, consumed here)
// ---------------------------------------------------------------------------
/// Parse one gameinfo snapshot: `"{pkg} {pid} {uid}"` on the first line,
/// or `NULL` when no game session is active in sysdaemon.
pub fn parse_gameinfo(content: &str) -> Option<(String, i32, i32)> {
    let mut it = content.lines().next()?.split_whitespace();
    let pkg = it.next()?;
    if pkg == "NULL" || pkg.is_empty() {
        return None;
    }
    let pid: i32 = it.next()?.parse().ok()?;
    let uid: i32 = it.next().and_then(|v| v.parse().ok()).unwrap_or(0);
    Some((pkg.to_string(), pid, uid))
}

pub fn read_gameinfo_session() -> Option<(String, i32, i32)> {
    std::fs::read_to_string(GAME_INFO)
        .ok()
        .and_then(|c| parse_gameinfo(&c))
}

// ---------------------------------------------------------------------------
// is_manual_mode (mirrors C profiles.c: AIenabled "0" = manual, "1" = auto)
// ---------------------------------------------------------------------------
pub fn is_manual_mode(ctx: &DaemonContext) -> bool {
    ctx.prev_ai_state_str() == "0"
}

// ---------------------------------------------------------------------------
// show_sidepanel (mirrors C profiles.c)
// ---------------------------------------------------------------------------
/// Broadcasts a dedicated intent so ZenithReceiver can show the sidepanel
/// overlay for the detected game, without applying a profile or posting a
/// notification.
pub fn show_sidepanel(app_label: &str) {
    let _ = crate::shell::am_broadcast(
        "zx.azenith.ACTION_SHOW_SIDEPANEL",
        "zx.azenith/.receiver.ZenithReceiver",
        &["--es", "sidepanel_pkg", app_label],
    );
    log_info!("sidepanel", "broadcast action=show app={}", app_label);
}

// ---------------------------------------------------------------------------
// restore_saved_renderer (mirrors C profiles.c)
// ---------------------------------------------------------------------------
/// Restores the renderer saved before a per-game override was applied.
pub fn restore_saved_renderer(ctx: &mut DaemonContext) {
    if ctx.saved_renderer_str().is_empty() && ctx.saved_sys_renderer_str().is_empty() {
        return;
    }

    let saved_ref = ctx.saved_renderer_str().to_string();
    let saved_sys = ctx.saved_sys_renderer_str().to_string();

    let restore_target = if !saved_sys.is_empty() && saved_sys != "default" {
        saved_sys.as_str()
    } else if !saved_ref.is_empty() {
        saved_ref.as_str()
    } else {
        "default"
    };

    let mut current_now = [0u8; 92];
    let _ = get_into("debug.hwui.renderer", &mut current_now);
    let current_now = unsafe {
        std::ffi::CStr::from_ptr(current_now.as_ptr()).to_string_lossy().into_owned()
    };
    let current_now = if current_now.is_empty() { "default".to_string() } else { current_now };

    let mut current_re = [0u8; 92];
    let _ = get_into("debug.renderengine.backend", &mut current_re);
    let current_re = unsafe {
        std::ffi::CStr::from_ptr(current_re.as_ptr()).to_string_lossy().into_owned()
    };

    let sdk = crate::sysprop::get_or_default("ro.build.version.sdk", "31")
        .trim()
        .parse::<u32>()
        .unwrap_or(31);
    let expected = crate::profiles_bin::utility::resolve_renderer_props(restore_target, sdk);

    let needs_restore = match expected {
        Some((exp_hwui, exp_re, _)) => current_now != exp_hwui || current_re != exp_re,
        None => current_now != "default" || !current_re.is_empty(),
    };

    if needs_restore {
        log_info!("render", "renderer restored target={}", restore_target);
        crate::profiles_bin::utility::setrender(restore_target);
    }

    ctx.profile.saved_renderer = [0; 92];
    ctx.profile.saved_sys_renderer = [0; 92];
}

// ---------------------------------------------------------------------------
// apply_per_app_overrides
// ---------------------------------------------------------------------------
/// Applies per-app game options: lite mode, DND on gaming, per-game refresh
/// rate and game preload. These are game-specific overrides rather than the
/// profile itself, so they run in BOTH auto and manual mode - per-app options
/// must not be gated by manual mode. Renderer/resolution/PID priority are
/// applied separately in the game block.
pub fn apply_per_app_overrides(ctx: &mut DaemonContext) {
    // lite mode - must be set before run_profiler() because the profile
    // settings binary reads this prop while applying a profile.
    let prev_lite = crate::sysprop::get_or_default("sys.azenith.litemode", "0") == "1";
    let new_lite = if IS_TRUE!(ctx.opts_perf_lite_mode()) {
        true
    } else if IS_FALSE!(ctx.opts_perf_lite_mode()) {
        false
    } else {
        ctx.config.cpu_limit
    };
    set("sys.azenith.litemode", if new_lite { "1" } else { "0" });

    // In Manual Mode while already on PerformanceProfile, re-apply so a
    // per-app lite-mode override takes effect immediately. Going Full -> Lite
    // runs Balanced synchronously first inside one worker to clear chipset
    // tweaks that Lite Mode skips.
    if is_manual_mode(ctx) && ctx.profile.cur_mode == ProfileMode::PerformanceProfile {
        if !prev_lite && new_lite {
            log_info!("profile", "lite mode override enabled in manual perf action=refresh_via_balanced");
            crate::profiles_bin::run_detached(&["refresh_perf_lite"]);
        } else if prev_lite && !new_lite {
            log_info!("profile", "lite mode override disabled in manual perf action=reapply_performance");
            crate::profiles_bin::run_detached(&["1"]);
        }
    }

    // DND on gaming
    let manual_override = SESSION_DND_OVERRIDE.swap(-1, Ordering::AcqRel);
    let currently_on = if ctx.display.saved_zen_mode < 0 {
        // Fresh game session: snapshot pre-game zen_mode and ignore any stale
        // pre-game Quick Settings toggle.
        ctx.display.saved_zen_mode = ctx.current_system_cache.zen_mode;
        ctx.dnd_enabled
    } else {
        match manual_override {
            1 => true,
            0 => false,
            _ => ctx.dnd_enabled,
        }
    };

    let want_dnd = IS_TRUE!(ctx.opts_dnd_on_gaming())
        || (!IS_FALSE!(ctx.opts_dnd_on_gaming()) && ctx.config.dnd);

    if want_dnd && !currently_on {
        if ctx.display.saved_zen_mode == 0 {
            crate::profiles_bin::utility::enable_dnd();
        }
        ctx.dnd_enabled = true;
    } else if !want_dnd && currently_on {
        if ctx.display.saved_zen_mode == 0 {
            crate::profiles_bin::utility::disable_dnd();
        }
        ctx.dnd_enabled = false;
    } else {
        ctx.dnd_enabled = currently_on;
    }

    // per-game refresh rate: always snapshot the pre-game rate and
    // current_rr.txt mtime on a fresh game session so a manual mid-game
    // Sidepanel switch is restored on game exit even when per-app
    // refresh_rate is "default", without interfering with VRR when untouched.
    if ctx.display.saved_refresh_rate < 0 {
        ctx.display.saved_refresh_rate = get_current_refresh_rate();
        ctx.display.saved_rr_mtime_ns = file_mtime_ns(CURRENT_RR_PATH);
        ctx.display.rr_overridden = false;
    }
    if !IS_DEFAULT!(ctx.opts_refresh_rate()) {
        let rr: i32 = ctx.opts_refresh_rate().parse().unwrap_or(0);
        if rr > 0 {
            ctx.display.rr_overridden = true;
            apply_dynamic_refresh_rate(rr);
        }
    }

    // game preload
    let is_preload_active = if !IS_FALSE!(ctx.opts_game_preload()) {
        ctx.config.app_preload
    } else {
        false
    };

    if IS_TRUE!(ctx.opts_game_preload()) || is_preload_active {
        let app_name = ctx.game.active_app_name.as_deref().unwrap_or(ctx.game.gamestart.as_deref().unwrap_or("unknown"));
        notify("AZenith Preload", &format!("Preloading initiated for: {app_name}"), true, 10000, None);

        let package = ctx.game.gamestart.as_deref().unwrap_or("");
        let mut p_args = PreloadArgs::default();
        let bytes = package.as_bytes();
        let n = bytes.len().min(p_args.package.len() - 1);
        p_args.package[..n].copy_from_slice(&bytes[..n]);
        p_args.package[n] = 0;

        let pkg_for_thread = c_string_from_fixed(&p_args.package);
        thread::spawn(move || {
            GamePreload(pkg_for_thread.to_str().unwrap_or(""));
        });
    }
}

// ---------------------------------------------------------------------------
// restore_per_app_overrides
// ---------------------------------------------------------------------------
/// Restores per-app overrides once a game session ends in manual mode (auto
/// mode restores them through apply_balanced_profile / apply_eco_profile).
/// Idempotent: every piece of saved state is cleared as it is restored, so
/// repeated calls are no-ops.
pub fn restore_per_app_overrides(ctx: &mut DaemonContext) {
    let had_session_state =
        ctx.display.saved_refresh_rate >= 0 || ctx.display.saved_zen_mode >= 0;
    let had_refresh = restore_refresh_rate(ctx);
    let had_renderer = !ctx.saved_renderer_str().is_empty();

    let had_dnd = restore_dnd_state(ctx);
    clear_session_gesture_lock_if_needed(false);

    restore_saved_renderer(ctx);

    if had_session_state || had_refresh || had_dnd || had_renderer {
        fileops::remove_file_best_effort(DAEMON_STATE_FILE);
    }
}

// ---------------------------------------------------------------------------
// apply_performance_profile_inner
// ---------------------------------------------------------------------------
pub fn apply_performance_profile_inner(ctx: &mut DaemonContext) {
    toast("Applying Performance Profile");

    let prev_mode = ctx.profile.cur_mode;
    ctx.profile.cur_mode = ProfileMode::PerformanceProfile;
    ctx.need_profile_checkup = false;

    let app_name = ctx.game.active_app_name.as_deref().unwrap_or(ctx.game.gamestart.as_deref().unwrap_or("unknown"));
    let pkg = ctx.game.gamestart.as_deref().unwrap_or("unknown");
    notify("Performance Profile", &format!("Running at {app_name}"), false, 0, None);
    log_info!("profile", "profile changed from={} to=performance app={} pkg={}",
        profile_mode_name(prev_mode), app_name, pkg);

    apply_per_app_overrides(ctx);

    let start = std::time::Instant::now();
    run_profiler(1, ctx);
    let elapsed = start.elapsed().as_secs_f64();
    log_info!("profile", "profile applied name=performance elapsed={:.4}s", elapsed);

    save_daemon_state(ctx);
}

// ---------------------------------------------------------------------------
// apply_eco_profile
// ---------------------------------------------------------------------------
pub fn apply_eco_profile(ctx: &mut DaemonContext) {
    if ctx.profile.cur_mode == ProfileMode::EcoMode {
        clear_session_gesture_lock_if_needed(false);
        return;
    }

    toast("Applying Eco Mode");

    let prev_mode = ctx.profile.cur_mode;
    ctx.profile.cur_mode = ProfileMode::EcoMode;
    ctx.need_profile_checkup = false;

    notify("ECO Mode", "System is now at Endurance state", false, 0, None);
    log_info!("profile", "profile changed from={} to=eco reason=low_power", profile_mode_name(prev_mode));

    restore_refresh_rate(ctx);

    restore_dnd_state(ctx);
    clear_session_gesture_lock_if_needed(!ctx.is_initialize_complete);

    restore_saved_renderer(ctx);

    let start = std::time::Instant::now();
    run_profiler(3, ctx);
    let elapsed = start.elapsed().as_secs_f64();
    log_info!("profile", "profile applied name=eco elapsed={:.4}s", elapsed);

    fileops::remove_file_best_effort(DAEMON_STATE_FILE);
}

// ---------------------------------------------------------------------------
// apply_balanced_profile
// ---------------------------------------------------------------------------
pub fn apply_balanced_profile(ctx: &mut DaemonContext) {
    if ctx.is_initialize_complete && ctx.profile.cur_mode == ProfileMode::BalancedProfile {
        clear_session_gesture_lock_if_needed(false);
        return;
    }

    toast("Applying Balanced Profile");

    let prev_mode = ctx.profile.cur_mode;
    ctx.profile.cur_mode = ProfileMode::BalancedProfile;
    ctx.need_profile_checkup = false;

    notify("Balanced Profile", "System is now at Optimal state", false, 0, None);
    log_info!("profile", "profile changed from={} to=balanced reason={}",
        profile_mode_name(prev_mode),
        if ctx.is_initialize_complete { "idle" } else { "startup" }
    );

    restore_refresh_rate(ctx);

    restore_dnd_state(ctx);
    clear_session_gesture_lock_if_needed(!ctx.is_initialize_complete);

    restore_saved_renderer(ctx);

    let start = std::time::Instant::now();
    run_profiler(2, ctx);
    let elapsed = start.elapsed().as_secs_f64();
    log_info!("profile", "profile applied name=balanced elapsed={:.4}s", elapsed);

    if !ctx.is_initialize_complete {
        notify("Daemon Info", "AZenith is running successfully", false, 60000, None);
        ctx.is_initialize_complete = true;
    }

    fileops::remove_file_best_effort(DAEMON_STATE_FILE);
}

// ---------------------------------------------------------------------------
// load_game_config_for_pkg
// ---------------------------------------------------------------------------
pub fn load_game_config_for_pkg(pkg: &str, options: &mut GameConfig) -> bool {
    let _mutex = crate::core::CACHE_MUTEX.get().unwrap().lock().unwrap();
    if let Some(cache_lock) = crate::core::G_GAME_CACHE.get() {
        let cache_vec = cache_lock.read().unwrap();
        for entry in cache_vec.iter() {
            if entry.field_as_str(&entry.package) == pkg {
                *options = entry.clone();
                return true;
            }
        }
    }

    GameConfig::set_field(&mut options.package, pkg);
    GameConfig::set_field(&mut options.perf_lite_mode, "default");
    GameConfig::set_field(&mut options.dnd_on_gaming, "default");
    GameConfig::set_field(&mut options.app_priority, "default");
    GameConfig::set_field(&mut options.game_preload, "default");
    GameConfig::set_field(&mut options.refresh_rate, "default");
    GameConfig::set_field(&mut options.renderer, "default");
    GameConfig::set_field(&mut options.resolution_downscale, "default");
    GameConfig::set_field(&mut options.resolution_fps, "default");
    GameConfig::set_field(&mut options.bypass_charging, "default");
    false
}

// ---------------------------------------------------------------------------
// apply_prelaunch_game
// ---------------------------------------------------------------------------
/// Pre-applies per-app configuration (renderer, resolution downscale, refresh
/// rate, lite mode, DND, preload, bypass charging, and Performance Profile in
/// Auto Mode) BEFORE GameSpace launches the game activity (`am start`).
///
/// Because renderer and resolution downscale are applied before the game process
/// starts, `ctx.render.has_applied_renderer` is marked `true` immediately so the
/// daemon skips killing/restarting the app on launch.
pub fn apply_prelaunch_game(ctx: &mut DaemonContext, pkg: &str) {
    let pkg = pkg.trim();
    if pkg.is_empty() {
        return;
    }

    let mut candidate_opts = GameConfig::default();
    if !load_game_config_for_pkg(pkg, &mut candidate_opts) {
        log_info!("prelaunch", "prelaunch skipped pkg={} reason=not_in_applist", pkg);
        return;
    }

    if ctx.game.gamestart.as_deref() != Some(pkg) {
        if let Some(old_gs) = ctx.game.gamestart.clone() {
            if ctx.render.resolution_applied {
                crate::config::resolution::restore_resolution_target(ctx, &old_gs);
            }
        }
    }

    ctx.opts = candidate_opts;
    ctx.game.gamestart = Some(pkg.to_string());
    ctx.game.prelaunched_pkg = Some(pkg.to_string());
    ctx.game.active_app_name = Some(pkg.to_string());
    ctx.game.session_pid = 0;
    ctx.game.game_pids = [0; crate::core::MAX_GAME_PIDS];
    ctx.game.game_pid_count = 0;
    ctx.pid_retries = 0;
    let now_ms = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0);
    ctx.game.prelaunch_until_ms = now_ms + 12_000;

    // 1. Apply per-app renderer & resolution downscale BEFORE the process spawns
    //    so Android starts the activity with the target HWUI backend and game mode
    //    directly without needing `restart_target_app_inner`.
    if !IS_DEFAULT!(ctx.opts_renderer()) {
        let renderer = ctx.opts_renderer().to_string();
        let _ = crate::config::rendering::apply_smart_renderer(
            &renderer,
            &mut ctx.profile.saved_renderer,
            &mut ctx.profile.saved_sys_renderer,
        );
    }

    if !IS_DEFAULT!(ctx.opts_resolution_downscale()) {
        let downscale = ctx.opts_resolution_downscale().to_string();
        let fps = ctx.opts_resolution_fps().to_string();
        let _ = crate::config::resolution::apply_resolution_target(
            ctx,
            pkg,
            &downscale,
            &fps,
        );
    }
    ctx.render.has_applied_renderer = true;

    // 2. Apply per-app overrides in BOTH Auto Mode and Manual Mode.
    let manual = is_manual_mode(ctx);
    if !manual {
        apply_performance_profile_inner(ctx);
    } else {
        apply_per_app_overrides(ctx);
        save_daemon_state(ctx);
        ctx.render.manual_sidepanel_shown = true;
    }

    // 3. Apply dynamic bypass charging & update gameinfo.
    crate::bypass::handle_dynamic_bypass(ctx);
    ctx.need_profile_checkup = false;

    log_info!(
        "prelaunch",
        "prelaunch applied pkg={} manual_mode={} skip_restart=true",
        pkg,
        manual
    );
}

// ---------------------------------------------------------------------------
// get_gamestart (test helper)
// ---------------------------------------------------------------------------
#[cfg(test)]
pub fn get_gamestart(options: &mut GameConfig, cache: &SystemStateCache) -> Option<String> {
    let pkg = match get_visible_package(cache) {
        Some(p) => p,
        None => {
            // Debug: log why visible package is None (only if focused is non-empty)
            let focused = cache.focused_app_str();
            let screen_ok = get_screenstate(cache);
            if !focused.is_empty() {
                crate::log_debug!("profile", "game check: focused={} screen_ok={} but get_visible_package returned None", focused, screen_ok);
            }
            return None;
        }
    };

    let _mutex = crate::core::CACHE_MUTEX.get().unwrap().lock().unwrap();

    let cache_lock = match crate::core::G_GAME_CACHE.get() {
        Some(v) => v,
        None => return None,
    };
    let cache_vec = cache_lock.read().unwrap();
    if cache_vec.is_empty() {
        return None;
    }

    let mut match_found = false;
    let mut perf_lite_mode = String::new();
    let mut dnd_on_gaming = String::new();
    let mut app_priority = String::new();
    let mut game_preload = String::new();
    let mut refresh_rate = String::new();
    let mut renderer = String::new();
    let mut resolution_downscale = String::new();
    let mut resolution_fps = String::new();
    let mut bypass_charging = String::new();

    for entry in cache_vec.iter() {
        let entry_pkg = entry.field_as_str(&entry.package);
        if entry_pkg == pkg {
            match_found = true;
            perf_lite_mode = entry.field_as_str(&entry.perf_lite_mode).to_string();
            dnd_on_gaming = entry.field_as_str(&entry.dnd_on_gaming).to_string();
            app_priority = entry.field_as_str(&entry.app_priority).to_string();
            game_preload = entry.field_as_str(&entry.game_preload).to_string();
            refresh_rate = entry.field_as_str(&entry.refresh_rate).to_string();
            renderer = entry.field_as_str(&entry.renderer).to_string();
            resolution_downscale = entry.field_as_str(&entry.resolution_downscale).to_string();
            resolution_fps = entry.field_as_str(&entry.resolution_fps).to_string();
            bypass_charging = entry.field_as_str(&entry.bypass_charging).to_string();
            break;
        }
    }

    if match_found {
        GameConfig::set_field(&mut options.perf_lite_mode, &perf_lite_mode);
        GameConfig::set_field(&mut options.dnd_on_gaming, &dnd_on_gaming);
        GameConfig::set_field(&mut options.app_priority, &app_priority);
        GameConfig::set_field(&mut options.game_preload, &game_preload);
        GameConfig::set_field(&mut options.refresh_rate, &refresh_rate);
        GameConfig::set_field(&mut options.renderer, &renderer);
        GameConfig::set_field(&mut options.resolution_downscale, &resolution_downscale);
        GameConfig::set_field(&mut options.resolution_fps, &resolution_fps);
        GameConfig::set_field(&mut options.bypass_charging, &bypass_charging);
    }

    if !match_found {
        crate::log_debug!("profile", "game check: pkg={} not in gamelist (count={})", pkg, cache_vec.len());
        return None;
    }

    Some(pkg)
}

// ---------------------------------------------------------------------------
// PreloadArgs
// ---------------------------------------------------------------------------
#[derive(Clone)]
pub struct PreloadArgs {
    pub package: [u8; 256],
}

impl Default for PreloadArgs {
    fn default() -> Self {
        Self { package: [0; 256] }
    }
}

fn c_string_from_fixed(arr: &[u8]) -> CString {
    let len = arr.iter().position(|&b| b == 0).unwrap_or(arr.len());
    CString::new(&arr[..len]).unwrap_or_default()
}

#[cfg(test)]
mod tests {
    use super::{file_mtime_ns, parse_gameinfo, should_restore_refresh_rate};

    #[test]
    fn parses_active_session() {
        assert_eq!(
            parse_gameinfo("com.mobile.legends 23312 10352\nTime: 21:42:03\n"),
            Some(("com.mobile.legends".to_string(), 23312, 10352))
        );
    }

    #[test]
    fn parses_null_session() {
        assert_eq!(parse_gameinfo("NULL 0 0\nTime: 00:06:13\n"), None);
        assert_eq!(parse_gameinfo(""), None);
        assert_eq!(parse_gameinfo("garbage\n"), None);
    }

    #[test]
    fn rr_not_restored_when_default_and_untouched() {
        assert!(!should_restore_refresh_rate(60, false, 0, 0));
        assert!(!should_restore_refresh_rate(60, false, 123_456, 123_456));
    }

    #[test]
    fn rr_restored_when_sidepanel_writes_current_rr() {
        // File did not exist at game start, then Sidepanel switched to 120Hz.
        assert!(should_restore_refresh_rate(60, false, 0, 999_000));
        // File existed at game start and Sidepanel updated it mid-session.
        assert!(should_restore_refresh_rate(60, false, 100_000, 200_000));
    }

    #[test]
    fn rr_restored_when_per_app_override_set() {
        assert!(should_restore_refresh_rate(60, true, 100_000, 100_000));
    }

    #[test]
    fn rr_restored_for_legacy_state_and_ignored_when_invalid() {
        assert!(should_restore_refresh_rate(60, false, -1, 0));
        assert!(!should_restore_refresh_rate(-1, true, 0, 999_000));
        assert!(!should_restore_refresh_rate(0, true, 0, 999_000));
    }

    #[test]
    fn file_mtime_ns_detects_creation_and_update() {
        let path = std::env::temp_dir().join(format!(
            "azenith_rr_mtime_test_{}.txt",
            std::process::id()
        ));
        let path_str = path.to_str().unwrap();
        let _ = std::fs::remove_file(&path);

        assert_eq!(file_mtime_ns(path_str), 0);

        std::fs::write(&path, "1\n").unwrap();
        let t1 = file_mtime_ns(path_str);
        assert!(t1 > 0);

        std::thread::sleep(std::time::Duration::from_millis(15));
        std::fs::write(&path, "2\n").unwrap();
        let t2 = file_mtime_ns(path_str);
        assert!(t2 > t1);

        let _ = std::fs::remove_file(&path);
    }
}
