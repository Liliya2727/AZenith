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

// ---------------- rsbinder transport wrapper ----------------
//
// Pure-Rust binder transport replacing direct libbinder_ndk FFI for the
// calls that go through this module. Transaction codes still come from the
// VDEX resolver (`codes.rs`) — this layer only owns the process state, the
// service lookup cache and the parcel plumbing. Every failure path returns
// `None`/`false` and logs; nothing here may exit the process.

use crate::{log_debug, log_error, log_info, log_warn};
use std::collections::HashMap;
use std::sync::{Mutex, OnceLock};
use std::time::Duration;

use rsbinder::{hub, Parcel, ProcessState, SIBinder, TransactionCode};


static INIT_DONE: OnceLock<bool> = OnceLock::new();
static SERVICES: Mutex<Option<HashMap<String, SIBinder>>> = Mutex::new(None);

/// Initialize the binder process state and thread pool exactly once.
/// Returns whether the transport is usable; failure is logged, not fatal.
pub(crate) fn init() -> bool {
    *INIT_DONE.get_or_init(|| {
        if ProcessState::is_initialized() {
            return true;
        }
        // Match AOSP libbinder: always prefer `/dev/binder` (symlink to
        // `/dev/binderfs/binder` on modern kernels, and the real char device
        // hosting `servicemanager` on 4.14 kernels where binderfs is separate).
        let res = if std::path::Path::new("/dev/binder").exists() {
            ProcessState::init("/dev/binder", rsbinder::DEFAULT_MAX_BINDER_THREADS)
        } else {
            ProcessState::init_default()
        };
        match res {
            Ok(_) => {
                ProcessState::start_thread_pool();
                log_info!("binder", "rsbinder transport initialized");
                true
            }
            Err(e) => {
                log_error!("binder", "rsbinder init failed: {e}");
                false
            }
        }
    })
}

fn cache() -> &'static Mutex<Option<HashMap<String, SIBinder>>> {
    &SERVICES
}

/// Look up a framework service by name, waiting briefly for it to appear.
/// Results (including hits) are cached; a cached binder whose peer died is
/// evicted by the next failed transaction (see `transact`).
pub(crate) fn service(name: &str) -> Option<SIBinder> {
    if !init() {
        return None;
    }
    {
        let guard = cache().lock().unwrap_or_else(|e| e.into_inner());
        if let Some(map) = guard.as_ref() {
            if let Some(binder) = map.get(name) {
                return Some(binder.clone());
            }
        }
    }
    match hub::wait_for_service_timeout(name, Duration::from_secs(5)) {
        Ok(binder) => {
            let mut guard = cache().lock().unwrap_or_else(|e| e.into_inner());
            guard
                .get_or_insert_with(HashMap::new)
                .insert(name.to_string(), binder.clone());
            Some(binder)
        }
        Err(e) => {
            log_debug!("binder", "service {name} unavailable: {e}");
            None
        }
    }
}

fn evict(name: &str) {
    if let Ok(mut guard) = cache().lock() {
        if let Some(map) = guard.as_mut() {
            map.remove(name);
        }
    }
}

/// Two-way transaction with the interface token written. Mirrors the old
/// NDK `call()` semantics: the reply's status/exception header is consumed
/// and a non-zero exception yields `None`. `service_name` is only used to
/// evict a dead cache entry on failure.
#[allow(dead_code)]
pub(crate) fn transact(
    service_name: &str,
    binder: &SIBinder,
    code: TransactionCode,
    fill: impl FnOnce(&mut Parcel),
) -> Option<Parcel> {
    let proxy = binder.as_proxy()?;
    let mut data = proxy.prepare_transact(true).ok()?;
    fill(&mut data);
    match proxy.submit_transact(code, &data, 0) {
        Ok(Some(mut reply)) => match reply.read_i32() {
            Ok(0) => Some(reply),
            Ok(ex) => {
                log_debug!("binder", "transact {service_name} code={code} exception={ex}");
                None
            }
            Err(_) => Some(reply),
        },
        Ok(None) => None,
        Err(e) => {
            log_debug!("binder", "transact {service_name} code={code} failed: {e}");
            evict(service_name);
            None
        }
    }
}

/// Dump a service by name (the `dumpsys <service> [args]` equivalent),
/// capturing its text output. `None` when the service/binder is unavailable.
/// The dump goes to a temp file, not a pipe: a service dump can be far
/// larger than the 64 KiB pipe buffer, and the dump call only returns once
/// the writer finishes — reading after the call would deadlock.
pub(crate) fn dump_service(name: &str, args: &[&str]) -> Option<String> {
    let binder = service(name)?;
    let proxy = binder.as_proxy()?;

    let tmp_path = format!("/data/local/tmp/.azenith_dump_{}.txt", std::process::id());
    let file = match std::fs::File::create(&tmp_path) {
        Ok(f) => f,
        Err(e) => {
            log_warn!("binder", "dump_service {name}: create temp file failed: {e}");
            return None;
        }
    };
    let arg_strings: Vec<String> = args.iter().map(|a| a.to_string()).collect();
    let dumped = proxy.dump(file, &arg_strings);
    if let Err(e) = dumped {
        log_debug!("binder", "dump_service {name} failed: {e}");
        evict(name);
        let _ = std::fs::remove_file(&tmp_path);
        return None;
    }
    let text = std::fs::read_to_string(&tmp_path).ok();
    let _ = std::fs::remove_file(&tmp_path);
    match text {
        Some(t) => Some(t),
        None => {
            log_warn!("binder", "dump_service {name}: read temp file failed");
            None
        }
    }
}

/// Run a service's `SHELL_COMMAND_TRANSACTION` directly over Binder
/// (equivalent to `cmd <name> <args…>` without spawning a child process).
/// Returns `true` only when the remote handler completes with exit code `0`.
pub(crate) fn shell_command(name: &str, args: &[&str]) -> bool {
    let Some(binder) = service(name) else {
        return false;
    };
    let Ok(devnull) = std::fs::OpenOptions::new()
        .read(true)
        .write(true)
        .open("/dev/null")
    else {
        return false;
    };
    let fd = std::os::fd::AsFd::as_fd(&devnull);
    let io = rsbinder::shell::Stdio {
        stdin: fd,
        stdout: fd,
        stderr: fd,
    };
    let arg_strings: Vec<String> = args.iter().map(|a| a.to_string()).collect();
    match rsbinder::shell::run(&binder, &arg_strings, io, None) {
        Ok(0) => true,
        Ok(rc) => {
            log_debug!("binder", "shell_command {name} exited rc={rc}");
            false
        }
        Err(e) => {
            log_debug!("binder", "shell_command {name} failed: {e}");
            evict(name);
            false
        }
    }
}

/// Run a service's `SHELL_COMMAND_TRANSACTION` directly over Binder and
/// capture combined stdout+stderr plus exit code (equivalent to
/// `cmd <name> <args…>` without spawning a child process).
pub(crate) fn shell_command_capture(name: &str, args: &[&str]) -> Option<crate::shell::CmdResult> {
    let binder = service(name)?;
    let devnull = std::fs::OpenOptions::new()
        .read(true)
        .open("/dev/null")
        .ok()?;
    let tmp_path = format!(
        "/data/local/tmp/.azenith_cmd_{}_{}.txt",
        std::process::id(),
        std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or(0)
    );
    let out_file = match std::fs::OpenOptions::new()
        .create(true)
        .truncate(true)
        .read(true)
        .write(true)
        .open(&tmp_path)
    {
        Ok(f) => f,
        Err(e) => {
            log_warn!("binder", "shell_command_capture {name}: create temp file failed: {e}");
            return None;
        }
    };
    let io = rsbinder::shell::Stdio {
        stdin: std::os::fd::AsFd::as_fd(&devnull),
        stdout: std::os::fd::AsFd::as_fd(&out_file),
        stderr: std::os::fd::AsFd::as_fd(&out_file),
    };
    let arg_strings: Vec<String> = args.iter().map(|a| a.to_string()).collect();
    let res = rsbinder::shell::run(&binder, &arg_strings, io, None);
    let output = std::fs::read_to_string(&tmp_path).unwrap_or_default();
    let _ = std::fs::remove_file(&tmp_path);
    match res {
        Ok(exit_code) => Some(crate::shell::CmdResult { exit_code, output }),
        Err(e) => {
            log_debug!("binder", "shell_command_capture {name} failed: {e}");
            evict(name);
            None
        }
    }
}
