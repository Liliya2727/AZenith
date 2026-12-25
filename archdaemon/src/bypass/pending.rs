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


use crate::fileops;
use crate::{log_info, log_warn};

use super::io::{chmod, write_node};

// ---------------------------------------------------------------------------
// Crash-safe restore (write-ahead pending restore record)
// ---------------------------------------------------------------------------
use std::sync::Once;
use std::sync::atomic::AtomicBool;

pub const PENDING_RESTORE_FILE: &str =
    "/data/adb/.config/AZenith/bypasschgconfig/pending_restore";

pub(super) static RESTORE_REQUESTED: AtomicBool = AtomicBool::new(false);
pub(super) static TEST_SIGNAL_HANDLERS: Once = Once::new();

/// Write-ahead record of a node that is about to be switched ON.
///
/// A `Drop` guard only covers normal returns and panics; it cannot cover
/// SIGKILL, a revoked root shell or a sudden reboot. The record on disk is the
/// only thing that survives those, so it is written before the node is touched
/// and replayed on the next daemon start / diagnosis run.
#[derive(Debug, Clone, PartialEq, Eq)]
pub(super) struct PendingRestore {
    pub(super) name: String,
    pub(super) path: String,
    pub(super) off_val: String,
    pub(super) orig: Option<String>,
    pub(super) pid: i32,
}

impl PendingRestore {
    pub(super) fn render(&self) -> String {
        format!(
            "name={}\npath={}\noff={}\norig={}\npid={}\n",
            self.name,
            self.path,
            self.off_val,
            self.orig.as_deref().unwrap_or(""),
            self.pid
        )
    }

    pub(super) fn parse(text: &str) -> Option<Self> {
        let mut name = None;
        let mut path = None;
        let mut off_val = None;
        let mut orig = None;
        let mut pid = 0;

        for line in text.lines() {
            let Some((key, value)) = line.split_once('=') else {
                continue;
            };
            match key.trim() {
                "name" => name = Some(value.trim().to_string()),
                "path" => path = Some(value.trim().to_string()),
                "off" => off_val = Some(value.trim().to_string()),
                "orig" => orig = Some(value.trim().to_string()).filter(|s| !s.is_empty()),
                "pid" => pid = value.trim().parse().unwrap_or(0),
                _ => {}
            }
        }

        Some(Self {
            name: name?,
            path: path?,
            off_val: off_val?,
            orig,
            pid,
        })
    }
}

pub(super) fn write_pending(record: &PendingRestore) -> Result<(), String> {
    fileops::create_dir_all_best_effort(crate::core::BYPASSCHG_CONFIG);
    fileops::write_string(PENDING_RESTORE_FILE, &record.render())
        .map_err(|e| format!("cannot write pending restore record: {e}"))
}

pub(super) fn remove_pending_file() {
    fileops::remove_file_best_effort(PENDING_RESTORE_FILE);
}

pub(super) fn replay_pending_at(file: &str) -> Result<bool, String> {
    let Some(text) = fileops::read_string(file) else {
        return Ok(false);
    };
    let Some(record) = PendingRestore::parse(&text) else {
        fileops::remove_file_best_effort(file);
        return Err("corrupt pending restore record".to_string());
    };

    chmod(&record.path, 0o644);
    match write_node(&record.path, &record.off_val) {
        Ok(()) => {
            fileops::remove_file_best_effort(file);
            log_info!(
                "bypass",
                "pending restore applied node={} path={} value={} orig={:?} stale_pid={}",
                record.name, record.path, record.off_val, record.orig, record.pid
            );
            Ok(true)
        }
        Err(e) => Err(format!(
            "cannot restore node={} path={}: {e}",
            record.name, record.path
        )),
    }
}

/// Restore a node that an interrupted run left ON.
///
/// Also used at daemon start and before `-cbc`/`-tb`, because a diagnosis run
/// must not build on top of a latched node.
pub fn replay_pending_restore() -> bool {
    match replay_pending_at(PENDING_RESTORE_FILE) {
        Ok(true) => {
            println!("\u{1b}[32m[INFO]\u{1b}[0m Restored a charge node left ON by a previous run.");
            true
        }
        Ok(false) => false,
        Err(reason) => {
            println!("\u{1b}[33m[!] WARNING:\u{1b}[0m {}", reason);
            log_warn!("bypass", "pending restore failed reason={}", reason);
            true
        }
    }
}

/// CLI entry point (`-rp`): clean up after an interrupted test.
///
/// Deliberately independent of the daemon and of the configured bypass path: it
/// exists for the case where a root shell was killed between switching a node
/// ON and restoring it, so the user does not have to reboot.
pub fn restore_pending() -> i32 {
    if !fileops::exists(PENDING_RESTORE_FILE) {
        println!("\u{1b}[32m[INFO]\u{1b}[0m No interrupted bypass test to clean up.");
        return 0;
    }

    replay_pending_restore();

    if fileops::exists(PENDING_RESTORE_FILE) {
        println!(
            "\u{1b}[33m[!] WARNING:\u{1b}[0m Could not restore the node left ON by an interrupted test."
        );
        1
    } else {
        0
    }
}

