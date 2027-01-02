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

//! CLI command handlers.

use crate::core::{
    LogLevel, ProfileMode, PROFILE_MODE,
};
use crate::io::check_running_state;
use crate::log::{external_log, external_vlog};
use crate::{log_fatal, log_info, log_warn};
use crate::sysprop::set;
use crate::fileops;
use crate::util::notify;

use std::os::raw::c_int;

// ---------------------------------------------------------------------------
// handle_config_get / handle_config_set
// ---------------------------------------------------------------------------
pub fn handle_config_get(argc: i32, argv: &[&str]) -> c_int {
    if argc < 3 || argv[2].is_empty() {
        eprintln!("Usage: --config-get <KEY>");
        return 1;
    }
    if !std::path::Path::new(archconfig::CONFIG_PATH).exists() {
        crate::startup::migrate_props_to_json_once();
    }
    let key = argv[2];
    let cfg = archconfig::load();
    match cfg.get_key(key) {
        Ok(val) => {
            println!("{val}");
            0
        }
        Err(err) => {
            eprintln!("ERROR: {err}");
            1
        }
    }
}

pub fn handle_config_set(argc: i32, argv: &[&str]) -> c_int {
    if argc < 4 || argv[2].is_empty() {
        eprintln!("Usage: --config-set <KEY> <VALUE>");
        return 1;
    }
    if !std::path::Path::new(archconfig::CONFIG_PATH).exists() {
        crate::startup::migrate_props_to_json_once();
    }
    let key = argv[2];
    let val = argv[3];

    let mut set_err: Option<String> = None;
    let res = archconfig::update(|cfg| {
        if let Err(e) = cfg.set_key(key, val) {
            set_err = Some(e);
        }
    });

    if let Some(err) = set_err {
        eprintln!("ERROR: {err}");
        return 1;
    }
    if let Err(err) = res {
        eprintln!("ERROR: failed to write config.json: {err}");
        return 1;
    }
    0
}

// ---------------------------------------------------------------------------
// handle_utility_call — former sys.azenith-profilesettings commands, now
// flags on this CLI (zx --set-governor <gov>, zx --set-render <type>, ...).
// `arg` is "" for the no-argument commands.
// ---------------------------------------------------------------------------
pub fn handle_utility_call(cmd: &str, arg: &str) -> c_int {
    use crate::profiles_bin::utility;
    match cmd {
        "--set-governor" | "--set-performance-governor" => utility::setsgov(arg),
        "--set-io-scheduler" => utility::sets_io(arg),
        "--set-mali-governor" => utility::sets_mali_gov(arg),
        "--set-thermalcore" => utility::setthermalcore(arg),
        "--check-mali-path" => utility::check_mali_path(),
        "--fstrim" => utility::fstrim(),
        "--enable-dnd" => utility::enable_dnd(),
        "--disable-dnd" => utility::disable_dnd(),
        "--set-refresh-rates" => utility::setrefreshrates(arg),
        "--set-render" => utility::setrender(arg),
        "--prefs" => {
            crate::profiles_bin::prefs::prefsettings();
            unsafe { libc::sync() };
        }
        _ => return 1,
    }
    0
}

/// Per-package fps rules file read by sysdaemon's fps supervisor.
pub const FPS_RULES_PATH: &str = "/data/adb/.config/AZenith/debug/fps_rules";

// ---------------------------------------------------------------------------
// handle_add_rules
// ---------------------------------------------------------------------------
pub fn handle_add_rules(argc: i32, argv: &[&str]) -> c_int {
    if argc < 4 || argv[2].trim().is_empty() || argv[3].trim().is_empty() {
        eprintln!("Usage: -aR <PACKAGE> <RULE>");
        return 1;
    }
    let pkg = argv[2].trim();
    let rule_arg = argv[3].trim();
    let rule = if rule_arg.eq_ignore_ascii_case("nouprobe") {
        "noUprobe"
    } else {
        eprintln!("ERROR: unknown fps rule {rule_arg} (known: noUprobe)");
        return 1;
    };

    let existing = std::fs::read_to_string(FPS_RULES_PATH).unwrap_or_default();
    let mut lines: Vec<String> = existing
        .lines()
        .filter(|line| {
            let mut it = line.split_whitespace();
            it.next().is_some_and(|p| p != pkg)
        })
        .map(str::to_string)
        .collect();
    lines.push(format!("{pkg} {rule}"));

    if let Some(parent) = std::path::Path::new(FPS_RULES_PATH).parent() {
        if let Err(err) = std::fs::create_dir_all(parent) {
            eprintln!("ERROR: failed to create rules dir: {err}");
            return 1;
        }
    }
    if let Err(err) = std::fs::write(FPS_RULES_PATH, format!("{}\n", lines.join("\n"))) {
        eprintln!("ERROR: failed to write fps rules: {err}");
        return 1;
    }
    println!("fps rule added: {pkg} {rule}");
    0
}

// ---------------------------------------------------------------------------
// handle_prelaunch
// ---------------------------------------------------------------------------
fn is_pkg_in_applist(pkg: &str) -> bool {
    let Ok(raw) = std::fs::read_to_string(crate::core::GAMELIST) else {
        return false;
    };
    serde_json::from_str::<serde_json::Value>(&raw)
        .ok()
        .and_then(|v| v.as_object().map(|m| m.contains_key(pkg)))
        .unwrap_or(false)
}

pub fn handle_prelaunch(argc: i32, argv: &[&str]) -> c_int {
    if argc < 3 || argv[2].trim().is_empty() {
        eprintln!("Usage: --prelaunch <PACKAGE_NAME>");
        return 1;
    }
    let pkg = argv[2].trim();
    if !is_pkg_in_applist(pkg) {
        eprintln!("ERROR: package '{pkg}' is not in applist");
        return 1;
    }
    let target = crate::core::PRELAUNCH_FILE;
    let tmp = format!("{target}.tmp");
    if let Err(e) = std::fs::write(&tmp, format!("{pkg}\n")).and_then(|_| std::fs::rename(&tmp, target)) {
        let _ = std::fs::remove_file(&tmp);
        eprintln!("ERROR: failed to trigger prelaunch for {pkg}: {e}");
        return 1;
    }

    // Wait for archdaemon's inotify handler to apply renderer/downscale/per-app overrides
    // and unlink PRELAUNCH_FILE as acknowledgement before `am start` runs.
    let start = std::time::Instant::now();
    let timeout = std::time::Duration::from_millis(2500);
    while std::path::Path::new(target).exists() {
        if start.elapsed() >= timeout {
            let _ = std::fs::remove_file(target);
            break;
        }
        std::thread::sleep(std::time::Duration::from_millis(10));
    }
    0
}

// ---------------------------------------------------------------------------
// handle_generate_game_list
// ---------------------------------------------------------------------------
pub fn handle_generate_game_list() -> c_int {
    match crate::gamelist::generate_game_list() {
        Ok(Some(count)) => {
            println!(
                "game list generated: {count} game(s) -> {}",
                crate::core::GAMELIST
            );
            0
        }
        Ok(None) => {
            println!(
                "game list already exists, skipping: {}",
                crate::core::GAMELIST
            );
            0
        }
        Err(e) => {
            eprintln!("ERROR: failed to generate game list: {e}");
            1
        }
    }
}

// ---------------------------------------------------------------------------
// handle_profile
// ---------------------------------------------------------------------------
pub fn handle_profile(argc: i32, argv: &[&str]) -> c_int {
    if argc < 3 || argv[2].is_empty() {
        eprintln!("ERROR: Missing profile number. Use --profile <1|2|3>");
        return 1;
    }

    let cfg = archconfig::load();

    if cfg.auto_mode {
        eprintln!("ERROR: Auto Mode is enabled.\n       Manual profile selection is blocked.");
        return 1;
    }

    let profile = argv[2];

    match profile {
        "0" => {
            log_warn!("cli", "profile apply rejected number=0 reason=initialize-only");
            println!("WARN: Cannot Apply Profile 0 (Initialize)");
        }
        "1" => {
            log_info!("cli", "profile apply requested profile=performance source=cli");
            if cfg.cpu_limit {
                set("sys.azenith.litemode", "1");
            } else {
                set("sys.azenith.litemode", "0");
            }
            // Need DaemonContext for run_profiler - but this is CLI-only
            // For CLI, we call run_profiler with a temporary context
            let mut ctx = crate::core::DaemonContext::new();
            ctx.config = cfg;
            crate::profile::run_profiler(ProfileMode::PerformanceProfile as i32, &mut ctx);
            notify("Performance Profile", "System is now at Powerful state", false, 0, None);
            println!("Applying Performance Profile");
        }
        "2" => {
            log_info!("cli", "profile apply requested profile=balanced source=cli");
            let mut ctx = crate::core::DaemonContext::new();
            ctx.config = cfg;
            crate::profile::run_profiler(ProfileMode::BalancedProfile as i32, &mut ctx);
            notify("Balanced Profile", "System is now at Optimal state", false, 0, None);
            println!("Applying Balanced Profile");
        }
        "3" => {
            log_info!("cli", "profile apply requested profile=eco source=cli");
            let mut ctx = crate::core::DaemonContext::new();
            ctx.config = cfg;
            crate::profile::run_profiler(ProfileMode::EcoMode as i32, &mut ctx);
            notify("ECO Mode", "System is now at Endurance state", false, 0, None);
            println!("Applying Eco Mode");
        }
        _ => {
            eprintln!("Invalid profiles.");
            return 1;
        }
    }

    0
}

// ---------------------------------------------------------------------------
// handle_log
// ---------------------------------------------------------------------------
pub fn handle_log(argc: i32, argv: &[&str]) -> c_int {
    if argc < 5 {
        eprintln!("Usage: --log <TAG> <LEVEL> <MESSAGE>\nLevels: 0=DEBUG, 1=INFO, 2=WARN, 3=ERROR, 4=FATAL");
        return 1;
    }

    let tag = argv[2];
    let level_str = argv[3];

    let level: i32 = level_str.parse().unwrap_or(-1);
    if level < LogLevel::Debug as i32 || level > LogLevel::Fatal as i32 {
        eprintln!("ERROR: Invalid log level '{level_str}' (valid 0..4)");
        return 1;
    }

    let mut message = String::new();
    for (i, arg) in argv.iter().enumerate().skip(4) {
        if i > 4 {
            message.push(' ');
        }
        message.push_str(arg);
    }

    external_log(level, tag, &message, format_args!(""));
    0
}

// ---------------------------------------------------------------------------
// handle_verboselog
// ---------------------------------------------------------------------------
pub fn handle_verboselog(argc: i32, argv: &[&str]) -> c_int {
    if argc < 5 {
        eprintln!("Usage: --log <TAG> <LEVEL> <MESSAGE>\nLevels: 0=DEBUG, 1=INFO, 2=WARN, 3=ERROR, 4=FATAL");
        return 1;
    }

    let tag = argv[2];
    let level_str = argv[3];

    let level: i32 = level_str.parse().unwrap_or(-1);
    if level < LogLevel::Debug as i32 || level > LogLevel::Fatal as i32 {
        eprintln!("ERROR: Invalid log level '{level_str}' (valid 0..4)");
        return 1;
    }

    let mut message = String::new();
    for (i, arg) in argv.iter().enumerate().skip(4) {
        if i > 4 {
            message.push(' ');
        }
        message.push_str(arg);
    }

    external_vlog(level, tag, &message, format_args!(""));
    0
}

// ---------------------------------------------------------------------------
// printversion
// ---------------------------------------------------------------------------
pub fn printversion() {
    println!("{}", crate::module::full_version());
}

// ---------------------------------------------------------------------------
// print_help
// ---------------------------------------------------------------------------
pub fn print_help() {
    let ver = crate::module::full_version();
    println!("AZenith Daemon CLI (by @Zexshia)");
    println!("Version: {}", ver);
    println!();
    println!("Usage: sys.azenith-service [options]");
    println!();
    println!("Options:");
    println!("     -r,    --run              Start AZenith daemon service");
    println!();
    println!("     -p,    --profile <1|2|3>  Apply AZenith profiles via CLI");
    println!("                               1 : Performance");
    println!("                               2 : Balanced");
    println!("                               3 : Eco Mode");
    println!();
    println!("     -l,    --log <TAG> <LVL> <MSG>");
    println!("                               Write a log message via AZenith logging service");
    println!("                               LEVELs: 0=DEBUG, 1=INFO, 2=WARN, 3=ERROR, 4=FATAL");
    println!();
    println!("     -vl,   --verboselog <TAG> <LVL> <MSG>");
    println!("                               Write a verbose log message via AZenith logging service");
    println!();
    println!("     -actv, --appactivity      Open AZenith App Main Activity");
    println!();
    println!("     -cbc,  --checkbypasschg   Check standby charge compatibility");
    println!("     -tb,   --testbypass <NODE> Test specific standby charge node for 10 seconds");
    println!("                                (or --testbypass --path=NODE_NAME)");
    println!();
    println!("     -bpl,  --bypasspathlist   Show all embedded standby charge paths");
    println!("     -rp,   --restorepending   Undo a standby charge node left ON by an interrupted test");
    println!();
    println!("            --config-get <KEY> Read a configuration field from config.json");
    println!("            --config-set <KEY> <VAL>");
    println!("                               Update a configuration field in config.json");
    println!("     -aR,   --add-rules <PKG> <RULE>");
    println!("                               Add a per-package fps rule (known: noUprobe)");
    println!("            --set-governor <GOV> Set CPU governor now (alias --set-performance-governor)");
    println!("            --set-io-scheduler <SCHED>");
    println!("                               Set block I/O scheduler now");
    println!("            --set-mali-governor <GOV>");
    println!("                               Set Mali GPU governor now");
    println!("            --set-thermalcore <0|1>");
    println!("                               Start/stop thermalcore daemon");
    println!("            --check-mali-path  Print whether a Mali GPU devfreq path exists");
    println!("            --fstrim           Trim filesystems now");
    println!("            --enable-dnd / --disable-dnd");
    println!("                               Toggle Do Not Disturb now");
    println!("            --set-refresh-rates <HZ>");
    println!("                               Apply a display refresh rate now");
    println!("            --set-render <TYPE> Set HWUI/RenderEngine renderer now");
    println!("            --prefs            Apply preference tweaks now");
    println!("            --thermal-simulate <FILE>");
    println!("                               Run thermal simulator on a trace file");
    println!("            --thermal-replay <FILE>");
    println!("                               Replay a thermal-decisions.jsonl log offline");
    println!("            --thermal-train-bandit <FILE> <OUTPUT>");
    println!("                               Build a bandit prior from replay windows");
    println!("            --thermal-collect  Run thermal dataset collector (observe-only)");
    println!("     -pl,   --prelaunch <PKG>  Apply per-app config before launching a game");
    println!("            --generate-game-list");
    println!("                               Generate applist from installed game apps (first install only)");
    println!();
    println!("     preload [OPTIONS] <PATHS> Run vmtouch-compatible page-cache preloader");
    println!("                               Use 'sys.azenith-service preload --help' for options");
    println!();
    println!("     -V,    --version          Show AZenith current version");
    println!();
    println!("     -h,    --help             Display this help message and exit");
    println!();
    println!("Examples:");
    println!("     sys.azenith-service --run");
    println!("     sys.azenith-service --profile 2");
    println!("     sys.azenith-service --bypasspathlist");
    println!("     sys.azenith-service --help");
}

// ---------------------------------------------------------------------------
// require_daemon_running
// ---------------------------------------------------------------------------
pub fn require_daemon_running() -> bool {
    // check_running_state() returns true when it can acquire the lock,
    // i.e. when no daemon holds it (daemon not running). It returns false
    // when the daemon holds the lock (daemon running).
    if check_running_state() {
        eprintln!("\u{1b}[31mERROR:\u{1b}[0m AZenith daemon is not running.\nRun: sys.azenith-service --run");
        return false;
    }
    true
}

// ---------------------------------------------------------------------------
// clearlogs
// ---------------------------------------------------------------------------
pub fn clearlogs() {
    // Remove debug log files matching AZenith*.*
    if let Ok(entries) = std::fs::read_dir("/data/adb/.config/AZenith/debug") {
        for entry in entries.flatten() {
            let path = entry.path();
            if let Some(name) = path.file_name().and_then(|n| n.to_str()) {
                if name.starts_with("AZenith") && name.contains('.') {
                    let _ = std::fs::remove_file(&path);
                }
            }
        }
    }
    // Remove sysmon files
    if let Ok(entries) = std::fs::read_dir("/data/adb/.config/AZenith") {
        for entry in entries.flatten() {
            let path = entry.path();
            if let Some(name) = path.file_name().and_then(|n| n.to_str()) {
                if name.starts_with("sysmon.") {
                    let _ = std::fs::remove_file(&path);
                }
            }
        }
    }
    log_info!("cli", "cleared all log files and rotated generations");
    crate::shell::am_broadcast(
        "zx.azenith.ACTION_MANAGE",
        "zx.azenith/.receiver.ZenithReceiver",
        &["--ez", "clearall", "true"],
    );
}

// ---------------------------------------------------------------------------
// restart_service
// ---------------------------------------------------------------------------
pub fn restart_service() -> c_int {
    if unsafe { libc::daemon(0, 0) } != 0 {
        log_fatal!("restart", "daemonize failed errno={}", std::io::Error::last_os_error());
        return 1;
    }
    // Direct in-process call from this detached child: no sub-binary.
    crate::profiles_bin::utility::restartservice();
    0
}

// ---------------------------------------------------------------------------
// shownotifications
// ---------------------------------------------------------------------------
pub fn shownotifications() {
    let Ok(fp) = std::fs::File::open(PROFILE_MODE) else {
        return;
    };
    use std::io::BufRead;
    let profile: i32 = std::io::BufReader::new(fp).lines()
        .filter_map(|l| l.ok())
        .find_map(|l| l.trim().parse::<i32>().ok())
        .unwrap_or(0);

    match profile {
        1 => notify("Performance Profile", "System is now at Powerful state", false, 0, None),
        2 => notify("Balanced Profile", "System is now at Optimal state", false, 0, None),
        3 => notify("ECO Mode", "System is now at Endurance state", false, 0, None),
        _ => {}
    }
}

// ---------------------------------------------------------------------------
// hidenotifications
// ---------------------------------------------------------------------------
pub fn hidenotifications() {
    crate::shell::am_broadcast(
        "zx.azenith.ACTION_MANAGE",
        "zx.azenith/.receiver.ZenithReceiver",
        &["--ez", "clearall", "true"],
    );
}

// ---------------------------------------------------------------------------
// expose_telemetry_access
// ---------------------------------------------------------------------------
pub fn expose_telemetry_access() {
    let cpu_nodes = [
        "scaling_cur_freq", "cpuinfo_cur_freq",
        "cpuinfo_max_freq", "cpuinfo_min_freq",
        "scaling_max_freq", "scaling_min_freq",
    ];
    let gpu_nodes = [
        "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage",
        "/sys/class/kgsl/kgsl-3d0/gpubusy",
        "/sys/class/kgsl/kgsl-3d0/devfreq/cur_freq",
        "/sys/class/kgsl/kgsl-3d0/devfreq/max_freq",
        "/sys/kernel/gpu/gpu_busy",
        "/sys/kernel/gpu/gpu_clock",
        "/sys/kernel/gpu/gpu_max_clock",
        "/sys/module/ged/parameters/gpu_loading",
        "/sys/kernel/ged/hal/gpu_utilization",
        "/sys/kernel/ged/hal/ged_kpi",
        "/proc/mali/utilization",
        "/proc/gpufreq/gpufreq_var_dump",
        "/proc/gpufreqv2/gpufreq_status",
        "/sys/class/misc/mali0/device/utilization",
        "/sys/devices/platform/mali/utilization",
    ];
    let devfreq_nodes = [
        "cur_freq", "max_freq", "min_freq", "load", "utilization",
    ];

    // Never create the app data dir as root: if the manager APK is not
    // installed yet, a root-owned /data/data/zx.azenith survives install
    // on some ROMs and the app can no longer write its own data dir.
    if std::path::Path::new("/data/data/zx.azenith").exists() {
        fileops::create_dir_all_best_effort("/data/data/zx.azenith/API");
    }
    fileops::create_dir_all_best_effort("/data/adb/.config/AZenith/API");
    archconfig::sync_mirror();
    if let Ok(content) = std::fs::read_to_string(crate::core::GAMELIST) {
        let _ = crate::io::write2file(crate::core::GAMELIST_APP, false, false, &content);
    }
    // Remove legacy transient IPC mirrors superseded by rsbinder services.
    for obsolete in [
        "/data/data/zx.azenith/API/current_profile",
        "/data/data/zx.azenith/API/gameinfo",
        "/data/data/zx.azenith/API/current_modes",
        "/data/data/zx.azenith/API/record_state",
        "/data/data/zx.azenith/API/screenrec_state",
        "/data/data/zx.azenith/API/current_fps",
        "/data/data/zx.azenith/API/system_status",
        "/data/data/zx.azenith/API/rr_modes.json",
    ] {
        let _ = std::fs::remove_file(obsolete);
    }
    chmod("/data/data/zx.azenith/API", 0o777);
    chmodg("/data/data/zx.azenith/API/*", 0o644);
    chmodg("/data/adb/.config/AZenith/API/*", 0o644);

    // Repair root-owned shared_prefs left behind by older sysdaemon builds so
    // SharedPreferences (e.g. app_prefs.xml / settings.xml) remain writable.
    if let (Ok(app_meta), Ok(sp_meta)) = (
        std::fs::metadata("/data/data/zx.azenith"),
        std::fs::metadata("/data/data/zx.azenith/shared_prefs"),
    ) {
        use std::os::unix::fs::MetadataExt;
        if app_meta.uid() != 0 && sp_meta.uid() == 0 {
            let owner = format!("{}:{}", app_meta.uid(), app_meta.gid());
            crate::shell::run_tool("chown", &["-R", &owner, "/data/data/zx.azenith/shared_prefs"]);
            chmod("/data/data/zx.azenith/shared_prefs", 0o771);
            crate::shell::run_tool("restorecon", &["-R", "/data/data/zx.azenith/shared_prefs"]);
            log_info!("cli", "repaired root-owned shared_prefs owner={owner}");
        }
    }

    for node in &cpu_nodes {
        let path = format!("/sys/devices/system/cpu/cpu[0-9]*/cpufreq/{node}");
        chmodg(&path, 0o444);
    }
    chmod("/proc/stat", 0o444);

    chmod("/sys/kernel/ged", 0o755);
    chmod("/sys/kernel/ged/hal", 0o755);
    for node in &gpu_nodes {
        chmod(node, 0o444);
    }

    for node in &devfreq_nodes {
        let path = format!("/sys/class/devfreq/*/{node}");
        chmodg(&path, 0o444);
    }

    chmodg("/sys/class/thermal/thermal_zone*/temp", 0o444);

    log_info!("cli", "telemetry access exposed");
}

// ---------------------------------------------------------------------------
// grant_app_permissions
// ---------------------------------------------------------------------------
fn binder_grant_runtime(pkg: &str, perm: &str, user_id: i32) -> bool {
    let code = crate::codes::code(crate::codes::Q_PM_GRANT);
    if code != 0 {
        if let Some(svc) = crate::rbinder::service("package") {
            if crate::rbinder::transact("package", &svc, code, |parcel| {
                let _ = parcel.write(pkg);
                let _ = parcel.write(perm);
                let _ = parcel.write_i32(user_id);
            })
            .is_some()
            {
                return true;
            }
        }
    }
    crate::shell::run_tool("pm", &["grant", pkg, perm])
}

fn binder_appops_set(pkg: &str, opstr: &str, uid: Option<i32>) -> bool {
    // MODE_ALLOWED = 0. Op codes resolve from AppOpsManager static ints;
    // the numeric pass-through ("10022") stays a literal.
    let op_code: i32 = if opstr == "10022" {
        10022
    } else {
        let query: &'static str = match opstr {
            "query_all_packages" => "android.app.AppOpsManager::OP_QUERY_ALL_PACKAGES",
            "GET_INSTALLED_APPS" => "android.app.AppOpsManager::OP_GET_INSTALLED_APPS",
            other => crate::codes::OP_QUERIES
                .iter()
                .find(|(k, _)| *k == other)
                .map(|(_, q)| *q)
                .unwrap_or(""),
        };
        if query.is_empty() {
            0
        } else {
            crate::codes::code(query) as i32
        }
    };
    if op_code != 0 {
        if let Some(uid) = uid {
            let code = crate::codes::code(crate::codes::Q_APPOPS_SETMODE);
            if code != 0 {
                if let Some(svc) = crate::rbinder::service("appops") {
                    if crate::rbinder::transact("appops", &svc, code, |parcel| {
                        let _ = parcel.write_i32(op_code);
                        let _ = parcel.write_i32(uid);
                        let _ = parcel.write(pkg);
                        let _ = parcel.write_i32(0);
                    })
                    .is_some()
                    {
                        return true;
                    }
                }
            }
        }
    }
    crate::shell::run_tool("appops", &["set", pkg, opstr, "allow"])
}

fn binder_add_whitelist(pkg: &str, user_id: i32) -> bool {
    let mut code = crate::codes::code(crate::codes::Q_DEVICEIDLE_WL);
    if code == 0 {
        code = crate::codes::code(crate::codes::Q_DEVICEIDLE_WL_LEGACY);
    }
    if code != 0 {
        if let Some(svc) = crate::rbinder::service("deviceidle") {
            if crate::rbinder::transact("deviceidle", &svc, code, |parcel| {
                let pkgs = [pkg];
                let _ = parcel.write_slice_size(Some(&pkgs));
                for one in pkgs {
                    let _ = parcel.write(one);
                }
                let _ = parcel.write_i32(user_id);
            })
            .is_some()
            {
                return true;
            }
        }
    }
    let entry = format!("+{pkg}");
    crate::shell::run_tool("dumpsys", &["deviceidle", "whitelist", &entry])
}

pub fn grant_app_permissions() {
    let pkg = "zx.azenith";
    let user_id = crate::util::current_user_id();
    let uid = std::fs::metadata("/data/data/zx.azenith").ok().map(|m| {
        use std::os::unix::fs::MetadataExt;
        m.uid() as i32
    });

    const PERMS: [&str; 9] = [
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.POST_NOTIFICATIONS",
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.WRITE_SECURE_SETTINGS",
        "android.permission.PACKAGE_USAGE_STATS",
        "android.permission.BATTERY_STATS",
        "android.permission.DUMP",
        "android.permission.QUERY_ALL_PACKAGES",
        "com.android.permission.GET_INSTALLED_APPS",
    ];
    for perm in PERMS {
        binder_grant_runtime(pkg, perm, user_id);
    }
    const OPS: [&str; 11] = [
        "SYSTEM_ALERT_WINDOW",
        "WRITE_SETTINGS",
        "GET_USAGE_STATS",
        "RUN_IN_BACKGROUND",
        "RUN_ANY_IN_BACKGROUND",
        "ACCESS_RESTRICTED_SETTINGS",
        "android:query_all_packages",
        "query_all_packages",
        "android:get_installed_apps",
        "GET_INSTALLED_APPS",
        "10022",
    ];
    for op in OPS {
        binder_appops_set(pkg, op, uid);
    }

    binder_add_whitelist(pkg, user_id);
    crate::shell::run_tool(
        "cmd",
        &[
            "notification",
            "allow_listener",
            "zx.azenith/zx.azenith.ui.sidepanel.ZXSidePanelMediaListenerService",
        ],
    );

    log_info!("cli", "app permissions granted");
}

const ZTE_AUTOLAUNCH_DB: &str = "/data/system/autoLaunch.db";
const ZTE_AUTOLAUNCH_CACHES: [&str; 2] = [
    "/data/system/autolaunch_cache",
    "/data/system/autolaunch_othertarget_cache",
];

/// Dynamically loaded SQLite3 C API (Android ships `/system/lib{64,}/libsqlite.so`,
/// avoiding any dependency on a `/system/bin/sqlite3` CLI binary).
struct SqliteLib {
    handle: *mut std::ffi::c_void,
    open_v2: unsafe extern "C" fn(
        *const std::os::raw::c_char,
        *mut *mut std::ffi::c_void,
        std::os::raw::c_int,
        *const std::os::raw::c_char,
    ) -> std::os::raw::c_int,
    busy_timeout: unsafe extern "C" fn(
        *mut std::ffi::c_void,
        std::os::raw::c_int,
    ) -> std::os::raw::c_int,
    exec: unsafe extern "C" fn(
        *mut std::ffi::c_void,
        *const std::os::raw::c_char,
        Option<unsafe extern "C" fn()>,
        *mut std::ffi::c_void,
        *mut *mut std::os::raw::c_char,
    ) -> std::os::raw::c_int,
    changes: unsafe extern "C" fn(*mut std::ffi::c_void) -> std::os::raw::c_int,
    free: unsafe extern "C" fn(*mut std::ffi::c_void),
    close: unsafe extern "C" fn(*mut std::ffi::c_void) -> std::os::raw::c_int,
}

impl Drop for SqliteLib {
    fn drop(&mut self) {
        if !self.handle.is_null() {
            unsafe { libc::dlclose(self.handle) };
        }
    }
}

impl SqliteLib {
    fn load() -> Option<Self> {
        use std::ffi::CString;
        const CANDIDATES: &[&str] = &[
            "libsqlite.so",
            "/system/lib64/libsqlite.so",
            "/system/lib/libsqlite.so",
            "libsqlite3.so",
        ];
        let mut handle = std::ptr::null_mut();
        for lib in CANDIDATES {
            let Ok(c) = CString::new(*lib) else { continue };
            let h = unsafe { libc::dlopen(c.as_ptr(), libc::RTLD_NOW | libc::RTLD_LOCAL) };
            if !h.is_null() {
                handle = h;
                break;
            }
        }
        if handle.is_null() {
            return None;
        }
        unsafe fn sym(
            handle: *mut std::ffi::c_void,
            name: &[u8],
        ) -> Option<*mut std::ffi::c_void> {
            let ptr = unsafe { libc::dlsym(handle, name.as_ptr() as *const std::os::raw::c_char) };
            if ptr.is_null() { None } else { Some(ptr) }
        }
        unsafe {
            let (Some(open_v2), Some(busy_timeout), Some(exec), Some(changes), Some(free), Some(close)) = (
                sym(handle, b"sqlite3_open_v2\0"),
                sym(handle, b"sqlite3_busy_timeout\0"),
                sym(handle, b"sqlite3_exec\0"),
                sym(handle, b"sqlite3_changes\0"),
                sym(handle, b"sqlite3_free\0"),
                sym(handle, b"sqlite3_close\0"),
            ) else {
                libc::dlclose(handle);
                return None;
            };
            Some(Self {
                handle,
                open_v2: std::mem::transmute(open_v2),
                busy_timeout: std::mem::transmute(busy_timeout),
                exec: std::mem::transmute(exec),
                changes: std::mem::transmute(changes),
                free: std::mem::transmute(free),
                close: std::mem::transmute(close),
            })
        }
    }
}

fn whitelist_zte_autolaunch_at(db_path: &str, cache_paths: &[&str]) -> Result<i32, String> {
    use std::ffi::{CStr, CString};
    const SQLITE_OK: i32 = 0;
    const SQLITE_OPEN_READWRITE: i32 = 0x0000_0002;
    const SQL: &str =
        "UPDATE wakup_block SET blocked = 0 WHERE (pkgName = 'zx.azenith' OR callerPkgName = 'zx.azenith') AND blocked != 0;";

    let sqlite = SqliteLib::load().ok_or_else(|| "libsqlite.so unavailable".to_string())?;
    let c_path = CString::new(db_path).map_err(|_| "invalid db path".to_string())?;
    let c_sql = CString::new(SQL).map_err(|_| "invalid sql".to_string())?;

    let mut db: *mut std::ffi::c_void = std::ptr::null_mut();
    let open_rc = unsafe {
        (sqlite.open_v2)(
            c_path.as_ptr(),
            &mut db,
            SQLITE_OPEN_READWRITE,
            std::ptr::null(),
        )
    };
    if open_rc != SQLITE_OK || db.is_null() {
        if !db.is_null() {
            unsafe { (sqlite.close)(db) };
        }
        return Err(format!("sqlite3_open_v2 failed rc={open_rc}"));
    }

    unsafe { (sqlite.busy_timeout)(db, 1000) };

    let mut errmsg: *mut std::os::raw::c_char = std::ptr::null_mut();
    let exec_rc = unsafe {
        (sqlite.exec)(
            db,
            c_sql.as_ptr(),
            None,
            std::ptr::null_mut(),
            &mut errmsg,
        )
    };
    let changes = if exec_rc == SQLITE_OK {
        unsafe { (sqlite.changes)(db) }
    } else {
        0
    };
    let err_text = if !errmsg.is_null() {
        let s = unsafe { CStr::from_ptr(errmsg).to_string_lossy().into_owned() };
        unsafe { (sqlite.free)(errmsg as *mut std::ffi::c_void) };
        Some(s)
    } else {
        None
    };
    unsafe { (sqlite.close)(db) };

    if exec_rc != SQLITE_OK {
        return Err(format!(
            "sqlite3_exec failed rc={exec_rc} msg={}",
            err_text.unwrap_or_default()
        ));
    }

    if changes > 0 {
        for cache in cache_paths {
            let _ = std::fs::remove_file(cache);
        }
    }
    Ok(changes)
}

/// Whitelist `zx.azenith` in OEM background/autolaunch policies where present.
///
/// Currently handles ZTE / nubia MyOS (`AutoLaunchManagerService` / `ZBrPolicy`)
/// by clearing `wakup_block.blocked` in `/data/system/autoLaunch.db` and removing
/// its policy caches when rows are updated. Safe no-op on non-ZTE devices.
pub fn whitelist_oem_autolaunch() {
    if !std::path::Path::new(ZTE_AUTOLAUNCH_DB).exists() {
        return;
    }
    match whitelist_zte_autolaunch_at(ZTE_AUTOLAUNCH_DB, &ZTE_AUTOLAUNCH_CACHES) {
        Ok(n) if n > 0 => {
            log_info!(
                "cli",
                "whitelisted zx.azenith in ZTE autoLaunch.db rows_updated={n}"
            );
        }
        Ok(_) => {}
        Err(e) => {
            log_warn!("cli", "ZTE autoLaunch.db whitelist skipped: {e}");
        }
    }
}

pub fn set_display_brightness(fraction: f32) -> bool {
    let clamped = fraction.clamp(0.01, 1.0);
    let code = crate::codes::code(crate::codes::Q_DISPLAY_SET_BRIGHTNESS);
    if code != 0 {
        if let Some(svc) = crate::rbinder::service("display") {
            if crate::rbinder::transact("display", &svc, code, |parcel| {
                let _ = parcel.write_i32(0); // Display.DEFAULT_DISPLAY
                let _ = parcel.write(&clamped);
            })
            .is_some()
            {
                return true;
            }
        }
    }
    let val_str = format!("{clamped:.4}");
    crate::shell::run_tool("cmd", &["display", "set-brightness", &val_str])
}

fn chmod(path: &str, mode: u32) {
    use std::ffi::CString;
    let c = match CString::new(path) {
        Ok(c) => c,
        Err(_) => return,
    };
    unsafe { libc::chmod(c.as_ptr(), mode as libc::mode_t) };
}

fn chmodg(pattern: &str, mode: u32) {
    use glob::glob;
    for entry in glob(pattern).into_iter().flatten() {
        if let Ok(path) = entry {
            let _ = chmod(path.to_str().unwrap_or(""), mode);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn zte_autolaunch_whitelist_updates_and_is_idempotent() {
        let Some(sqlite) = SqliteLib::load() else {
            return;
        };
        let dir = std::env::temp_dir().join(format!("az_zte_db_{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        let db_path = dir.join("autoLaunch.db");
        let cache1 = dir.join("autolaunch_cache");
        let cache2 = dir.join("autolaunch_othertarget_cache");
        std::fs::write(&cache1, b"cached").unwrap();
        std::fs::write(&cache2, b"cached").unwrap();

        let c_path = std::ffi::CString::new(db_path.to_str().unwrap()).unwrap();
        let init_sql = std::ffi::CString::new(
            "CREATE TABLE wakup_block (pkgName TEXT, callerPkgName TEXT, blocked INTEGER, ts INTEGER);\
             INSERT INTO wakup_block VALUES ('zx.azenith', 'zx.azenith', 1, 100);\
             INSERT INTO wakup_block VALUES ('com.other.app', 'com.other.app', 1, 100);",
        )
        .unwrap();
        let mut db: *mut std::ffi::c_void = std::ptr::null_mut();
        const SQLITE_OPEN_READWRITE_CREATE: i32 = 0x0000_0006;
        let rc = unsafe {
            (sqlite.open_v2)(
                c_path.as_ptr(),
                &mut db,
                SQLITE_OPEN_READWRITE_CREATE,
                std::ptr::null(),
            )
        };
        assert_eq!(rc, 0);
        let rc = unsafe {
            (sqlite.exec)(db, init_sql.as_ptr(), None, std::ptr::null_mut(), std::ptr::null_mut())
        };
        unsafe { (sqlite.close)(db) };
        assert_eq!(rc, 0);

        let caches = [cache1.to_str().unwrap(), cache2.to_str().unwrap()];
        // First pass: updates 1 row and clears both caches.
        let updated = whitelist_zte_autolaunch_at(db_path.to_str().unwrap(), &caches).unwrap();
        assert_eq!(updated, 1);
        assert!(!cache1.exists());
        assert!(!cache2.exists());

        // Second pass: idempotent (0 rows changed), leaves newly written caches intact.
        std::fs::write(&cache1, b"rebuilt").unwrap();
        let updated_again = whitelist_zte_autolaunch_at(db_path.to_str().unwrap(), &caches).unwrap();
        assert_eq!(updated_again, 0);
        assert!(cache1.exists());

        let _ = std::fs::remove_dir_all(&dir);
    }
}
