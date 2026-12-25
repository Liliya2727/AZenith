// Copyright (C) 2026-2027 rianixia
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

pub mod android_ffi;
pub mod bandit;
pub mod constants;
pub mod context;
pub mod cooling;
pub mod cpu;
pub mod decision_log;
pub mod dvfsrc;
pub mod effectiveness;
pub mod learning;
pub mod monitor;
pub mod offline;
pub mod policy_manager;
pub mod prediction;
pub mod state;
pub mod thermal_zones;
pub mod utils;

pub mod simulator;

pub(crate) mod collector;
pub(crate) mod daemon_entry;

fn spawn_loop_inner(bind_to_parent: bool) -> Option<i32> {
    use std::os::unix::process::CommandExt;

    let exe = std::env::current_exe().ok()?;
    let parent_pid = unsafe { libc::getpid() };
    let mut cmd = std::process::Command::new(exe);
    cmd.arg("--thermal-run")
        .stdin(std::process::Stdio::null());

    // SAFETY: only async-signal-safe syscalls (prctl, getppid, _exit) are used.
    unsafe {
        cmd.pre_exec(move || {
            let comm = b"az-thermalcore\0";
            libc::prctl(libc::PR_SET_NAME, comm.as_ptr(), 0, 0, 0);
            if bind_to_parent {
                libc::prctl(libc::PR_SET_PDEATHSIG, libc::SIGTERM, 0, 0, 0);
                // Guard against the parent dying between fork() and prctl().
                if libc::getppid() != parent_pid {
                    libc::_exit(0);
                }
            }
            Ok(())
        });
    }

    let child = cmd.spawn().ok()?;
    Some(child.id() as i32)
}

/// Spawn the thermal control loop as a detached child of this binary
/// (`--thermal-run`, handled in `main`). Used by short-lived CLI calls
/// (`--set-thermalcore 1`) where the parent exits immediately.
pub(crate) fn spawn_loop() -> Option<i32> {
    spawn_loop_inner(false)
}

/// Spawn the thermal control loop bound to the calling main daemon via
/// `PR_SET_PDEATHSIG(SIGTERM)` so it terminates immediately if archdaemon dies.
pub(crate) fn spawn_loop_bound() -> Option<i32> {
    spawn_loop_inner(true)
}

/// Pids of running thermal-loop children (argv1 is `--thermal-run`),
/// excluding the calling process.
pub(crate) fn loop_pids() -> Vec<i32> {
    let me = std::process::id() as i32;
    let mut out = Vec::new();
    let Ok(entries) = std::fs::read_dir("/proc") else { return out };
    for entry in entries.flatten() {
        let Ok(pid) = entry.file_name().to_string_lossy().parse::<i32>() else {
            continue;
        };
        if pid == me {
            continue;
        }
        let Ok(cmd) = std::fs::read(entry.path().join("cmdline")) else {
            continue;
        };
        let parts: Vec<&[u8]> = cmd.split(|b| *b == 0).filter(|p| !p.is_empty()).collect();
        if parts.len() >= 2 && parts[1] == b"--thermal-run" {
            out.push(pid);
        }
    }
    out
}

