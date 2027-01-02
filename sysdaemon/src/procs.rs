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
// ---------------- /proc scan: app process table + initial foreground guess ----------------
use std::fs;
use std::os::unix::fs::MetadataExt;
use std::process::{Command, Stdio};
use std::sync::atomic::{AtomicI32, Ordering};

use crate::log::{info, warn};
use crate::state::is_app;

const SIDEPANEL_APP_PKG: &str = "zx.azenith";
const SIDEPANEL_PROTECTED_ADJ: i32 = -800;
static CACHED_APP_PID: AtomicI32 = AtomicI32::new(0);

pub(crate) struct AppProc {
    pub(crate) pid: i32,
    pub(crate) pkg: String,
    pub(crate) uid: i32,
    /// oom_score_adj: 0 means "top app" (the app the user is looking at).
    pub(crate) adj: i32,
    /// True for the package's main process (the process name has no ":suffix").
    /// Only its death means the app has no UI left; an auxiliary process
    /// (":push", ":service") dying is normal and says nothing about the app.
    pub(crate) main: bool,
}

/// Base package of a process name: "com.foo.bar:remote" -> "com.foo.bar".
/// Shells, native binaries and zygote helpers are rejected.
///
/// The same helper is used for the names that come from AMS (onProcessStarted)
/// and for the ones read from /proc, so both sources always agree on the
/// package of a pid. A process name with a suffix (":push", ":service") would
/// otherwise show up as a second, bogus app in system_status/background_apps.
pub(crate) fn base_pkg(name: &str) -> Option<String> {
    let name = name.trim();
    if name.is_empty() || name.contains('/') { return None; }
    let base = name.split(':').next().unwrap_or(name);
    if !base.contains('.') || base.starts_with('.') || base.ends_with("_zygote") { return None; }
    Some(base.to_string())
}

/// First field of /proc/<pid>/cmdline (the process name), if still alive.
fn process_name(pid: i32) -> Option<String> {
    let raw = fs::read(format!("/proc/{pid}/cmdline")).ok()?;
    let first = raw.split(|&b| b == 0).next()?;
    if first.is_empty() { return None; }
    Some(String::from_utf8_lossy(first).into_owned())
}

/// Package of a running process, read from /proc/<pid>/cmdline.
pub(crate) fn pkg_of(pid: i32) -> Option<String> {
    base_pkg(&process_name(pid)?)
}

/// Whether the process still alive in /proc/<pid> is the app's main process.
/// Used when onProcessStarted did not carry a usable process name.
pub(crate) fn is_main_process(pid: i32, pkg: &str) -> bool {
    !pkg.is_empty() && process_name(pid).is_some_and(|name| name.trim() == pkg)
}

fn adj_of(pid: i32) -> i32 {
    fs::read_to_string(format!("/proc/{pid}/oom_score_adj"))
        .ok()
        .and_then(|v| v.trim().parse().ok())
        .unwrap_or(999)
}

/// Every running process that belongs to a user app.
pub(crate) fn scan_apps() -> Vec<AppProc> {
    let mut out = Vec::new();
    let Ok(rd) = fs::read_dir("/proc") else { return out; };
    for e in rd.flatten() {
        let Ok(pid) = e.file_name().to_string_lossy().parse::<i32>() else { continue };
        let Ok(md) = e.metadata() else { continue };
        let uid = md.uid() as i32;
        if !is_app(uid) { continue; }
        let Some(name) = process_name(pid) else { continue };
        let Some(pkg) = base_pkg(&name) else { continue };
        let main = name.trim() == pkg;
        out.push(AppProc { pid, pkg, uid, adj: adj_of(pid), main });
    }
    out
}

/// Kill any lingering libsu RootService process for the manager (`zx.azenith:root:*`,
/// running as uid 0). Called when a game session ends and `gameinfo` clears to NULL.
pub(crate) fn kill_sidepanel_root_procs() {
    let Ok(rd) = fs::read_dir("/proc") else { return; };
    for e in rd.flatten() {
        let Ok(pid) = e.file_name().to_string_lossy().parse::<i32>() else { continue };
        let Ok(md) = e.metadata() else { continue };
        if md.uid() != 0 { continue; }
        let Some(name) = process_name(pid) else { continue };
        let trimmed = name.trim();
        if trimmed.starts_with("zx.azenith:root:") {
            let rc = unsafe { libc::kill(pid, libc::SIGKILL) };
            if rc == 0 {
                info!("killed lingering sidepanel root process: {trimmed} pid={pid}");
            }
        }
    }
}

/// Find the main `zx.azenith` app process PID, using a cached PID fast-path.
fn find_sidepanel_app_pid() -> Option<i32> {
    let cached = CACHED_APP_PID.load(Ordering::Relaxed);
    if cached > 0 && process_name(cached).as_deref().map(str::trim) == Some(SIDEPANEL_APP_PKG) {
        return Some(cached);
    }
    let Ok(rd) = fs::read_dir("/proc") else { return None; };
    for e in rd.flatten() {
        let Ok(pid) = e.file_name().to_string_lossy().parse::<i32>() else { continue };
        let Ok(md) = e.metadata() else { continue };
        if !is_app(md.uid() as i32) { continue; }
        if process_name(pid).as_deref().map(str::trim) == Some(SIDEPANEL_APP_PKG) {
            CACHED_APP_PID.store(pid, Ordering::Relaxed);
            return Some(pid);
        }
    }
    CACHED_APP_PID.store(0, Ordering::Relaxed);
    None
}

/// Protect (`protect = true`) or release (`protect = false`) the `zx.azenith`
/// process from LMKD by adjusting `/proc/<pid>/oom_score_adj`.
pub(crate) fn protect_sidepanel_oom(protect: bool) {
    if protect {
        let Some(pid) = find_sidepanel_app_pid() else { return; };
        let current = adj_of(pid);
        if current > SIDEPANEL_PROTECTED_ADJ {
            let path = format!("/proc/{pid}/oom_score_adj");
            if fs::write(&path, format!("{SIDEPANEL_PROTECTED_ADJ}")).is_ok() {
                info!("protected sidepanel oom_score_adj: pid={pid} ({current} -> {SIDEPANEL_PROTECTED_ADJ})");
            }
        }
    } else {
        let cached = CACHED_APP_PID.swap(0, Ordering::Relaxed);
        if cached > 0 && process_name(cached).as_deref().map(str::trim) == Some(SIDEPANEL_APP_PKG) {
            let current = adj_of(cached);
            if current < 0 {
                let _ = fs::write(format!("/proc/{cached}/oom_score_adj"), "200");
                info!("released sidepanel oom_score_adj: pid={cached} ({current} -> 200)");
            }
        }
    }
}

/// Ask `ZenithReceiver` to re-show the sidepanel for an active game package.
/// Uses FLAG_RECEIVER_FOREGROUND (0x10000000) | FLAG_RECEIVER_INCLUDE_BACKGROUND (0x01000000)
/// without FLAG_INCLUDE_STOPPED_PACKAGES (0x20) so force-stop is still respected.
pub(crate) fn broadcast_show_sidepanel(pkg: &str) -> bool {
    let status = Command::new("/system/bin/am")
        .args([
            "broadcast",
            "-a", "zx.azenith.ACTION_SHOW_SIDEPANEL",
            "-n", "zx.azenith/zx.azenith.receiver.ZenithReceiver",
            "-f", "0x11000000",
            "--es", "sidepanel_package", pkg,
            "--es", "sidepanel_pkg", pkg,
        ])
        .stdin(Stdio::null())
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .status();
    match status {
        Ok(s) if s.success() => true,
        Ok(s) => {
            warn!("sidepanel respawn broadcast exited with {s} pkg={pkg}");
            false
        }
        Err(e) => {
            warn!("sidepanel respawn broadcast failed: {e} pkg={pkg}");
            false
        }
    }
}

#[cfg(test)]
mod tests {
    use super::base_pkg;

    #[test]
    fn the_process_suffix_is_stripped() {
        assert_eq!(base_pkg("com.foo.bar"), Some("com.foo.bar".into()));
        assert_eq!(base_pkg("com.foo.bar:push"), Some("com.foo.bar".into()));
        assert_eq!(base_pkg("com.foo.bar:s5"), Some("com.foo.bar".into()));
        assert_eq!(base_pkg("com.foo.bar:remote:extra"), Some("com.foo.bar".into()));
    }

    #[test]
    fn non_app_processes_are_rejected() {
        assert_eq!(base_pkg(""), None);
        assert_eq!(base_pkg("   "), None);
        assert_eq!(base_pkg("sh"), None);
        assert_eq!(base_pkg("/system/bin/surfaceflinger"), None);
        assert_eq!(base_pkg(".hidden"), None);
        assert_eq!(base_pkg("com.foo_zygote"), None);
    }
}
