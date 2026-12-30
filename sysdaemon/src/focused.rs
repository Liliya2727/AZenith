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
// ---------------- focused task poll ----------------
//
// IProcessObserver only reports a process when its own foreground flag flips.
// A partial home gesture is the case where that is not enough: the gesture
// gives the launcher foreground activities, the app itself never leaves the
// foreground state in AMS, and when the gesture is released no new callback
// for the app arrives. The last event we saw is then the launcher, so
// system_status stays on it until the user switches apps again.
//
// The focused root task is the authority on what is actually on screen, so it
// is polled lightly and used to correct the state when the callbacks missed a
// switch. The reply is a RootTaskInfo (a StackInfo on Android 10-11); the
// topActivity component is written before the base intent and the other task
// fields, so the first package-like string that belongs to a running app is
// the focused app.
use std::sync::OnceLock;
use std::thread;
use std::time::{Duration, Instant};

use rsbinder::SIBinder;

use crate::codes::{codes, codes_opt};
use crate::log::{debug, info};
use crate::procs;
use crate::rbinder;
use crate::state;

const POLL: Duration = Duration::from_millis(1000);
/// /proc is only scanned when the process table does not know a candidate, and
/// at most this often.
const SCAN_EVERY: Duration = Duration::from_secs(5);

static SVC_TASK: OnceLock<Option<SIBinder>> = OnceLock::new();

fn focused_task_bytes() -> Option<Vec<u8>> {
    let code = codes_opt()?.focused_task;
    if code == 0 { return None; }
    let binder = SVC_TASK.get().and_then(|svc| svc.as_ref())?;
    let mut reply = rbinder::transact("activity_task", binder, code, |_| {})?;
    rbinder::parcel_words(&mut reply)
}

/// Resolve the activity task service and remember the outcome (including
/// failure, so a missing service does not stall every poll cycle).
fn init_service() -> bool {
    if let Some(svc) = SVC_TASK.get() {
        return svc.is_some();
    }
    let c = codes();
    if c.focused_task == 0 {
        info!("focused task poll disabled (transaction code not found)");
        let _ = SVC_TASK.set(None);
        return false;
    }
    let task = rbinder::service("activity_task");
    if task.is_none() {
        info!("focused task poll disabled (activity_task service missing)");
    }
    let acquired = task.is_some();
    let _ = SVC_TASK.set(task);
    acquired
}

/// Extracts the topmost `taskId` from a `RootTaskInfo` reply parcel.
///
/// AOSP `ActivityTaskManager.RootTaskInfo.writeToParcel` serializes:
///   - `non_null` (1)
///   - `bounds` (`left, top, right, bottom` — 4 ints, or typed `1` + 4 ints)
///   - `childTaskIds` (`len: i32`, followed by `len` task IDs; last is topmost)
fn parse_root_task_id(bytes: &[u8]) -> Option<i32> {
    let words: Vec<i32> = bytes
        .chunks_exact(4)
        .map(|c| i32::from_le_bytes([c[0], c[1], c[2], c[3]]))
        .collect();
    if words.first().copied() != Some(1) {
        return None;
    }
    let child_len_off = if words.len() >= 6 && words[3] > words[1] && words[4] > words[2] {
        5
    } else if words.len() >= 7
        && words[1] == 1
        && words[4] > words[2]
        && words[5] > words[3]
    {
        6
    } else {
        return None;
    };
    let child_len = *words.get(child_len_off)?;
    if child_len <= 0 || child_len > 128 {
        return None;
    }
    let tid = *words.get(child_len_off + child_len as usize)?;
    (tid > 0).then_some(tid)
}

/// Returns the `taskId` of the focused root task.
pub(crate) fn focused_task_id() -> Option<i32> {
    if !init_service() { return None; }
    let bytes = focused_task_bytes()?;
    let tid = parse_root_task_id(&bytes);
    if tid.is_none() {
        let head: Vec<i32> = bytes
            .chunks_exact(4)
            .take(10)
            .map(|c| i32::from_le_bytes([c[0], c[1], c[2], c[3]]))
            .collect();
        debug!("focused_task_id: unparsed RootTaskInfo ({} bytes, head={head:?})", bytes.len());
    }
    tid
}

/// Checks whether `pkg` is currently the focused root task reported by
/// `activity_task`.
///
/// Returns `None` when the service/transaction is unavailable or no known
/// package can be extracted from the reply, so callers can safely fall back to
/// trusting `IProcessObserver`.
pub(crate) fn confirms_focused(pkg: &str) -> Option<bool> {
    if !init_service() { return None; }
    let bytes = focused_task_bytes()?;
    if bytes.len() < 8 { return None; }
    let mut known = state::known_packages();
    if !known.iter().any(|k| k == pkg) {
        known.push(pkg.to_string());
    }
    let top = crate::recent::first_known(&bytes, &known)?;
    Some(top == pkg)
}

/// Self test (`--focused`): print the focused task package and its live pid.
pub(crate) fn probe() -> Option<(String, i32, i32)> {
    if !init_service() { return None; }
    let bytes = focused_task_bytes()?;
    eprintln!("reply {} bytes", bytes.len());
    eprintln!("candidates: {:?}", crate::recent::packages_in(&bytes));
    let apps = procs::scan_apps();
    crate::recent::packages_in(&bytes)
        .into_iter()
        .find_map(|pkg| apps.iter().find(|a| a.pkg == pkg).map(|a| (pkg, a.pid, a.uid)))
}

pub(crate) fn start() {
    if !init_service() { return; }

    thread::spawn(|| {
        let mut last_scan: Option<Instant> = None;
        loop {
            thread::sleep(POLL);
            crate::state::check_session_timeout();
            crate::state::maintain_sidepanel_oom();
            // With the screen off the focused task can be the launcher behind
            // the keyguard; the last app the user was in is the useful value
            // (the game profile logic relies on it).
            if !state::screen_awake() { continue; }
            let seq = state::focus_seq();
            let Some(bytes) = focused_task_bytes() else { continue };
            if bytes.len() < 8 { continue; }

            let known = state::known_packages();
            let raw_candidates = crate::recent::packages_in(&bytes);
            let first_known_pkg = crate::recent::first_known(&bytes, &known);
            let top_unknown = raw_candidates
                .first()
                .is_some_and(|top| first_known_pkg.as_deref() != Some(top.as_str()));

            let mut found = if !top_unknown {
                first_known_pkg
                    .as_deref()
                    .and_then(|pkg| state::proc_of_pkg(pkg).map(|(pid, uid)| (pkg.to_string(), pid, uid)))
            } else {
                None
            };

            if found.is_none() {
                // The top package may have started without a Started callback yet,
                // so the cached process table does not know it. Scan /proc at most
                // every SCAN_EVERY seconds; if throttled, fall back to first_known.
                let now = Instant::now();
                let can_scan = last_scan.is_none()
                    || last_scan.is_some_and(|t| now.duration_since(t) >= SCAN_EVERY);
                if can_scan {
                    last_scan = Some(now);
                    let apps = procs::scan_apps();
                    found = raw_candidates.into_iter().find_map(|pkg| {
                        apps.iter().find(|a| a.pkg == pkg).map(|a| {
                            state::add_proc(a.pid, &a.pkg, a.uid, true);
                            (pkg, a.pid, a.uid)
                        })
                    });
                }
                if found.is_none() {
                    found = first_known_pkg
                        .as_deref()
                        .and_then(|pkg| state::proc_of_pkg(pkg).map(|(pid, uid)| (pkg.to_string(), pid, uid)));
                }
            }

            let Some((pkg, pid, uid)) = found else { continue };
            let prev = state::focused_pkg();
            if prev.as_deref() == Some(pkg.as_str()) {
                continue;
            }
            debug!("focused task poll: [{}] -> [{pkg}] pid={pid} uid={uid}",
                   prev.unwrap_or_else(|| "none".to_string()));
            if !state::set_focused_if_seq(&pkg, pid, uid, "focused task poll", seq) {
                debug!("focused task poll: ignoring stale reply for [{pkg}] pid={pid}");
            }
        }
    });
}

#[cfg(test)]
mod tests {
    use super::*;

    fn to_bytes(words: &[i32]) -> Vec<u8> {
        words.iter().flat_map(|w| w.to_le_bytes()).collect()
    }

    #[test]
    fn parses_standard_root_task_info_child_task_id() {
        // non_null=1, bounds=(0,0,1080,2400), childTaskIds=[12, 42]
        let b = to_bytes(&[1, 0, 0, 1080, 2400, 2, 12, 42]);
        assert_eq!(parse_root_task_id(&b), Some(42));
    }

    #[test]
    fn parses_typed_rect_root_task_info_child_task_id() {
        // non_null=1, rect_present=1, bounds=(0,0,1080,2400), childTaskIds=[77]
        let b = to_bytes(&[1, 1, 0, 0, 1080, 2400, 1, 77]);
        assert_eq!(parse_root_task_id(&b), Some(77));
    }

    #[test]
    fn rejects_null_root_task_info() {
        assert_eq!(parse_root_task_id(&to_bytes(&[0])), None);
    }
}
