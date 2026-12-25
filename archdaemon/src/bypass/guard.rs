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

/// Owns a node for the duration of a test and always puts it back.
pub struct BypassGuard {
    path: &'static str,
    off_val: &'static str,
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

        let record = PendingRestore {
            name: node.name.to_string(),
            path: node.path.to_string(),
            off_val: node.off_val.to_string(),
            orig,
            pid: std::process::id() as i32,
        };
        write_pending(&record)?;

        if echo_to_file(node.path, node.on_val, 0) != 0 {
            // Keep the record when the rollback also fails: it is replayed later.
            if echo_to_file(node.path, node.off_val, 0) == 0 {
                remove_pending_file();
            }
            return Err(format!("could not write to {}", node.path));
        }

        Ok(Self {
            path: node.path,
            off_val: node.off_val,
            active: true,
        })
    }

    /// Put the node back. Idempotent; the pending record is kept if it fails.
    pub fn restore(&mut self) -> bool {
        if !self.active {
            return true;
        }
        self.active = false;

        if echo_to_file(self.path, self.off_val, 0) == 0 {
            remove_pending_file();
            log_info!("bypass", "node restored path={} value={}", self.path, self.off_val);
            true
        } else {
            log_error!(
                "bypass",
                "node restore failed path={} value={} - pending record kept for replay",
                self.path,
                self.off_val
            );
            false
        }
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

