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

//! AZenith Service Daemon — Rust rewrite of archdaemon.
//! CLI entry point.

mod android_ffi;
mod binder_ipc;
mod bypass;
mod cli;
mod config;
mod codes;
mod core;
mod daemon;
mod dex;
mod fileops;
mod gamelist;
mod io;
mod ipc;
mod label;
mod log;
mod module;
mod monitor;
mod profile;
mod preload;
mod proc;
mod profiles_bin;
mod rbinder;
mod recorder;
mod screenrec;
mod shell;
mod startup;
mod sysprop;
mod thermalcore_bin;
mod touchrec;
mod util;
mod version;

use crate::core::init_globals;
use crate::bypass::{
    check_bypass_compatibility, print_bypass_path_list, restore_pending, test_bypass_node_by_name,
};
use crate::cli::{
    clearlogs, expose_telemetry_access,
    grant_app_permissions, handle_add_rules, handle_config_get, handle_config_set,
    set_display_brightness,
    handle_generate_game_list, handle_log,
    handle_utility_call,
    handle_prelaunch, handle_verboselog, handle_profile, hidenotifications, print_help,
    printversion, require_daemon_running, restart_service, shownotifications,
    whitelist_oem_autolaunch,
};
use crate::daemon::main_daemon;

use std::env;
use std::os::raw::c_int;

macro_rules! is_cmd {
    ($arg:expr, $long:expr, $short:expr) => {
        $arg == $long || $arg == $short
    };
}

// rsbinder's `copy_c_string` references `process_vm_readv` unconditionally
// on Android, but bionic only exports it from API 23 and cargo-ndk links
// against the API 21 stub by default: undefined symbol at link time.
// Weak fallback issuing the raw syscall (kernel returns -errno on error,
// which is all the caller checks), so the caller-sid copy works on every
// API level; a strong libc definition wins where one is linked.
#[cfg(all(target_os = "android", target_arch = "aarch64"))]
::core::arch::global_asm!(
    ".weak process_vm_readv",
    ".type process_vm_readv, @function",
    "process_vm_readv:",
    "mov x8, #270",
    "svc #0",
    "ret",
    ".size process_vm_readv, .-process_vm_readv",
);
#[cfg(all(target_os = "android", target_arch = "arm"))]
::core::arch::global_asm!(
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
::core::arch::global_asm!(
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
::core::arch::global_asm!(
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
::core::arch::global_asm!(
    ".weak process_vm_readv",
    ".type process_vm_readv, @function",
    "process_vm_readv:",
    "li a7, 270",
    "ecall",
    "ret",
    ".size process_vm_readv, .-process_vm_readv",
);

fn real_main() -> c_int {
    let os_args: Vec<std::ffi::OsString> = env::args_os().collect();
    let prog = os_args
        .first()
        .and_then(|s| std::path::Path::new(s).file_name())
        .and_then(|n| n.to_str())
        .unwrap_or("");

    // Multicall compatibility shim for `sys.azenith-preloadbin` / `preloadbin` / `vmtouch`.
    if matches!(prog, "sys.azenith-preloadbin" | "preloadbin" | "vmtouch") {
        return crate::preload::cli::run_cli(
            &os_args[1..],
            crate::preload::cli::CliMode::StrictCompat,
        );
    }

    // Multicall: the former sys.azenith-profilesettings binary now lives
    // in this binary (module `profiles_bin`) and is reached by name.
    if prog == "sys.azenith-profilesettings" {
        let args: Vec<String> = os_args
            .iter()
            .map(|s| s.to_string_lossy().into_owned())
            .collect();
        return profiles_bin::run(args);
    }

    // Multicall: the former sys.azenith-rianixiathermalcore binary now
    // lives in this binary (module `thermalcore_bin`) and is reached by name.
    if prog == "sys.azenith-rianixiathermalcore" {
        let args: Vec<String> = os_args
            .iter()
            .map(|s| s.to_string_lossy().into_owned())
            .collect();
        return thermalcore_bin::daemon_entry::run(args);
    }

    // Multicall: thermal-collector observation tool, same treatment.
    if prog == "thermal-collector" {
        return thermalcore_bin::collector::run();
    }

    // Native `preload` subcommand (does not require root or daemon running).
    if os_args.get(1).and_then(|s| s.to_str()) == Some("preload") {
        return crate::preload::cli::run_cli(
            &os_args[2..],
            crate::preload::cli::CliMode::Subcommand,
        );
    }

    let args: Vec<String> = os_args
        .iter()
        .map(|s| s.to_string_lossy().into_owned())
        .collect();

    // Internal: child-process profile application (see profiles_bin::run_detached).
    if args.get(1).map(|s| s.as_str()) == Some("--profiles-run") {
        let mut run_args = vec!["sys.azenith-profilesettings".to_string()];
        run_args.extend(args[2..].iter().cloned());
        return profiles_bin::run(run_args);
    }

    // Internal: child-process thermal control loop (see thermalcore_bin::spawn_loop).
    if args.get(1).map(|s| s.as_str()) == Some("--thermal-run") {
        let mut run_args = vec!["sys.azenith-rianixiathermalcore".to_string()];
        run_args.extend(args[2..].iter().cloned());
        return thermalcore_bin::daemon_entry::run(run_args);
    }

    if unsafe { libc::getuid() } != 0 {
        eprintln!("\u{1b}[31mERROR:\u{1b}[0m Please run this program as root");
        return 1;
    }

    init_globals();

    if args.len() as i32 == 1 || is_cmd!(args[1], "--help", "-h") {
        print_help();
        return 0;
    }

    let cmd = &args[1];

    if is_cmd!(cmd, "--appactivity", "-actv") {
        open_app_main_activity();
        return 0;
    }
    if is_cmd!(cmd, "--run", "-r") {
        return main_daemon();
    }
    if is_cmd!(cmd, "--version", "-V") {
        printversion();
        return 0;
    }
    if is_cmd!(cmd, "--clearlogs", "-c") {
        clearlogs();
        return 0;
    }
    if is_cmd!(cmd, "--hidenotifications", "-hn") {
        hidenotifications();
        return 0;
    }
    if is_cmd!(cmd, "--shownotifications", "-sn") {
        shownotifications();
        return 0;
    }
    if is_cmd!(cmd, "--bypasspathlist", "-bpl") {
        print_bypass_path_list();
        return 0;
    }
    // Must not require the daemon: it is the recovery path for a dead/stuck state.
    if is_cmd!(cmd, "--restorepending", "-rp") {
        return restore_pending();
    }
    if is_cmd!(cmd, "--rerun", "-rr") {
        return restart_service();
    }
    if is_cmd!(cmd, "--setup-access", "-sa") {
        expose_telemetry_access();
        grant_app_permissions();
        whitelist_oem_autolaunch();
        return 0;
    }
    if cmd == "--whitelist-oem" {
        whitelist_oem_autolaunch();
        return 0;
    }
    if is_cmd!(cmd, "--set-brightness", "-sb") {
        let Some(raw) = args.get(2) else {
            eprintln!("Usage: {} --set-brightness <0.01..1.0>", args[0]);
            return 1;
        };
        let Ok(val) = raw.parse::<f32>() else {
            eprintln!("Invalid brightness value: {raw}");
            return 1;
        };
        return if set_display_brightness(val) { 0 } else { 1 };
    }
    if is_cmd!(cmd, "--touchrec", "-tr") {
        return touchrec::handle_touchrec_cli(&args);
    }
    // First-install applist generation: writes gamelist only when missing.
    // Like --config-*, needs root (checked above) but not the daemon.
    if cmd == "--generate-game-list" {
        return handle_generate_game_list();
    }
    if cmd == "--config-get" {
        return handle_config_get(
            args.len() as i32,
            args.iter().map(|s| s.as_str()).collect::<Vec<&str>>().as_slice(),
        );
    }
    if cmd == "--config-set" {
        return handle_config_set(
            args.len() as i32,
            args.iter().map(|s| s.as_str()).collect::<Vec<&str>>().as_slice(),
        );
    }
    if is_cmd!(cmd, "--add-rules", "-aR") {
        return handle_add_rules(
            args.len() as i32,
            args.iter().map(|s| s.as_str()).collect::<Vec<&str>>().as_slice(),
        );
    }
    // Starting thermalcore requires the main daemon to be alive.
    if cmd == "--set-thermalcore" && args.get(2).map(|s| s.as_str()) == Some("1")
        && !require_daemon_running()
    {
        return 1;
    }

    // Former sys.azenith-profilesettings utility commands, now zx flags.
    // Like --config-*, these need root (checked above) but not the daemon.
    if matches!(
        cmd.as_str(),
        "--set-governor"
            | "--set-performance-governor"
            | "--set-io-scheduler"
            | "--set-mali-governor"
            | "--set-thermalcore"
            | "--check-mali-path"
            | "--fstrim"
            | "--enable-dnd"
            | "--disable-dnd"
            | "--set-refresh-rates"
            | "--set-render"
            | "--prefs"
            | "--thermal-simulate"
            | "--thermal-replay"
            | "--thermal-train-bandit"
            | "--thermal-collect"
    ) {
        let needs_arg = matches!(
            cmd.as_str(),
            "--set-governor"
                | "--set-performance-governor"
                | "--set-io-scheduler"
                | "--set-mali-governor"
                | "--set-thermalcore"
                | "--set-refresh-rates"
                | "--set-render"
                | "--thermal-simulate"
                | "--thermal-replay"
                | "--thermal-train-bandit"
        );
        if needs_arg && args.len() < 3 {
            eprintln!("Usage: {cmd} <VALUE>");
            return 1;
        }
        if cmd == "--thermal-simulate" {
            return thermalcore_bin::daemon_entry::run(vec![
                "sys.azenith-rianixiathermalcore".to_string(),
                "--simulate".to_string(),
                args[2].clone(),
            ]);
        }
        if cmd == "--thermal-replay" {
            return thermalcore_bin::daemon_entry::run(vec![
                "sys.azenith-rianixiathermalcore".to_string(),
                "--replay".to_string(),
                args[2].clone(),
            ]);
        }
        if cmd == "--thermal-train-bandit" {
            if args.len() < 4 {
                eprintln!("Usage: --thermal-train-bandit <FILE> <OUTPUT>");
                return 1;
            }
            return thermalcore_bin::daemon_entry::run(vec![
                "sys.azenith-rianixiathermalcore".to_string(),
                "--train-bandit".to_string(),
                args[2].clone(),
                args[3].clone(),
            ]);
        }
        if cmd == "--thermal-collect" {
            return thermalcore_bin::collector::run();
        }
        let arg = if needs_arg { args[2].as_str() } else { "" };
        return handle_utility_call(cmd, arg);
    }

    // Commands below require the daemon to be running
    if !require_daemon_running() {
        return 1;
    }

    if is_cmd!(cmd, "--profile", "-p") {
        return handle_profile(args.len() as i32, args.iter().map(|s| s.as_str()).collect::<Vec<&str>>().as_slice());
    }
    if is_cmd!(cmd, "--prelaunch", "-pl") {
        return handle_prelaunch(args.len() as i32, args.iter().map(|s| s.as_str()).collect::<Vec<&str>>().as_slice());
    }
    if is_cmd!(cmd, "--log", "-l") {
        return handle_log(args.len() as i32, args.iter().map(|s| s.as_str()).collect::<Vec<&str>>().as_slice());
    }
    if is_cmd!(cmd, "--verboselog", "-vl") {
        return handle_verboselog(args.len() as i32, args.iter().map(|s| s.as_str()).collect::<Vec<&str>>().as_slice());
    }
    if is_cmd!(cmd, "--checkbypasschg", "-cbc") {
        return check_bypass_compatibility();
    }
    if is_cmd!(cmd, "--testbypass", "-tb") {
        if (args.len() as i32) < 3 {
            eprintln!("\u{1b}[31mERROR:\u{1b}[0m Missing node name. Use: --testbypass <NODE_NAME> or --testbypass --path=<NODE_NAME>");
            return 1;
        }
        let mut name: &str = &args[2];
        if name.starts_with("--path=") {
            name = &name[7..];
        }
        return test_bypass_node_by_name(name);
    }

    eprintln!("\u{1b}[31mERROR:\u{1b}[0m Unknown command: {cmd}");
    1
}

fn open_app_main_activity() {
    crate::shell::run_tool(
        "am",
        &["start", "-a", "android.intent.action.MAIN", "zx.azenith/.MainActivity"],
    );
}

fn main() {
    std::process::exit(real_main());
}
