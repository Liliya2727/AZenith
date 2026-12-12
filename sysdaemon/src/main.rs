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
// AZenith app monitor daemon — pure binder, no shell fork, no profile logic.
//
// Companion to the service daemon: observes apps over binder only.
// It only observes and publishes:
//
//   <cfg>/API/system_status  focused app (first line) + screen/battery/zen state
//
//   <cfg>/binder_companion.lock instance lock (archdaemon detects us through it)
//   <cfg>/sysmon.log      log, crash information, bounded in size (rotated)
//
// Module layout:
//   rbinder   rsbinder transport wrapper (all binder IPC goes through it)
//   dex       native VDEX/DEX reader for framework static-int constants
//   codes     transaction code cache + native VDEX/DEX resolver
//   fps       frame rate for the focused task -> current_fps: eBPF uprobe on libgui frames,
//             pure-Binder WindowManager TaskFpsCallback, or SurfaceFlinger timestats fallback
//   pkg       uid -> package (IPackageManager) + package -> label
//   label     package -> label from the APK resources (AXML + resources.arsc)
//   procs     /proc scan (process table + initial foreground guess)
//   observer  IProcessObserver callbacks -> event channel -> worker
//   status    screen/battery saver/zen mode/battery level & charging
//   state     the monitor state + atomic publishing of system_status
mod codes;
mod dex;
mod focused;
mod fps;
mod label;
mod lock;
mod log;
mod observer;
mod pkg;
mod procs;
mod rbinder;
mod recent;
mod state;
mod status;
mod inotify;

use std::fs;

use std::thread;

use crate::codes::{Codes, codes, load_codes, set_codes};
use crate::log::{error, info, level_name, log_init, warn};
use crate::pkg::label_of;
use crate::state::seed;
use crate::status::init_status;

// rsbinder's `copy_c_string` references `process_vm_readv` unconditionally
// on Android, but bionic only exports it from API 23 and cargo-ndk links
// against the API 21 stub by default: undefined symbol at link time.
// Weak fallback issuing the raw syscall (kernel returns -errno on error,
// which is all the caller checks), so the caller-sid copy works on every
// API level; a strong libc definition wins where one is linked.
#[cfg(all(target_os = "android", target_arch = "aarch64"))]
core::arch::global_asm!(
    ".weak process_vm_readv",
    ".type process_vm_readv, @function",
    "process_vm_readv:",
    "mov x8, #270",
    "svc #0",
    "ret",
    ".size process_vm_readv, .-process_vm_readv",
);
#[cfg(all(target_os = "android", target_arch = "arm"))]
core::arch::global_asm!(
    ".weak process_vm_readv",
    ".type process_vm_readv, %function",
    ".thumb_func",
    "process_vm_readv:",
    "movw r7, #376",
    "svc 0",
    "bx lr",
    ".size process_vm_readv, .-process_vm_readv",
);
#[cfg(all(target_os = "android", target_arch = "x86_64"))]
core::arch::global_asm!(
    ".weak process_vm_readv",
    ".type process_vm_readv, @function",
    "process_vm_readv:",
    "mov r10, rcx",
    "mov rax, 310",
    "syscall",
    "ret",
    ".size process_vm_readv, .-process_vm_readv",
);
#[cfg(all(target_os = "android", target_arch = "x86"))]
core::arch::global_asm!(
    ".weak process_vm_readv",
    ".type process_vm_readv, @function",
    "process_vm_readv:",
    "mov eax, 377",
    "mov ebx, [esp+4]",
    "mov ecx, [esp+8]",
    "mov edx, [esp+12]",
    "mov esi, [esp+16]",
    "mov edi, [esp+20]",
    "mov ebp, [esp+24]",
    "int 0x80",
    "ret",
    ".size process_vm_readv, .-process_vm_readv",
);
#[cfg(all(target_os = "android", target_arch = "riscv64"))]
core::arch::global_asm!(
    ".weak process_vm_readv",
    ".type process_vm_readv, @function",
    "process_vm_readv:",
    "li a7, 270",
    "ecall",
    "ret",
    ".size process_vm_readv, .-process_vm_readv",
);

/// Configuration directory of the module.
pub(crate) const CFG_DIR: &str = "/data/adb/.config/AZenith";
/// Focused app (first line) + system status, published under API/ for
/// archdaemon and the manager app.
pub(crate) const STATUS_FILE: &str = "/data/adb/.config/AZenith/API/system_status";
/// Instance lock, shared with archdaemon's liveness probe/watcher.
pub(crate) const LOCK_FILE: &str = "/data/adb/.config/AZenith/binder_companion.lock";

fn main() {
    if unsafe { libc::getuid() } != 0 {
        eprintln!("run as root");
        std::process::exit(1);
    }
    if std::env::args().any(|a| a == "--clearlogs") {
        log::clear_logs();
        return;
    }
    // Self test: print the app_name that would be written to system_status.
    let args: Vec<String> = std::env::args().collect();
    if let Some(i) = args.iter().position(|a| a == "--label") {
        let Some(pkg) = args.get(i + 1) else {
            eprintln!("usage: {} --label <package>", args[0]);
            std::process::exit(2);
        };
        let t0 = std::time::Instant::now();
        println!("{}", label_of(pkg));
        eprintln!("({} ms)", t0.elapsed().as_millis());
        return;
    }
    // Self test: print the recents of the task manager.
    if args.iter().any(|a| a == "--recents") {
        let Some(c) = load_codes() else {
            eprintln!("load_codes_failed");
            std::process::exit(1);
        };
        set_codes(c);
        let known: Vec<String> = procs::scan_apps().iter().map(|a| a.pkg.clone()).collect();
        eprintln!("known={}", known.len());
        let code = codes().tasks;
        eprintln!("getTasks code={code}");
        let list = recent::task_packages(code, &known);
        let list = list.or_else(|| {
            let code = codes().recent_tasks;
            eprintln!("getRecentTasks code={code}");
            recent::recent_packages(code, &known)
        });
        match list {
            Some(list) => {
                eprintln!("OK_LIST={}", list.len());
                for p in &list {
                    println!("{p}");
                }
            }
            None => {
                eprintln!("recents_unavailable");
                std::process::exit(1);
            }
        }
        return;
    }
    // Self test: print the focused root task package and its live pid.
    if args.iter().any(|a| a == "--focused") {
        let Some(c) = load_codes() else {
            eprintln!("load_codes_failed");
            std::process::exit(1);
        };
        set_codes(c);
        match focused::probe() {
            Some((pkg, pid, uid)) => println!("{pkg} {pid} {uid}"),
            None => {
                eprintln!("focused_task_unavailable");
                std::process::exit(1);
            }
        }
        return;
    }
    let _ = fs::create_dir_all(CFG_DIR);
    let _ = fs::create_dir_all(format!("{CFG_DIR}/debug"));

    // stdin -> /dev/null, stdout/stderr -> sysmon.log. From here on every panic
    // message (and every abort from the C side) ends up in the log file.
    log::redirect_stdio();

    // Single instance: check before forking so the caller gets a real exit code.
    if lock::held_by_other(LOCK_FILE) {
        eprintln!("another instance is already running ({LOCK_FILE})");
        std::process::exit(1);
    }

    // Detach: fork + setsid + chdir("/"), no stdio reopen (already redirected).
    // The parent exits immediately with success.
    if unsafe { libc::daemon(0, 1) } != 0 {
        eprintln!("daemon() failed");
        std::process::exit(1);
    }

    // Take the instance lock for real. POSIX record locks are NOT inherited over
    // fork(), so this has to happen after daemon().
    let _lock = match lock::acquire(LOCK_FILE) {
        Some(l) => l,
        None => std::process::exit(1),
    };

    log_init();
    log::install_panic_hook();
    info!("daemon starting (pid {}, log level {})", std::process::id(), level_name());
    rbinder::init();
    fps::start();
    state::capture_previous();
    ensure_current_modes();

    // Degrade instead of exiting when binder cannot be resolved: callers
    // already treat missing services/codes as unavailable features.
    let c = match load_codes() {
        Some(c) => c,
        None => {
            error!("failed to resolve transaction codes from VDEX/DEX; continuing degraded");
            Codes::empty()
        }
    };
    set_codes(c);

    // All framework services are looked up lazily through the rsbinder
    // wrapper; a missing one only disables the features that need it.

    match rbinder::service("activity") {
        Some(am_binder) => observer::link_am_death(&am_binder),
        None => warn!("linkToDeath skipped: activity service unavailable via rsbinder"),
    }

    // The event worker has to be running before the observer is registered,
    // otherwise the first events would be dropped.
    observer::start();

    // Keep the recent list in sync with the task manager's recents.
    thread::spawn(move || {
        // getTasks returns the complete task list; getRecentTasks only returns
        // the focused task on Android 16 and is kept as the fallback.
        loop {
            thread::sleep(std::time::Duration::from_secs(2));
            state::cleanup_stale();
            let known = state::known_apps();
            let list = recent::task_packages(codes().tasks, &known)
                .or_else(|| recent::recent_packages(codes().recent_tasks, &known));
            if let Some(list) = list {
                state::set_recent(list);
            }
            // Last, so a task-list refresh cannot put a closed app back before
            // archdaemon sees the empty background_apps of this tick.
            state::process_pending_closes();
        }
    });

    match rbinder::service("activity") {
        Some(am_binder) if observer::register(&am_binder) => {
            info!("IProcessObserver registered with ActivityManager");
        }
        _ => {
            warn!("registerProcessObserver failed; continuing with focused-task polling only");
        }
    }

    // SIGTERM/SIGINT -> clean shutdown (the kernel releases the lock).
    thread::spawn(|| {
        let Ok(mut signals) = signal_hook::iterator::Signals::new([libc::SIGTERM, libc::SIGINT]) else {
            warn!("cannot install the signal handlers");
            return;
        };
        let Some(sig) = signals.forever().next() else { return };
        info!("received signal {sig}, shutting down");
        std::process::exit(0);
    });

    // The rsbinder thread pool was started by rbinder::init() above.
    init_status(); // display callback + screen/saver/zen/battery
    seed();        // process table + initial system_status/gameinfo
    focused::start(); // correct a foreground callback missed by AMS
    info!("ready, waiting for callbacks from AMS");
    let _ = rsbinder::ProcessState::join_thread_pool();
}

/// API/current_modes mirrors `auto_mode` from `config.json` for the manager
/// app, which polls it to tell Auto Mode from Manual Mode.
fn ensure_current_modes() {
    let dir = format!("{CFG_DIR}/API");
    let path = format!("{dir}/current_modes");
    if let Ok(existing) = fs::read_to_string(&path) {
        let trimmed = existing.trim();
        if !trimmed.is_empty() {
            state::mirror_to_app_api("current_modes", &format!("{trimmed}\n"));
            return;
        }
    }
    let _ = fs::create_dir_all(&dir);
    let state = if archconfig::load().auto_mode { "1" } else { "0" };
    let line = format!("{state}\n");
    if state::write_atomic(&path, &line) {
        state::mirror_to_app_api("current_modes", &line);
        info!("created API/current_modes = {state}");
    } else {
        warn!("failed to create API/current_modes");
    }
}
