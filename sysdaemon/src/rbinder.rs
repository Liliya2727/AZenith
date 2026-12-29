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

use std::collections::HashMap;
use std::sync::{Mutex, OnceLock};
use std::time::Duration;

use rsbinder::{hub, Parcel, ProcessState, SIBinder, TransactionCode};

use crate::log::{debug, error, info, warn};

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
                info!("rsbinder transport initialized");
                true
            }
            Err(e) => {
                error!("rsbinder init failed: {e}");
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
            debug!("service {name} unavailable: {e}");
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
                debug!("transact {service_name} code={code} exception={ex}");
                None
            }
            Err(_) => Some(reply),
        },
        Ok(None) => None,
        Err(e) => {
            debug!("transact {service_name} code={code} failed: {e}");
            evict(service_name);
            None
        }
    }
}

/// Reassemble a reply parcel's remaining payload word by word, mirroring
/// the old NDK `parcel_words`: read i32s until the parcel runs out (10 MiB
/// cap), `None` when nothing could be read. Callers scan the bytes for
/// framework structs whose layout changes per Android version.
pub(crate) fn parcel_words(reply: &mut Parcel) -> Option<Vec<u8>> {
    const MAX_BYTES: usize = 10 * 1024 * 1024;
    let mut out = Vec::new();
    loop {
        match reply.read_i32() {
            Ok(v) => {
                if out.len() + 4 > MAX_BYTES {
                    return None;
                }
                out.extend_from_slice(&v.to_le_bytes());
            }
            Err(_) => break,
        }
    }
    (!out.is_empty()).then_some(out)
}

/// Convenience for the common i32-result transactions.
pub(crate) fn call_i32(service_name: &str, binder: &SIBinder, code: TransactionCode) -> Option<i32> {
    let mut reply = transact(service_name, binder, code, |_| {})?;
    reply.read_i32().ok()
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
            warn!("dump_service {name}: create temp file failed: {e}");
            return None;
        }
    };
    let arg_strings: Vec<String> = args.iter().map(|a| a.to_string()).collect();
    let dumped = proxy.dump(file, &arg_strings);
    if let Err(e) = dumped {
        debug!("dump_service {name} failed: {e}");
        evict(name);
        let _ = std::fs::remove_file(&tmp_path);
        return None;
    }
    let text = std::fs::read_to_string(&tmp_path).ok();
    let _ = std::fs::remove_file(&tmp_path);
    match text {
        Some(t) => Some(t),
        None => {
            warn!("dump_service {name}: read temp file failed");
            None
        }
    }
}
