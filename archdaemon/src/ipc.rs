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

//! IPC / inotify watchers.
//! Uses raw inotify syscalls via libc (same as the C implementation).

use crate::android_ffi::{
    inotify_add_watch, inotify_init1, IN_CLOEXEC, IN_CREATE, IN_CLOSE_WRITE, IN_MOVED_TO,
    IN_MODIFY, IN_DELETE, IN_DELETE_SELF, IN_IGNORED,
};
use crate::core::{
    DaemonContext, ProfileMode, PROFILE_MODE, DAEMON_MODES,
};
use crate::log_info;
use crate::monitor::{read_system_status, reload_gamelist_cache};
use crate::profile::apply_balanced_profile;
use crate::bypass::BYPASS_CMD_PATH;
use crate::recorder::{Recorder, RECORD_CMD_PATH};
use crate::screenrec::SCREENREC_CMD_PATH;
use crate::sysprop::set;
use crate::fileops;

use nix::poll::{poll, PollFlags, PollFd, PollTimeout};
use std::os::fd::BorrowedFd;
use std::sync::atomic::{AtomicI32, AtomicU64, Ordering};
use std::time::{SystemTime, UNIX_EPOCH};

// inotify_event structure from <sys/inotify.h>
#[repr(C)]
struct InotifyEvent {
    wd: i32,
    mask: u32,
    cookie: u32,
    len: u32,
    // name follows (variable length)
}

// C uses `char buf[4096] __attribute__((aligned(__alignof__(struct inotify_event))))`.
// Plain [u8; 4096] plus `&*event_ptr` at offsets like 33 (after a tmp-file event)
// is UB on strict-alignment targets and can corrupt len/mask on ARM64.
#[repr(C, align(8))]
struct AlignedBuf([u8; 4096]);

// Deviation from C (deliberate): the C watch set covers the whole
// `/data/adb/.config/AZenith/API/` directory, which is wrong for us —
// sysdaemon republishes `API/current_fps` every 1s (tmp CREATE + MODIFY +
// MOVED_TO), so the daemon would wake every iteration for file events it
// never reads. `current_fps`/`gameinfo` don't matter to the daemon at all.
//
// Fix: watch only the two files the daemon actually reads, as file watches:
//   - `current_profile` (written in-place by the daemon itself)
//   - `current_modes`   (rewritten atomically by sysdaemon / the app)
// File watches report the inode that was watched, so an atomic rename
// (write tmp + rename) replaces the watched inode: the old watch gets
// DELETE_SELF + IGNORED. We re-add the watch on IN_IGNORED and immediately
// re-process the new content (same behavior as a name event).
//
// The watch descriptors are needed in the read loop, so they live here.
static API_WATCH_FD: AtomicI32 = AtomicI32::new(-1);
static WD_API_PROFILE: AtomicI32 = AtomicI32::new(-1);
static WD_API_MODES: AtomicI32 = AtomicI32::new(-1);
static WD_API_STATUS: AtomicI32 = AtomicI32::new(-1);
static WD_API_GAMEINFO: AtomicI32 = AtomicI32::new(-1);
static WD_REC_CMD: AtomicI32 = AtomicI32::new(-1);
static WD_SCREENREC_CMD: AtomicI32 = AtomicI32::new(-1);
static WD_BYPASS_CMD: AtomicI32 = AtomicI32::new(-1);

/// A single atomic applist rewrite produces several inotify events (CREATE +
/// MODIFY + CLOSE_WRITE + MOVED_TO). One full JSON parse is enough; the
/// debounce also covers a rapid burst of rewrites from the app.
static LAST_APPLIST_RELOAD_MS: AtomicU64 = AtomicU64::new(0);
const APPLIST_RELOAD_DEBOUNCE_MS: u64 = 250;
static LAST_CONFIG_RELOAD_MS: AtomicU64 = AtomicU64::new(0);
const CONFIG_RELOAD_DEBOUNCE_MS: u64 = 100;
/// `record_cmd` only exists after the first overlay tap. Retrying
/// `inotify_add_watch` on every loop iteration is wasted syscalls while it is
/// absent, but a 500 ms backoff still feels immediate when it appears.
static LAST_REC_CMD_RETRY_MS: AtomicU64 = AtomicU64::new(0);
const REC_CMD_RETRY_MS: u64 = 500;

fn now_millis() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0)
}

const API_PROFILE_PATH: &str = "/data/adb/.config/AZenith/API/current_profile";
const API_STATUS_PATH: &str = "/data/adb/.config/AZenith/API/system_status";
const API_GAMEINFO_PATH: &str = "/data/adb/.config/AZenith/API/gameinfo";
const API_MODES_PATH: &str = "/data/adb/.config/AZenith/API/current_modes";
const API_FILE_MASK: u32 = IN_MODIFY | IN_CLOSE_WRITE | IN_DELETE_SELF | IN_IGNORED;

// ---------------------------------------------------------------------------
// setup_inotify_watchers
// ---------------------------------------------------------------------------
pub fn setup_inotify_watchers() -> i32 {
    let fd = unsafe { inotify_init1(IN_CLOEXEC | 0o4000) }; // IN_NONBLOCK = O_NONBLOCK
    if fd < 0 {
        crate::log_error!("inotify", "init failed errno={}", std::io::Error::last_os_error());
        return -1;
    }

    let targets: &[(&str, u32)] = &[
        ("/data/adb/.config/AZenith/", IN_MODIFY | IN_CREATE | IN_MOVED_TO),
        ("/data/adb/.config/AZenith/gamelist/", IN_MODIFY | IN_CLOSE_WRITE | IN_MOVED_TO | IN_CREATE),
        ("/data/adb/modules/AZenith/", IN_MODIFY | IN_CREATE | IN_MOVED_TO | IN_DELETE),
    ];

    for (path, mask) in targets {
        let c_path = std::ffi::CString::new(*path).unwrap();
        let wd = unsafe { inotify_add_watch(fd, c_path.as_ptr(), *mask) };
        if wd < 0 {
            crate::log_warn!("inotify", "watch FAILED path={} wd={} errno={} mask=0x{:x}", path, wd, std::io::Error::last_os_error(), mask);
        } else {
            crate::log_debug!("inotify", "watch ok path={} wd={} mask=0x{:x}", path, wd, mask);
        }
    }

    // File watches for the only files in API/ the daemon reads. The directory
    // watch deliberately omits API/ (current_fps is republished every 1s).
    API_WATCH_FD.store(fd, Ordering::Relaxed);
    let wd_profile = add_file_watch(fd, API_PROFILE_PATH);
    WD_API_PROFILE.store(wd_profile, Ordering::Relaxed);
    let wd_modes = add_file_watch(fd, API_MODES_PATH);
    WD_API_MODES.store(wd_modes, Ordering::Relaxed);
    let wd_status = add_file_watch(fd, API_STATUS_PATH);
    WD_API_STATUS.store(wd_status, Ordering::Relaxed);
    let wd_gameinfo = add_file_watch(fd, API_GAMEINFO_PATH);
    WD_API_GAMEINFO.store(wd_gameinfo, Ordering::Relaxed);
    // Ensure record_cmd exists (empty if absent) so its file watch arms cleanly
    // at startup instead of retrying ENOENT every poll tick.
    if !std::path::Path::new(RECORD_CMD_PATH).exists() {
        let _ = std::fs::OpenOptions::new().create(true).write(true).open(RECORD_CMD_PATH);
    }
    let wd_rec_cmd = add_file_watch(fd, RECORD_CMD_PATH);
    WD_REC_CMD.store(wd_rec_cmd, Ordering::Relaxed);
    if !std::path::Path::new(SCREENREC_CMD_PATH).exists() {
        let _ = std::fs::OpenOptions::new().create(true).write(true).open(SCREENREC_CMD_PATH);
    }
    let wd_screenrec_cmd = add_file_watch(fd, SCREENREC_CMD_PATH);
    WD_SCREENREC_CMD.store(wd_screenrec_cmd, Ordering::Relaxed);
    if !std::path::Path::new(BYPASS_CMD_PATH).exists() {
        let _ = std::fs::OpenOptions::new().create(true).write(true).open(BYPASS_CMD_PATH);
    }
    let wd_bypass_cmd = add_file_watch(fd, BYPASS_CMD_PATH);
    WD_BYPASS_CMD.store(wd_bypass_cmd, Ordering::Relaxed);

    crate::log_info!("inotify", "watchers setup fd={} watches={} api_file_watches profile={} modes={} status={} gameinfo={} rec_cmd={} screenrec_cmd={} bypass_cmd={}", fd, targets.len() + 7, wd_profile, wd_modes, wd_status, wd_gameinfo, wd_rec_cmd, wd_screenrec_cmd, wd_bypass_cmd);
    fd
}

fn add_file_watch(fd: i32, path: &str) -> i32 {
    let c_path = match std::ffi::CString::new(path) {
        Ok(p) => p,
        Err(_) => return -1,
    };
    let wd = unsafe { inotify_add_watch(fd, c_path.as_ptr(), API_FILE_MASK) };
    if wd < 0 {
        // record_cmd may not exist yet (created by the first overlay tap) —
        // retrying quietly; everything else is a real problem.
        if path == RECORD_CMD_PATH || path == SCREENREC_CMD_PATH {
            crate::log_debug!("inotify", "file watch not yet possible path={} wd={} errno={}", path, wd, std::io::Error::last_os_error());
        } else {
            crate::log_warn!("inotify", "file watch FAILED path={} wd={} errno={} mask=0x{:x}",
                path, wd, std::io::Error::last_os_error(), API_FILE_MASK);
        }
    } else {
        crate::log_debug!("inotify", "file watch ok path={} wd={} mask=0x{:x}", path, wd, API_FILE_MASK);
    }
    wd
}

// ---------------------------------------------------------------------------
// process_inotify_events
// ---------------------------------------------------------------------------
pub fn process_inotify_events(
    inotify_fd: i32,
    ctx: &mut DaemonContext,
    rec: &mut Recorder,
    timeout_ms: i32,
) -> bool {
    if inotify_fd < 0 {
        return false;
    }

    // Re-arm API file watches whose inode was replaced (rename-based writes)
    // or missing at setup. No-op when both are live. A watch that appears
    // late (first `record_cmd`) is processed immediately on arming.
    retry_api_file_watches(inotify_fd, ctx, rec);

    let pipe_read = crate::core::BINDER_COMPANION_LOCK_PIPE_READ
        .get()
        .map(|p| p.load(std::sync::atomic::Ordering::Relaxed))
        .unwrap_or(-1);

    let timeout = if timeout_ms < 0 {
        None
    } else {
        Some(PollTimeout::from(timeout_ms as u16))
    };
    crate::log_debug!("inotify", "poll start timeout={:?} inotify_fd={} pipe_fd={}", timeout, inotify_fd, pipe_read);
    let mut pipe_ready = false;
    let inotify_ready = if pipe_read >= 0 {
        let mut fds = [
            unsafe { PollFd::new(BorrowedFd::borrow_raw(inotify_fd), PollFlags::POLLIN) },
            unsafe { PollFd::new(BorrowedFd::borrow_raw(pipe_read), PollFlags::POLLIN) },
        ];
        let poll_result = poll(&mut fds, timeout);
        crate::log_debug!("inotify", "poll returned result={:?}", poll_result);
        match poll_result {
            Ok(n) => {
                if n > 0 {
                    crate::log_debug!("inotify", "poll ready n={} inotify_revents={:?} pipe_revents={:?}",
                        n, fds[0].revents(), fds[1].revents());
                }
            }
            Err(_) => return false,
        }
        pipe_ready = fds[1].revents().map_or(false, |r| r & PollFlags::POLLIN != PollFlags::empty());
        fds[0].revents().map_or(false, |r| r & PollFlags::POLLIN != PollFlags::empty())
    } else {
        let mut fds = [
            unsafe { PollFd::new(BorrowedFd::borrow_raw(inotify_fd), PollFlags::POLLIN) },
        ];
        let poll_result = poll(&mut fds, timeout);
        crate::log_debug!("inotify", "poll returned result={:?}", poll_result);
        match poll_result {
            Ok(n) => {
                if n > 0 {
                    crate::log_debug!("inotify", "poll ready n={} inotify_revents={:?}",
                        n, fds[0].revents());
                }
            }
            Err(_) => return false,
        }
        fds[0].revents().map_or(false, |r| r & PollFlags::POLLIN != PollFlags::empty())
    };

    // Check binder companion lock pipe
    if pipe_ready {
        crate::core::set_binder_companion_died(true);
        return true;
    }

    // Check inotify
    if !inotify_ready {
        return false;
    }

    // Read all pending inotify events
    let mut aligned = AlignedBuf([0u8; 4096]);
    let mut event_count = 0;
    let mut should_exit = false;
    loop {
        let len = unsafe {
            libc::read(inotify_fd, aligned.0.as_mut_ptr() as *mut _, aligned.0.len())
        };
        if len <= 0 {
            break;
        }
        event_count += 1;
        let buf = &aligned.0;
        for_each_inotify_event(buf, len as usize, |wd, name, mask| {
            if process_event(ctx, wd, name, mask, rec) {
                should_exit = true;
            }
        });
    }
    if event_count > 0 {
        crate::log_debug!("inotify", "processed {} batches", event_count);
    }

    should_exit
}

/// Iterate a packed inotify byte batch exactly like the C loop:
/// `for (ptr = buf; ptr < buf+len; ptr += sizeof(ev)+ev->len)` with
/// strcmp-style name handling (stop at the first NUL).
/// Events with `len == 0` are file-watch events (no name) — they are
/// reported too so the API file watches can be routed by `wd`.
fn for_each_inotify_event<F: FnMut(i32, &str, u32)>(buf: &[u8], len: usize, mut f: F) {
    let mut ptr = 0usize;
    while ptr + std::mem::size_of::<InotifyEvent>() <= len {
        // read_unaligned: events after the first are not 4-aligned.
        let event = unsafe {
            std::ptr::read_unaligned(buf[ptr..].as_ptr() as *const InotifyEvent)
        };

        if event.len > 0 {
            let name_start = ptr + std::mem::size_of::<InotifyEvent>();
            let name_end = name_start + event.len as usize;
            if name_end <= len {
                let raw = &buf[name_start..name_end];
                let nul = raw.iter().position(|&b| b == 0).unwrap_or(raw.len());
                let name = std::str::from_utf8(&raw[..nul]).unwrap_or("");
                crate::log_debug!("inotify", "event name={} mask=0x{:x} wd={}", name, event.mask, event.wd);
                f(event.wd, name, event.mask);
            }
        } else {
            crate::log_debug!("inotify", "event name=<file> mask=0x{:x} wd={}", event.mask, event.wd);
            f(event.wd, "", event.mask);
        }

        ptr += std::mem::size_of::<InotifyEvent>() + event.len as usize;
    }
}

/// Re-add the API file watches whose inode was replaced (rename-based
/// writers) or was missing at setup.
fn retry_api_file_watches(inotify_fd: i32, ctx: &mut DaemonContext, rec: &mut Recorder) {
    if WD_API_PROFILE.load(Ordering::Relaxed) < 0 {
        let wd = add_file_watch(inotify_fd, API_PROFILE_PATH);
        WD_API_PROFILE.store(wd, Ordering::Relaxed);
    }
    if WD_API_MODES.load(Ordering::Relaxed) < 0 {
        let wd = add_file_watch(inotify_fd, API_MODES_PATH);
        WD_API_MODES.store(wd, Ordering::Relaxed);
    }
    if WD_API_STATUS.load(Ordering::Relaxed) < 0 {
        let wd = add_file_watch(inotify_fd, API_STATUS_PATH);
        WD_API_STATUS.store(wd, Ordering::Relaxed);
        if wd >= 0 {
            read_system_status(&mut ctx.current_system_cache);
            ctx.need_profile_checkup = true;
        }
    }
    if WD_API_GAMEINFO.load(Ordering::Relaxed) < 0 {
        let wd = add_file_watch(inotify_fd, API_GAMEINFO_PATH);
        WD_API_GAMEINFO.store(wd, Ordering::Relaxed);
        if wd >= 0 {
            ctx.need_profile_checkup = true;
        }
    }
    if WD_REC_CMD.load(Ordering::Relaxed) < 0 {
        let now = now_millis();
        if now.saturating_sub(LAST_REC_CMD_RETRY_MS.load(Ordering::Relaxed)) >= REC_CMD_RETRY_MS {
            LAST_REC_CMD_RETRY_MS.store(now, Ordering::Relaxed);
            let wd = add_file_watch(inotify_fd, RECORD_CMD_PATH);
            WD_REC_CMD.store(wd, Ordering::Relaxed);
            if wd >= 0 {
                // The file was created while we had no watch (e.g. the very first
                // command): process its content now.
                if let Ok(s) = std::fs::read_to_string(RECORD_CMD_PATH) {
                    rec.handle_cmd(ctx, s.trim());
                }
            }
        }
    }
    if WD_SCREENREC_CMD.load(Ordering::Relaxed) < 0 {
        let wd = add_file_watch(inotify_fd, SCREENREC_CMD_PATH);
        WD_SCREENREC_CMD.store(wd, Ordering::Relaxed);
        if wd >= 0 {
            if let Ok(s) = std::fs::read_to_string(SCREENREC_CMD_PATH) {
                crate::screenrec::handle_cmd(s.trim());
            }
        }
    }
}

/// Handle one API file-watch event (no name): re-arm the watch first if the
/// inode was replaced (atomic rename), then read & apply the fresh content so
/// a second rename in the middle of the read cannot be missed.
fn process_api_file_event(ctx: &mut DaemonContext, wd: i32, mask: u32, rec: &mut Recorder) {
    let is_profile = wd == WD_API_PROFILE.load(Ordering::Relaxed);
    let is_modes = wd == WD_API_MODES.load(Ordering::Relaxed);
    let is_status = wd == WD_API_STATUS.load(Ordering::Relaxed);
    let is_gameinfo = wd == WD_API_GAMEINFO.load(Ordering::Relaxed);
    let is_rec_cmd = wd == WD_REC_CMD.load(Ordering::Relaxed);
    let is_screenrec_cmd = wd == WD_SCREENREC_CMD.load(Ordering::Relaxed);
    let is_bypass_cmd = wd == WD_BYPASS_CMD.load(Ordering::Relaxed);

    // Re-add the watch BEFORE reading so any subsequent atomic rename lands on
    // the new watch descriptor rather than slipping between read and re-arm.
    if (mask & (IN_DELETE_SELF | IN_IGNORED)) != 0 {
        let fd = API_WATCH_FD.load(Ordering::Relaxed);
        if fd >= 0 {
            if is_profile {
                let nwd = add_file_watch(fd, API_PROFILE_PATH);
                WD_API_PROFILE.store(nwd, Ordering::Relaxed);
            }
            if is_modes {
                let nwd = add_file_watch(fd, API_MODES_PATH);
                WD_API_MODES.store(nwd, Ordering::Relaxed);
            }
            if is_status {
                let nwd = add_file_watch(fd, API_STATUS_PATH);
                WD_API_STATUS.store(nwd, Ordering::Relaxed);
            }
            if is_gameinfo {
                let nwd = add_file_watch(fd, API_GAMEINFO_PATH);
                WD_API_GAMEINFO.store(nwd, Ordering::Relaxed);
            }
            if is_rec_cmd {
                let nwd = add_file_watch(fd, RECORD_CMD_PATH);
                WD_REC_CMD.store(nwd, Ordering::Relaxed);
            }
            if is_screenrec_cmd {
                let nwd = add_file_watch(fd, SCREENREC_CMD_PATH);
                WD_SCREENREC_CMD.store(nwd, Ordering::Relaxed);
            }
            if is_bypass_cmd {
                let nwd = add_file_watch(fd, BYPASS_CMD_PATH);
                WD_BYPASS_CMD.store(nwd, Ordering::Relaxed);
            }
        }
    }

    if is_profile {
        if let Ok(fp) = std::fs::File::open(PROFILE_MODE) {
            use std::io::BufRead;
            if let Some(line) = std::io::BufReader::new(fp).lines().next() {
                if let Ok(s) = line {
                    let trimmed = s.trim().to_string();
                    let new_mode = ProfileMode::from_i32(trimmed.parse().unwrap_or(0));
                    if new_mode != ctx.profile.cur_mode {
                        ctx.power.manual_screen_off_dropped_perf = false;
                    }
                    ctx.profile.cur_mode = new_mode;
                    crate::binder_ipc::notify_profile_changed(new_mode as i32);
                }
            }
        }
    } else if is_rec_cmd {
        if let Ok(s) = crate::fileops::read_string_result(RECORD_CMD_PATH) {
            rec.handle_cmd(ctx, s.trim());
        }
    } else if is_screenrec_cmd {
        if let Ok(s) = crate::fileops::read_string_result(SCREENREC_CMD_PATH) {
            crate::screenrec::handle_cmd(s.trim());
        }
    } else if is_bypass_cmd {
        if let Ok(s) = crate::fileops::read_string_result(BYPASS_CMD_PATH) {
            match s.trim() {
                "1" | "true" => crate::bypass::set_session_bypass_override(ctx, Some(true)),
                "0" | "false" => crate::bypass::set_session_bypass_override(ctx, Some(false)),
                "clear" | "-1" => crate::bypass::set_session_bypass_override(ctx, None),
                _ => {}
            }
        }
    } else if is_status {
        read_system_status(&mut ctx.current_system_cache);
        ctx.need_profile_checkup = true;
    } else if is_gameinfo {
        ctx.need_profile_checkup = true;
    } else if is_modes {
        if let Ok(fp) = std::fs::File::open(DAEMON_MODES) {
            use std::io::BufRead;
            if let Some(line) = std::io::BufReader::new(fp).lines().next() {
                if let Ok(s) = line {
                    let ai_state = s.trim().to_string();
                    if let Ok(mode) = ai_state.parse::<i32>() {
                        crate::binder_ipc::notify_auto_mode_changed(mode);
                    }
                    if let Some(b) = archconfig::parse_bool_flexible(&ai_state) {
                        if ctx.config.auto_mode != b {
                            ctx.config.auto_mode = b;
                            let _ = archconfig::update(|c| c.auto_mode = b);
                        }
                    }
                    if ctx.is_initialize_complete && ctx.prev_ai_state_str() != ai_state {
                        log_info!("inotify", "dynamic profile toggled action=reapply_balanced");
                        ctx.power.manual_screen_off_dropped_perf = false;
                        ctx.profile.cur_mode = ProfileMode::PerfCommon;
                        apply_balanced_profile(ctx);
                        let bytes = ai_state.as_bytes();
                        let n = bytes.len().min(ctx.prev_ai_state.len() - 1);
                        ctx.prev_ai_state[..n].copy_from_slice(&bytes[..n]);
                        ctx.prev_ai_state[n] = 0;
                        ctx.render.manual_sidepanel_shown = false;
                        if ai_state == "1" {
                            ctx.game.gamestart = None;
                            ctx.game.active_app_name = None;
                            ctx.game.prelaunched_pkg = None;
                            ctx.game.prelaunch_until_ms = 0;
                            ctx.game.game_pids = [0; super::core::MAX_GAME_PIDS];
                            ctx.game.game_pid_count = 0;
                            ctx.game.session_pid = 0;
                            ctx.need_profile_checkup = true;
                        } else {
                            ctx.need_profile_checkup = true;
                        }
                    }
                }
            }
        }
    }
}

fn process_event(
    ctx: &mut DaemonContext,
    wd: i32,
    name: &str,
    mask: u32,
    rec: &mut Recorder,
) -> bool {
    // File-watch events (API/ files) have no name — route by wd.
    if name.is_empty() {
        process_api_file_event(ctx, wd, mask, rec);
        return false;
    }

    const CLOSE_WRITE: u32 = 0x00000008;
    const MOVED_TO: u32 = 0x00000080;

    // Check for IN_CLOSE_WRITE | IN_MOVED_TO on the final applist name.
    // Ignore IN_CREATE so an in-place open(O_CREAT|O_TRUNC) does not trigger a
    // read while the file is still 0 bytes. Only arm the debounce when the
    // reload succeeds so a transient empty read never swallows the real write.
    if (mask & (CLOSE_WRITE | MOVED_TO)) != 0 && name == "azenithApplist.json" {
        let now = now_millis();
        if now.saturating_sub(LAST_APPLIST_RELOAD_MS.load(Ordering::Relaxed)) >= APPLIST_RELOAD_DEBOUNCE_MS
            && reload_gamelist_cache(ctx)
        {
            LAST_APPLIST_RELOAD_MS.store(now, Ordering::Relaxed);
            ctx.need_profile_checkup = true;
        }
    }

    // Watch "config.json" exact match (ignore .tmp files). Debounce and diff
    // old vs new config so only changed fields trigger actions and self-writes
    // (where ctx.config already equals the on-disk config) are no-ops.
    if (mask & (CLOSE_WRITE | MOVED_TO)) != 0 && name == "config.json" {
        let now = now_millis();
        if now.saturating_sub(LAST_CONFIG_RELOAD_MS.load(Ordering::Relaxed)) >= CONFIG_RELOAD_DEBOUNCE_MS {
            LAST_CONFIG_RELOAD_MS.store(now, Ordering::Relaxed);
            handle_config_json_event(ctx);
        }
        return false;
    }

    match name {
        "prelaunch" => {
            if (mask & (CLOSE_WRITE | MOVED_TO)) != 0 {
                if let Ok(raw) = std::fs::read_to_string(crate::core::PRELAUNCH_FILE) {
                    let pkg = raw.trim();
                    if !pkg.is_empty() {
                        crate::profile::apply_prelaunch_game(ctx, pkg);
                    }
                }
                fileops::remove_file_best_effort(crate::core::PRELAUNCH_FILE);
            }
        }
        "update" => {
            log_info!("inotify", "module update detected action=exit");
            notify("Module Update", "Please reboot your device to complete module update.", false, 0, None);
            set("sys.azenith.service", "");
            set("sys.azenith.state", "stopped");
            return true;
        }
        "remove" => {
            log_info!("inotify", "module removed action=exit");
            notify("Module Removed", "Please reboot your device to complete module uninstallation.", false, 0, None);
            set("sys.azenith.service", "");
            set("sys.azenith.state", "stopped");
            return true;
        }
        "module.prop" => {
            log_info!("inotify", "module.prop modified");
            crate::module::is_kanged();
            crate::module::check_module_version();
        }
        "reboot" => {
            notify("Daemon Info", "Configuration updated. Please reboot your device to take full effect.", false, 0, None);
        }
        "freqoffset" => {
            let path = "/data/adb/.config/AZenith/freqoffset";
            if let Ok(s) = fileops::read_string_result(path) {
                let trimmed = s.trim().to_string();
                if !trimmed.is_empty() && ctx.config.freq_offset != trimmed {
                    ctx.config.freq_offset = trimmed.clone();
                    let _ = archconfig::update(|c| c.freq_offset = trimmed);
                    log_info!("inotify", "freqoffset updated value={}", ctx.config_freqoffset_str());
                }
            }
        }
        _ => {}
    }
    false
}

fn handle_config_json_event(ctx: &mut DaemonContext) {
    let Ok(new_cfg) = archconfig::try_load_from(std::path::Path::new(archconfig::CONFIG_PATH)) else {
        return;
    };

    // Self-write or identical rewrite: no fields changed, do nothing.
    if new_cfg == ctx.config {
        return;
    }

    let old_cfg = std::mem::replace(&mut ctx.config, new_cfg.clone());

    if old_cfg.debug_mode != new_cfg.debug_mode {
        crate::log::set_cached_debug_mode(new_cfg.debug_mode);
        log_info!("inotify", "config.json debug_mode updated value={}", new_cfg.debug_mode);
    }

    if old_cfg.freq_offset != new_cfg.freq_offset {
        log_info!("inotify", "config.json freq_offset updated value={}", new_cfg.freq_offset);
    }

    if old_cfg.standby_path != new_cfg.standby_path
        || old_cfg.standby_chg != new_cfg.standby_chg
    {
        log_info!(
            "inotify",
            "config.json standby charge updated chg={} path={}",
            new_cfg.standby_chg,
            new_cfg.standby_path
        );
        crate::bypass::handle_dynamic_bypass(ctx);
    }

    if old_cfg.auto_mode != new_cfg.auto_mode {
        let ai_state = if new_cfg.auto_mode { "1" } else { "0" };
        let _ = crate::io::write2file(DAEMON_MODES, false, false, &format!("{ai_state}\n"));
        crate::binder_ipc::notify_auto_mode_changed(if new_cfg.auto_mode { 1 } else { 0 });
        if ctx.is_initialize_complete && ctx.prev_ai_state_str() != ai_state {
            log_info!("inotify", "config.json auto_mode toggled action=reapply_balanced");
            ctx.power.manual_screen_off_dropped_perf = false;
            ctx.profile.cur_mode = ProfileMode::PerfCommon;
            apply_balanced_profile(ctx);
            let bytes = ai_state.as_bytes();
            let n = bytes.len().min(ctx.prev_ai_state.len() - 1);
            ctx.prev_ai_state[..n].copy_from_slice(&bytes[..n]);
            ctx.prev_ai_state[n] = 0;
            ctx.render.manual_sidepanel_shown = false;
            if ai_state == "1" {
                ctx.game.gamestart = None;
                ctx.game.active_app_name = None;
                ctx.game.prelaunched_pkg = None;
                ctx.game.prelaunch_until_ms = 0;
                ctx.game.game_pids = [0; super::core::MAX_GAME_PIDS];
                ctx.game.game_pid_count = 0;
                ctx.game.session_pid = 0;
                ctx.need_profile_checkup = true;
            } else {
                ctx.need_profile_checkup = true;
            }
        }
    }
}

fn notify(title: &str, text: &str, chrono: bool, timeout_ms: i32, _args: Option<&[&str]>) {
    crate::util::notify(title, text, chrono, timeout_ms, None);
}

#[cfg(test)]
mod tests {
    use super::for_each_inotify_event;

    fn pack_event(buf: &mut Vec<u8>, wd: i32, mask: u32, name: &[u8]) {
        // Header (wd, mask, cookie, len) + name with its NUL terminator.
        buf.extend_from_slice(&wd.to_ne_bytes());
        buf.extend_from_slice(&mask.to_ne_bytes());
        buf.extend_from_slice(&0u32.to_ne_bytes());
        buf.extend_from_slice(&((name.len() + 1) as u32).to_ne_bytes());
        buf.extend_from_slice(name);
        buf.push(0);
    }

    #[test]
    fn tmp_rename_batch_decodes_both_events() {
        // Mimics sysdaemon write_atomic: CREATE system_status.0.tmp ... then
        // MOVED_TO system_status. The second event starts at offset 33
        // (unaligned) — the exact case that broke the old `&*ptr` parsing.
        let mut batch = Vec::new();
        pack_event(&mut batch, 1, 0x100, b"system_status.0.tmp"); // CREATE
        pack_event(&mut batch, 1, 0x80, b"system_status"); // MOVED_TO

        let mut got = Vec::new();
        for_each_inotify_event(&batch, batch.len(), |wd, name, mask| {
            got.push((wd, name.to_string(), mask));
        });

        assert_eq!(
            got,
            vec![
                (1, "system_status.0.tmp".to_string(), 0x100),
                (1, "system_status".to_string(), 0x80),
            ]
        );
    }
}
