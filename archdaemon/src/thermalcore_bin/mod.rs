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
pub mod constants;
pub mod context;
pub mod cooling;
pub mod cpu;
pub mod decision_log;
pub mod dvfsrc;
pub mod effectiveness;
pub mod learning;
pub mod monitor;
pub mod policy_manager;
pub mod prediction;
pub mod state;
pub mod thermal_zones;
pub mod utils;

pub mod simulator;

pub(crate) mod collector;
pub(crate) mod daemon_entry;

/// Spawn the thermal control loop as a detached child of this binary
/// (`--thermal-run`, handled in `main`). Process isolation is retained:
/// the loop stays its own process exactly as the former standalone
/// binary was, so a panic/hang there cannot take the daemon down.
/// Returns the child pid when the spawn succeeded.
pub(crate) fn spawn_loop() -> Option<i32> {
    let exe = std::env::current_exe().ok()?;
    let child = std::process::Command::new(exe)
        .arg("--thermal-run")
        .stdin(std::process::Stdio::null())
        .spawn()
        .ok()?;
    Some(child.id() as i32)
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

