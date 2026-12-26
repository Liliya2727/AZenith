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

//! Embedded video + internal audio screen recorder controller.
//!
//! Embeds `libazenith_screenrec.so` and `azenith_screenrec.dex` directly inside
//! `archdaemon`, extracts them to `/data/local/tmp/azenith_screenrec/` for
//! UID 2000 (`shell`) execution only while a recording runs (removed again
//! when the session ends, so `/data/local/tmp` stays clean between
//! recordings), and handles `API/screenrec_cmd` via inotify with zero `su`
//! shell fork overhead.

use std::ffi::CString;
use std::fs::{self, OpenOptions};
use std::os::unix::fs::PermissionsExt;
use std::os::unix::process::CommandExt;
use std::path::Path;
use std::process::{Child, Command, Stdio};
use std::sync::{LazyLock, Mutex, OnceLock};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

pub const SCREENREC_CMD_PATH: &str = "/data/adb/.config/AZenith/API/screenrec_cmd";
pub const SCREENREC_STATE_PATH: &str = "/data/adb/.config/AZenith/API/screenrec_state";
const SCREENREC_LOG_PATH: &str = "/data/adb/.config/AZenith/API/screenrec.log";

const RUNTIME_DIR: &str = "/data/local/tmp/azenith_screenrec";
const RUNTIME_SO: &str = "/data/local/tmp/azenith_screenrec/libazenith_screenrec.so";
const RUNTIME_DEX: &str = "/data/local/tmp/azenith_screenrec/azenith_screenrec.dex";

const SHELL_UID: u32 = 2000;
const SHELL_GID: u32 = 2000;

#[cfg(target_pointer_width = "64")]
const APP_PROCESS_BIN: &str = "/system/bin/app_process64";
#[cfg(target_pointer_width = "32")]
const APP_PROCESS_BIN: &str = "/system/bin/app_process32";

#[cfg(target_pointer_width = "64")]
const SCREENREC_SO_BYTES: &[u8] = include_bytes!("../screenrec/out/libazenith_screenrec_arm64.so");
#[cfg(target_pointer_width = "32")]
const SCREENREC_SO_BYTES: &[u8] = include_bytes!("../screenrec/out/libazenith_screenrec_arm32.so");
const SCREENREC_DEX_BYTES: &[u8] = include_bytes!("../screenrec/out/azenith_screenrec.dex");

struct ActiveSession {
    child: Child,
    pid: i32,
    out_path: String,
}

struct ScreenRecManager {
    active: Option<ActiveSession>,
    last_cmd_ms: u64,
}

static MANAGER: LazyLock<Mutex<ScreenRecManager>> = LazyLock::new(|| {
    Mutex::new(ScreenRecManager {
        active: None,
        last_cmd_ms: 0,
    })
});

fn now_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0)
}

fn chmod_path(path: &str, mode: u32) {
    let _ = fs::set_permissions(path, fs::Permissions::from_mode(mode));
}

fn chown_shell(path: &str) {
    if let Ok(c) = CString::new(path) {
        unsafe {
            libc::chown(c.as_ptr(), SHELL_UID, SHELL_GID);
        }
    }
}

fn write_atomic_str(path: &str, content: &str) {
    let tmp = format!("{path}.tmp");
    if fs::write(&tmp, content).is_ok() {
        let _ = fs::rename(&tmp, path);
    }
}

fn write_state(content: &str) {
    crate::binder_ipc::notify_screenrec_state_changed(content.to_string());
    let payload = format!("{content}\n");
    write_atomic_str(SCREENREC_STATE_PATH, &payload);
    chmod_path(SCREENREC_STATE_PATH, 0o644);
}

fn ensure_file_bytes(path: &str, expected: &[u8], mode: u32) -> std::io::Result<()> {
    let needs_write = match fs::read(path) {
        Ok(existing) => existing.as_slice() != expected,
        Err(_) => true,
    };
    if needs_write {
        let tmp = format!("{path}.tmp");
        fs::write(&tmp, expected)?;
        fs::rename(&tmp, path)?;
    }
    chmod_path(path, mode);
    chown_shell(path);
    Ok(())
}

static RUNTIME_ENV_CACHE: OnceLock<Vec<(String, String)>> = OnceLock::new();

pub(crate) fn load_android_runtime_env() -> Vec<(String, String)> {
    if let Some(cached) = RUNTIME_ENV_CACHE.get() {
        return cached.clone();
    }

    const KEEP_KEYS: &[&str] = &[
        "ANDROID_ROOT",
        "ANDROID_ASSETS",
        "ANDROID_DATA",
        "ANDROID_STORAGE",
        "ANDROID_ART_ROOT",
        "ANDROID_I18N_ROOT",
        "ANDROID_TZDATA_ROOT",
        "EXTERNAL_STORAGE",
        "DOWNLOAD_CACHE",
        "BOOTCLASSPATH",
        "DEX2OATBOOTCLASSPATH",
    ];

    // archdaemon starts from a minimal init/service.sh environment (PATH only).
    // Inherit ART's BOOTCLASSPATH and ANDROID_* variables from system_server/zygote
    // so app_process64/32 initializes the VM cleanly.
    if let Ok(rd) = fs::read_dir("/proc") {
        for entry in rd.flatten() {
            let Ok(pid) = entry.file_name().to_string_lossy().parse::<i32>() else {
                continue;
            };
            let Ok(cmdline) = fs::read(format!("/proc/{pid}/cmdline")) else {
                continue;
            };
            let first = cmdline.split(|&b| b == 0).next().unwrap_or(&[]);
            if first != b"system_server" && first != b"zygote64" && first != b"zygote" {
                continue;
            }
            if let Ok(raw_env) = fs::read(format!("/proc/{pid}/environ")) {
                let mut vars = Vec::new();
                for kv in raw_env.split(|&b| b == 0) {
                    if let Some(eq) = kv.iter().position(|&b| b == b'=') {
                        let k = String::from_utf8_lossy(&kv[..eq]);
                        if KEEP_KEYS.contains(&k.as_ref()) {
                            let v = String::from_utf8_lossy(&kv[eq + 1..]);
                            vars.push((k.into_owned(), v.into_owned()));
                        }
                    }
                }
                if vars.iter().any(|(k, _)| k == "BOOTCLASSPATH") {
                    let _ = RUNTIME_ENV_CACHE.set(vars.clone());
                    return vars;
                }
            }
        }
    }

    // Fallback: parse /init.environ.rc
    let mut vars = Vec::new();
    if let Ok(rc) = fs::read_to_string("/init.environ.rc") {
        for line in rc.lines() {
            let trimmed = line.trim();
            if let Some(rest) = trimmed.strip_prefix("export ") {
                let mut it = rest.split_whitespace();
                if let (Some(k), Some(v)) = (it.next(), it.next()) {
                    if KEEP_KEYS.contains(&k) {
                        vars.push((k.to_string(), v.to_string()));
                    }
                }
            }
        }
    }
    if vars.iter().any(|(k, _)| k == "BOOTCLASSPATH") {
        let _ = RUNTIME_ENV_CACHE.set(vars.clone());
    }
    vars
}

fn cleanup_runtime_assets() {
    let _ = fs::remove_dir_all(RUNTIME_DIR);
}

fn kill_orphaned_screenrec() {
    let Ok(rd) = fs::read_dir("/proc") else {
        return;
    };
    let mut killed = Vec::new();
    for entry in rd.flatten() {
        let Ok(pid) = entry.file_name().to_string_lossy().parse::<i32>() else {
            continue;
        };
        let Ok(cmdline) = fs::read(format!("/proc/{pid}/cmdline")) else {
            continue;
        };
        if cmdline
            .split(|&b| b == 0)
            .any(|arg| arg == b"zx.azenith.screenrec.ScreenRecMain")
        {
            unsafe {
                libc::kill(pid, libc::SIGTERM);
            }
            killed.push(pid);
        }
    }
    if !killed.is_empty() {
        crate::log_warn!("screenrec", "terminated orphaned ScreenRecMain pids={:?}", killed);
    }
}

fn is_valid_out_path(path: &str) -> bool {
    if path.is_empty() || path.contains('\0') || path.contains('\n') || path.contains('\r') {
        return false;
    }
    let allowed_prefix = path.starts_with("/sdcard/") || path.starts_with("/storage/emulated/0/");
    if !allowed_prefix || !path.ends_with(".mp4") {
        return false;
    }
    !Path::new(path)
        .components()
        .any(|c| matches!(c, std::path::Component::ParentDir))
}

fn ensure_runtime_assets() -> std::io::Result<()> {
    fs::create_dir_all(RUNTIME_DIR)?;
    chmod_path(RUNTIME_DIR, 0o755);
    chown_shell(RUNTIME_DIR);
    ensure_file_bytes(RUNTIME_SO, SCREENREC_SO_BYTES, 0o755)?;
    ensure_file_bytes(RUNTIME_DEX, SCREENREC_DEX_BYTES, 0o644)?;
    Ok(())
}

/// Called once on daemon startup: clear any leftover state and ensure
/// `API/screenrec_cmd` exists. Runtime assets are extracted lazily by
/// `start_locked` and removed again when the session ends, so no
/// `/data/local/tmp` artifacts linger while idle.
pub fn recover() {
    kill_orphaned_screenrec();
    cleanup_runtime_assets();
    if !Path::new(SCREENREC_CMD_PATH).exists() {
        let _ = OpenOptions::new().create(true).write(true).open(SCREENREC_CMD_PATH);
    }
    chmod_path(SCREENREC_CMD_PATH, 0o666);
    write_state("idle");
}

/// Handle a write to `API/screenrec_cmd`.
///
/// Formats:
/// - `start <width> <height> <bitrate> <fps> <outPath>`
/// - `stop`
pub fn handle_cmd(raw: &str) {
    let line = raw.lines().next().unwrap_or("").trim();
    if line.is_empty() {
        return;
    }

    let mut mgr = match MANAGER.lock() {
        Ok(g) => g,
        Err(e) => e.into_inner(),
    };

    // Never debounce `stop` against a preceding `start`, so a quick cancel always takes effect.
    if line == "stop" {
        mgr.last_cmd_ms = now_ms();
        stop_locked(&mut mgr, true);
        return;
    }

    let now = now_ms();
    if now.saturating_sub(mgr.last_cmd_ms) < 250 {
        return;
    }
    mgr.last_cmd_ms = now;

    if let Some(rest) = line.strip_prefix("start") {
        let parts: Vec<&str> = rest.split_whitespace().collect();
        if parts.len() < 5 {
            crate::log_warn!("screenrec", "invalid start cmd={}", line);
            write_state("error invalid start command");
            return;
        }
        let width: i32 = parts[0].parse().unwrap_or(1280).clamp(16, 4096);
        let height: i32 = parts[1].parse().unwrap_or(720).clamp(16, 4096);
        let bitrate: i32 = parts[2].parse().unwrap_or(6_000_000).clamp(500_000, 100_000_000);
        let fps: i32 = parts[3].parse().unwrap_or(60).clamp(15, 120);
        let (audio_mode, out_path): (u8, String) =
            if parts.len() >= 6 && matches!(parts[4], "0" | "1" | "2" | "3") {
                (parts[4].parse::<u8>().unwrap_or(1), parts[5..].join(" "))
            } else {
                (1, parts[4..].join(" "))
            };
        if !is_valid_out_path(&out_path) {
            crate::log_warn!("screenrec", "rejected invalid out_path={}", out_path);
            write_state("error invalid output path");
            return;
        }
        start_locked(&mut mgr, width, height, bitrate, fps, audio_mode, out_path);
    }
}

fn start_locked(
    mgr: &mut ScreenRecManager,
    width: i32,
    height: i32,
    bitrate: i32,
    fps: i32,
    audio_mode: u8,
    out_path: String,
) {
    // Reap any finished prior session before checking active state.
    if let Some(sess) = mgr.active.as_mut() {
        if let Ok(Some(_)) = sess.child.try_wait() {
            mgr.active = None;
        } else {
            crate::log_debug!("screenrec", "start ignored, already recording pid={}", sess.pid);
            return;
        }
    }

    if let Err(e) = ensure_runtime_assets() {
        crate::log_error!("screenrec", "asset extraction failed err={}", e);
        write_state("error runtime assets missing");
        return;
    }

    if let Some(parent) = Path::new(&out_path).parent() {
        let _ = fs::create_dir_all(parent);
    }

    let log_file = OpenOptions::new()
        .create(true)
        .write(true)
        .truncate(true)
        .open(SCREENREC_LOG_PATH);
    let (stdout_cfg, stderr_cfg) = match log_file {
        Ok(f) => {
            chmod_path(SCREENREC_LOG_PATH, 0o644);
            let f2 = f.try_clone().ok();
            (
                Stdio::from(f),
                f2.map(Stdio::from).unwrap_or_else(Stdio::null),
            )
        }
        Err(_) => (Stdio::null(), Stdio::null()),
    };

    let mut cmd = Command::new(APP_PROCESS_BIN);
    for (k, v) in load_android_runtime_env() {
        cmd.env(k, v);
    }
    cmd.arg("/system/bin")
        .arg("zx.azenith.screenrec.ScreenRecMain")
        .arg(RUNTIME_SO)
        .arg(&out_path)
        .arg(width.to_string())
        .arg(height.to_string())
        .arg(bitrate.to_string())
        .arg(fps.to_string())
        .arg(audio_mode.min(3).to_string())
        .env("CLASSPATH", RUNTIME_DEX)
        .stdin(Stdio::null())
        .stdout(stdout_cfg)
        .stderr(stderr_cfg);

    // Drop to shell UID/GID 2000 (+ sdcard/everybody groups) so Android's
    // framework AttributionSource & AudioPolicy checks match com.android.shell.
    unsafe {
        cmd.pre_exec(|| {
            libc::setsid();
            let groups: [libc::gid_t; 4] = [2000, 1015, 1028, 9997];
            let _ = libc::setgroups(groups.len() as _, groups.as_ptr());
            let _ = libc::setgid(SHELL_GID);
            let _ = libc::setuid(SHELL_UID);
            Ok(())
        });
    }

    match cmd.spawn() {
        Ok(child) => {
            let pid = child.id() as i32;
            let start_ms = now_ms();
            crate::log_info!(
                "screenrec",
                "started pid={} {}x{} @{}fps out={}",
                pid,
                width,
                height,
                fps,
                out_path
            );
            write_state(&format!("recording {pid} {start_ms} {out_path}"));
            mgr.active = Some(ActiveSession {
                child,
                pid,
                out_path,
            });
        }
        Err(e) => {
            crate::log_error!("screenrec", "spawn app_process64 failed err={}", e);
            write_state(&format!("error spawn failed: {e}"));
        }
    }
}

fn trigger_media_scan(out_path: &str) {
    let path = out_path.to_string();
    let _ = std::thread::Builder::new()
        .name("screenrec-scan".into())
        .spawn(move || {
            let mut cmd = Command::new("/system/bin/content");
            for (k, v) in load_android_runtime_env() {
                cmd.env(k, v);
            }
            let ok = cmd
                .args(["call", "--uri", "content://media", "--method", "scan_file", "--arg", &path])
                .stdin(Stdio::null())
                .stdout(Stdio::null())
                .stderr(Stdio::null())
                .status()
                .map(|s| s.success())
                .unwrap_or(false);
            if ok {
                crate::log_info!("screenrec", "mediastore scan ok path={}", path);
            } else {
                crate::log_warn!("screenrec", "mediastore scan failed path={}", path);
            }
        });
}

fn stop_locked(mgr: &mut ScreenRecManager, publish_saved: bool) {
    let Some(mut sess) = mgr.active.take() else {
        return;
    };

    unsafe {
        libc::kill(sess.pid, libc::SIGTERM);
    }

    let mut exited = false;
    for _ in 0..50 {
        match sess.child.try_wait() {
            Ok(Some(_)) => {
                exited = true;
                break;
            }
            Ok(None) => std::thread::sleep(Duration::from_millis(50)),
            Err(_) => break,
        }
    }
    if !exited {
        unsafe {
            libc::kill(sess.pid, libc::SIGKILL);
        }
        let _ = sess.child.wait();
    }

    crate::log_info!("screenrec", "stopped pid={} out={}", sess.pid, sess.out_path);
    if publish_saved && Path::new(&sess.out_path).exists() {
        write_state(&format!("saved {}", sess.out_path));
        trigger_media_scan(&sess.out_path);
    } else {
        write_state("idle");
    }
    cleanup_runtime_assets();
}

/// Non-blocking poll in the daemon loop to detect unexpected child exit.
pub fn tick() {
    let Ok(mut mgr) = MANAGER.try_lock() else { return };
    let exited_status = if let Some(sess) = mgr.active.as_mut() {
        sess.child.try_wait().ok().flatten()
    } else {
        return;
    };

    if let Some(status) = exited_status {
        let sess = mgr.active.take().unwrap();
        if status.success() && Path::new(&sess.out_path).exists() {
            crate::log_info!("screenrec", "process exited cleanly pid={}", sess.pid);
            write_state(&format!("saved {}", sess.out_path));
            trigger_media_scan(&sess.out_path);
        } else {
            let hint = fs::read_to_string(SCREENREC_LOG_PATH)
                .ok()
                .and_then(|s| s.lines().last().map(|l| l.trim().to_string()))
                .filter(|s| !s.is_empty())
                .unwrap_or_else(|| format!("exit {status} (no output)"));
            crate::log_warn!("screenrec", "process died pid={} hint={}", sess.pid, hint);
            write_state(&format!("error {hint}"));
        }
        cleanup_runtime_assets();
    }
}

/// Called on daemon shutdown.
pub fn shutdown() {
    if let Ok(mut mgr) = MANAGER.lock() {
        if mgr.active.is_some() {
            stop_locked(&mut mgr, true);
        }
        cleanup_runtime_assets();
    }
}
