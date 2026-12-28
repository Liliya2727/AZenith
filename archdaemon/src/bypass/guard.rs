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
use crate::{log_error, log_info};
use std::os::raw::c_int;

use super::*;
use std::sync::atomic::Ordering;
use super::pending::{
    PendingRestore, RESTORE_REQUESTED, TEST_SIGNAL_HANDLERS, remove_pending_file, replay_pending_at,
    write_pending,
};

/// Choose the safest value to write back when restoring a node: prefer the
/// original pre-test value when readable and distinct from `on_val` (so nodes
/// like `siop_level=80` or `test_mode=0` return to their actual prior state),
/// falling back to the table's `off_val` otherwise.
pub(super) fn choose_restore_value(orig: Option<&str>, on_val: &str, off_val: &str) -> String {
    match orig.map(str::trim).filter(|s| !s.is_empty()) {
        Some(v) if v != on_val.trim() => v.to_string(),
        _ => off_val.to_string(),
    }
}

/// True when the node is readable and still reports its `on_val` after we
/// attempted to restore `restore_val` — catches drivers that accept the write
/// syscall but keep the node latched (e.g. Samsung `store_mode`).
fn node_still_latched(path: &str, on_val: &str, restore_val: &str) -> bool {
    if on_val.trim() == restore_val.trim() {
        return false;
    }
    match fileops::read_first_line(path) {
        Some(cur) => cur.trim() == on_val.trim(),
        None => false,
    }
}

/// Owns a node for the duration of a test and always puts it back.
pub struct BypassGuard {
    path: &'static str,
    on_val: &'static str,
    restore_val: String,
    active: bool,
}

impl BypassGuard {
    /// Record the restore intent on disk, then switch the node ON.
    ///
    /// If the record cannot be written the node is left untouched: a test that
    /// cannot be undone is worse than no test. An unresolved record from an
    /// earlier failure is never clobbered, because it is the only way back for
    /// the node that failed to restore.
    pub fn arm(node: &BypassNode) -> Result<Self, String> {
        if let Err(reason) = replay_pending_at(PENDING_RESTORE_FILE) {
            log_error!(
                "bypass",
                "refusing to test node={} unresolved restore reason={}",
                node.name,
                reason
            );
            return Err(format!("unresolved pending restore: {reason}"));
        }

        let orig = fileops::read_first_line(node.path)
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty());
        let restore_val = choose_restore_value(orig.as_deref(), node.on_val, node.off_val);

        let record = PendingRestore {
            name: node.name.to_string(),
            path: node.path.to_string(),
            off_val: restore_val.clone(),
            orig,
            pid: std::process::id() as i32,
        };
        write_pending(&record)?;

        if echo_to_file(node.path, node.on_val, 0) != 0 {
            // Keep the record when the rollback also fails or stays latched: it is replayed later.
            if echo_to_file(node.path, &restore_val, 0) == 0
                && !node_still_latched(node.path, node.on_val, &restore_val)
            {
                remove_pending_file();
            }
            return Err(format!("could not write to {}", node.path));
        }

        Ok(Self {
            path: node.path,
            on_val: node.on_val,
            restore_val,
            active: true,
        })
    }

    /// Put the node back. Idempotent; the pending record is kept if the write
    /// fails or read-back shows the node remained latched at `on_val`.
    pub fn restore(&mut self) -> bool {
        if !self.active {
            return true;
        }
        self.active = false;

        if echo_to_file(self.path, &self.restore_val, 0) != 0 {
            log_error!(
                "bypass",
                "node restore failed path={} value={} - pending record kept for replay",
                self.path,
                self.restore_val
            );
            return false;
        }

        if node_still_latched(self.path, self.on_val, &self.restore_val) {
            log_error!(
                "bypass",
                "node remained latched after restore write path={} expected={} still={} - pending record kept",
                self.path,
                self.restore_val,
                self.on_val
            );
            return false;
        }

        remove_pending_file();
        log_info!("bypass", "node restored path={} value={}", self.path, self.restore_val);
        true
    }
}

impl Drop for BypassGuard {
    fn drop(&mut self) {
        self.restore();
    }
}

extern "C" fn request_restore_on_signal(_sig: c_int) {
    RESTORE_REQUESTED.store(true, Ordering::SeqCst);
}

pub(super) fn install_test_signal_handlers() {
    TEST_SIGNAL_HANDLERS.call_once(|| {
        RESTORE_REQUESTED.store(false, Ordering::SeqCst);
        unsafe {
            libc::signal(libc::SIGINT, request_restore_on_signal as *const () as usize);
            libc::signal(libc::SIGTERM, request_restore_on_signal as *const () as usize);
            libc::signal(libc::SIGHUP, request_restore_on_signal as *const () as usize);
        }
    });
}

pub(super) fn restore_requested() -> bool {
    RESTORE_REQUESTED.load(Ordering::SeqCst)
}

/// Sleep that notices a termination signal. Returns true when aborted, so the
/// caller can restore the node before exiting instead of dying inside a sleep.
pub(super) fn sleep_interruptible(ms: u64) -> bool {
    let mut left = ms;
    while left > 0 {
        let step = left.min(50);
        std::thread::sleep(std::time::Duration::from_millis(step));
        left -= step;
        if restore_requested() {
            return true;
        }
    }
    false
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn choose_restore_value_prefers_distinct_orig() {
        assert_eq!(choose_restore_value(Some("80"), "0", "100"), "80");
        assert_eq!(choose_restore_value(Some("0"), "1", "2"), "0");
        assert_eq!(choose_restore_value(Some(" 80\n"), "0", "100"), "80");
    }

    #[test]
    fn choose_restore_value_falls_back_to_off_val() {
        assert_eq!(choose_restore_value(None, "1", "0"), "0");
        assert_eq!(choose_restore_value(Some(""), "1", "0"), "0");
        assert_eq!(choose_restore_value(Some("1"), "1", "0"), "0");
    }

    #[test]
    fn node_still_latched_detects_stuck_on_val() {
        let dir = std::env::temp_dir();
        let path = dir.join(format!("azenith_latch_test_{}", std::process::id()));
        let path_str = path.to_str().unwrap();

        std::fs::write(&path, "1\n").unwrap();
        assert!(node_still_latched(path_str, "1", "0"));

        std::fs::write(&path, "0\n").unwrap();
        assert!(!node_still_latched(path_str, "1", "0"));

        std::fs::write(&path, "80\n").unwrap();
        assert!(!node_still_latched(path_str, "0", "100"));

        let _ = std::fs::remove_file(&path);
        assert!(!node_still_latched(path_str, "1", "0"));
    }
}

