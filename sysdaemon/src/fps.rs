// Copyright (C) 2026 Rianixia & Zexshia
//
// This program is free software: you can redistribute it and/or modify
// it under the terms of the GNU General Public License as published by
// the Free Software Foundation, version 3.
//
// This program is distributed in the hope that it will be useful,
// but WITHOUT ANY WARRANTY; without even the implied warranty of
// MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
// GNU General Public License for more details.
//
// You should have received a copy of the GNU General Public License
// along with this program.  If not, see <https://www.gnu.org/licenses/>.
//
// ---------------- fps client: presented frame rate for the focused task ----------------
//
// Four sources are available:
//
//   windowmanager   pure-Binder IWindowManager.registerTaskFpsCallback + ITaskFpsCallback stub.
//                   gated on ACCESS_FPS_COUNTER (signature|privileged), which AMS hands to uid 0
//                   for free, so the client has to run as root - hence an app_process this daemon
//                   spawns rather than code in the manager APK. Cheap: the framework pushes the
//                   rate at roughly 2 Hz.
//   binder          eBPF classic tracepoint on binder_transaction, filtered in-kernel to the
//                   focused app's one-way frame notifications to SurfaceFlinger. Nothing is
//                   patched in the app's memory. Needs a kernel with tracepoints and root.
//                   Falls back to a tracefs tracepoint reader (no aya/BPF program, works on
//                   32-bit daemons too) when the eBPF backend is unavailable.
//   uprobe          eBPF uprobe on libgui's Surface::queueBuffer family, attached to the focused
//                   app's processes and counted in userspace. Per-process and independent of
//                   SurfaceFlinger bookkeeping, but needs a kernel with BPF uprobes, a writable
//                   tracefs and root. 64-bit builds only: aya has no 32-bit Android support.
//   surfaceflinger  `dumpsys SurfaceFlinger --timestats -dump` sampled once per second and
//                   differentiated from the global `totalFrames` counter. Costs a dumpsys per
//                   tick, but works on builds where the TaskFpsCallback path is unavailable.
//
// All publish "<fps> <epoch_ms>" to <cfg>/API/current_fps, so the manager does not care which
// one is active. The same loop also publishes cumulative per-frame intervals to
// <cfg>/API/current_frametime ("<epoch_ms> <gen> <source> <frames> <sum_us> <hist>", one
// line about once per second) for archdaemon's low1/low01/jank. windowmanager has no
// intervals and publishes source "none"; gate closed writes NO_ACTIVE_GAME to both files.
//
// <cfg>/debug/explicit_fps_mthd pins the source:
//
//   missing / empty          automatic, staying on the last source that
//                            published:
//                            64-bit  binder (BPF) -> tracefs -> uprobe ->
//                                    surfaceflinger -> windowmanager
//                            32-bit  tracefs -> surfaceflinger ->
//                                    windowmanager
//                            The uprobe step is skipped entirely for
//                            noUprobe-ruled packages.
//   use_windmanager          windowmanager only, even when it keeps failing
//   use_uprobe               uprobe only, even when it keeps failing (still
//                            subject to noUprobe rules)
//   use_binder               binder tracepoint (BPF first on 64-bit, tracefs
//                            fallback) only, even when it keeps failing
//   use_tracefs              binder tracepoint through tracefs only, even when
//                            it keeps failing
//   use_sf                   surfaceflinger only, even when it keeps failing
//
// The flag is re-read while a source runs, so changing it takes effect without restarting the
// daemon.
//
// Game gate: the source only runs while a game is running (or while always-on is set).
//
//   <cfg>/API/gameinfo            "<package> <pid> <uid>" on its first line while a game runs,
//                                 "NULL 0 0" (or no file at all) when there is none.
//   <cfg>/debug/fps_counter_alwayson
//                                 "true" keeps the fps counter running without a game, exactly
//                                 like before the gate existed. Missing, empty or anything else
//                                 means the gate is in charge.
//
// All gate inputs (including the manager's sidepanel pref) are watched with inotify (see inotify.rs) and mirrored into `GATE`, so every check
// below is a mutex read instead of file I/O, and sleeping code is woken the moment the answer
// changes; flag edits take effect immediately. While the gate is closed the source is stopped
// and current_fps is not deleted but holds the single line NO_ACTIVE_GAME, so the manager can
// tell "no game" from "daemon dead / file missing". The first real reading replaces it.

use std::collections::{BTreeMap, HashMap};
use std::fs;
use std::io;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Condvar, Mutex, MutexGuard};
use std::thread;
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

use crate::inotify;
use crate::log::{debug, info, warn};

/// "<fps> <epoch_ms>", read by the manager's live monitor. Holds `NO_GAME_MARKER` while the
/// gate is closed.
pub(crate) const FPS_FILE: &str = "/data/adb/.config/AZenith/API/current_fps";
/// "<epoch_ms> <gen> <source> <frames> <sum_us> <hist>", cumulative per-frame intervals
/// for archdaemon. Holds `NO_GAME_MARKER` while the gate is closed (same pattern). The
/// `windowmanager` source publishes source `none` with empty counters (rate only).
pub(crate) const FT_FILE: &str = "/data/adb/.config/AZenith/API/current_frametime";
/// Directory `FPS_FILE` lives in; the surfaceflinger source may be the first writer.
const FPS_DIR: &str = "/data/adb/.config/AZenith/API";
/// "<package> <pid> <uid>" while a game runs, "NULL 0 0" otherwise. Watched with inotify.
const GAMEINFO_FILE: &str = "/data/adb/.config/AZenith/API/gameinfo";
/// "true" keeps the fps counter on without a game. Watched with inotify.
const ALWAYS_ON_FLAG: &str = "/data/adb/.config/AZenith/debug/fps_counter_alwayson";
/// Manager SharedPreferences holding the sidepanel toggle; read as root and
/// watched with inotify. The fps sources only run for a game while this says
/// the sidepanel is enabled — their only live consumer is the sidepanel
/// (plus the recorder it starts). ALWAYS_ON_FLAG bypasses this gate.
const SIDEPANEL_PREFS: &str = "/data/data/zx.azenith/shared_prefs/settings.xml";
const SIDEPANEL_PREF_KEY: &str = "gamespace_sidepanel_enabled";
/// Content of `FPS_FILE` while no game runs and always-on is off.
pub(crate) const NO_GAME_MARKER: &str = "NO_ACTIVE_GAME";
/// Bucket width for the frametime histogram, in microseconds (contract).
const FT_BUCKET_US: u64 = 100;
/// Overflow bucket index: intervals >= 500 ms land here.
const FT_OVERFLOW_IDX: usize = 5000;
/// Number of histogram buckets (0..=5000).
const FT_HIST_LEN: usize = 5001;
/// Intervals at or above this many microseconds go to the overflow bucket.
const FT_OVERFLOW_US: u64 = 500_000;
/// Column index of `actualPresentTime` in `dumpsys SurfaceFlinger --latency` rows
/// (8 int64/int columns: frameIdx start end deadline expected actual ready wait).
/// UNVERIFIED on this device (dumpsys needs root, unavailable in the build
/// shell); the parser logs the first raw row parsed so one on-device run
/// confirms or corrects this value.
const SF_LATENCY_ACTUAL_COL: usize = 5;
/// Source pin, see the module docs. Missing or empty means automatic.
const METHOD_FLAG: &str = "/data/adb/.config/AZenith/debug/explicit_fps_mthd";
/// Per-package fps rules, one `<package> <rule>` per line (managed via
/// `azenith-service -aR`). Re-read on every supervisor cycle / focus scan.
const RULES_FLAG: &str = "/data/adb/.config/AZenith/debug/fps_rules";
/// Packages that never get the uprobe attached, even without a rules-file
/// entry. Delta Force is builtin: ACE titles must not be instrumented.
const BUILTIN_NO_UPROBE: &[&str] = &["com.tencent.tmgp.dfm"];

/// A source has to publish a reading within this window, otherwise it counts as broken and the
/// fallback takes over.
const CLIENT_STARTUP_TIMEOUT: Duration = Duration::from_secs(15);
/// Pause before a source is started again after an ordinary exit. Cut short when the gate closes.
const RETRY_DELAY: Duration = Duration::from_secs(5);
/// Poll cadence for the child process. Cut short when the gate closes.
const POLL_INTERVAL: Duration = Duration::from_millis(500);
/// Pause between eBPF ring / tracefs pipe drains.
const DRAIN_POLL_INTERVAL: Duration = Duration::from_millis(20);
/// Re-read the focused app at most this often (uprobe/binder sources).
const FOCUS_INTERVAL: Duration = Duration::from_secs(1);
/// Rescan the focused package's processes at most this often, so render processes that
/// spawn after the activity are picked up.
const TARGET_REFRESH: Duration = Duration::from_secs(5);
/// Upper bound on the processes of one app we attach to.
const MAX_PIDS: usize = 8;
/// Re-read the pin at most this often while a source is running.
const FLAG_CHECK_INTERVAL: Duration = Duration::from_secs(5);
/// Publish interval of the polling sources. Kept below archdaemon's 1 s sample cadence: a 1.0 s
/// publisher (about 1.01 s with loop overhead) beats against the 1.0 s consumer and one tick every
/// ~95 s sees no new snapshot. The manager treats a stamp older than 3 s as 0.
const PUBLISH_INTERVAL: Duration = Duration::from_millis(800);
/// Warn when two consecutive frametime writes are farther apart than this.
/// The gap is measured on the monotonic clock, so device suspend does not count as a gap.
const PUBLISH_GAP_WARN_MS: u128 = 1500;
/// At most one publish-gap warning per this interval, so one long stall cannot flood the log.
const PUBLISH_GAP_WARN_COOLDOWN: Duration = Duration::from_secs(30);
/// Consecutive unusable `dumpsys` results before the source is declared dead.
const SF_MAX_MISSES: u32 = 5;
/// Line prefix of SurfaceFlinger's cumulative frame counter.
const SF_TOTAL_FRAMES: &str = "totalFrames = ";

/// Whether the uprobe source can be compiled in at all (aya is 64-bit only).
const UPROBE_SUPPORTED: bool = cfg!(target_pointer_width = "64");

/// Whether a source should run, and the condvar that wakes whoever sleeps on it. Written only by
/// `sync_game`, `sync_always_on` and `sync_sidepanel`, which the inotify threads drive.
static GATE: (Mutex<Gate>, Condvar) =
    (Mutex::new(Gate { game: false, always_on: false, sidepanel: false }), Condvar::new());

/// Frame rate source.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum Method {
    WindowManager,
    Uprobe,
    SurfaceFlinger,
    Binder,
    /// Binder tracepoint forced through the tracefs backend (pin-only).
    Tracefs,
}

impl Method {
    fn name(self) -> &'static str {
        match self {
            Method::WindowManager => "windowmanager",
            Method::Uprobe => "uprobe",
            Method::SurfaceFlinger => "surfaceflinger",
            Method::Binder => "binder",
            Method::Tracefs => "tracefs",
        }
    }

    /// First source tried in automatic mode. 64-bit builds start at the eBPF
    /// binder tracepoint; 32-bit builds have no aya and start at tracefs.
    fn first_auto() -> Self {
        if UPROBE_SUPPORTED {
            Method::Binder
        } else {
            Method::Tracefs
        }
    }

    /// Next source in the automatic chain:
    /// 64-bit  Binder -> Tracefs -> Uprobe -> SurfaceFlinger -> WindowManager
    /// 32-bit  Tracefs -> SurfaceFlinger -> WindowManager
    fn next_auto(self) -> Self {
        match self {
            Method::Binder => Method::Tracefs,
            Method::Tracefs if UPROBE_SUPPORTED => Method::Uprobe,
            Method::Tracefs => Method::SurfaceFlinger,
            Method::Uprobe => Method::SurfaceFlinger,
            Method::SurfaceFlinger => Method::WindowManager,
            Method::WindowManager if UPROBE_SUPPORTED => Method::Binder,
            Method::WindowManager => Method::Tracefs,
        }
    }
}

// ---------------- activity gate ----------------

/// Everything that decides whether an fps source runs.
#[derive(Clone, Copy)]
struct Gate {
    /// `GAMEINFO_FILE` names a game.
    game: bool,
    /// `ALWAYS_ON_FLAG` says "true": run with or without a game.
    always_on: bool,
    /// Manager pref enables the sidepanel: a game only counts while it does.
    sidepanel: bool,
}

impl Gate {
    fn active(self) -> bool {
        self.always_on || (self.game && self.sidepanel)
    }
}

fn lock_gate() -> MutexGuard<'static, Gate> {
    GATE.0.lock().unwrap_or_else(|e| e.into_inner())
}

/// Whether an fps source should be running right now.
fn active() -> bool {
    lock_gate().active()
}

fn set_game(running: bool) {
    let changed = {
        let mut gate = lock_gate();
        let changed = gate.game != running;
        gate.game = running;
        changed
    };
    if changed {
        GATE.1.notify_all();
        if running {
            info!("gameinfo: game running");
        } else {
            info!("gameinfo: no game running");
        }
    }
}

fn set_always_on(on: bool) {
    let changed = {
        let mut gate = lock_gate();
        let changed = gate.always_on != on;
        gate.always_on = on;
        changed
    };
    if changed {
        GATE.1.notify_all();
        info!("fps_counter_alwayson: {}", if on { "on" } else { "off" });
    }
}

fn set_sidepanel(on: bool) {
    let changed = {
        let mut gate = lock_gate();
        let changed = gate.sidepanel != on;
        gate.sidepanel = on;
        changed
    };
    if changed {
        GATE.1.notify_all();
        info!("sidepanel gate: {}", if on { "on" } else { "off" });
    }
}

/// Block until the gate opens.
fn wait_for_active() {
    let mut gate = lock_gate();
    while !gate.active() {
        gate = GATE.1.wait(gate).unwrap_or_else(|e| e.into_inner());
    }
}

/// Sleep for up to `dur`, but wake as soon as the gate closes. Returns whether it is still open
/// afterwards; with the gate closed it returns immediately.
fn nap(dur: Duration) -> bool {
    let guard = lock_gate();
    let (guard, _) = GATE
        .1
        .wait_timeout_while(guard, dur, |gate| gate.active())
        .unwrap_or_else(|e| e.into_inner());
    guard.active()
}

/// Read gameinfo. `Some(true)` game running, `Some(false)` none (including a missing file),
/// `None` when the file is empty or unreadable at this instant, e.g. caught mid-rewrite: the
/// previous state is kept, a half-written file must not look like "game over".
fn read_game() -> Option<bool> {
    match fs::read_to_string(GAMEINFO_FILE) {
        Ok(raw) => {
            let package = raw.lines().next()?.split_whitespace().next()?;
            Some(!package.eq_ignore_ascii_case("null"))
        }
        Err(e) if e.kind() == io::ErrorKind::NotFound => Some(false),
        Err(_) => None,
    }
}

/// Re-read gameinfo and publish the result to `GATE`. Cheap and idempotent, it is what the
/// inotify thread calls on every event.
fn sync_game() {
    if let Some(running) = read_game() {
        set_game(running);
    }
}

/// Always-on is only on for the literal value "true"; a missing or empty file means off.
fn sync_always_on() {
    let on = fs::read_to_string(ALWAYS_ON_FLAG)
        .is_ok_and(|raw| raw.trim().eq_ignore_ascii_case("true"));
    set_always_on(on);
}

/// Parse the sidepanel toggle out of SharedPreferences XML. Only the matching
/// `<boolean ... />` tag is inspected, so a later entry's value cannot leak in.
fn parse_sidepanel_pref(raw: &str) -> bool {
    let Some(pos) = raw.find(SIDEPANEL_PREF_KEY) else { return false };
    let tail = &raw[pos..];
    let tag_end = tail.find('>').map_or(tail.len(), |i| i + 1);
    tail[..tag_end].contains("value=\"true\"")
}

/// Read the sidepanel toggle. `Some(false)` covers a missing file or a missing
/// key (the manager's own default); `None` when the file is empty/unreadable at
/// this instant (mid-rewrite), so the previous state is kept.
fn read_sidepanel() -> Option<bool> {
    match fs::read_to_string(SIDEPANEL_PREFS) {
        Ok(raw) if raw.trim().is_empty() => None,
        Ok(raw) => Some(parse_sidepanel_pref(&raw)),
        Err(e) if e.kind() == io::ErrorKind::NotFound => Some(false),
        Err(_) => None,
    }
}

/// Re-read the sidepanel toggle and publish it to `GATE`.
fn sync_sidepanel() {
    if let Some(on) = read_sidepanel() {
        set_sidepanel(on);
    }
}

/// Replace current_fps with the no-game marker. Only called while no source is running, so
/// nothing can overwrite it behind our back.
fn mark_idle() {
    let _ = fs::create_dir_all(FPS_DIR);
    let line = format!("{NO_GAME_MARKER}\n");
    let _ = crate::state::write_atomic(FPS_FILE, &line);
    crate::state::mirror_to_app_api("current_fps", &line);
}

/// Replace current_frametime with the same no-game marker (archdaemon parses it as
/// missing and writes -1 rows). Never leave a stale numeric line that looks live.
fn mark_frametime_idle() {
    let _ = fs::create_dir_all(FPS_DIR);
    let _ = crate::state::write_atomic(FT_FILE, &format!("{NO_GAME_MARKER}\n"));
}

// ---------------- frametime accumulator ----------------
//
// One cumulative histogram for the active source (contract: 5001 x u64 buckets,
// bucket width 100 us, overflow idx 5000, hist-sum == frames, never decreases
// within a gen). Owned by the supervisor thread and shared across its run_*
// calls so it survives source changes; begin_source() bumps gen and zeroes it
// on every (re)start/switch so archdaemon's gen-diff guard rebases cleanly.
// gen is seeded from wall-clock ms at daemon start, so a daemon restart can
// never reuse a gen archdaemon already saw.

struct FrameTimeInner {
    gen_id: u64,
    frames: u64,
    sum_us: u64,
    hist: [u64; FT_HIST_LEN],
    /// Monotonic timestamp of the last `current_frametime` write, for the
    /// publish-gap warning (None before the first write). `Instant` is
    /// CLOCK_MONOTONIC, which stops while the device is suspended: a sleeping
    /// device is not a stalled publisher and must not be reported as one.
    last_publish: Option<Instant>,
    /// Monotonic timestamp of the last emitted gap warning, for rate limiting.
    last_gap_warn: Option<Instant>,
}

/// Shared frametime publisher. Interior mutex keeps every increment and each
/// published line consistent (single lock per snapshot); publishing is one
/// atomic file write per ~1 s on the supervisor thread only.
struct FrameTime {
    inner: Mutex<FrameTimeInner>,
}

/// Bucket holding `interval_us` (0-99 us -> 0, ..., >= 500_000 us -> overflow).
fn ft_bucket_of(interval_us: u64) -> usize {
    if interval_us >= FT_OVERFLOW_US {
        FT_OVERFLOW_IDX
    } else {
        ((interval_us / FT_BUCKET_US) as usize).min(FT_OVERFLOW_IDX)
    }
}

/// Sparse serialization: ascending non-zero "idx:count" pairs, "-" when empty.
fn ft_serialize_hist(hist: &[u64]) -> String {
    let mut out = String::new();
    for (i, c) in hist.iter().enumerate() {
        if *c == 0 {
            continue;
        }
        if !out.is_empty() {
            out.push(',');
        }
        out.push_str(&i.to_string());
        out.push(':');
        out.push_str(&c.to_string());
    }
    if out.is_empty() {
        "-".to_string()
    } else {
        out
    }
}

/// One contracted line: "<epoch_ms> <gen> <source> <frames> <sum_us> <hist>".
fn ft_format_line(
    epoch_ms: u128,
    gen_id: u64,
    source: &str,
    frames: u64,
    sum_us: u64,
    hist: &[u64],
) -> String {
    format!(
        "{} {} {} {} {} {}\n",
        epoch_ms, gen_id, source, frames, sum_us, ft_serialize_hist(hist)
    )
}

/// Advance the publish stamp and return the gap worth warning about, if any.
///
/// The stamp always moves; the warning is suppressed below `PUBLISH_GAP_WARN_MS` and by
/// `PUBLISH_GAP_WARN_COOLDOWN`. `Instant` (CLOCK_MONOTONIC) deliberately excludes suspend
/// time, so a device that slept is not mistaken for a publisher that stalled.
fn note_publish(g: &mut FrameTimeInner, now: Instant) -> Option<u128> {
    let gap = g
        .last_publish
        .map(|last| now.duration_since(last).as_millis());
    g.last_publish = Some(now);
    let gap = gap?;
    if gap <= PUBLISH_GAP_WARN_MS {
        return None;
    }
    let allowed = match g.last_gap_warn {
        Some(last) if now.duration_since(last) < PUBLISH_GAP_WARN_COOLDOWN => false,
        _ => {
            g.last_gap_warn = Some(now);
            true
        }
    };
    allowed.then_some(gap)
}

impl FrameTime {
    fn new() -> Self {
        FrameTime {
            inner: Mutex::new(FrameTimeInner {
                gen_id: now_ms() as u64,
                frames: 0,
                sum_us: 0,
                hist: [0; FT_HIST_LEN],
                last_publish: None,
                last_gap_warn: None,
            }),
        }
    }

    /// Start a source: monotonic gen bump, counters zeroed, fresh empty line
    /// published immediately so archdaemon sees the new gen before the next
    /// 1 s tick. One lock for snapshot, one atomic write.
    fn begin_source(&self, source: &str, reason: &str) {
        let (gen_id, line, gap_ms) = {
            let mut g = self.inner.lock().unwrap_or_else(|e| e.into_inner());
            g.gen_id = g.gen_id.wrapping_add(1);
            if g.gen_id == 0 {
                g.gen_id = 1;
            }
            g.frames = 0;
            g.sum_us = 0;
            g.hist = [0; FT_HIST_LEN];
            let gen_id = g.gen_id;
            let now = Instant::now();
            let gap_ms = note_publish(&mut g, now);
            let line = ft_format_line(now_ms(), gen_id, source, g.frames, g.sum_us, &g.hist);
            (gen_id, line, gap_ms)
        };
        let _ = fs::create_dir_all(FPS_DIR);
        let _ = crate::state::write_atomic(FT_FILE, &line);
        if let Some(gap) = gap_ms {
            warn!("frametime publish gap={}ms source={source} reason={reason}", gap);
        }
        info!("frametime gen bump source={source} gen={gen_id} reason={reason}");
    }

    /// Record one interval in microseconds (0 allowed -> bucket 0).
    fn add_interval_us(&self, interval_us: u64) {
        let mut g = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        let b = ft_bucket_of(interval_us);
        g.hist[b] += 1;
        g.frames += 1;
        g.sum_us += interval_us;
    }

    /// Bulk variant for histogram deltas (SF timestats): `count` intervals
    /// of the same `interval_us` under one lock.
    fn add_interval_us_bulk(&self, interval_us: u64, count: u64) {
        if count == 0 {
            return;
        }
        let mut g = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        let b = ft_bucket_of(interval_us);
        g.hist[b] += count;
        g.frames += count;
        g.sum_us += interval_us * count;
    }

    /// Write one consistent snapshot line for `source` (uprobe/sf/none).
    fn publish_source(&self, source: &str) {
        let (line, gap_ms) = {
            let mut g = self.inner.lock().unwrap_or_else(|e| e.into_inner());
            let now = Instant::now();
            let gap_ms = note_publish(&mut g, now);
            let line = ft_format_line(now_ms(), g.gen_id, source, g.frames, g.sum_us, &g.hist);
            (line, gap_ms)
        };
        let _ = crate::state::write_atomic(FT_FILE, &line);
        if let Some(gap) = gap_ms {
            warn!("frametime publish gap={}ms source={source}", gap);
        }
    }
}

/// Parse `dumpsys SurfaceFlinger --latency "<layer>"` output into
/// `actualPresentTime` values (ns) in row order, dropping sentinels
/// (`0`, `i64::MAX`) and non-numeric header lines. Rows carrying fewer
/// than `SF_LATENCY_ACTUAL_COL + 1` integers are skipped. See the const
/// for why the column index still needs one on-device confirmation.
fn parse_sf_latency(output: &str) -> Vec<i64> {
    let mut values = Vec::new();
    for line in output.lines() {
        let mut cols: Vec<i64> = Vec::new();
        let mut all_numeric = true;
        for tok in line.split_whitespace() {
            match tok.parse::<i64>() {
                Ok(v) => cols.push(v),
                Err(_) => {
                    all_numeric = false;
                    break;
                }
            }
        }
        if !all_numeric || cols.len() <= SF_LATENCY_ACTUAL_COL {
            continue;
        }
        let actual = cols[SF_LATENCY_ACTUAL_COL];
        if actual == 0 || actual == i64::MAX {
            continue;
        }
        values.push(actual);
    }
    values
}

/// De-duplicates `--latency` polls by timestamp and emits intervals.
/// Each call is one poll (up to 127 rows); only timestamps greater than
/// the greatest seen so far are new. The very first poll of a layer only
/// establishes state (no interval into history). A fully-new window (no
/// timestamp overlaps the previous window) drops the boundary interval
/// (likely dropped frames between polls) instead of bridging a fake gap.
struct SfLatReducer {
    last_max: Option<i64>,
}

impl SfLatReducer {
    fn new() -> Self {
        SfLatReducer { last_max: None }
    }

    /// Emit intervals for `values` (already sentinel-filtered, in row order).
    fn ingest(&mut self, values: &[i64], acc: &FrameTime) {
        if values.is_empty() {
            return;
        }
        let Some(last_max) = self.last_max else {
            // First poll: state only, no interval into pre-gen history.
            self.last_max = values.iter().max().copied();
            return;
        };
        let accepted: Vec<i64> = values.iter().copied().filter(|v| *v > last_max).collect();
        if accepted.is_empty() {
            return;
        }
        // Fully-new window: every returned row is newer than last_max,
        // i.e. no overlap with the previous poll. Drop the cross-poll
        // gap (unseen frames) and only diff within this window.
        let fully_new = accepted.len() == values.len();
        let mut prev = if fully_new { accepted[0] } else { last_max };
        let skip = if fully_new { 1 } else { 0 };
        for &v in &accepted[skip..] {
            if v > prev {
                acc.add_interval_us(((v - prev) / 1000).max(0) as u64);
            }
            prev = v;
        }
        self.last_max = accepted.iter().max().copied().or(self.last_max);
    }
}

/// Parse the `presentToPresent histogram is as below:` section of
/// `dumpsys SurfaceFlinger --timestats -dump` into `(ms, count)` pairs.
///
/// On this device `--latency "<layer>"` only returns the frame period
/// (`8333333`) instead of timestamped rows, so the latency path above
/// stays empty. This histogram carries *real* present-to-present
/// intervals (1 ms bins, global, cumulative since `statsStart`) which
/// we diff per poll into the same accumulator contract as uprobe, at
/// lower resolution. Bin centre is used (`ms*1000+500` us) instead of
/// the bin edge, so average bias stays within half a bin.
fn parse_present_hist(dump: &str) -> Vec<(u32, u64)> {
    let mut in_section = false;
    let mut out = Vec::new();
    for line in dump.lines() {
        let t = line.trim();
        if t.starts_with("presentToPresent histogram is as below:") {
            in_section = true;
            continue;
        }
        if in_section {
            // Section ends at the first line after it that is not a
            // "Nms=M" token list (e.g. "averageFrameDuration …").
            let mut any = false;
            for tok in t.split_whitespace() {
                let Some((ms, count)) = tok.split_once('=') else {
                    continue;
                };
                let Some(ms) = ms.strip_suffix("ms") else { continue };
                let (Ok(ms), Ok(count)) =
                    (ms.trim().parse::<u32>(), count.trim().parse::<u64>())
                else {
                    continue;
                };
                out.push((ms, count));
                any = true;
            }
            if !any && !t.is_empty() {
                in_section = false;
            }
        }
    }
    out
}

/// Differences successive timestats `presentToPresent` snapshots.
/// The histogram is cumulative since `statsStart`, so only the delta
/// between polls is new data; the very first poll only sets the
/// baseline (no interval into pre-run history). A count that ever
/// decreases means the stats window reset — re-baseline silently and
/// emit nothing for that tick (never a negative interval).
struct SfHistDiffer {
    prev: Option<BTreeMap<u32, u64>>,
}

impl SfHistDiffer {
    fn new() -> Self {
        SfHistDiffer { prev: None }
    }

    /// Feed one poll's histogram; emits intervals for new frames only.
    fn ingest(&mut self, hist: &[(u32, u64)], acc: &FrameTime) {
        if hist.is_empty() {
            return;
        }
        let cur: BTreeMap<u32, u64> = hist.iter().copied().collect();
        let Some(prev) = self.prev.clone() else {
            self.prev = Some(cur);
            return;
        };
        // Reset detection: any bin went backwards -> whole window reset.
        let reset = cur.iter().any(|(ms, &c)| prev.get(ms).is_some_and(|p| c < *p));
        if reset {
            self.prev = Some(cur);
            return;
        }
        for (ms, &cnt) in &cur {
            let delta = cnt.saturating_sub(prev.get(ms).copied().unwrap_or(0));
            if delta == 0 {
                continue;
            }
            let us = (*ms as u64) * 1000 + 500;
            acc.add_interval_us_bulk(us, delta);
        }
        self.prev = Some(cur);
    }
}

/// Per-surface uprobe stream tracker (pure, kernel-free so it is
/// unit-testable). Events are `queueBuffer` calls keyed by the Surface
/// `this` pointer (BPF x0; 0 = ctx read unavailable -> one global
/// stream). Only the busiest surface of the previous 1 s window is the
/// active stream: `on_event` counts every event per key, but intervals
/// and the fps window count only active-stream events. The first event
/// of any (re)selected stream yields no interval (reset, never bridge).
struct StreamTracker {
    counts: HashMap<u64, u64>,
    active: Option<u64>,
    last_ktime: HashMap<u64, u64>,
    window_frames: u32,
    /// Min gap collapsing double dispatch of one frame through several
    /// attached symbols (no display runs above 1000 Hz).
    min_gap_ns: u64,
}

impl StreamTracker {
    fn new() -> Self {
        StreamTracker {
            counts: HashMap::new(),
            active: None,
            last_ktime: HashMap::new(),
            window_frames: 0,
            min_gap_ns: 1_000_000,
        }
    }

    /// Full reset (attach, focus/pid change, gate gap).
    fn reset(&mut self) {
        *self = StreamTracker::new();
    }

    /// Normalize `raw_key` so `ANativeWindow*` (`Surface* + 0x10` on 64-bit,
    /// `Surface* + 0x08` on 32-bit in `hook_queueBuffer` / `queueBufferInternal`)
    /// and `Surface*` (`this` in `Surface::queueBuffer*` / `onBufferQueuedLocked`)
    /// map to the same stream key instead of competing as two separate surfaces of
    /// identical rate.
    fn canonical_key(&self, raw_key: u64) -> u64 {
        if raw_key < 0x1000
            || self.last_ktime.contains_key(&raw_key)
            || self.counts.contains_key(&raw_key)
            || self.active == Some(raw_key)
        {
            return raw_key;
        }
        for candidate in [
            raw_key.wrapping_sub(0x10),
            raw_key.wrapping_add(0x10),
            raw_key.wrapping_sub(0x08),
            raw_key.wrapping_add(0x08),
        ] {
            if self.last_ktime.contains_key(&candidate)
                || self.counts.contains_key(&candidate)
                || self.active == Some(candidate)
            {
                return candidate;
            }
        }
        raw_key
    }

    /// Feed one record. Returns the interval in microseconds when this
    /// event produced one (active stream, not first, not collapsed),
    /// `None` otherwise.
    fn on_event(&mut self, ktime_ns: u64, raw_key: u64) -> Option<u64> {
        let key = self.canonical_key(raw_key);
        // Collapse same-frame double dispatch (one queueBuffer passing
        // through several attached symbols): < 1 ms after the previous
        // event *of that same stream* is the same frame.
        if let Some(prev) = self.last_ktime.get(&key) {
            if ktime_ns.saturating_sub(*prev) < self.min_gap_ns {
                return None;
            }
        }
        let prev = self.last_ktime.insert(key, ktime_ns);
        *self.counts.entry(key).or_insert(0) += 1;
        if self.active != Some(key) {
            return None;
        }
        self.window_frames += 1;
        // First frame of the (re)selected stream yields no interval.
        let prev = prev?;
        if ktime_ns < prev {
            return None;
        }
        Some((ktime_ns - prev) / 1_000)
    }

    /// End a 1 s window: return its fps event count, pick the busiest
    /// surface as the next window's active stream, clear window counts.
    /// Changing the active stream resets its timestamp history so no
    /// interval bridges across streams.
    fn close_window(&mut self) -> u32 {
        let active_frames = self.window_frames;
        self.window_frames = 0;
        let best = self
            .counts
            .iter()
            .max_by_key(|(k, c)| (**c, Some(**k) == self.active, **k))
            .map(|(k, c)| (*k, *c));
        let next = best.map(|(k, _)| k);
        // Once an active stream exists, if a busier game surface took over in
        // this window (e.g. 90 FPS 3D surface overtaking a 60 Hz UI surface),
        // report the busier stream's frame count immediately rather than
        // lagging behind on the old surface's count.
        let fps = if self.active.is_some() {
            best.map(|(_, c)| (c as u32).max(active_frames))
                .unwrap_or(active_frames)
        } else {
            active_frames
        };
        if next != self.active {
            if let Some(k) = next {
                self.last_ktime.remove(&k);
            }
        }
        self.active = next;
        // Only the active stream can produce intervals in the next window.
        // Without this, every Surface pointer ever seen during a long game
        // leaves a permanent entry in last_ktime (counts is cleared, this was
        // not). A newly selected stream correctly starts without a previous
        // timestamp, matching the "first frame yields no interval" rule.
        self.last_ktime.retain(|k, _| Some(*k) == self.active);
        self.counts.clear();
        fps
    }
}

// ---------------- supervisor ----------------

/// Keep one fps source alive while the gate is open (game running or always-on). Runs on its own thread: a dead source must never
/// take the daemon down with it, and the daemon must not block waiting for it.
pub(crate) fn start() {
    // Initial state first, so the supervisor does not start from a blind `false`.
    sync_game();
    sync_always_on();
    sync_sidepanel();
    inotify::watch(GAMEINFO_FILE, sync_game);
    inotify::watch(ALWAYS_ON_FLAG, sync_always_on);
    inotify::watch(SIDEPANEL_PREFS, sync_sidepanel);
    thread::spawn(supervise);
}

/// Run a source until it dies, then either restart it or hand over to the other one.
///
/// `run_*` returns `true` when the source was publishing at some point (an ordinary exit, a flag
/// change or the gate closing) and `false` when it never produced a reading.
fn supervise() {
    // Automatic mode starts with the preferred source and remembers the last working one, so a
    // fallback survives an ordinary restart instead of flapping back every cycle.
    let mut auto = Method::first_auto();
    // One accumulator for the supervisor's lifetime so gen survives restarts
    // of individual sources; begin_source() bumps it per (re)start.
    let frametime = FrameTime::new();

    loop {
        // Gate: without a game (and without always-on), or with the sidepanel
        // pref off, there is no source, and current_fps holds NO_ACTIVE_GAME.
        if !active() {
            mark_idle();
            mark_frametime_idle();
            info!("no game running, fps source idle");
            wait_for_active();
            info!("fps source wanted, starting");
        }

        let forced = explicit_method();
        let mut method = forced.unwrap_or(auto);
        // Per-package noUprobe rule (builtin or RULES_FLAG): never attach the
        // uprobe to this package; run SurfaceFlinger for this cycle instead.
        // `auto` is left untouched on this path so the next, unruled game
        // still tries uprobe first.
        let mut substituted = false;
        if method == Method::Uprobe {
            if let Some(pkg) = read_game_package() {
                if has_no_uprobe_rule(&pkg) {
                    info!("fps rule noUprobe for {pkg}: using surfaceflinger instead of uprobe");
                    method = Method::SurfaceFlinger;
                    substituted = true;
                }
            }
        }

        let healthy = match method {
            Method::WindowManager => run_windmanager(forced, &frametime),
            Method::Uprobe => run_uprobe(forced, &frametime),
            Method::SurfaceFlinger => run_surfaceflinger(forced, &frametime),
            Method::Binder => run_binder(forced, &frametime),
            Method::Tracefs => match run_binder_tracefs(forced, &frametime) {
                Ok(healthy) => healthy,
                Err(e) => {
                    warn!("{e}");
                    false
                }
            },
        };

        // The gate closed: not a source failure, so no fallback and no retry delay. The source
        // is fully stopped by now, nothing can write current_fps behind our back.
        if !active() {
            mark_idle();
            mark_frametime_idle();
            continue;
        }

        match forced {
            Some(_) => {
                if healthy {
                    info!("fps source stopped method={}, restarting", method.name());
                } else {
                    warn!(
                        "fps source method={} failed, retrying the same one (pinned by {METHOD_FLAG})",
                        method.name()
                    );
                }
            }
            None => {
                if healthy {
                    if !substituted {
                        auto = method;
                    }
                    info!("fps source stopped method={}, restarting", method.name());
                } else {
                    auto = method.next_auto();
                    info!(
                        "fps source method={} failed, falling back to method={}",
                        method.name(),
                        auto.name()
                    );
                }
            }
        }

        nap(RETRY_DELAY);
    }
}

/// Source pinned by `<cfg>/debug/explicit_fps_mthd`, or `None` for automatic mode.
fn explicit_method() -> Option<Method> {
    let raw = fs::read_to_string(METHOD_FLAG).ok()?;
    parse_method_flag(&raw)
}

/// Parse the pin flag value; anything not listed (including unknown values and
/// removed aliases) means automatic mode.
fn parse_method_flag(raw: &str) -> Option<Method> {
    match raw.trim().to_ascii_lowercase().as_str() {
        "" => None,
        "use_sf" => Some(Method::SurfaceFlinger),
        "use_binder" => Some(Method::Binder),
        "use_tracefs" => Some(Method::Tracefs),
        "use_windmanager" => Some(Method::WindowManager),
        "use_uprobe" => {
            if UPROBE_SUPPORTED {
                Some(Method::Uprobe)
            } else {
                warn!("fps method=uprobe is unavailable on 32-bit builds");
                None
            }
        }
        other => {
            crate::log::debug!("ignoring unknown fps method flag value={other}");
            None
        }
    }
}

/// Packages listed for the `noUprobe` rule in rules-file content: first token
/// of a line whose second token is the rule name (case-insensitive).
fn parse_no_uprobe_packages(raw: &str) -> Vec<String> {
    raw.lines()
        .filter_map(|line| {
            let mut it = line.split_whitespace();
            let pkg = it.next()?;
            let rule = it.next()?;
            rule.eq_ignore_ascii_case("nouprobe").then(|| pkg.to_string())
        })
        .collect()
}

/// Whether `pkg` must never be attached by the uprobe source: builtin list
/// first, then the rules file. A missing/unreadable file means builtin only.
fn has_no_uprobe_rule(pkg: &str) -> bool {
    if BUILTIN_NO_UPROBE.contains(&pkg) {
        return true;
    }
    match fs::read_to_string(RULES_FLAG) {
        Ok(raw) => parse_no_uprobe_packages(&raw).iter().any(|p| p == pkg),
        Err(_) => false,
    }
}

// ---------------- sources ----------------

static WM_ACTIVE: AtomicBool = AtomicBool::new(false);
static WM_LAST_FPS_MS: AtomicU64 = AtomicU64::new(0);

const WM_STALE_MS: u64 = 5000;

fn now_epoch_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0)
}

/// `ITaskFpsCallback` stub served over rsbinder (see plan Fase 3). The
/// strong binder reference lives in `run_windmanager`'s `current_cb` for
/// exactly as long as the registration does.
struct TaskFpsStub;

impl rsbinder::Remotable for TaskFpsStub {
    fn descriptor() -> &'static str {
        "android.window.ITaskFpsCallback"
    }

    fn on_transact(
        &self,
        code: rsbinder::TransactionCode,
        reader: &mut rsbinder::Parcel,
        _reply: &mut rsbinder::Parcel,
    ) -> rsbinder::Result<()> {
        let expected = crate::codes::codes_opt()
            .map(|c| c.fps_cb_reported)
            .unwrap_or(1);
        if code != expected {
            return Err(rsbinder::StatusCode::UnknownTransaction);
        }
        let fps = reader.read_f32()?;
        if WM_ACTIVE.load(Ordering::Relaxed) && fps.is_finite() && fps >= 0.0 {
            WM_LAST_FPS_MS.store(now_epoch_ms(), Ordering::Relaxed);
            publish(fps.round() as i64);
        }
        Ok(())
    }

    fn on_dump(&self, _writer: &mut dyn std::io::Write, _args: &[String]) -> rsbinder::Result<()> {
        Ok(())
    }
}

fn wm_register_cb(wm: &rsbinder::SIBinder, reg_code: u32, task_id: i32, cb: &rsbinder::SIBinder) -> bool {
    crate::rbinder::transact("window", wm, reg_code, |p| {
        let _ = p.write_i32(task_id);
        let _ = p.write(cb);
    })
    .is_some()
}

fn wm_unregister_cb(wm: &rsbinder::SIBinder, unreg_code: u32, cb: &rsbinder::SIBinder) {
    if unreg_code == 0 {
        return;
    }
    let _ = crate::rbinder::transact("window", wm, unreg_code, |p| {
        let _ = p.write(cb);
    });
}

/// Run the pure-Binder `IWindowManager.registerTaskFpsCallback` client.
/// Returns `false` when unavailable or when it never publishes anything.
fn run_windmanager(forced: Option<Method>, frametime: &FrameTime) -> bool {
    let Some(c) = crate::codes::codes_opt() else {
        return false;
    };
    if c.wm_reg_fps == 0 {
        info!("windowmanager fps unavailable (registerTaskFpsCallback code not found)");
        return false;
    }
    let Some(wm) = crate::rbinder::service("window") else {
        warn!("windowmanager fps unavailable (window service missing)");
        return false;
    };

    let started_ms = now_epoch_ms();
    let started = Instant::now();
    info!("fps client starting method=windowmanager (pure-binder) out={FPS_FILE}");

    // windowmanager pushes a rate only (registerTaskFpsCallback), never per-frame
    // timestamps: publish the "none" line, never fabricate intervals from fps.
    frametime.begin_source("none", "windowmanager_start");
    info!("frametime: windowmanager publishes no intervals (source=none)");

    WM_LAST_FPS_MS.store(0, Ordering::Relaxed);
    WM_ACTIVE.store(true, Ordering::Relaxed);

    let mut current_task_id: Option<i32> = None;
    let mut current_cb: Option<rsbinder::SIBinder> = None;
    let mut logged_no_task = false;
    let mut healthy = false;
    let mut last_flag_check = Instant::now();
    let mut last_ft_publish = Instant::now();

    let result = loop {
        if !active() {
            info!("gate closed, stopping windowmanager fps client");
            break true;
        }

        if last_flag_check.elapsed() >= FLAG_CHECK_INTERVAL {
            last_flag_check = Instant::now();
            if explicit_method() != forced {
                info!("fps method flag changed, restarting windowmanager fps client");
                break true;
            }
        }

        let task_id = crate::focused::focused_task_id();
        if task_id.is_none() && !logged_no_task {
            warn!("windowmanager fps: focused_task_id returned None");
            logged_no_task = true;
        }
        if task_id != current_task_id {
            if let Some(old_cb) = current_cb.take() {
                wm_unregister_cb(&wm, c.wm_unreg_fps, &old_cb);
            }
            current_task_id = task_id;
            if let Some(tid) = task_id {
                logged_no_task = false;
                let binder = rsbinder::Binder::new(TaskFpsStub);
                let sibinder = rsbinder::Interface::as_binder(&binder);
                if wm_register_cb(&wm, c.wm_reg_fps, tid, &sibinder) {
                    info!("windowmanager fps registered task={tid}");
                    current_cb = Some(sibinder);
                } else {
                    warn!("windowmanager fps register failed for task={tid}");
                    current_task_id = None;
                }
            }
        }

        let last_ms = WM_LAST_FPS_MS.load(Ordering::Relaxed);
        if !healthy {
            if last_ms >= started_ms && last_ms != 0 {
                healthy = true;
                info!("windowmanager fps client is publishing to {FPS_FILE}");
            } else if started.elapsed() >= CLIENT_STARTUP_TIMEOUT {
                warn!(
                    "windowmanager fps client published nothing in {}s, giving up",
                    CLIENT_STARTUP_TIMEOUT.as_secs()
                );
                break false;
            }
        } else if last_ms != 0 && now_epoch_ms().saturating_sub(last_ms) > WM_STALE_MS {
            WM_LAST_FPS_MS.store(0, Ordering::Relaxed);
            publish(0);
        }

        // Keep the "none" line fresh for archdaemon's 3 s staleness window.
        if last_ft_publish.elapsed() >= PUBLISH_INTERVAL {
            last_ft_publish = Instant::now();
            if active() {
                frametime.publish_source("none");
            }
        }

        nap(POLL_INTERVAL);
    };

    WM_ACTIVE.store(false, Ordering::Relaxed);
    if let Some(cb) = current_cb.take() {
        wm_unregister_cb(&wm, c.wm_unreg_fps, &cb);
    }
    result
}

/// Sample SurfaceFlinger's cumulative frame counter. Returns `false` when `dumpsys` never yields
/// a usable counter for `SF_MAX_MISSES` consecutive ticks.
fn run_surfaceflinger(forced: Option<Method>, frametime: &FrameTime) -> bool {
    let _ = fs::create_dir_all(FPS_DIR);

    info!("fps source starting method=surfaceflinger out={FPS_FILE}");
    sf_timestats("-enable");
    frametime.begin_source("sf", "sf_start");

    let mut prev: Option<(u64, Instant)> = None;
    let mut healthy = false;
    let mut misses = 0u32;
    let mut last_flag_check = Instant::now();
    let mut lat = SfLatReducer::new();
    let mut lat_layer: Option<String> = None;
    let mut lat_pkg: Option<String> = None;
    let mut lat_warned = false;
    let mut latency_raw_logged = false;
    let mut hist = SfHistDiffer::new();
    let mut hist_warned = false;

    loop {
        if !active() {
            info!("gate closed, stopping the fps source");
            return true;
        }

        if last_flag_check.elapsed() >= FLAG_CHECK_INTERVAL {
            last_flag_check = Instant::now();
            if explicit_method() != forced {
                info!("fps method flag changed, restarting the fps source");
                return true;
            }
        }

        match read_sf_timestats() {
            Some(st) => {
                misses = 0;
                let total = st.total;
                let now = Instant::now();
                if let Some((prev_total, prev_time)) = prev {
                    let dt = now.duration_since(prev_time).as_secs_f32();
                    // total < prev_total means the counter was reset; skip this tick.
                    if total >= prev_total && dt > 0.0 {
                        let fps = (total - prev_total) as f32 / dt;
                        // The dumpsys above can take a while: do not publish after the gate
                        // closed in the meantime, or it would overwrite NO_ACTIVE_GAME.
                        if active() && publish(fps.round() as i64) && !healthy {
                            healthy = true;
                            info!("surfaceflinger fps source is publishing to {FPS_FILE}");
                        }
                    }
                }
                prev = Some((total, now));

                // ---- frametime fallback: presentToPresent histogram ----
                // Preferred when --latency yields nothing (as on this ROM,
                // where --latency only returns the period "8333333").
                // The histogram is cumulative since statsStart, so the
                // differ emits only new frames; fps/total already proven.
                if !st.present.is_empty() {
                    // Use histogram only when latency is unavailable/empty
                    // this tick, to avoid double counting on ROMs where
                    // --latency actually works.
                    let pkg = read_game_package();
                    if pkg != lat_pkg {
                        lat_pkg = pkg.clone();
                        lat_layer = pkg.as_deref().and_then(resolve_sf_layer);
                        lat = SfLatReducer::new();
                        if let Some(layer) = lat_layer.clone() {
                            info!("frametime: sf latency layer={layer}");
                        } else {
                            debug!("frametime: sf latency using global --latency (layer unresolved)");
                        }
                    }
                    let lat_values: Vec<i64> = read_sf_latency(lat_layer.as_deref())
                        .map(|raw| {
                            if !latency_raw_logged {
                                if let Some(first) = raw.lines().next() {
                                    debug!("frametime: sf latency raw first row: {first}");
                                }
                                latency_raw_logged = true;
                            }
                            parse_sf_latency(&raw)
                        })
                        .unwrap_or_default();
                    if !lat_values.is_empty() {
                        lat.ingest(&lat_values, frametime);
                    } else if !lat_warned {
                        warn!("frametime: sf --latency empty (period-only ROM); using presentToPresent histogram (1ms bins, global)");
                        lat_warned = true;
                    }
                    if lat_values.is_empty() {
                        hist.ingest(&st.present, frametime);
                        if !hist_warned {
                            debug!("frametime: sf present histogram buckets={}", st.present.len());
                            hist_warned = true;
                        }
                    }
                    if active() {
                        frametime.publish_source("sf");
                    }
                } else if active() {
                    // No histogram yet (early enable or dump without the
                    // section): still keep the line fresh for archdaemon.
                    if !hist_warned {
                        warn!("frametime: sf timestats presentToPresent histogram empty");
                        hist_warned = true;
                    }
                    frametime.publish_source("sf");
                }
            }
            None => {
                misses += 1;
                warn!("surfaceflinger timestats unavailable ({misses}/{SF_MAX_MISSES})");
                if misses >= SF_MAX_MISSES {
                    return healthy;
                }
            }
        }

        nap(PUBLISH_INTERVAL);
    }
}

/// Count frames from the uprobe ring. Returns `false` when the kernel/libgui cannot be probed
/// (or when the first attach never produces a frame), so automatic mode can fall back.
#[cfg(target_pointer_width = "64")]
fn run_uprobe(forced: Option<Method>, frametime: &FrameTime) -> bool {
    let mut probe = match uprobe::FrameProbe::new() {
        Ok(probe) => probe,
        Err(e) => {
            warn!("uprobe fps source unavailable: {e}");
            return false;
        }
    };

    info!("fps source starting method=uprobe out={FPS_FILE}");
    let _ = fs::create_dir_all(FPS_DIR);
    frametime.begin_source("uprobe", "uprobe_start");

    let mut focused: Option<(String, i32, i32)> = None;
    let mut targets: Vec<i32> = Vec::new();
    let mut attached_at: Option<Instant> = None;
    let mut frames_since_attach = false;
    let mut attach_failures = 0u32;
    let mut tracked = StreamTracker::new();
    let mut window = Instant::now();
    let mut healthy = false;
    let mut last_focus = Instant::now();
    let mut last_scan = Instant::now();
    let mut last_flag_check = Instant::now();

    loop {
        let iter_t = Instant::now();
        let mut scan_ms = 0u128;
        let mut reattach_ms = 0u128;
        if !active() {
            info!("gate closed, stopping the fps source");
            return true;
        }

        if last_flag_check.elapsed() >= FLAG_CHECK_INTERVAL {
            last_flag_check = Instant::now();
            if explicit_method() != forced {
                info!("fps method flag changed, restarting the fps source");
                return true;
            }
        }

        if last_focus.elapsed() >= FOCUS_INTERVAL {
            last_focus = Instant::now();
            let now_focused = focused_app();
            let changed = now_focused != focused;

            // Games often render in a ":<suffix>" process, so the pid of the activity is not
            // enough: rescan the package's processes and follow every one of them.
            if changed || last_scan.elapsed() >= TARGET_REFRESH {
                last_scan = Instant::now();
                focused = now_focused;
                // Defense in depth: focus can move to a ruled package while
                // this source is already running. Detach and let the
                // supervisor restart on the fallback source.
                if let Some((package, _, _)) = &focused {
                    if has_no_uprobe_rule(package) {
                        info!("fps rule noUprobe for {package}: detaching uprobe");
                        probe.detach();
                        return true;
                    }
                }
                let scan_t = Instant::now();
                let pids = match &focused {
                    Some((package, uid, pid)) => target_pids(package, *uid, *pid),
                    None => Vec::new(),
                };
                scan_ms = scan_t.elapsed().as_millis();

                if changed || pids != targets {
                    let reattach_t = Instant::now();
                    probe.detach();
                    // Records still queued belong to the process that just went away.
                    probe.drain(|_, _| {});

                    targets = pids;
                    attached_at = None;
                    frames_since_attach = false;
                    tracked.reset();
                    window = Instant::now();

                    if targets.is_empty() {
                        attach_failures = 0;
                    } else {
                        match probe.attach(&targets) {
                            Ok(symbols) => {
                                attach_failures = 0;
                                attached_at = Some(Instant::now());
                                info!("uprobe attached pids={targets:?} symbols={symbols}");
                            }
                            Err(e) => {
                                attach_failures += 1;
                                warn!(
                                    "uprobe attach pids={targets:?} failed ({attach_failures}/{}): {e}",
                                    uprobe::MAX_ATTACH_FAILURES
                                );
                                // Retry on the next scan instead of waiting for a focus change.
                                targets.clear();
                                if attach_failures >= uprobe::MAX_ATTACH_FAILURES {
                                    warn!("uprobe source unusable, giving up");
                                    return false;
                                }
                            }
                        }
                    }
                    reattach_ms = reattach_t.elapsed().as_millis();
                }
            }
        }

        let drain_t = Instant::now();
        let mut seen = false;
        probe.drain(|ktime, key| {
            seen = true;
            if let Some(us) = tracked.on_event(ktime, key) {
                frametime.add_interval_us(us);
            }
        });
        let drain_ms = drain_t.elapsed().as_millis();

        if seen {
            frames_since_attach = true;
            if !healthy {
                healthy = true;
                info!("uprobe fps source is publishing to {FPS_FILE}");
            }
        }

        let elapsed = window.elapsed();
        if elapsed >= PUBLISH_INTERVAL {
            let fps_frames = tracked.close_window();
            let pub_t = Instant::now();
            if healthy && active() {
                let fps = (fps_frames as f32 / elapsed.as_secs_f32()).round() as i64;
                let _ = publish(fps);
                frametime.publish_source("uprobe");
            }
            let pub_ms = pub_t.elapsed().as_millis();
            if pub_ms > 200 {
                warn!("uprobe slow publish={pub_ms}ms");
            }
            window = Instant::now();
        }
        let iter_ms = iter_t.elapsed().as_millis();
        if iter_ms > 300 {
            warn!("uprobe slow iter={iter_ms}ms scan={scan_ms}ms reattach={reattach_ms}ms drain={drain_ms}ms");
        }

        if !frames_since_attach
            && attached_at.is_some_and(|started| started.elapsed() >= CLIENT_STARTUP_TIMEOUT)
        {
            warn!(
                "uprobe attached to pids={targets:?} but produced no frames in {}s, giving up",
                CLIENT_STARTUP_TIMEOUT.as_secs()
            );
            return false;
        }

        thread::sleep(DRAIN_POLL_INTERVAL);
    }
}

/// The uprobe source needs aya, which has no 32-bit Android support.
#[cfg(not(target_pointer_width = "64"))]
fn run_uprobe(_forced: Option<Method>, _frametime: &FrameTime) -> bool {
    false
}

/// Event source for the binder fps method: BPF ring buffer or tracefs pipe.
trait BinderSource {
    fn sync(&mut self, pids: &[i32], sf_pid: Option<i32>) -> Result<(), String>;
    /// Drain queued records; callback gets `(ktime_ns, sender_tgid, to_proc, code, flags)`.
    fn drain(&mut self, on_frame: &mut dyn FnMut(u64, u32, u32, u32, u32));
}

/// Count frames from per-frame binder transactions to SurfaceFlinger.
/// 64-bit builds try the eBPF classic tracepoint backend first; when pinned
/// (`use_binder`) they fall back to tracefs on failure, while automatic mode
/// lets the supervisor move on to its own tracefs step. 32-bit builds use
/// tracefs directly. Nothing is patched in any userspace process. Returns
/// `false` when the source could not run or produced no frame, so automatic
/// mode can fall back.
fn run_binder(forced: Option<Method>, frametime: &FrameTime) -> bool {
    #[cfg(target_pointer_width = "64")]
    match run_binder_bpf(forced, frametime) {
        Ok(healthy) => return healthy,
        Err(e) if forced.is_some() => {
            warn!("{e}; falling back to tracefs binder backend");
        }
        Err(e) => {
            // Automatic mode has a dedicated tracefs step right after this one.
            warn!("{e}");
            return false;
        }
    }
    match run_binder_tracefs(forced, frametime) {
        Ok(healthy) => healthy,
        Err(e) => {
            warn!("{e}");
            false
        }
    }
}

/// eBPF backend (64-bit only): classic tracepoint attached through aya.
#[cfg(target_pointer_width = "64")]
fn run_binder_bpf(forced: Option<Method>, frametime: &FrameTime) -> Result<bool, String> {
    let mut probe =
        binder::BinderProbe::new().map_err(|e| format!("binder bpf source unavailable: {e}"))?;
    // Preflight the attach before announcing a source, so an EPERM from
    // perf_event_open hands over to tracefs without an empty gen bump.
    if let Some(sf) = surfaceflinger_pid() {
        probe
            .sync(&[], Some(sf))
            .map_err(|e| format!("binder bpf attach failed: {e}"))?;
    }
    run_binder_loop(&mut probe, "bpf", forced, frametime)
}

/// Tracefs backend (all pointer widths): classic tracepoint filtered in-kernel
/// through a per-run tracefs instance, no BPF program loaded.
fn run_binder_tracefs(forced: Option<Method>, frametime: &FrameTime) -> Result<bool, String> {
    let mut probe = tracefs::TracefsProbe::new()
        .map_err(|e| format!("binder tracefs source unavailable: {e}"))?;
    if let Some(sf) = surfaceflinger_pid() {
        probe
            .sync(&[], Some(sf))
            .map_err(|e| format!("binder tracefs attach failed: {e}"))?;
    }
    run_binder_loop(&mut probe, "tracefs", forced, frametime)
}

/// Shared supervisor loop for both binder backends.
fn run_binder_loop(
    src: &mut dyn BinderSource,
    backend: &str,
    forced: Option<Method>,
    frametime: &FrameTime,
) -> Result<bool, String> {
    info!("fps source starting method=binder backend={backend} out={FPS_FILE}");
    let _ = fs::create_dir_all(FPS_DIR);
    frametime.begin_source("binder", "binder_start");

    let mut focused: Option<(String, i32, i32)> = None;
    let mut targets: Vec<i32> = Vec::new();
    let mut sf_pid: Option<i32> = None;
    let mut attached_at: Option<Instant> = None;
    let mut frames_since_attach = false;
    let mut healthy = false;
    let mut tracked = StreamTracker::new();
    let mut window = Instant::now();
    let mut last_focus = Instant::now();
    let mut last_scan = Instant::now();
    let mut last_flag_check = Instant::now();

    loop {
        if !active() {
            info!("gate closed, stopping the fps source");
            return Ok(true);
        }

        if last_flag_check.elapsed() >= FLAG_CHECK_INTERVAL {
            last_flag_check = Instant::now();
            if explicit_method() != forced {
                info!("fps method flag changed, restarting the fps source");
                return Ok(true);
            }
        }

        if last_focus.elapsed() >= FOCUS_INTERVAL {
            last_focus = Instant::now();
            let now_focused = focused_app();
            // Hold the current target while transient focus leaves the game
            // (quick-settings shade / launcher): gameinfo still names the
            // game, and retargeting would count the shade's own animation.
            let now_focused = match (&now_focused, read_game_package()) {
                (Some((pkg, _, _)), Some(game_pkg)) if *pkg != game_pkg => focused.clone(),
                _ => now_focused,
            };
            let changed = now_focused != focused;

            if changed || last_scan.elapsed() >= TARGET_REFRESH {
                last_scan = Instant::now();
                focused = now_focused;
                let now_sf = surfaceflinger_pid();
                let pids = match &focused {
                    Some((package, uid, pid)) => target_pids(package, *uid, *pid),
                    None => Vec::new(),
                };

                if changed || pids != targets || now_sf != sf_pid {
                    targets = pids;
                    sf_pid = now_sf;
                    tracked.reset();
                    window = Instant::now();
                    frames_since_attach = false;
                    attached_at = if targets.is_empty() || sf_pid.is_none() {
                        None
                    } else {
                        Some(Instant::now())
                    };
                    src.sync(&targets, sf_pid)
                        .map_err(|e| format!("binder {backend} sync failed: {e}"))?;
                    if sf_pid.is_some() && !targets.is_empty() {
                        info!(
                            "binder fps backend={backend} targets={targets:?} surfaceflinger_pid={sf_pid:?}"
                        );
                    }
                }
            }
        }

        let mut seen = false;
        src.drain(&mut |ktime, sender, _to_proc, code, _flags| {
            if targets.contains(&(sender as i32)) && code == FRAME_TRANSACTION_CODE {
                seen = true;
                if let Some(us) = tracked.on_event(ktime, u64::from(sender)) {
                    frametime.add_interval_us(us);
                }
            }
        });

        if seen {
            frames_since_attach = true;
            if !healthy {
                healthy = true;
                info!("binder fps backend={backend} is publishing to {FPS_FILE}");
            }
        }

        let elapsed = window.elapsed();
        if elapsed >= PUBLISH_INTERVAL {
            let fps_frames = tracked.close_window();
            if healthy && active() {
                let fps = (fps_frames as f32 / elapsed.as_secs_f32()).round() as i64;
                let _ = publish(fps);
                frametime.publish_source("binder");
            }
            window = Instant::now();
        }

        if !frames_since_attach
            && attached_at.is_some_and(|started| started.elapsed() >= CLIENT_STARTUP_TIMEOUT)
        {
            warn!(
                "binder fps backend={backend} attached targets={targets:?} sf={sf_pid:?} but produced no frames in {}s, giving up",
                CLIENT_STARTUP_TIMEOUT.as_secs()
            );
            return Ok(false);
        }

        thread::sleep(DRAIN_POLL_INTERVAL);
    }
}

/// One `binder_record` from `assets/fps_binder.bpf.c`:
/// `ktime_ns:u64, sender_tgid:u32, to_proc:u32, code:u32`.
#[cfg(any(target_pointer_width = "64", test))]
fn parse_binder_record(raw: &[u8]) -> Option<(u64, u32, u32, u32, u32)> {
    if raw.len() < 24 {
        return None;
    }
    let ktime = u64::from_ne_bytes(raw[0..8].try_into().ok()?);
    let sender = u32::from_ne_bytes(raw[8..12].try_into().ok()?);
    let to_proc = u32::from_ne_bytes(raw[12..16].try_into().ok()?);
    let code = u32::from_ne_bytes(raw[16..20].try_into().ok()?);
    let flags = u32::from_ne_bytes(raw[20..24].try_into().ok()?);
    Some((ktime, sender, to_proc, code, flags))
}

/// Per-frame SurfaceComposer transaction code observed on BLAST pipelines.
/// Its sibling class (code 3) tracks the producer/vsync rate and doubles while
/// the quick-settings shade is animated; this class stays at the presented
/// rate.
const FRAME_TRANSACTION_CODE: u32 = 8;

/// Pid of the SurfaceFlinger process, by `/proc/<pid>/comm`.
fn surfaceflinger_pid() -> Option<i32> {
    for entry in fs::read_dir("/proc").ok()? {
        let Ok(entry) = entry else { continue };
        let Ok(pid) = entry.file_name().to_string_lossy().parse::<i32>() else {
            continue;
        };
        if let Ok(comm) = fs::read_to_string(format!("/proc/{pid}/comm")) {
            if comm.trim() == "surfaceflinger" {
                return Some(pid);
            }
        }
    }
    None
}

/// eBPF side of the binder-tracepoint source. aya loads the object; this
/// wrapper owns the ring buffer, the target set and the single link.
#[cfg(target_pointer_width = "64")]
mod binder {
    use aya::maps::{Array, HashMap, MapData, RingBuf};
    use aya::programs::TracePoint;
    use aya::Ebpf;
    use std::convert::TryInto;

    use super::{parse_binder_record, BinderSource, FRAME_TRANSACTION_CODE};

    const OBJECT: &[u8] = aya::include_bytes_aligned!("../assets/fps_binder.bpf.o");
    const PROGRAM: &str = "fps_binder";
    pub(super) struct BinderProbe {
        bpf: Ebpf,
        ring: RingBuf<MapData>,
        targets: HashMap<MapData, u32, u8>,
        config: Array<MapData, u32>,
        link: Option<aya::programs::trace_point::TracePointLinkId>,
        loaded: bool,
    }

    impl BinderProbe {
        pub(super) fn new() -> Result<Self, String> {
            super::uprobe::bump_memlock();
            let mut bpf = Ebpf::load(OBJECT)
                .map_err(|e| format!("cannot load the bpf object: {e}"))?;
            let ring = bpf
                .take_map("RING_BUF")
                .ok_or_else(|| "bpf object has no RING_BUF map".to_string())?
                .try_into()
                .map_err(|e| format!("cannot open RING_BUF: {e}"))?;
            let targets = bpf
                .take_map("TARGETS")
                .ok_or_else(|| "bpf object has no TARGETS map".to_string())?
                .try_into()
                .map_err(|e| format!("cannot open TARGETS: {e}"))?;
            let config = bpf
                .take_map("CONFIG")
                .ok_or_else(|| "bpf object has no CONFIG map".to_string())?
                .try_into()
                .map_err(|e| format!("cannot open CONFIG: {e}"))?;
            Ok(Self { bpf, ring, targets, config, link: None, loaded: false })
        }

        fn attach(&mut self, sf_pid: i32) -> Result<(), String> {
            // Classic tracepoint attach (perf_event_open + BPF_PROG_ATTACH):
            // BPF_RAW_TRACEPOINT_OPEN is rejected on some kernels even though
            // perf_event_open for the same tracepoint id is allowed.
            if !self.loaded {
                let program: &mut TracePoint = self
                    .bpf
                    .program_mut(PROGRAM)
                    .ok_or_else(|| format!("bpf object has no {PROGRAM} program"))?
                    .try_into()
                    .map_err(|e| format!("{PROGRAM} is not a tracepoint program: {e}"))?;
                program.load().map_err(|e| format!("cannot load {PROGRAM}: {e}"))?;
                self.loaded = true;
            }
            if self.link.is_none() {
                let program: &mut TracePoint = self
                    .bpf
                    .program_mut(PROGRAM)
                    .ok_or_else(|| format!("bpf object has no {PROGRAM} program"))?
                    .try_into()
                    .map_err(|e| format!("{PROGRAM} is not a tracepoint program: {e}"))?;
                let id = program
                    .attach("binder", "binder_transaction")
                    .map_err(|e| format!("cannot attach binder_transaction: {e}"))?;
                self.link = Some(id);
            }
            self.config
                .set(0, sf_pid as u32, 0)
                .map_err(|e| format!("cannot set surfaceflinger pid: {e}"))?;
            self.config
                .set(1, FRAME_TRANSACTION_CODE, 0)
                .map_err(|e| format!("cannot set transaction code: {e}"))?;
            Ok(())
        }

        /// Replace the sender tgid set and (when known) the receiver pid.
        pub(super) fn sync(&mut self, pids: &[i32], sf_pid: Option<i32>) -> Result<(), String> {
            let existing: Vec<u32> =
                self.targets.keys().filter_map(|k| k.ok()).collect();
            for key in existing {
                if !pids.contains(&(key as i32)) {
                    let _ = self.targets.remove(&key);
                }
            }
            for pid in pids {
                self.targets
                    .insert(*pid as u32, 1u8, 0)
                    .map_err(|e| format!("cannot insert target pid {pid}: {e}"))?;
            }
            match sf_pid {
                Some(pid) => self.attach(pid),
                None => {
                    self.config
                        .set(0, 0, 0)
                        .map_err(|e| format!("cannot clear surfaceflinger pid: {e}"))?;
                    Ok(())
                }
            }
        }

        /// Drain queued records; callback gets `(ktime_ns, sender_tgid)`.
        pub(super) fn drain(&mut self, mut on_frame: impl FnMut(u64, u32, u32, u32, u32)) {
            while let Some(item) = self.ring.next() {
                if let Some((ktime, sender, to_proc, code, flags)) = parse_binder_record(&item) {
                    on_frame(ktime, sender, to_proc, code, flags);
                }
            }
        }
    }

    impl BinderSource for BinderProbe {
        fn sync(&mut self, pids: &[i32], sf_pid: Option<i32>) -> Result<(), String> {
            BinderProbe::sync(self, pids, sf_pid)
        }

        fn drain(&mut self, on_frame: &mut dyn FnMut(u64, u32, u32, u32, u32)) {
            BinderProbe::drain(self, |ktime, sender, to_proc, code, flags| {
                on_frame(ktime, sender, to_proc, code, flags)
            });
        }
    }
}

/// Tracefs side of the binder-tracepoint source: no aya, no BPF program. A
/// dedicated tracefs instance (`azenithTracefs`) keeps the event filter and
/// `trace_pipe` isolated from atrace/perfetto. Sender tgid filtering happens in
/// userspace because tracefs only exposes the sending thread id
/// (`common_pid`); the kernel filter already narrows the stream to one-way
/// code-8 transactions addressed to SurfaceFlinger.
mod tracefs {
    use std::collections::HashMap;
    use std::fs::{self, File, OpenOptions};
    use std::io::{self, Read};
    use std::os::fd::{AsRawFd, FromRawFd};
    use std::os::unix::ffi::OsStrExt;
    use std::path::{Path, PathBuf};
    use std::sync::atomic::{AtomicBool, Ordering};
    use std::sync::mpsc::{sync_channel, Receiver, SyncSender, TryRecvError};
    use std::sync::Arc;
    use std::thread::{self, JoinHandle};

    use super::{BinderSource, FRAME_TRANSACTION_CODE};

    const INSTANCE: &str = "azenithTracefs";
    const EVENT: &str = "events/binder/binder_transaction";
    /// Kernel ring entries kept per CPU for this instance (KB).
    const BUFFER_KB: &str = "64";
    /// Max time the reader thread blocks in poll before re-checking stop (ms).
    const POLL_MS: i32 = 200;

    /// One parsed `binder_transaction` trace line. `tid` is the submitting
    /// thread (tracefs `common_pid`); the caller maps it to a tgid.
    #[derive(Debug, PartialEq, Eq)]
    pub(super) struct TraceRecord {
        pub ktime_ns: u64,
        pub tid: u32,
        pub to_proc: u32,
        pub code: u32,
        pub flags: u32,
    }

    fn parse_num(tok: &str) -> Option<u32> {
        let tok = tok.trim();
        if let Some(hex) = tok.strip_prefix("0x").or_else(|| tok.strip_prefix("0X")) {
            u32::from_str_radix(hex, 16).ok()
        } else {
            tok.parse::<u32>().ok()
        }
    }

    /// `12345.678890` (seconds.fraction from the trace timestamp) -> ns.
    fn parse_ts_ns(tok: &str) -> Option<u64> {
        let (sec, frac) = tok.split_once('.').unwrap_or((tok, ""));
        let sec: u64 = sec.parse().ok()?;
        let mut frac_ns: u64 = 0;
        let mut digits = 0u32;
        for b in frac.bytes().take(9) {
            if !b.is_ascii_digit() {
                return None;
            }
            frac_ns = frac_ns * 10 + u64::from(b - b'0');
            digits += 1;
        }
        while digits < 9 {
            frac_ns *= 10;
            digits += 1;
        }
        sec.checked_mul(1_000_000_000)?.checked_add(frac_ns)
    }

    /// Parse one `trace_pipe` line of the binder_transaction tracepoint.
    /// Fields are read as `key=value` so no kernel struct offset is hardcoded;
    /// current kernels print the receiver as `dest_proc`, older ones as
    /// `to_proc` — both are accepted.
    pub(super) fn parse_trace_line(line: &str) -> Option<TraceRecord> {
        let (head, body) = line.split_once(": binder_transaction:")?;
        // head: "<comm>-<tid> [<cpu>] <flags> <seconds.frac>"
        let open = head.find(" [")?;
        let comm_pid = head[..open].trim();
        let (_, mut rest) = head[open + 2..].split_once(']')?;
        rest = rest.trim();
        let mut toks = rest.split_whitespace();
        let first = toks.next()?;
        let ts_tok = toks.next().unwrap_or(first).trim_end_matches(':');
        let ktime_ns = parse_ts_ns(ts_tok)?;
        let (_, tid_str) = comm_pid.rsplit_once('-')?;
        let tid: u32 = tid_str.trim().parse().ok()?;

        let mut to_proc = None;
        let mut code = None;
        let mut flags = None;
        for tok in body.split_whitespace() {
            let Some((key, value)) = tok.split_once('=') else {
                continue;
            };
            match key {
                "to_proc" | "dest_proc" => to_proc = parse_num(value),
                "code" => code = parse_num(value),
                "flags" => flags = parse_num(value),
                _ => {}
            }
        }
        Some(TraceRecord {
            ktime_ns,
            tid,
            to_proc: to_proc?,
            code: code?,
            flags: flags?,
        })
    }

    fn tracefs_root() -> Option<PathBuf> {
        ["/sys/kernel/tracing", "/sys/kernel/debug/tracing"]
            .into_iter()
            .map(PathBuf::from)
            .find(|p| p.join("instances").is_dir() || p.join("trace_pipe").exists())
    }

    fn write_text(path: &Path, text: &str) -> Result<(), String> {
        fs::write(path, text).map_err(|e| format!("cannot write {}: {e}", path.display()))
    }

    fn open_trace_pipe(path: &Path) -> Result<File, String> {
        let c = std::ffi::CString::new(path.as_os_str().as_bytes())
            .map_err(|_| "invalid trace_pipe path".to_string())?;
        // SAFETY: `c` is a valid NUL-terminated path; the returned fd is
        // checked before being wrapped.
        let fd = unsafe {
            libc::open(c.as_ptr(), libc::O_RDONLY | libc::O_NONBLOCK | libc::O_CLOEXEC)
        };
        if fd < 0 {
            return Err(format!(
                "cannot open {}: {}",
                path.display(),
                io::Error::last_os_error()
            ));
        }
        // SAFETY: `fd` is a fresh, valid descriptor owned by this File.
        Ok(unsafe { File::from_raw_fd(fd) })
    }

    fn reader_loop(mut file: File, stop: Arc<AtomicBool>, tx: SyncSender<String>) {
        let fd = file.as_raw_fd();
        let mut pending: Vec<u8> = Vec::new();
        let mut buf = [0u8; 4096];
        while !stop.load(Ordering::Acquire) {
            let mut pfd = libc::pollfd { fd, events: libc::POLLIN, revents: 0 };
            // SAFETY: one valid pollfd; timeout is bounded so stop is checked.
            let rc = unsafe { libc::poll(&mut pfd, 1, POLL_MS) };
            if rc < 0 {
                if io::Error::last_os_error().kind() == io::ErrorKind::Interrupted {
                    continue;
                }
                break;
            }
            if rc == 0 {
                continue;
            }
            if pfd.revents & (libc::POLLERR | libc::POLLHUP | libc::POLLNVAL) != 0 {
                break;
            }
            if pfd.revents & libc::POLLIN == 0 {
                continue;
            }
            match file.read(&mut buf) {
                Ok(0) => break,
                Ok(n) => {
                    pending.extend_from_slice(&buf[..n]);
                    while let Some(pos) = pending.iter().position(|&b| b == b'\n') {
                        let line: Vec<u8> = pending.drain(..=pos).collect();
                        let text = String::from_utf8_lossy(&line).trim_end().to_string();
                        if text.is_empty() {
                            continue;
                        }
                        if tx.send(text).is_err() {
                            return;
                        }
                    }
                    if pending.len() > 64 * 1024 {
                        pending.clear();
                    }
                }
                Err(e) if e.kind() == io::ErrorKind::WouldBlock => {}
                Err(e) if e.kind() == io::ErrorKind::Interrupted => {}
                Err(_) => break,
            }
        }
    }

    pub(super) struct TracefsProbe {
        instance: PathBuf,
        event: PathBuf,
        filter_sf: Option<i32>,
        tid_map: HashMap<u32, i32>,
        lines: Receiver<String>,
        stop: Arc<AtomicBool>,
        reader: Option<JoinHandle<()>>,
        logged_raw: bool,
    }

    impl TracefsProbe {
        pub(super) fn new() -> Result<Self, String> {
            let root = tracefs_root().ok_or_else(|| "tracefs is not mounted".to_string())?;
            let instances = root.join("instances");
            if !instances.is_dir() {
                return Err(format!(
                    "{} is missing (tracefs instances unavailable)",
                    instances.display()
                ));
            }
            let instance = instances.join(INSTANCE);
            if instance.exists() {
                // Leftover from a crash: make sure the event is off before reuse.
                let _ = fs::write(instance.join(EVENT).join("enable"), "0");
                let _ = fs::remove_dir(&instance);
            }
            if !instance.exists() {
                fs::create_dir(&instance).map_err(|e| {
                    format!("cannot create instance {}: {e}", instance.display())
                })?;
            }
            let event = instance.join(EVENT);
            let format = fs::read_to_string(event.join("format"))
                .map_err(|e| format!("binder_transaction tracepoint unavailable: {e}"))?;
            for field in ["to_proc", "code", "flags"] {
                if !format.contains(&format!(" {field};")) {
                    return Err(format!("binder_transaction format lacks field {field}"));
                }
            }
            write_text(&event.join("enable"), "0")?;
            let _ = write_text(&instance.join("buffer_size_kb"), BUFFER_KB);
            // Best-effort clear of any records left in the instance ring.
            let _ = OpenOptions::new()
                .write(true)
                .truncate(true)
                .open(instance.join("trace"));

            let file = open_trace_pipe(&instance.join("trace_pipe"))?;
            let (tx, lines) = sync_channel::<String>(2048);
            let stop = Arc::new(AtomicBool::new(false));
            let stop_reader = Arc::clone(&stop);
            let reader = thread::Builder::new()
                .name("fps-tracefs".to_string())
                .spawn(move || reader_loop(file, stop_reader, tx))
                .map_err(|e| format!("cannot spawn tracefs reader: {e}"))?;
            Ok(Self {
                instance,
                event,
                filter_sf: None,
                tid_map: HashMap::new(),
                lines,
                stop,
                reader: Some(reader),
                logged_raw: false,
            })
        }

        fn refresh_tids(&mut self, pids: &[i32]) {
            self.tid_map.clear();
            for &tgid in pids {
                if let Ok(entries) = fs::read_dir(format!("/proc/{tgid}/task")) {
                    for entry in entries.flatten() {
                        if let Ok(tid) = entry.file_name().to_string_lossy().parse::<u32>() {
                            self.tid_map.insert(tid, tgid);
                        }
                    }
                }
            }
        }

        fn tgid_of(&mut self, tid: u32) -> Option<i32> {
            if let Some(&tgid) = self.tid_map.get(&tid) {
                return Some(tgid);
            }
            // Thread spawned after the last scan: resolve its tgid once.
            let status = fs::read_to_string(format!("/proc/{tid}/status")).ok()?;
            let tgid = status
                .lines()
                .find_map(|l| l.strip_prefix("Tgid:"))?
                .trim()
                .parse::<i32>()
                .ok()?;
            self.tid_map.insert(tid, tgid);
            Some(tgid)
        }

        fn flush(&self) {
            while self.lines.try_recv().is_ok() {}
        }
    }

    impl BinderSource for TracefsProbe {
        fn sync(&mut self, pids: &[i32], sf_pid: Option<i32>) -> Result<(), String> {
            if sf_pid != self.filter_sf {
                // Changing the tracepoint filter requires the event disabled.
                let _ = fs::write(self.event.join("enable"), "0");
                if let Some(pid) = sf_pid {
                    let strict = format!(
                        "to_proc == {pid} && code == {FRAME_TRANSACTION_CODE} && (flags & 1)\n"
                    );
                    if write_text(&self.event.join("filter"), &strict).is_err() {
                        // Some filter parsers reject the bitwise term; the
                        // userspace drain re-checks the one-way flag anyway.
                        let loose =
                            format!("to_proc == {pid} && code == {FRAME_TRANSACTION_CODE}\n");
                        write_text(&self.event.join("filter"), &loose)?;
                    }
                    write_text(&self.event.join("enable"), "1")?;
                }
                self.filter_sf = sf_pid;
                // Drop records queued for the previous filter/target set.
                self.flush();
            }
            self.refresh_tids(pids);
            Ok(())
        }

        fn drain(&mut self, on_frame: &mut dyn FnMut(u64, u32, u32, u32, u32)) {
            loop {
                match self.lines.try_recv() {
                    Ok(line) => {
                        if !self.logged_raw {
                            self.logged_raw = true;
                            crate::log::debug!("tracefs binder raw first line: {line}");
                        }
                        let Some(rec) = parse_trace_line(&line) else { continue };
                        if rec.flags & 0x1 == 0 {
                            continue;
                        }
                        let Some(tgid) = self.tgid_of(rec.tid) else { continue };
                        on_frame(rec.ktime_ns, tgid as u32, rec.to_proc, rec.code, rec.flags);
                    }
                    Err(TryRecvError::Empty) | Err(TryRecvError::Disconnected) => break,
                }
            }
        }
    }

    impl Drop for TracefsProbe {
        fn drop(&mut self) {
            self.stop.store(true, Ordering::Release);
            if let Some(reader) = self.reader.take() {
                let _ = reader.join();
            }
            let _ = fs::write(self.event.join("enable"), "0");
            let _ = fs::remove_dir(&self.instance);
        }
    }
}

/// eBPF side of the uprobe source. aya does the loading; this wrapper only owns the object, the
/// links for the current pid and the ring buffer.
#[cfg(target_pointer_width = "64")]
mod uprobe {
    use std::collections::HashMap;
    use std::convert::TryInto;
    use std::fs;
    use std::io::Read;
    use std::path::Path;
    use std::sync::{Mutex, OnceLock};

    use aya::maps::{MapData, RingBuf};
    use aya::programs::uprobe::UProbeLinkId;
    use aya::programs::UProbe;
    use aya::Ebpf;

    use crate::log::debug;

    /// Embedded copy of `assets/fps_probe.bpf.o`, see the C source next to it. The parser needs
    /// the ELF header aligned, and the linker does not guarantee that for a plain `include_bytes!`.
    const OBJECT: &[u8] = aya::include_bytes_aligned!("../assets/fps_probe.bpf.o");
    const PROGRAM: &str = "fps_probe";
    const MAP: &str = "RING_BUF";
    const LIBGUI_64: &str = "/system/lib64/libgui.so";
    const LIBGUI_32: &str = "/system/lib/libgui.so";
    /// One `frame_record` from `assets/fps_probe.bpf.c`:
    /// `ktime_ns:u64, surface_key:u64, tgid:u32, pad:u32`.
    const RECORD_SIZE: usize = 24;

    /// Every Surface entry point a producer can take across Android releases. They are all
    /// attached at once because the name that actually runs depends on the app (EGL and HWUI
    /// take `queueBuffer`, the NDK takes `hook_queueBuffer`, ...). A frame that travels through
    /// more than one of them is collapsed by the caller's timestamp gate.
    const SYMBOLS: &[&str] = &[
        // Shared tail of both paths on Android 12+.
        "_ZN7android7Surface20onBufferQueuedLockedEiNS_2spINS_5FenceEEERKNS_22IGraphicBufferProducer17QueueBufferOutputE",
        // EGL / HWUI / Vulkan / BLAST producers (Android 12–17+).
        "_ZN7android7Surface11queueBufferEONS_2spINS_13GraphicBufferEEEiPNS_24SurfaceQueueBufferOutputE",
        "_ZN7android7Surface11queueBufferERKNS_2spINS_13GraphicBufferEEERKNS1_INS_5FenceEEEPNS_24SurfaceQueueBufferOutputE",
        "_ZN7android7Surface12queueBuffersERKNSt3__16vectorINS0_17BatchQueuedBufferENS1_9allocatorIS3_EEEEPNS2_INS_24SurfaceQueueBufferOutputENS4_IS9_EEEE",
        "_ZN7android7Surface11queueBufferEONS_2spINS_13GraphicBufferEEEi",
        // ANativeWindow producers.
        "_ZN7android7Surface16hook_queueBufferEP13ANativeWindowP19ANativeWindowBufferi",
        "_ZN7android7Surface19queueBufferInternalEP13ANativeWindowP19ANativeWindowBufferi",
        "_ZN7android7Surface27hook_queueBuffer_DEPRECATEDEP13ANativeWindowP19ANativeWindowBuffer",
        // Legacy direct entry points.
        "_ZN7android7Surface11queueBufferEP19ANativeWindowBufferi",
        "_ZN7android7Surface11queueBufferEP19ANativeWindowBufferiPNS_24SurfaceQueueBufferOutputE",
    ];

    /// Extract the mapped `libgui.so` path from `/proc/<pid>/maps` text, ignoring deleted entries.
    pub(super) fn parse_libgui_from_maps(maps: &str) -> Option<String> {
        for line in maps.lines() {
            if line.ends_with("(deleted)") {
                continue;
            }
            let Some(path) = line.split_whitespace().nth(5) else {
                continue;
            };
            if path.starts_with('/') && path.ends_with("/libgui.so") {
                return Some(path.to_string());
            }
        }
        None
    }

    /// Resolve which `libgui.so` a target process actually uses (32-bit games map
    /// `/system/lib/libgui.so` on 64-bit devices, while 64-bit apps map `/system/lib64/libgui.so`).
    fn libgui_for_pid(pid: i32) -> String {
        if let Ok(maps) = fs::read_to_string(format!("/proc/{pid}/maps")) {
            if let Some(path) = parse_libgui_from_maps(&maps) {
                if Path::new(&path).is_file() {
                    return path;
                }
            }
        }
        // Fallback: inspect ELF class of /proc/<pid>/exe (1 = ELFCLASS32, 2 = ELFCLASS64).
        if let Ok(mut f) = fs::File::open(format!("/proc/{pid}/exe")) {
            let mut hdr = [0u8; 5];
            if f.read_exact(&mut hdr).is_ok() && &hdr[..4] == b"\x7fELF" && hdr[4] == 1 {
                if Path::new(LIBGUI_32).is_file() {
                    return LIBGUI_32.to_string();
                }
            }
        }
        LIBGUI_64.to_string()
    }

    /// Discover all exported `android::Surface` queueBuffer / onBufferQueuedLocked symbols in
    /// `lib_path` (cached per path), merged with `SYMBOLS` so Android 16/17+ and 32-bit ABI
    /// signature differences are picked up automatically without losing known entry points.
    fn resolved_symbols(lib_path: &str) -> Vec<String> {
        static CACHE: OnceLock<Mutex<HashMap<String, Vec<String>>>> = OnceLock::new();
        let cache = CACHE.get_or_init(|| Mutex::new(HashMap::new()));
        if let Some(cached) = cache.lock().unwrap_or_else(|e| e.into_inner()).get(lib_path) {
            return cached.clone();
        }
        let mut out: Vec<String> = SYMBOLS.iter().map(|s| (*s).to_string()).collect();
        if let Ok(bytes) = fs::read(lib_path) {
            for slice in bytes.split(|&b| b == 0) {
                if !slice.starts_with(b"_ZN7android7Surface") {
                    continue;
                }
                let Ok(sym) = std::str::from_utf8(slice) else {
                    continue;
                };
                let matches = sym.starts_with("_ZN7android7Surface20onBufferQueuedLocked")
                    || sym.starts_with("_ZN7android7Surface11queueBuffer")
                    || sym.starts_with("_ZN7android7Surface12queueBuffers")
                    || sym.starts_with("_ZN7android7Surface16hook_queueBuffer")
                    || sym.starts_with("_ZN7android7Surface19queueBufferInternal")
                    || sym.starts_with("_ZN7android7Surface27hook_queueBuffer_DEPRECATED");
                if matches && !out.iter().any(|existing| existing == sym) {
                    out.push(sym.to_string());
                }
            }
        }
        cache
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .insert(lib_path.to_string(), out.clone());
        out
    }

    /// Consecutive attach failures before the source is declared unusable.
    pub(super) const MAX_ATTACH_FAILURES: u32 = 3;

    /// Loaded object, ring buffer and the links for the processes being watched.
    pub(super) struct FrameProbe {
        bpf: Ebpf,
        ring: RingBuf<MapData>,
        links: Vec<UProbeLinkId>,
        loaded: bool,
    }

    impl FrameProbe {
        pub(super) fn new() -> Result<Self, String> {
            bump_memlock();
            let mut bpf =
                Ebpf::load(OBJECT).map_err(|e| format!("cannot load the bpf object: {e}"))?;
            let ring = bpf
                .take_map(MAP)
                .ok_or_else(|| format!("bpf object has no {MAP} map"))?
                .try_into()
                .map_err(|e| format!("cannot open {MAP}: {e}"))?;
            Ok(Self { bpf, ring, links: Vec::new(), loaded: false })
        }

        /// Attach to every symbol each target process's `libgui.so` has (64-bit or 32-bit).
        /// Returns the number of links created; an empty set means the combination cannot be
        /// probed.
        pub(super) fn attach(&mut self, pids: &[i32]) -> Result<usize, String> {
            let program: &mut UProbe = self
                .bpf
                .program_mut(PROGRAM)
                .ok_or_else(|| format!("bpf object has no {PROGRAM} program"))?
                .try_into()
                .map_err(|e| format!("{PROGRAM} is not a uprobe program: {e}"))?;
            if !self.loaded {
                program.load().map_err(|e| format!("cannot load {PROGRAM}: {e}"))?;
                self.loaded = true;
            }

            let mut links = Vec::new();
            for pid in pids {
                let lib_path = libgui_for_pid(*pid);
                let symbols = resolved_symbols(&lib_path);
                debug!("uprobe resolving pid={pid} libgui={lib_path} candidates={}", symbols.len());
                for symbol in &symbols {
                    match program.attach(Some(symbol.as_str()), 0, lib_path.as_str(), Some(*pid)) {
                        Ok(id) => links.push(id),
                        Err(e) => {
                            debug!("uprobe symbol unavailable pid={pid} lib={lib_path} symbol={symbol}: {e}");
                        }
                    }
                }
            }
            if links.is_empty() {
                return Err("no libgui symbol could be attached".to_string());
            }

            let count = links.len();
            self.links = links;
            Ok(count)
        }

        /// Drop the links for the processes that were being watched, keeping the object loaded.
        pub(super) fn detach(&mut self) {
            if self.links.is_empty() {
                return;
            }
            let program: Option<&mut UProbe> = self
                .bpf
                .program_mut(PROGRAM)
                .and_then(|program| program.try_into().ok());
            if let Some(program) = program {
                for id in self.links.drain(..) {
                    if let Err(e) = program.detach(id) {
                        debug!("cannot detach a uprobe link: {e}");
                    }
                }
            }
        }

        /// Drain every queued record, in kernel timestamp order.
        /// Callback gets `(ktime_ns, surface_key)`; `surface_key` isolates
        /// one presenting stream (0 = ctx unavailable -> global fallback).
        pub(super) fn drain(&mut self, mut on_frame: impl FnMut(u64, u64)) {
            while let Some(item) = self.ring.next() {
                if item.len() < RECORD_SIZE {
                    continue;
                }
                let mut raw = [0u8; RECORD_SIZE];
                raw.copy_from_slice(&item[..RECORD_SIZE]);
                let ktime = u64::from_ne_bytes(raw[0..8].try_into().unwrap());
                let key = u64::from_ne_bytes(raw[8..16].try_into().unwrap());
                on_frame(ktime, key);
            }
        }
    }

    /// Older kernels account BPF maps against RLIMIT_MEMLOCK; raise it before loading.
    pub(super) fn bump_memlock() {
        let unlimited =
            libc::rlimit { rlim_cur: libc::RLIM_INFINITY, rlim_max: libc::RLIM_INFINITY };
        // SAFETY: `unlimited` is a valid rlimit and setrlimit only reads it.
        unsafe {
            libc::setrlimit(libc::RLIMIT_MEMLOCK, &unlimited);
        }
    }

    #[cfg(test)]
    mod tests {
        #[test]
        fn object_is_aligned() {
            // aya refuses to parse an unaligned ELF header, and `include_bytes!` would only
            // guarantee alignment 1.
            assert_eq!(super::OBJECT.as_ptr() as usize % 32, 0);
        }
    }
}

// ---------------- helpers ----------------

/// Package, uid and pid of the focused app from our own status file.
fn focused_app() -> Option<(String, i32, i32)> {
    let text = fs::read_to_string(crate::STATUS_FILE).ok()?;
    let line = text.lines().find(|line| line.starts_with("focused_app "))?;
    let mut fields = line.split_whitespace();
    fields.next()?; // "focused_app"
    let package = fields.next()?;
    let pid: i32 = fields.next()?.parse().ok()?;
    let uid: i32 = fields.next()?.parse().ok()?;
    if package == "none" || package == "unknown" || pid <= 0 {
        return None;
    }
    Some((package.to_string(), uid, pid))
}

/// Every live process of the focused app, most important first. Games usually render in a
/// `:<suffix>` process, not in the one that owns the activity.
fn target_pids(package: &str, uid: i32, focused: i32) -> Vec<i32> {
    let mut procs: Vec<_> = crate::procs::scan_apps()
        .into_iter()
        .filter(|proc_| proc_.uid == uid && proc_.pkg == package)
        .collect();
    procs.sort_by_key(|proc_| (proc_.adj, proc_.pid));

    let mut pids: Vec<i32> = procs.into_iter().take(MAX_PIDS).map(|proc_| proc_.pid).collect();
    if focused > 0 && !pids.contains(&focused) {
        pids.push(focused);
    }
    pids.sort_unstable();
    pids.dedup();
    pids
}

fn sf_timestats(flag: &str) {
    let _ = crate::rbinder::dump_service("SurfaceFlinger", &["--timestats", flag]);
}

/// Focused game package from gameinfo (first token of the first line, NULL ->
/// `None`). Used for SF layer resolution; works on all pointer widths unlike
/// the uprobe focus helper.
fn read_game_package() -> Option<String> {
    let raw = fs::read_to_string(GAMEINFO_FILE).ok()?;
    let pkg = raw.lines().next()?.split_whitespace().next()?;
    if pkg.eq_ignore_ascii_case("null") {
        None
    } else {
        Some(pkg.to_string())
    }
}

/// Find the focused app's SurfaceFlinger layer via a "SurfaceFlinger" dump
/// (`--list`), returning the first layer line containing the package name.
/// The layer list is otherwise volatile (surface numbering per open), so it
/// must not be assumed; `None` falls back to a global `--latency` dump.
fn resolve_sf_layer(package: &str) -> Option<String> {
    let text = crate::rbinder::dump_service("SurfaceFlinger", &["--list"])?;
    text.lines()
        .map(str::trim)
        .find(|line| line.contains(package) && !line.is_empty())
        .map(str::to_string)
}

/// `--latency` for one layer, or global `--latency` when unresolved.
fn read_sf_latency(layer: Option<&str>) -> Option<String> {
    match layer {
        Some(l) => crate::rbinder::dump_service("SurfaceFlinger", &["--latency", l]),
        None => crate::rbinder::dump_service("SurfaceFlinger", &["--latency"]),
    }
}

/// Cumulative frame counter + `presentToPresent` histogram from one
/// SurfaceFlinger dump (`--timestats -dump`).
struct SfTimestats {
    total: u64,
    present: Vec<(u32, u64)>,
}

fn read_sf_timestats() -> Option<SfTimestats> {
    let text = crate::rbinder::dump_service("SurfaceFlinger", &["--timestats", "-dump"])?;
    if text.is_empty() {
        return None;
    }
    let total = text
        .lines()
        .filter_map(|l| l.trim_start().strip_prefix(SF_TOTAL_FRAMES))
        .filter_map(|v| v.trim().parse::<u64>().ok())
        .next()?;
    Some(SfTimestats { total, present: parse_present_hist(&text) })
}

/// Publish "<fps> <epoch_ms>", the format the manager parses.
fn publish(fps: i64) -> bool {
    let line = format!("{fps} {}\n", now_ms());
    let ok = crate::state::write_atomic(FPS_FILE, &line);
    if ok {
        crate::state::mirror_to_app_api("current_fps", &line);
    }
    ok
}

fn now_ms() -> u128 {
    SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_millis()).unwrap_or(0)
}

// ---------------- tests ----------------

#[cfg(test)]
mod tests {
    use super::*;

    fn new_acc() -> FrameTime {
        FrameTime::new()
    }

    fn snap_frames(acc: &FrameTime) -> (u64, u64, u64) {
        let g = acc.inner.lock().unwrap_or_else(|e| e.into_inner());
        (g.gen_id, g.frames, g.sum_us)
    }

    fn hist_sum(acc: &FrameTime) -> u64 {
        let g = acc.inner.lock().unwrap_or_else(|e| e.into_inner());
        g.hist.iter().sum()
    }

    /// Test-only inverse of `ft_serialize_hist` (archdaemon parses the
    /// same contract; kept here only for round-trip checks).
    fn parse_hist(s: &str) -> std::collections::BTreeMap<u32, u64> {
        let mut map = std::collections::BTreeMap::new();
        if s.trim() == "-" {
            return map;
        }
        for part in s.split(',') {
            let mut kv = part.split(':');
            let idx: u32 = kv.next().unwrap().parse().unwrap();
            let count: u64 = kv.next().unwrap().parse().unwrap();
            map.insert(idx, count);
        }
        map
    }

    #[test]
    fn bucket_boundaries() {
        assert_eq!(ft_bucket_of(0), 0);
        assert_eq!(ft_bucket_of(99), 0);
        assert_eq!(ft_bucket_of(100), 1);
        assert_eq!(ft_bucket_of(199), 1);
        assert_eq!(ft_bucket_of(200), 2);
        assert_eq!(ft_bucket_of(499_999), 4999);
        assert_eq!(ft_bucket_of(500_000), FT_OVERFLOW_IDX);
        assert_eq!(ft_bucket_of(u64::MAX), FT_OVERFLOW_IDX);
        // 120 Hz -> idx 83 (8300 us), 60 Hz -> idx 166 (16600 us).
        assert_eq!(ft_bucket_of(8_333), 83);
        assert_eq!(ft_bucket_of(16_667), 166);
    }

    #[test]
    fn overflow_and_zero() {
        let acc = new_acc();
        acc.add_interval_us(0);
        acc.add_interval_us(500_000);
        acc.add_interval_us(600_000);
        let g = acc.inner.lock().unwrap_or_else(|e| e.into_inner());
        assert_eq!(g.hist[0], 1);
        assert_eq!(g.hist[FT_OVERFLOW_IDX], 2);
        assert_eq!(g.sum_us, 1_100_000);
        assert_eq!(g.frames, 3);
        assert_eq!(g.hist.iter().sum::<u64>(), g.frames);
    }

    #[test]
    fn sparse_serialization_ascending_and_dash() {
        let mut hist = [0u64; FT_HIST_LEN];
        assert_eq!(ft_serialize_hist(&hist), "-");
        hist[166] = 5;
        hist[83] = 2;
        hist[FT_OVERFLOW_IDX] = 1;
        assert_eq!(ft_serialize_hist(&hist), "83:2,166:5,5000:1");
    }

    #[test]
    fn serialization_round_trip() {
        let mut hist = [0u64; FT_HIST_LEN];
        hist[1] = 7;
        hist[83] = 42;
        hist[FT_OVERFLOW_IDX] = 3;
        let back = parse_hist(&ft_serialize_hist(&hist));
        assert_eq!(back.len(), 3);
        assert_eq!(back[&1], 7);
        assert_eq!(back[&83], 42);
        assert_eq!(back[&5000], 3);
        assert!(parse_hist("-").is_empty());
    }

    #[test]
    fn line_contract_and_invariant() {
        let mut hist = [0u64; FT_HIST_LEN];
        hist[83] = 4;
        let line = ft_format_line(1_700_000_009_000, 77, "uprobe", 4, 4 * 8_333, &hist);
        assert_eq!(line, "1700000009000 77 uprobe 4 33332 83:4\n");
        // hist-sum == frames invariant under a mixed stream of intervals.
        let acc = new_acc();
        for us in [0u64, 100, 8_333, 16_667, 499_999, 500_000, 999_999] {
            acc.add_interval_us(us);
        }
        let (_, frames, _) = snap_frames(&acc);
        assert_eq!(frames, hist_sum(&acc));
    }

    #[test]
    fn gen_bump_resets_everything_without_writing() {
        // begin_source bumps gen and zeroes counters (it also attempts a file
        // write, which is best-effort and ignored here).
        let acc = new_acc();
        acc.add_interval_us(8_333);
        let (gen0, frames0, _) = snap_frames(&acc);
        assert_eq!(frames0, 1);
        acc.begin_source("sf", "test");
        let (gen1, frames1, sum1) = snap_frames(&acc);
        assert_eq!(gen1, gen0 + 1, "gen must be monotonic");
        assert_eq!((frames1, sum1), (0, 0));
        assert_eq!(hist_sum(&acc), 0);
        acc.begin_source("uprobe", "test");
        let (gen2, _, _) = snap_frames(&acc);
        assert_eq!(gen2, gen1 + 1);
    }

    #[test]
    fn sf_parser_sentinels_and_header() {
        let good = "100 0 0 0 0 8000 0 0";
        let out = format!(
            "Timestamp ... header line\n{good}\n0 0 0 0 0 0 0 0\n0 0 0 0 0 9223372036854775807 0 0\nnon-numeric header\n12345 0 0\n"
        );
        // Only first row has a usable actualPresentTime (col 5 == 8000).
        assert_eq!(parse_sf_latency(&out), vec![8000]);
    }

    #[test]
    fn sf_parser_empty_output() {
        assert!(parse_sf_latency("").is_empty());
        assert!(parse_sf_latency("Permission Denial: can't dump\n").is_empty());
    }

    #[test]
    fn sf_reducer_dedup_across_polls() {
        let acc = new_acc();
        let mut lat = SfLatReducer::new();
        // First poll: state only.
        lat.ingest(&[1_000_000, 2_000_000, 3_000_000], &acc);
        let (_, frames0, _) = snap_frames(&acc);
        assert_eq!(frames0, 0);
        // Second poll overlaps (2M,3M again) + one new: exactly one interval.
        lat.ingest(&[2_000_000, 3_000_000, 4_000_000], &acc);
        let (_, frames1, sum1) = snap_frames(&acc);
        assert_eq!(frames1, 1);
        assert_eq!(sum1, 1_000);
    }

    #[test]
    fn sf_reducer_fully_new_window_drops_bridge() {
        let acc = new_acc();
        let mut lat = SfLatReducer::new();
        lat.ingest(&[1_000_000, 2_000_000], &acc);
        // Fully new window far ahead: bridge from 2M must NOT be recorded;
        // only 10M->11M diffs inside the window count.
        lat.ingest(&[10_000_000, 11_000_000], &acc);
        let (_, frames, sum) = snap_frames(&acc);
        assert_eq!(frames, 1);
        assert_eq!(sum, 1_000, "must not bridge 2M -> 10M");
    }

    #[test]
    fn uprobe_tracker_busy_stream_and_intervals() {
        let mut t = StreamTracker::new();
        // Window 1: key A busier than key B; intervals not yet emitted
        // (no active stream), but counts accumulate.
        for i in 0..5 {
            assert!(t.on_event(1_000_000 + i * 16_700_000, 0xA).is_none());
        }
        for i in 0..2 {
            assert!(t.on_event(1_000_000 + i * 16_700_000, 0xB).is_none());
        }
        let fps_frames = t.close_window();
        // fps counts only the active stream of the *previous* window; on the
        // first window there is none, so 0, and A becomes active.
        assert_eq!(fps_frames, 0);
        // Window 2: intervals from A only; B events produce no interval.
        let us1 = t.on_event(1_000_000 + 100 * 16_700_000, 0xA);
        assert!(us1.is_none(), "first frame of (re)selected stream = no interval");
        let us2 = t.on_event(1_000_000 + 101 * 16_700_000, 0xA);
        assert_eq!(us2, Some(16_700));
        assert!(t.on_event(1_000_000 + 101 * 16_700_000 + 1_000, 0xB).is_none());
        assert_eq!(t.window_frames, 2);
    }

    #[test]
    fn uprobe_tracker_reset_on_pid_or_stream_change() {
        let mut t = StreamTracker::new();
        t.active = Some(0xA);
        t.on_event(10_000_000, 0xA); // first of A -> None
        assert_eq!(t.on_event(20_000_000, 0xA), Some(10_000));
        // Simulate pid/focus change: full reset must drop history.
        t.reset();
        assert!(t.on_event(30_000_000, 0xA).is_none());
        assert!(t.on_event(30_000_000 + 16_700_000, 0xB).is_none(), "inactive stream");
        // MIN_GAP collapse: two events < 1 ms apart on same stream = one frame.
        let mut t2 = StreamTracker::new();
        t2.active = Some(0xA);
        t2.on_event(1_000_000, 0xA);
        t2.on_event(1_000_500, 0xA);
        assert_eq!(t2.window_frames, 1, "collapsed duplicate must not count");
        // ANativeWindow* (Surface* + 0x10) vs Surface* collapse into one stream (64-bit).
        let mut t3 = StreamTracker::new();
        let surf_ptr = 0x7000_1234_5000u64;
        let anw_ptr = surf_ptr + 0x10;
        t3.active = Some(anw_ptr);
        t3.on_event(10_000_000, anw_ptr);
        t3.on_event(10_005_000, surf_ptr); // 5 us later on Surface* -> collapsed
        assert_eq!(t3.window_frames, 1, "Surface* and ANativeWindow* must unify");
        assert_eq!(t3.on_event(21_111_000, surf_ptr), Some(11_111));
        assert_eq!(t3.window_frames, 2);
        // ANativeWindow* (Surface* + 0x08) vs Surface* collapse into one stream (32-bit).
        let mut t4 = StreamTracker::new();
        let surf32 = 0xd234_5000u64;
        let anw32 = surf32 + 0x08;
        t4.active = Some(anw32);
        t4.on_event(10_000_000, anw32);
        t4.on_event(10_005_000, surf32);
        assert_eq!(t4.window_frames, 1, "32-bit Surface* and ANativeWindow* must unify");
        assert_eq!(t4.on_event(26_667_000, surf32), Some(16_667));
        assert_eq!(t4.window_frames, 2);
    }

    #[cfg(target_pointer_width = "64")]
    #[test]
    fn parse_libgui_path_from_proc_maps() {
        let maps_32 = "\
f1000000-f1010000 r--p 00000000 fd:00 123 /system/lib/libgui.so (deleted)\n\
f2000000-f2010000 r-xp 00010000 fd:00 456 /system/lib/libgui.so\n";
        assert_eq!(
            uprobe::parse_libgui_from_maps(maps_32).as_deref(),
            Some("/system/lib/libgui.so")
        );
        let maps_64 = "7a00000000-7a00080000 r-xp 00020000 fd:00 789 /system/lib64/libgui.so\n";
        assert_eq!(
            uprobe::parse_libgui_from_maps(maps_64).as_deref(),
            Some("/system/lib64/libgui.so")
        );
        assert_eq!(uprobe::parse_libgui_from_maps("7a0000-7a1000 rw-p 00000000 00:00 0 [anon]\n"), None);
    }

    #[test]
    fn format_none_line() {
        let hist = [0u64; FT_HIST_LEN];
        let line = ft_format_line(1_700_000_009_000, 9, "none", 0, 0, &hist);
        assert_eq!(line, "1700000009000 9 none 0 0 -\n");
    }

    #[test]
    fn fallback_order_tracepoint_tracefs_uprobe_sf_windowmanager() {
        // 64-bit: Binder (BPF) -> Tracefs -> Uprobe -> SF -> WM -> Binder.
        // Uprobe is additionally gated per-package by the noUprobe rule.
        assert_eq!(Method::first_auto(), Method::Binder);
        assert_eq!(Method::Binder.next_auto(), Method::Tracefs);
        assert_eq!(Method::Tracefs.next_auto(), Method::Uprobe);
        assert_eq!(Method::Uprobe.next_auto(), Method::SurfaceFlinger);
        assert_eq!(Method::SurfaceFlinger.next_auto(), Method::WindowManager);
        assert_eq!(Method::WindowManager.next_auto(), Method::Binder);
    }

    #[test]
    fn binder_record_parsing() {
        let mut raw = [0u8; 24];
        raw[0..8].copy_from_slice(&1_700_000_000_000u64.to_ne_bytes());
        raw[8..12].copy_from_slice(&4242u32.to_ne_bytes());
        raw[12..16].copy_from_slice(&1000u32.to_ne_bytes());
        raw[16..20].copy_from_slice(&1020u32.to_ne_bytes());
        raw[20..24].copy_from_slice(&1u32.to_ne_bytes());
        assert_eq!(
            parse_binder_record(&raw),
            Some((1_700_000_000_000, 4242, 1000, 1020, 1))
        );
        assert_eq!(parse_binder_record(&raw[..10]), None);
    }

    #[test]
    fn sidepanel_pref_parsing() {
        let on = "<map><boolean name=\"expressive_blur_ui\" value=\"true\" /><boolean name=\"gamespace_sidepanel_enabled\" value=\"true\" /></map>";
        assert!(parse_sidepanel_pref(on));
        let off = "<map><boolean name=\"gamespace_sidepanel_enabled\" value=\"false\" /><boolean name=\"expressive_blur_ui\" value=\"true\" /></map>";
        assert!(!parse_sidepanel_pref(off), "later true must not leak into our tag");
        assert!(!parse_sidepanel_pref("<map></map>"), "missing key means default off");
    }

    #[test]
    fn no_uprobe_rule_parsing() {
        let raw = "com.example.game noUprobe\ncom.other.app NOUPROBE\ncom.plain.game\n# com.commented noUprobe\n";
        let pkgs = parse_no_uprobe_packages(raw);
        assert_eq!(pkgs, vec!["com.example.game", "com.other.app"]);
        assert!(has_no_uprobe_rule("com.tencent.tmgp.dfm"), "delta force is builtin");
        assert!(!has_no_uprobe_rule("com.plain.game"));
    }

    #[test]
    fn present_hist_parsing() {
        let dump = "SurfaceFlinger TimeStats:\nstatsStart = 1794225493\ntotalFrames = 335560\npresentToPresent histogram is as below:\n0ms=0 1ms=0 8ms=284387 16ms=26853 33ms=9640 500ms=934 1000ms=499\naverageFrameDuration = 3.470 ms\n";
        let hist = parse_present_hist(dump);
        assert_eq!(hist.len(), 7);
        assert_eq!(hist[0], (0, 0));
        assert_eq!(hist[2], (8, 284387));
        assert_eq!(hist[4], (33, 9640));
        assert_eq!(hist[6], (1000, 499));
        assert!(parse_present_hist("no histogram here").is_empty());
    }

    #[test]
    fn hist_differ_emits_deltas_only() {
        let acc = new_acc();
        let mut d = SfHistDiffer::new();
        // First poll: baseline only, no intervals into pre-run history.
        d.ingest(&[(8, 10), (16, 2)], &acc);
        assert_eq!(snap_frames(&acc).1, 0);
        // Second poll: 3 new 8ms + 1 new 16ms.
        d.ingest(&[(8, 13), (16, 3)], &acc);
        let (_, frames, sum) = snap_frames(&acc);
        assert_eq!(frames, 4);
        // 8ms -> bucket 85 (8500us), 16ms -> 165 (16500us).
        assert_eq!(sum, 3 * 8_500 + 16_500);
        assert_eq!(hist_sum(&acc), 4);
    }

    #[test]
    fn hist_differ_rebases_on_reset() {
        let acc = new_acc();
        let mut d = SfHistDiffer::new();
        d.ingest(&[(8, 10)], &acc);
        d.ingest(&[(8, 12)], &acc);
        assert_eq!(snap_frames(&acc).1, 2);
        // Count went backwards: window reset -> no negative interval, re-baseline.
        d.ingest(&[(8, 3)], &acc);
        assert_eq!(snap_frames(&acc).1, 2);
        d.ingest(&[(8, 5)], &acc);
        assert_eq!(snap_frames(&acc).1, 4);
    }

    #[test]
    fn publish_gap_threshold_and_cooldown() {
        let acc = new_acc();
        let mut g = acc.inner.lock().unwrap_or_else(|e| e.into_inner());
        let t0 = Instant::now();
        g.last_publish = Some(t0);
        // Normal cadence: no warning.
        assert_eq!(note_publish(&mut g, t0 + Duration::from_millis(800)), None);
        // Real stall: one warning carrying the gap.
        let t1 = t0 + Duration::from_millis(800);
        assert_eq!(
            note_publish(&mut g, t1 + Duration::from_secs(5)),
            Some(5000)
        );
        // A second stall inside the cooldown is suppressed.
        let t2 = t1 + Duration::from_secs(5);
        assert_eq!(note_publish(&mut g, t2 + Duration::from_secs(5)), None);
        // Once the cooldown has passed it warns again.
        let t3 = t2 + Duration::from_secs(5);
        assert_eq!(
            note_publish(&mut g, t3 + PUBLISH_GAP_WARN_COOLDOWN),
            Some(PUBLISH_GAP_WARN_COOLDOWN.as_millis())
        );
    }

    #[test]
    fn method_flag_names_are_unique_and_tracefs_is_pinnable() {
        assert_eq!(parse_method_flag("use_binder"), Some(Method::Binder));
        assert_eq!(parse_method_flag(" use_tracefs\n"), Some(Method::Tracefs));
        assert_eq!(parse_method_flag("use_sf"), Some(Method::SurfaceFlinger));
        assert_eq!(parse_method_flag("use_windmanager"), Some(Method::WindowManager));
        // Old aliases are gone: they fall back to automatic mode.
        assert_eq!(parse_method_flag("use_tracepoint"), None);
        assert_eq!(parse_method_flag("use_ebpf"), None);
        assert_eq!(parse_method_flag(""), None);
    }

    #[test]
    fn tracefs_parse_line_dest_proc() {
        let line = "    RenderThread-2345  [003] .....  12345.678890: binder_transaction: transaction=1 dest_node=2 dest_proc=4321 dest_thread=4322 reply=0 flags=0x1 code=0x8";
        let rec = tracefs::parse_trace_line(line).unwrap();
        assert_eq!(rec.tid, 2345);
        assert_eq!(rec.to_proc, 4321);
        assert_eq!(rec.code, 8);
        assert_eq!(rec.flags, 1);
        assert_eq!(rec.ktime_ns, 12_345_678_890_000);
    }

    #[test]
    fn tracefs_parse_line_to_proc_and_comm_spaces() {
        let line =
            "Render Thread-99 [000] d... 1.000500: binder_transaction: to_proc=7 code=8 flags=0x1";
        let rec = tracefs::parse_trace_line(line).unwrap();
        assert_eq!(rec.tid, 99);
        assert_eq!(rec.to_proc, 7);
        assert_eq!(rec.ktime_ns, 1_000_500_000);
        assert!(tracefs::parse_trace_line("something else").is_none());
        assert!(tracefs::parse_trace_line(
            "x-1 [0] ... 1.0: binder_transaction: code=8"
        )
        .is_none());
    }
}
