// Copyright (C) 2026 Zexshia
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
// ---------------- app monitor state + publishing (system_status) ----------------
//
// The daemon has no profile logic any more, it only observes:
//   * system_status -> focused app (first line) + screen/saver/zen/battery state
use std::collections::{BTreeMap, BTreeSet};
use std::fs;
use std::os::unix::fs::PermissionsExt;
use std::sync::atomic::{AtomicU32, Ordering};
use std::sync::{LazyLock, Mutex, MutexGuard, OnceLock};
use std::time::{Duration, Instant};

use crate::log::{debug, error, info};
use crate::STATUS_FILE;

/// How many packages are kept in the "recently used" list.
pub(crate) const MAX_RECENT: usize = 30;

/// How long an app may be without its main process before it is treated as
/// closed. The grace lets a restart (crash recovery, renderer restart) spawn a
/// new main process and cancel the close instead of dropping the app.
pub(crate) const MAIN_DEATH_GRACE: Duration = Duration::from_secs(2);

/// A pid not confirmed alive for this long is dropped from the process table.
/// `onProcessDied` normally removes entries, but a missed callback (system_server
/// churn, daemon restart) used to leave them in memory forever.
const PROC_TTL: Duration = Duration::from_secs(15 * 60);
/// Upper bound for the "ever seen" package table used by the task parser.
const MAX_KNOWN_APPS: usize = 512;

/// Screen on/off, battery saver, zen mode, battery level and charging state.
#[derive(Clone, Copy, PartialEq, Debug)]
pub(crate) struct SysStat {
    pub(crate) screen_awake: bool,
    pub(crate) battery_saver: bool,
    /// 0=off, 1=priority, 2=none, 3=alarms
    pub(crate) zen_mode: i32,
    /// 0..=100, -1 = unknown
    pub(crate) battery_level: i32,
    pub(crate) is_charging: bool,
    /// current display refresh rate, -1 = unknown
    pub(crate) refresh_rate: i32,
}

impl Default for SysStat {
    fn default() -> Self {
        SysStat {
            screen_awake: false,
            battery_saver: false,
            zen_mode: 0,
            battery_level: -1,
            is_charging: false,
            refresh_rate: -1,
        }
    }
}

pub(crate) struct St {
    /// package, pid, uid of the app in the foreground
    focused: Option<(String, i32, i32)>,
    /// Increases whenever `focused` changes; checked focus updates use it to
    /// reject a poll reply captured before a newer callback.
    focus_seq: u64,
    /// packages in the order they were used (most recent first)
    recent: Vec<String>,
    /// pid -> (package, uid) of every known app process
    procs: BTreeMap<i32, (String, i32)>,
    /// pids of the packages' main processes (no ":suffix" in the process name).
    /// The map above holds every process, main and auxiliary; only a main
    /// process death means the app has no UI left.
    main_pids: BTreeSet<i32>,
    /// package -> instant its main process died. The app is removed from the
    /// recent list once the grace expires, unless a new main process starts.
    pending_close: BTreeMap<String, Instant>,
    /// package -> last seen (pid, uid). Only used during the main-process
    /// death grace: an auxiliary process alone must never keep a game in
    /// the published status (kept for the task parser).
    apps: BTreeMap<String, (i32, i32)>,
    /// Last time each pid / package was actually confirmed alive. Used only
    /// for bounded pruning; neither map is part of the published output.
    proc_seen: BTreeMap<i32, Instant>,
    app_seen: BTreeMap<String, Instant>,
    /// true once the task manager returned its task list; from then on the
    /// task list, not process death, decides what leaves the recent list.
    recents_seen: bool,
    sys: SysStat,
    last_status: String,
    /// Active game session (Encore-style single pid): the foreground pid
    /// that triggered gameinfo. Set when a gamelist package comes to the
    /// foreground, cleared only when that exact pid dies or the
    /// drop_foreground timeout expires. Auxiliary processes never
    /// extend it.
    session: Option<(String, i32, i32)>,
    /// when the session package last left the foreground (timeout basis)
    session_away_since: Option<Instant>,
    /// session changed since the last gameinfo flush
    session_dirty: bool,
}

static ST: LazyLock<Mutex<St>> = LazyLock::new(|| {
    Mutex::new(St {
        focused: None,
        focus_seq: 0,
        recent: Vec::new(),
        procs: BTreeMap::new(),
        main_pids: BTreeSet::new(),
        pending_close: BTreeMap::new(),
        apps: BTreeMap::new(),
        proc_seen: BTreeMap::new(),
        app_seen: BTreeMap::new(),
        recents_seen: false,
        sys: SysStat::default(),
        last_status: String::new(),
        session: None,
        session_away_since: None,
        session_dirty: true,
    })
});

pub(crate) fn st() -> MutexGuard<'static, St> { ST.lock().unwrap_or_else(|e| e.into_inner()) }

/// Record a live process together with its freshness timestamp.
fn note_proc(s: &mut St, pid: i32, pkg: &str, uid: i32) {
    s.procs.insert(pid, (pkg.to_string(), uid));
    s.proc_seen.insert(pid, Instant::now());
}

/// Record a seen package, evicting the least recently seen entry at the cap.
/// `apps` is only a name cache for the task parcel parser, so dropping the
/// oldest entry is harmless while keeping the table bounded.
fn note_app(s: &mut St, pkg: &str, pid: i32, uid: i32) {
    if !s.apps.contains_key(pkg) && s.apps.len() >= MAX_KNOWN_APPS {
        if let Some(oldest) = s.app_seen.iter().min_by_key(|(_, t)| **t).map(|(k, _)| k.clone()) {
            s.apps.remove(&oldest);
            s.app_seen.remove(&oldest);
        }
    }
    s.apps.insert(pkg.to_string(), (pid, uid));
    s.app_seen.insert(pkg.to_string(), Instant::now());
}

/// The packages of the known app processes (currently alive).
pub(crate) fn known_packages() -> Vec<String> {
    let s = st();
    let mut v: Vec<String> = s.procs.values().map(|(p, _)| p.clone()).collect();
    v.sort();
    v.dedup();
    v
}

/// Every package the daemon has seen as a user app, alive or not. Used to
/// recognise the package names inside a task parcel.
pub(crate) fn known_apps() -> Vec<String> {
    st().apps.keys().cloned().collect()
}

/// Drop recent entries whose processes are all gone.
///
/// This is only the fallback for ROMs without a usable task list. When the
/// task manager works, a cached process may be killed while its task stays in
/// the recents; removing it here would drop background_apps before the user
/// actually clears the task.
pub(crate) fn cleanup_stale() {
    let mut s = st();
    let mut changed = false;

    // Prune pids whose death callback was missed. The focused process and the
    // active game session pid are kept even if AMS has gone quiet, so neither
    // the foreground app nor a backgrounded game session is dropped prematurely.
    let now = Instant::now();
    let focused_pid = s.focused.as_ref().map(|(_, pid, _)| *pid);
    let session_pid = s.session.as_ref().map(|(_, pid, _)| *pid);
    let candidates: Vec<i32> = s.proc_seen.iter()
        .filter(|(pid, seen)| {
            **pid != focused_pid.unwrap_or(0)
                && **pid != session_pid.unwrap_or(0)
                && now.duration_since(**seen) > PROC_TTL
        })
        .map(|(pid, _)| *pid)
        .collect();
    for pid in candidates {
        // Never evict a process that is still alive in /proc: a long-running
        // game whose focus briefly moved to a sibling helper activity would
        // otherwise be purged while still hosting the match.
        if std::path::Path::new(&format!("/proc/{pid}")).exists() {
            s.proc_seen.insert(pid, now);
            continue;
        }
        s.procs.remove(&pid);
        s.main_pids.remove(&pid);
        s.proc_seen.remove(&pid);
        changed = true;
    }

    let live: std::collections::HashSet<String> = s.procs.values().map(|(p, _)| p.clone()).collect();
    let focused = s.focused.as_ref().map(|(p, _, _)| p.clone());
    if !s.recents_seen {
        s.recent.retain(|p| {
            let keep = live.contains(p) || focused.as_ref().is_some_and(|f| f == p);
            if !keep { changed = true; }
            keep
        });
    }
    if let Some(ref f) = focused {
        if !live.contains(f) {
            s.focused = None;
            s.focus_seq = s.focus_seq.wrapping_add(1);
            changed = true;
        }
    }
    drop(s);
    if changed {
        publish("stale");
    }
}

/// Replace the recent list with the task manager list. A package is removed
/// only when its task is gone from the recents, not when its process dies.
///
/// The task-manager reply is only trusted as a full recents snapshot when it
/// actually contains more than the focused app. On Android 16 (and several
/// ROMs) getRecentTasks / getTasks return only the focused task, so blindly
/// replacing `recent` with that reply would drop every background app the
/// moment the user switches focus — instead of waiting until the user clears
/// the task from the recents. An empty or focused-only reply is therefore
/// treated as "no useful recents data" and `recent` is left untouched.
fn apply_recent_to(s: &mut St, list: Vec<String>) -> bool {
    let focused = s.focused.as_ref().map(|(p, _, _)| p.clone());
    let live: std::collections::HashSet<String> = s.procs.values().map(|(p, _)| p.clone()).collect();
    let live_main: std::collections::HashSet<String> = s
        .procs
        .iter()
        .filter(|(pid, _)| s.main_pids.contains(pid))
        .map(|(_, (p, _))| p.clone())
        .collect();
    s.recents_seen = true;
    let prev_recent = s.recent.clone();
    let mut next = s.recent.clone();
    // Only replace `recent` when we have a real multi-task snapshot. A focused-
    // only (or empty) reply is not a full recents list; wiping on it would
    // remove background apps on every focus change.
    if list.len() > 1 {
        next.clear();
        for p in list {
            if next.len() >= MAX_RECENT {
                break;
            }
            if !next.contains(&p) {
                next.push(p);
            }
        }
        // Floating/freeform windows can cause Android's recents snapshot to
        // return only 2 tasks and omit a game running underneath. Keep any
        // previously recent app whose *main* process is still alive (dead or
        // swiped apps have already lost their main pid via onProcessDied).
        for p in &prev_recent {
            if next.len() >= MAX_RECENT {
                break;
            }
            if live_main.contains(p) && !next.contains(p) {
                next.push(p.clone());
            }
        }
    }
    let mut focus_cleared = false;
    if let Some(ref f) = focused {
        if live.contains(f) {
            if let Some(pos) = next.iter().position(|x| x == f) {
                next.remove(pos);
            }
            next.insert(0, f.clone());
        } else {
            focus_cleared = true;
        }
    }
    // The task manager refreshes this list every 2 s. Publishing an unchanged
    // list still deep-clones the whole process table; skip it entirely.
    let changed = next != s.recent || focus_cleared;
    s.recent = next;
    if focus_cleared {
        s.focused = None;
        s.focus_seq = s.focus_seq.wrapping_add(1);
    }
    changed
}

pub(crate) fn set_recent(list: Vec<String>) {
    let mut s = st();
    let changed = apply_recent_to(&mut s, list);
    drop(s);
    if changed {
        publish("recent");
    }
}

/// True for the uid range of the user apps (10000..19999).
pub(crate) fn is_app(uid: i32) -> bool { (10000..20000).contains(&(uid % 100000)) }

/// Package of a known process (from the process table).
pub(crate) fn pkg_of_pid(pid: i32) -> Option<String> {
    st().procs.get(&pid).map(|(p, _)| p.clone())
}

/// Package of the app that is currently in the foreground.
pub(crate) fn focused_pkg() -> Option<String> {
    st().focused.as_ref().map(|(p, _, _)| p.clone())
}

/// A live pid/uid of an app, from the process table. Prefers the active main
/// (UI) process over auxiliary processes (`:service`, wrapper).
pub(crate) fn proc_of_pkg(pkg: &str) -> Option<(i32, i32)> {
    let s = st();
    s.procs
        .iter()
        .find(|(pid, (p, _))| p == pkg && s.main_pids.contains(pid))
        .or_else(|| s.procs.iter().find(|(_, (p, _))| p == pkg))
        .map(|(pid, (_, uid))| (*pid, *uid))
}

/// Screen on/off, as reported by IPowerManager.
pub(crate) fn screen_awake() -> bool {
    st().sys.screen_awake
}

// ---------------- writing ----------------

/// Write a file atomically (tmp file + rename), so a reader never sees a half
/// written file. The tmp name is unique per call: with a fixed name two
/// threads could eat each other's tmp file during the rename.
pub(crate) fn write_atomic(path: &str, data: &str) -> bool {
    static SEQ: AtomicU32 = AtomicU32::new(0);
    let tmp = format!("{path}.{}.tmp", SEQ.fetch_add(1, Ordering::Relaxed));
    let r = fs::write(&tmp, data)
        .and_then(|_| fs::set_permissions(&tmp, fs::Permissions::from_mode(0o666)))
        .and_then(|_| fs::rename(&tmp, path));
    if let Err(e) = r {
        error!("failed to write {path}: {e}");
        let _ = fs::remove_file(&tmp);
        return false;
    }
    true
}

const GAMEINFO_PATH: &str = "/data/adb/.config/AZenith/API/gameinfo";
const APP_API_DIR: &str = "/data/data/zx.azenith/API";
const APP_GAMEINFO_PATH: &str = "/data/data/zx.azenith/API/gameinfo";
const GAMELIST_PATH: &str = "/data/adb/.config/AZenith/gamelist/azenithApplist.json";
/// How long a session package may stay out of the foreground before the
/// drop_foreground timeout clears it (mirrors archdaemon's former limit).
const SESSION_AWAY_TIMEOUT: Duration = Duration::from_secs(30);

fn gameinfo_time_str() -> String {
    let secs = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs() as libc::time_t)
        .unwrap_or(0);
    let mut tm = unsafe { std::mem::zeroed::<libc::tm>() };
    if unsafe { libc::localtime_r(&secs, &mut tm) }.is_null() {
        return "00:00:00".to_string();
    }
    let mut buf = [0u8; 16];
    let fmt = std::ffi::CString::new("%H:%M:%S").unwrap();
    unsafe {
        libc::strftime(buf.as_mut_ptr(), buf.len(), fmt.as_ptr(), &mut tm as *mut libc::tm);
    }
    unsafe { std::ffi::CStr::from_ptr(buf.as_ptr()) }.to_string_lossy().into_owned()
}

/// Write the session pid (or NULL) to gameinfo and notify Binder subscribers.
fn write_gameinfo(session: &Option<(String, i32, i32)>) {
    let line = match session {
        Some((pkg, pid, uid)) => format!("{pkg} {pid} {uid}\nTime: {}\n", gameinfo_time_str()),
        None => format!("NULL 0 0\nTime: {}\n", gameinfo_time_str()),
    };
    let _ = write_atomic(GAMEINFO_PATH, &line);
    if std::path::Path::new(APP_API_DIR).is_dir() {
        let _ = write_atomic(APP_GAMEINFO_PATH, &line);
    }
    crate::binder_ipc::notify_game_info(session);
}

/// Publish a pending session change to gameinfo. Called after the state
/// lock is dropped and before publish(), so archdaemon's checkup —
/// triggered by the system_status write — reads a consistent pair.
fn flush_session_gameinfo() {
    let session = {
        let mut s = st();
        if !s.session_dirty {
            return;
        }
        s.session_dirty = false;
        s.session.clone()
    };
    write_gameinfo(&session);
    match &session {
        Some((pkg, pid, _)) => {
            info!("gameinfo session: {pkg} pid={pid}");
            crate::binder_ipc::on_game_session_started();
            if crate::fps::is_sidepanel_enabled() {
                crate::procs::protect_sidepanel_oom(true);
            }
        }
        None => {
            info!("gameinfo session: NULL");
            crate::procs::protect_sidepanel_oom(false);
            crate::procs::kill_sidepanel_root_procs();
        }
    }
}

/// Package name of the active game session, if any.
pub(crate) fn active_session_pkg() -> Option<String> {
    st().session.as_ref().map(|(pkg, _, _)| pkg.clone())
}

/// Re-assert LMKD protection on `zx.azenith` while a game session is active
/// (ActivityManager may reset `oom_score_adj` on process state transitions).
pub(crate) fn maintain_sidepanel_oom() {
    if active_session_pkg().is_some() && crate::fps::is_sidepanel_enabled() {
        crate::procs::protect_sidepanel_oom(true);
    }
}

/// Whether `pkg` is in the manager's gamelist (mtime-cached keys).
pub(crate) fn is_game_pkg(pkg: &str) -> bool {
    static CACHE: Mutex<Option<(std::time::SystemTime, Vec<String>)>> = Mutex::new(None);
    let mtime = fs::metadata(GAMELIST_PATH).and_then(|m| m.modified()).ok();
    let mut guard = CACHE.lock().unwrap_or_else(|e| e.into_inner());
    let stale = match (&*guard, &mtime) {
        (Some((t, _)), Some(m)) => t != m,
        (None, Some(_)) => true,
        _ => false,
    };
    if stale {
        let pkgs = fs::read_to_string(GAMELIST_PATH)
            .ok()
            .and_then(|raw| serde_json::from_str::<serde_json::Value>(&raw).ok())
            .and_then(|v| v.as_object().map(|o| o.keys().cloned().collect()))
            .unwrap_or_default();
        *guard = Some((mtime.unwrap_or(std::time::SystemTime::UNIX_EPOCH), pkgs));
    }
    guard
        .as_ref()
        .is_some_and(|(_, pkgs)| pkgs.iter().any(|p| p == pkg))
}

/// Drop an expired background session (drop_foreground=true only).
/// With the pref off the session is held until its pid dies — user
/// clearing the task from recents kills that pid and lands here via
/// remove_proc instead.
pub(crate) fn check_session_timeout() {
    let away = {
        let s = st();
        match (&s.session, s.session_away_since) {
            (Some(_), Some(t)) => Some(t.elapsed()),
            _ => None,
        }
    };
    let Some(elapsed) = away else { return };
    if elapsed < SESSION_AWAY_TIMEOUT {
        return;
    }
    if !archconfig::load().drop_foreground {
        return;
    }
    let cleared = {
        let mut s = st();
        let hit = s.session.is_some()
            && s.session_away_since
                .is_some_and(|t| t.elapsed() >= SESSION_AWAY_TIMEOUT);
        if hit {
            s.session = None;
            s.session_away_since = None;
            s.session_dirty = true;
        }
        hit
    };
    if cleared {
        info!("game session timed out (drop_foreground), clearing gameinfo");
        flush_session_gameinfo();
    }
}

/// A consistent snapshot of the state: the focused app, the recent list, the
/// process table and the system state all belong to the same moment. The
/// focused app can still change between taking the snapshot and publishing,
/// so the files are never built from two different moments.
#[derive(Clone)]
struct Snapshot {
    focused: Option<(String, i32, i32)>,
    #[cfg(test)]
    recent: Vec<String>,
    #[cfg(test)]
    procs: BTreeMap<i32, (String, i32)>,
    /// Needed to tell the process that owns the UI from a ":suffix" helper.
    #[cfg(test)]
    main_pids: BTreeSet<i32>,
    /// A main process may have just died while a renderer restart spawns a
    /// new one. Keep publishing the last pid during that short grace only.
    #[cfg(test)]
    pending_close: BTreeMap<String, Instant>,
    #[cfg(test)]
    apps: BTreeMap<String, (i32, i32)>,
    sys: SysStat,
}

impl Snapshot {
    fn take() -> Snapshot {
        let s = st();
        Snapshot {
            focused: s.focused.clone(),
            #[cfg(test)]
            recent: s.recent.clone(),
            #[cfg(test)]
            procs: s.procs.clone(),
            #[cfg(test)]
            main_pids: s.main_pids.clone(),
            #[cfg(test)]
            pending_close: s.pending_close.clone(),
            #[cfg(test)]
            apps: s.apps.clone(),
            sys: s.sys,
        }
    }

    /// False when the focused app changed in the meantime: the status then
    /// belongs to another app and must not be published with this pid.
    fn valid_for(&self, s: &St) -> bool {
        s.focused == self.focused
    }

    fn status(&self, name: &str) -> String {
        let (pkg, pid, uid) = match &self.focused {
            Some((p, pid, uid)) => (p.as_str(), *pid, *uid),
            None => ("none", 0, 0),
        };
        format!(
            "focused_app {pkg} {pid} {uid}\n\
             screen_awake {}\n\
             battery_saver {}\n\
             zen_mode {}\n\
             battery_level {}\n\
             is_charging {}\n\
             app_name {name}\n\
             refresh_rate {}\n",
            self.sys.screen_awake as u8,
            self.sys.battery_saver as u8,
            self.sys.zen_mode,
            self.sys.battery_level,
            self.sys.is_charging as u8,
            self.sys.refresh_rate,
        )
    }

    #[cfg(test)]
    fn background(&self) -> String {
        // Only the apps the user has opened recently, with the pids that are
        // still alive. Every running app is NOT listed here.
        // The focused app is always the first entry of the list.
        let mut order: Vec<&String> = Vec::new();
        if let Some((pkg, _, _)) = &self.focused {
            order.push(pkg);
        }
        for pkg in &self.recent {
            if !order.iter().any(|p| **p == *pkg) {
                order.push(pkg);
            }
        }

        let mut out = String::new();
        for pkg in order {
            if let Some((f, fpid, fuid)) = &self.focused {
                if f == pkg {
                    out.push_str(pkg);
                    out.push(' ');
                    out.push_str(&fpid.to_string());
                    out.push(' ');
                    out.push_str(&fuid.to_string());
                    out.push('\n');
                    continue;
                }
            }
            // A non-focused app is published only while its *main* process is
            // alive. Games keep helper processes (":UnityKillsMe", ":service")
            // after the activity is gone; publishing one of those pids would
            // make archdaemon believe the game is still running and latch the
            // performance profile forever.
            let find_proc = |main_only: bool| {
                self.procs.iter().find(|(pid, (name, _))| {
                    name == pkg && (!main_only || self.main_pids.contains(*pid))
                })
            };

            let entry = if let Some((pid, (_name, uid))) = find_proc(true) {
                Some((*pid, *uid))
            } else if self.pending_close.contains_key(pkg) {
                // The main process just died. Keep the last pid for the
                // renderer-restart grace so a quick restart is not mistaken
                // for the user leaving the game.
                find_proc(false)
                    .map(|(pid, (_name, uid))| (*pid, *uid))
                    .or_else(|| self.apps.get(pkg).copied())
            } else {
                None
            };

            if let Some((pid, uid)) = entry {
                out.push_str(pkg);
                out.push(' ');
                out.push_str(&pid.to_string());
                out.push(' ');
                out.push_str(&uid.to_string());
                out.push('\n');
            }
        }
        out
    }
}

/// Publish system_status. The content is only written when it actually
/// changed, so an idle daemon does not touch the disk.
pub(crate) fn publish(why: &str) {
    let snap = Snapshot::take();
    // The app label is resolved by archdaemon; keep the package name here so
    // sysdaemon never blocks on a synchronous lookup.
    let name = match &snap.focused {
        Some((p, _, _)) => p.as_str(),
        None => "Unknown",
    };

    let mut s = st();
    // The focused app changed while the status was being prepared: publishing
    // now would mix the name of the old app with the pid of the new one. The
    // event of the new app triggers a new publish.
    if !snap.valid_for(&s) {
        debug!("publish skipped ({why}), the focused app changed while the status was prepared");
        return;
    }
    let status = snap.status(&name);
    if status != s.last_status {
        if write_atomic(STATUS_FILE, &status) {
            crate::binder_ipc::notify_system_status(&status);
            s.last_status = status;
            debug!("system_status updated ({why})");
        }
    } else {
        debug!("system_status unchanged ({why})");
    }
}

// ---------------- state updates ----------------

fn push_recent(s: &mut St, pkg: &str) {
    s.recent.retain(|p| p != pkg);
    s.recent.insert(0, pkg.to_string());
    s.recent.truncate(MAX_RECENT);
}

/// True when a foreground callback for `pid` belongs to a process that was
/// already alive before its package's main process died. After the active game
/// process exits, a late callback for the demoted wrapper process must not
/// revive the game session during the close grace.
fn stale_foreground(s: &St, pkg: &str, pid: i32) -> bool {
    let Some(&closed_at) = s.pending_close.get(pkg) else { return false; };
    if s.main_pids.contains(&pid) || !s.procs.contains_key(&pid) {
        return false;
    }
    s.proc_seen.get(&pid).is_some_and(|seen| *seen <= closed_at)
}

fn apply_focused(s: &mut St, pkg: &str, pid: i32, uid: i32, why: &str) -> bool {
    if stale_foreground(s, pkg, pid) {
        debug!(
            "focused app: ignoring stale foreground [{pkg}] pid={pid} ({why}), main process died recently"
        );
        return false;
    }
    let prev = s.focused.as_ref().map(|(p, _, _)| p.clone());
    match prev {
        Some(ref p) if *p == pkg => {
            if let Some(f) = s.focused.as_mut() {
                f.1 = pid;
                f.2 = uid;
            }
        }
        _ => {
            info!(
                "focused app: [{}] -> [{pkg}] ({why})",
                prev.unwrap_or_else(|| "none".to_string())
            );
            s.focused = Some((pkg.to_string(), pid, uid));
        }
    }
    s.focus_seq = s.focus_seq.wrapping_add(1);
    // Only an app the user really opened goes into the "recent" list, a
    // process that starts in the background does not.
    push_recent(s, pkg);
    // The focused app must always be known in the process table, even when
    // its onProcessStarted event was missed.
    note_proc(s, pid, pkg, uid);
    // A package only has one active UI/main process at a time. Multi-process
    // games (e.g. Mobile Legends' wrapper `com.mobile.legends` + game process
    // `com.mobile.legends:UnityKillsMe`) both host activities during launch;
    // keeping both in `main_pids` prevents `pending_close` from firing when
    // the game process exits while the wrapper process lingers.
    demote_other_main_pids(s, pkg, pid);
    // A process that hosts an activity is the app's main process.
    s.main_pids.insert(pid);
    s.pending_close.remove(pkg);
    note_app(s, pkg, pid, uid);
    // Session latch (Encore-style): a gamelist package in the
    // foreground pins its pid as the single active session pid.
    if is_game_pkg(pkg) {
        let sess = (pkg.to_string(), pid, uid);
        if s.session.as_ref() != Some(&sess) {
            s.session = Some(sess);
            s.session_dirty = true;
        }
        s.session_away_since = None;
    } else if let Some((sp, _, _)) = &s.session {
        if sp.as_str() != pkg && s.session_away_since.is_none() {
            s.session_away_since = Some(Instant::now());
        }
    }
    true
}

fn set_focused_checked(pkg: &str, pid: i32, uid: i32, why: &str, expected_seq: Option<u64>) -> bool {
    // A process name with a suffix would be a package that does not exist.
    let pkg = crate::procs::base_pkg(pkg).unwrap_or_else(|| pkg.to_string());
    let applied = {
        let mut s = st();
        if expected_seq.is_some_and(|seq| s.focus_seq != seq) {
            false
        } else {
            apply_focused(&mut s, &pkg, pid, uid, why)
        }
    };
    if !applied {
        return false;
    }
    flush_session_gameinfo();
    publish(why);
    true
}

pub(crate) fn focus_seq() -> u64 {
    st().focus_seq
}

/// A new app came to the foreground.
pub(crate) fn set_focused(pkg: &str, pid: i32, uid: i32, why: &str) {
    let _ = set_focused_checked(pkg, pid, uid, why, None);
}

/// A poll reply captured at `expected_seq`: apply it only if no other focus
/// change happened while the binder call was in flight.
pub(crate) fn set_focused_if_seq(
    pkg: &str,
    pid: i32,
    uid: i32,
    why: &str,
    expected_seq: u64,
) -> bool {
    set_focused_checked(pkg, pid, uid, why, Some(expected_seq))
}

fn demote_other_main_pids(s: &mut St, pkg: &str, keep_pid: i32) {
    let St { procs, main_pids, .. } = s;
    main_pids.retain(|&other_pid| {
        other_pid == keep_pid
            || procs.get(&other_pid).is_none_or(|(other_pkg, _)| other_pkg != pkg)
    });
}

/// A process was started.
pub(crate) fn add_proc(pid: i32, pkg: &str, uid: i32, main: bool) {
    let Some(pkg) = crate::procs::base_pkg(pkg) else { return };
    {
        let mut s = st();
        let e = s.procs.entry(pid).or_insert_with(|| (pkg.clone(), uid));
        if e.0 != pkg || e.1 != uid { *e = (pkg.clone(), uid); }
        s.proc_seen.entry(pid).or_insert_with(Instant::now);
        note_app(&mut s, &pkg, pid, uid);
        if main {
            // A package only has one main process at a time; drop any stale or
            // misclassified main_pids entry for the same package.
            let St { procs, main_pids, .. } = &mut *s;
            main_pids.retain(|&other_pid| {
                other_pid == pid
                    || procs.get(&other_pid).is_none_or(|(other_pkg, _)| other_pkg != &pkg)
            });
            main_pids.insert(pid);
            // A new main process means the app restarted: cancel the close.
            s.pending_close.remove(&pkg);
        } else {
            s.main_pids.remove(&pid);
        }
    }
    publish("process started");
}

/// Read `/proc/{pid}/oom_score_adj`. Returns `None` if unreadable.
fn read_oom_score_adj(pid: i32) -> Option<i32> {
    fs::read_to_string(format!("/proc/{pid}/oom_score_adj"))
        .ok()
        .and_then(|s| s.trim().parse::<i32>().ok())
}

/// Fail over a cleared game session to a surviving live main process only when:
/// 1. Focus has not moved to another app (still `None` or still `spkg`), and
/// 2. The candidate sibling is an active (non-cached) main process (`oom_score_adj <= 250`).
///
/// This preserves an active game match when a short-lived helper activity exits
/// while preventing multi-process games (e.g. Mobile Legends' wrapper process
/// lingering at `oom_score_adj=900+` after `:UnityKillsMe` exits) from
/// resurrecting a stale session.
fn maybe_failover_session<F, G>(s: &mut St, spkg: &str, is_main_fn: F, oom_adj_fn: G)
where
    F: Fn(i32, &str) -> bool,
    G: Fn(i32) -> Option<i32>,
{
    if s.session.is_some() {
        return;
    }
    let still_in_game = match &s.focused {
        None => true,
        Some((fpkg, _, _)) => fpkg == spkg,
    };
    if !still_in_game {
        return;
    }
    let live_main = s
        .procs
        .iter()
        .find(|(p, (name, _))| {
            let pid = **p;
            name == spkg
                && is_main_fn(pid, spkg)
                && oom_adj_fn(pid).is_some_and(|adj| adj <= 250)
        })
        .map(|(p, (_, u))| (*p, *u));
    if let Some((alt_pid, alt_uid)) = live_main {
        s.main_pids.insert(alt_pid);
        s.pending_close.remove(spkg);
        s.session = Some((spkg.to_string(), alt_pid, alt_uid));
        s.session_away_since = None;
        s.session_dirty = true;
        if s.focused.is_none() {
            s.focused = Some((spkg.to_string(), alt_pid, alt_uid));
            s.focus_seq = s.focus_seq.wrapping_add(1);
        }
    }
}

/// A process died. When it was the focused one, the focus moves to another
/// live process of the same app, or it is cleared when the app is gone.
///
/// A dead main process schedules the app close after `MAIN_DEATH_GRACE`. An
/// auxiliary process (`:push`, `:service`) dying never closes the app: the user
/// can still be inside it.
pub(crate) fn remove_proc(pid: i32, why: &str) {
    let log = {
        let mut s = st();
        let had_session_pkg = match &s.session {
            Some((spkg, spid, _)) if *spid == pid => Some(spkg.clone()),
            _ => None,
        };
        let (pkg, was_main, should_publish) = remove_proc_from(&mut s, pid, Instant::now());
        if let Some(spkg) = had_session_pkg {
            maybe_failover_session(&mut s, &spkg, crate::procs::is_main_process, read_oom_score_adj);
        }
        if !should_publish {
            drop(s);
            flush_session_gameinfo();
            return;
        }
        pkg.map(|pkg| (pkg, was_main))
    };
    flush_session_gameinfo();
    if let Some((pkg, was_main)) = log {
        info!("process died pid={pid} pkg={pkg} main={was_main}");
    }
    publish(why);
}

/// Remove `pid` from `s`. Returns (package, was it the main process, publish).
fn remove_proc_from(s: &mut St, pid: i32, now: Instant) -> (Option<String>, bool, bool) {
    let removed = s.procs.remove(&pid).map(|(p, _)| p);
    s.proc_seen.remove(&pid);
    let was_main = s.main_pids.remove(&pid);
    // Session end is pid-exact for auxiliary siblings (Encore semantics),
    // but if another live main process of the same package exists, fail over
    // to it instead of falsely ending an active game session.
    if let Some((spkg, spid, _)) = s.session.clone()
        && spid == pid
    {
        let alt_main = s
            .procs
            .iter()
            .find(|(p, (name, _))| name == &spkg && s.main_pids.contains(p))
            .map(|(p, (_, u))| (*p, *u));
        match alt_main {
            Some((alt_pid, alt_uid)) => {
                s.session = Some((spkg, alt_pid, alt_uid));
                s.session_away_since = None;
                s.session_dirty = true;
            }
            None => {
                s.session = None;
                s.session_away_since = None;
                s.session_dirty = true;
            }
        }
    }
    if let Some(ref pkg) = removed {
        // The UI process is gone. Auxiliary processes may keep running, but an
        // app without its main process has no window left, so close it after a
        // grace that a restart can cancel.
        let main_alive = s
            .procs
            .iter()
            .any(|(p, (name, _))| name == pkg && s.main_pids.contains(p));
        if was_main && !main_alive {
            s.pending_close.insert(pkg.clone(), now);
        }
        // When it was the last process of the app, remove it from
        // background_apps immediately instead of waiting for the user to clear
        // the task from the recents: Android kills cached processes while their
        // task is still in recents, but a destroyed app should not linger in
        // background_apps.
        if !s.procs.values().any(|(p, _)| p == pkg) {
            s.recent.retain(|x| x != pkg);
            s.apps.remove(pkg);
            s.app_seen.remove(pkg);
            s.pending_close.remove(pkg);
        }
    }
    let existed = removed.is_some();
    let mut cleared = false;
    if let Some((pkg, fpid, _)) = s.focused.clone()
        && fpid == pid
    {
        let alt = s
            .procs
            .iter()
            .find(|(_, (p, _))| *p == pkg)
            .map(|(p, (_, u))| (*p, *u));
        match alt {
            Some((np, nu)) => {
                s.focused = Some((pkg, np, nu));
                s.focus_seq = s.focus_seq.wrapping_add(1);
            }
            None => {
                info!("focused app [{pkg}] is gone");
                s.focused = None;
                s.focus_seq = s.focus_seq.wrapping_add(1);
                cleared = true;
            }
        }
    }
    let should_publish = existed || cleared;
    (removed, was_main, should_publish)
}

/// Remove apps whose main process has been gone for `MAIN_DEATH_GRACE`.
///
/// Only `recent` is touched; `apps` keeps the last pid so the task parser can
/// still recognise the package. Returns true when the recent list changed.
fn close_main_dead_apps(s: &mut St, now: Instant) -> bool {
    let mut closed = false;
    let pkgs: Vec<String> = s.pending_close.keys().cloned().collect();
    for pkg in pkgs {
        let Some(at) = s.pending_close.get(&pkg).copied() else { continue };
        if now.duration_since(at) < MAIN_DEATH_GRACE {
            continue;
        }
        let main_alive = s
            .procs
            .iter()
            .any(|(p, (name, _))| name == &pkg && s.main_pids.contains(p));
        s.pending_close.remove(&pkg);
        if main_alive {
            continue;
        }
        if s.recent.iter().any(|p| p == &pkg) {
            s.recent.retain(|p| p != &pkg);
            closed = true;
        }
    }
    closed
}

/// Apply the pending main-process-death closes. Runs on the recents tick.
pub(crate) fn process_pending_closes() {
    let changed = {
        let mut s = st();
        close_main_dead_apps(&mut s, Instant::now())
    };
    if changed {
        publish("main process died");
    }
}

/// Update one of the system status values, republish if something changed.
pub(crate) fn sys_update(why: &str, f: impl FnOnce(&mut SysStat)) {
    let changed = {
        let mut s = st();
        let before = s.sys;
        f(&mut s.sys);
        before != s.sys
    };
    if !changed { return; }
    publish(why);
}

static PREV: OnceLock<Option<(String, i32, i32)>> = OnceLock::new();
static PREV_REFRESH: OnceLock<i32> = OnceLock::new();

/// Remember the focused app, the recent list and the refresh rates of the
/// previous run. Must be called before the first publish, otherwise the files
/// are already overwritten.
pub(crate) fn capture_previous() {
    let _ = PREV.set(previous_focus());
    let _ = PREV_REFRESH.set(previous_refresh());
}

/// refresh_rate of the previous run, -1 if unknown.
pub(crate) fn previous_refresh() -> i32 {
    let mut cur = -1;
    let Ok(text) = fs::read_to_string(STATUS_FILE) else { return cur };
    for line in text.lines() {
        let mut it = line.split_whitespace();
        match (it.next(), it.next()) {
            (Some("refresh_rate"), Some(v)) => cur = v.parse().unwrap_or(-1),
            _ => {}
        }
    }
    cur
}

/// Focused app of the previous run (written by an earlier instance of this
/// daemon), so a restart keeps the app that is really on screen.
fn previous_focus() -> Option<(String, i32, i32)> {
    let text = fs::read_to_string(STATUS_FILE).ok()?;
    let line = text.lines().find(|l| l.starts_with("focused_app "))?;
    let mut it = line.split_whitespace();
    it.next()?; // "focused_app"
    let pkg = it.next()?.to_string();
    let pid: i32 = it.next()?.parse().ok()?;
    let uid: i32 = it.next()?.parse().ok()?;
    if pkg == "none" || pkg == "unknown" || pid <= 0 { return None; }
    Some((pkg, pid, uid))
}

/// Initial state: the running app processes and the app that is on screen.
pub(crate) fn seed() {
    let apps = crate::procs::scan_apps();
    {
        let mut s = st();
        for a in &apps {
            note_proc(&mut s, a.pid, &a.pkg, a.uid);
            note_app(&mut s, &a.pkg, a.pid, a.uid);
            if a.main {
                s.main_pids.insert(a.pid);
            }
        }

        // The "recently used" list starts empty on purpose: it is filled by the
        // apps the user really opens (the foreground events). It is NOT restored
        // from the old background_apps file, because that file only says which
        // apps were alive - restoring it would turn the list into "everything
        // that runs" again.

        let mut running: Vec<&crate::procs::AppProc> = apps.iter().collect();
        running.sort_by_key(|a| (std::cmp::Reverse(a.adj), a.pid));

        if s.focused.is_none() {
            match PREV.get().cloned().flatten() {
                // The very same process is still alive -> it is still the app the
                // user was looking at (or at least a sane starting point).
                Some((pkg, pid, uid)) if s.procs.contains_key(&pid) => {
                    info!("initial state: [{pkg}] is still in the foreground (pid {pid}, previous run)");
                    s.focused = Some((pkg.clone(), pid, uid));
                    s.focus_seq = s.focus_seq.wrapping_add(1);
                    push_recent(&mut s, &pkg);
                }
                _ => {
                    // oom_score_adj == 0 is the "top app" slot, but foreground
                    // services use it as well -> only trust an unambiguous result.
                    let top: Vec<&crate::procs::AppProc> = running.iter().copied().filter(|a| a.adj == 0).collect();
                    if top.len() == 1 {
                        let a = top[0];
                        info!("initial state: [{}] is in the foreground (pid {}, oom_score_adj 0)", a.pkg, a.pid);
                        s.focused = Some((a.pkg.clone(), a.pid, a.uid));
                        s.focus_seq = s.focus_seq.wrapping_add(1);
                        push_recent(&mut s, &a.pkg);
                    } else {
                        debug!("initial state: no unambiguous foreground app ({} candidates), waiting for AMS", top.len());
                    }
                }
            }
        }
        if let Some((p, pid, uid)) = s.focused.clone() {
            if is_game_pkg(&p) {
                s.session = Some((p, pid, uid));
            }
        }
        s.session_dirty = true;
        info!("process table seeded with {} app processes", apps.len());
    }
    // Legacy outputs from before the system_status rename: no reader
    // remains for either file, delete them so they cannot be mistaken
    // for current state.
    let _ = fs::remove_file("/data/adb/.config/AZenith/app_status");
    let _ = fs::remove_file("/data/adb/.config/AZenith/background_apps");
    flush_session_gameinfo();
    publish("startup");
}

#[cfg(test)]
mod tests {
    use super::*;

    fn st(focused: Option<&str>, recent: &[&str], procs: &[(i32, &str)]) -> St {
        St {
            focused: focused.map(|p| {
                if p == "com.b" {
                    (p.to_string(), 2, 10002)
                } else {
                    (p.to_string(), 1, 10001)
                }
            }),
            focus_seq: 0,
            recent: recent.iter().map(|p| p.to_string()).collect(),
            procs: procs
                .iter()
                .map(|(pid, pkg)| (*pid, (pkg.to_string(), 10000 + pid)))
                .collect(),
            // Tests treat every process as a main process unless they say
            // otherwise (an auxiliary one is removed from main_pids by hand).
            main_pids: procs.iter().map(|(pid, _)| *pid).collect(),
            pending_close: BTreeMap::new(),
            apps: procs
                .iter()
                .map(|(pid, pkg)| (pkg.to_string(), (*pid, 10000 + pid)))
                .collect(),
            proc_seen: procs.iter().map(|(pid, _)| (*pid, Instant::now())).collect(),
            app_seen: procs
                .iter()
                .map(|(_pid, pkg)| (pkg.to_string(), Instant::now()))
                .collect(),
            recents_seen: false,
            sys: SysStat::default(),
            last_status: String::new(),
            session: None,
            session_away_since: None,
            session_dirty: false,
        }
    }

    fn snapshot_of(s: St) -> Snapshot {
        Snapshot {
            focused: s.focused,
            recent: s.recent,
            procs: s.procs,
            main_pids: s.main_pids,
            pending_close: s.pending_close,
            apps: s.apps,
            sys: s.sys,
        }
    }

    fn snap(focused: Option<&str>, recent: &[&str], procs: &[(i32, &str)]) -> Snapshot {
        snapshot_of(st(focused, recent, procs))
    }

    #[test]
    fn only_the_recent_apps_are_listed() {
        let s = snap(
            Some("com.a"),
            &["com.a", "com.b"],
            &[(1, "com.a"), (2, "com.b"), (3, "com.c")],
        );
        // com.c is running but was never opened -> it is not a background app.
        assert_eq!(s.background(), "com.a 1 10001\ncom.b 2 10002\n");
    }

    #[test]
    fn the_focused_app_comes_first() {
        let s = snap(Some("com.b"), &["com.a", "com.b"], &[(1, "com.a"), (2, "com.b")]);
        // The focused app uses its own pid/uid (from focused state), not the
        // first process found in the map.
        assert_eq!(s.background(), "com.b 2 10002\ncom.a 1 10001\n");
    }

    #[test]
    fn an_app_that_was_never_seen_is_not_listed() {
        let s = snap(Some("com.a"), &["com.a", "com.b"], &[(1, "com.a")]);
        assert_eq!(s.background(), "com.a 1 10001\n");
    }

    #[test]
    fn a_task_without_a_live_process_is_not_listed() {
        let mut state = st(Some("com.a"), &["com.a", "com.b"], &[(1, "com.a")]);
        // com.b was seen before but nothing of it is alive any more. Its last
        // pid must not be published: archdaemon would treat it as a live game.
        state.apps.insert("com.b".to_string(), (2, 10002));
        assert_eq!(snapshot_of(state).background(), "com.a 1 10001\n");
    }

    #[test]
    fn an_auxiliary_process_does_not_keep_a_dead_main_app_listed() {
        let mut state = st(None, &["com.a"], &[(2, "com.a")]);
        // pid 2 is ":UnityKillsMe"; the main process that owned pid 1 is gone.
        state.main_pids.remove(&2);
        state.apps.insert("com.a".to_string(), (1, 10001));
        assert_eq!(snapshot_of(state).background(), "");
    }

    #[test]
    fn a_live_main_process_is_preferred_over_an_auxiliary_pid() {
        let mut state = st(None, &["com.a"], &[(1, "com.a"), (2, "com.a")]);
        // pid 1 is a helper, pid 2 owns the activity.
        state.main_pids.remove(&1);
        assert_eq!(snapshot_of(state).background(), "com.a 2 10002\n");
    }

    #[test]
    fn the_last_pid_is_kept_during_a_main_process_restart_grace() {
        let mut state = st(None, &["com.a"], &[(2, "com.a")]);
        state.main_pids.remove(&2);
        state.apps.insert("com.a".to_string(), (1, 10001));
        state.pending_close.insert("com.a".to_string(), Instant::now());
        assert_eq!(snapshot_of(state).background(), "com.a 2 10002\n");
    }

    #[test]
    fn the_name_and_the_pid_belong_to_the_same_app() {
        let s = snap(Some("com.a"), &["com.a"], &[(1, "com.a")]);
        let status = s.status("App A");
        assert!(status.starts_with("focused_app com.a 1 10001\n"));
        assert!(status.contains("app_name App A\n"));
    }

    #[test]
    fn a_changed_focus_invalidates_the_snapshot() {
        let s = st(Some("com.a"), &["com.a"], &[(1, "com.a")]);
        let snap = Snapshot {
            focused: s.focused.clone(),
            recent: s.recent.clone(),
            procs: s.procs.clone(),
            main_pids: s.main_pids.clone(),
            pending_close: s.pending_close.clone(),
            apps: s.apps.clone(),
            sys: s.sys,
        };
        assert!(snap.valid_for(&s));

        // The user switched to another app while the status was being
        // prepared: the snapshot must not be published any more.
        let mut other = st(Some("com.b"), &["com.b"], &[(2, "com.b")]);
        other.focused = Some(("com.b".to_string(), 2, 10002));
        assert!(!snap.valid_for(&other));
    }

    #[test]
    fn an_auxiliary_process_death_keeps_the_app() {
        let mut s = st(None, &["com.a"], &[(1, "com.a"), (2, "com.a")]);
        // pid 2 is a ":service" process, only pid 1 is the main process.
        s.main_pids.remove(&2);
        let (pkg, was_main, publish) = remove_proc_from(&mut s, 2, Instant::now());
        assert_eq!(pkg.as_deref(), Some("com.a"));
        assert!(!was_main);
        assert!(publish);
        assert!(s.recent.contains(&"com.a".to_string()));
        assert!(s.pending_close.is_empty());
    }

    #[test]
    fn a_main_process_death_closes_the_app_after_the_grace() {
        let mut s = st(None, &["com.a"], &[(1, "com.a"), (2, "com.a")]);
        s.main_pids.remove(&2);
        let t0 = Instant::now();
        let (_, was_main, _) = remove_proc_from(&mut s, 1, t0);
        assert!(was_main);
        // The auxiliary process is still alive: the app stays for now...
        assert!(s.recent.contains(&"com.a".to_string()));
        assert!(s.pending_close.contains_key("com.a"));
        assert!(!close_main_dead_apps(&mut s, t0 + MAIN_DEATH_GRACE / 2));
        assert!(s.recent.contains(&"com.a".to_string()));
        // ...and is closed once the grace has passed.
        assert!(close_main_dead_apps(
            &mut s,
            t0 + MAIN_DEATH_GRACE + Duration::from_millis(1)
        ));
        assert!(!s.recent.contains(&"com.a".to_string()));
    }

    #[test]
    fn a_restarted_main_process_cancels_the_close() {
        let mut s = st(None, &["com.a"], &[(1, "com.a"), (2, "com.a")]);
        s.main_pids.remove(&2);
        let t0 = Instant::now();
        remove_proc_from(&mut s, 1, t0);
        // A new main process started before the grace expired.
        s.procs.insert(3, ("com.a".to_string(), 10003));
        s.main_pids.insert(3);
        s.pending_close.remove("com.a");
        assert!(!close_main_dead_apps(
            &mut s,
            t0 + MAIN_DEATH_GRACE + Duration::from_millis(1)
        ));
        assert!(s.recent.contains(&"com.a".to_string()));
    }

    #[test]
    fn a_last_process_death_removes_the_app_immediately() {
        let mut s = st(None, &["com.a"], &[(1, "com.a")]);
        let (_, was_main, _) = remove_proc_from(&mut s, 1, Instant::now());
        assert!(was_main);
        assert!(!s.recent.contains(&"com.a".to_string()));
        assert!(s.pending_close.is_empty());
    }

    #[test]
    fn switching_foreground_process_within_same_package_demotes_previous_main() {
        // Multi-process game: wrapper pid 1 launches first, then game process
        // pid 2 (e.g. :UnityKillsMe) takes foreground.
        let mut s = st(None, &["com.game"], &[(1, "com.game"), (2, "com.game")]);
        demote_other_main_pids(&mut s, "com.game", 2);
        s.main_pids.insert(2);
        assert!(!s.main_pids.contains(&1));
        assert!(s.main_pids.contains(&2));

        // When pid 2 exits while wrapper pid 1 lingers, close must trigger
        // after MAIN_DEATH_GRACE instead of latching forever.
        let t0 = Instant::now();
        let (_, was_main, _) = remove_proc_from(&mut s, 2, t0);
        assert!(was_main);
        assert!(s.pending_close.contains_key("com.game"));
        assert!(close_main_dead_apps(
            &mut s,
            t0 + MAIN_DEATH_GRACE + Duration::from_millis(1)
        ));
        assert!(!s.recent.contains(&"com.game".to_string()));
    }

    #[test]
    fn session_pid_death_clears_despite_sibling_alive() {
        let mut s = st(None, &["com.game"], &[(1, "com.game"), (2, "com.game")]);
        s.main_pids.remove(&1);
        s.session = Some(("com.game".to_string(), 2, 10002));
        remove_proc_from(&mut s, 2, Instant::now());
        assert!(s.session.is_none());
        assert!(s.procs.contains_key(&1));
    }

    #[test]
    fn session_pid_death_fails_over_to_live_main_sibling() {
        let mut s = st(None, &["com.game"], &[(1, "com.game"), (2, "com.game")]);
        s.session = Some(("com.game".to_string(), 2, 10002));
        remove_proc_from(&mut s, 2, Instant::now());
        assert_eq!(s.session, Some(("com.game".to_string(), 1, 10001)));
    }

    #[test]
    fn sibling_death_keeps_session() {
        let mut s = st(None, &["com.game"], &[(1, "com.game"), (2, "com.game")]);
        s.main_pids.remove(&1);
        s.session = Some(("com.game".to_string(), 2, 10002));
        remove_proc_from(&mut s, 1, Instant::now());
        assert_eq!(s.session, Some(("com.game".to_string(), 2, 10002)));
    }

    #[test]
    fn partial_recents_preserves_running_main_app_but_drops_dead_ones() {
        // User opens a floating window ("com.float") over a running game ("com.game")
        // while an old app ("com.dead") no longer has a live main process.
        let mut s = st(
            Some("com.float"),
            &["com.float", "com.game", "com.launcher", "com.dead"],
            &[(1, "com.float"), (2, "com.game"), (3, "com.launcher")],
        );
        // Android's recents reply only lists 2 tasks (omitting com.game and com.dead).
        apply_recent_to(
            &mut s,
            vec!["com.float".to_string(), "com.launcher".to_string()],
        );
        assert!(s.recent.contains(&"com.game".to_string()));
        assert!(!s.recent.contains(&"com.dead".to_string()));
    }

    #[test]
    fn partial_recents_does_not_preserve_auxiliary_only_app() {
        let mut s = st(
            Some("com.float"),
            &["com.float", "com.game", "com.launcher"],
            &[(1, "com.float"), (2, "com.game"), (3, "com.launcher")],
        );
        // Only an auxiliary process remains for com.game (main pid already died).
        s.main_pids.remove(&2);
        apply_recent_to(
            &mut s,
            vec!["com.float".to_string(), "com.launcher".to_string()],
        );
        assert!(!s.recent.contains(&"com.game".to_string()));
    }

    #[test]
    fn stale_foreground_does_not_resurrect_game_after_main_death() {
        let mut s = st(None, &["com.game"], &[(1, "com.game"), (2, "com.game")]);
        // pid 1 was demoted when pid 2 took over as the game's main process.
        s.main_pids.remove(&1);
        s.session = Some(("com.game".to_string(), 2, 10002));
        let closed_at = Instant::now();
        s.proc_seen.insert(1, closed_at - Duration::from_secs(5));
        let (_, was_main, _) = remove_proc_from(&mut s, 2, closed_at);
        assert!(was_main);
        assert!(s.pending_close.contains_key("com.game"));
        assert!(s.session.is_none());

        let seq = s.focus_seq;
        assert!(!apply_focused(&mut s, "com.game", 1, 10001, "foreground"));
        assert!(s.focused.is_none());
        assert!(s.session.is_none());
        assert_eq!(s.focus_seq, seq);
    }

    #[test]
    fn new_process_started_after_main_death_is_not_stale() {
        let mut s = st(None, &["com.game"], &[(1, "com.game"), (2, "com.game")]);
        s.main_pids.remove(&1);
        let closed_at = Instant::now();
        remove_proc_from(&mut s, 2, closed_at);
        s.procs.insert(3, ("com.game".to_string(), 10003));
        s.proc_seen.insert(3, closed_at + Duration::from_millis(10));
        assert!(!stale_foreground(&s, "com.game", 3));
        assert!(apply_focused(&mut s, "com.game", 3, 10003, "foreground"));
        assert!(s.main_pids.contains(&3));
        assert_eq!(s.focused, Some(("com.game".to_string(), 3, 10003)));
    }

    #[test]
    fn focus_changes_advance_the_sequence() {
        let mut s = st(Some("com.a"), &["com.a"], &[(1, "com.a")]);
        let seq = s.focus_seq;
        assert!(apply_focused(&mut s, "com.b", 2, 10002, "foreground"));
        assert_eq!(s.focus_seq, seq.wrapping_add(1));
        let seq = s.focus_seq;
        remove_proc_from(&mut s, 2, Instant::now());
        assert_eq!(s.focus_seq, seq.wrapping_add(1));
    }

    #[test]
    fn multiprocess_game_exit_does_not_failover_to_cached_wrapper() {
        // Case 1: focus already moved to launcher when :UnityKillsMe dies.
        let mut s = st(
            Some("com.android.launcher"),
            &["com.android.launcher", "com.mobile.legends"],
            &[(10, "com.android.launcher"), (6758, "com.mobile.legends"), (7577, "com.mobile.legends")],
        );
        s.main_pids.remove(&6758);
        s.session = Some(("com.mobile.legends".to_string(), 7577, 10352));
        remove_proc_from(&mut s, 7577, Instant::now());
        maybe_failover_session(&mut s, "com.mobile.legends", |_, _| true, |_| Some(0));
        assert!(s.session.is_none(), "must not failover when focus is on another app");

        // Case 2: focus is None, but surviving wrapper is cached (oom_score_adj=920).
        let mut s = st(
            None,
            &["com.mobile.legends"],
            &[(6758, "com.mobile.legends"), (7577, "com.mobile.legends")],
        );
        s.main_pids.remove(&6758);
        s.session = Some(("com.mobile.legends".to_string(), 7577, 10352));
        remove_proc_from(&mut s, 7577, Instant::now());
        maybe_failover_session(&mut s, "com.mobile.legends", |_, _| true, |_| Some(920));
        assert!(s.session.is_none(), "must not failover to cached background wrapper");

        // Case 3: helper activity exits while real main process is active (oom_score_adj=0).
        let mut s = st(
            None,
            &["com.dts.freefiremax"],
            &[(100, "com.dts.freefiremax"), (101, "com.dts.freefiremax")],
        );
        s.session = Some(("com.dts.freefiremax".to_string(), 101, 10300));
        remove_proc_from(&mut s, 101, Instant::now());
        maybe_failover_session(&mut s, "com.dts.freefiremax", |p, _| p == 100, |_| Some(0));
        assert_eq!(s.session, Some(("com.dts.freefiremax".to_string(), 100, 10100)));
    }
}
