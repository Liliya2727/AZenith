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

//! Utilities.

use crate::sysprop::{get_or_default, set};
use crate::core::MODULE_PROP;
use std::io::BufRead;
use crate::{log_error, log_fatal, log_info, log_warn};

use std::ffi::CString;
use std::os::raw::c_int;

// ---------------------------------------------------------------------------
// timern
// ---------------------------------------------------------------------------
pub fn timern() -> String {
    use std::time::{SystemTime, UNIX_EPOCH};
    let now = SystemTime::now();
    let duration = now.duration_since(UNIX_EPOCH).unwrap_or_default();
    let secs = duration.as_secs() as libc::time_t;

    // Use localtime via libc
    unsafe {
        let mut tm = std::mem::zeroed::<libc::tm>();
        if libc::localtime_r(&secs, &mut tm).is_null() {
            return String::from("[TimeError]");
        }

        let mut buf = [0u8; 32];
        let fmt = CString::new("%Y-%m-%d %H:%M:%S").unwrap();
        let written = libc::strftime(
            buf.as_mut_ptr() ,
            buf.len(),
            fmt.as_ptr(),
            &mut tm as *mut libc::tm,
        );
        if written == 0 {
            return String::from("[TimeFormatError]");
        }

        let base = std::ffi::CStr::from_ptr(buf.as_ptr() )
            .to_string_lossy()
            .into_owned();
        let millis = duration.subsec_millis();
        format!("{base}.{millis:03}")
    }
}

// ---------------------------------------------------------------------------
// sighandler
// ---------------------------------------------------------------------------
// Async-signal-safe: only sets a flag. The main loop observes it each
// iteration and performs the shutdown work (e.g. recorder finalize) there —
// the previous _exit() made finalize-on-SIGTERM impossible.
pub static EXIT_SIGNAL: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);

pub fn exit_signal() -> bool {
    EXIT_SIGNAL.load(std::sync::atomic::Ordering::SeqCst)
}

pub extern "C" fn sighandler(_signal: c_int) {
    EXIT_SIGNAL.store(true, std::sync::atomic::Ordering::SeqCst);
}

// ---------------------------------------------------------------------------
// checkstate
// ---------------------------------------------------------------------------
pub fn checkstate() {
    let state = get_or_default("sys.azenith.state", "");

    if state.is_empty() || state == "stopped" {
        log_fatal!("daemon", "service killed reason=state_empty_or_stopped");
        set("sys.azenith.service", "");
        set("sys.azenith.state", "stopped");
        std::process::exit(1);
    }
}

// ---------------------------------------------------------------------------
// notify
// ---------------------------------------------------------------------------
pub fn notify(title: &str, fmt: &str, chrono: bool, timeout_ms: i32, args: Option<&[&str]>) {
    let message = if let Some(a) = args {
        if a.is_empty() {
            fmt.to_string()
        } else {
            a.join(" ")
        }
    } else {
        fmt.to_string()
    };

    let action = "zx.azenith.ACTION_MANAGE";
    let component = "zx.azenith/zx.azenith.receiver.ZenithReceiver";
    let chrono_str = if chrono { "true" } else { "false" };
    let timeout_arg;
    let mut extras: Vec<&str> = vec![
        "--es", "notifytitle", title,
        "--es", "notifytext", &message,
        "--ez", "chrono_bool", chrono_str,
    ];
    if timeout_ms > 0 {
        timeout_arg = timeout_ms.to_string();
        extras.extend_from_slice(&["--es", "timeout", &timeout_arg]);
    }
    if !crate::shell::am_broadcast(action, component, &extras) {
        log_warn!("notify", "broadcast failed");
    }
}

// ---------------------------------------------------------------------------
// toast
// ---------------------------------------------------------------------------
pub fn toast(message: &str) {
    if archconfig::load().show_toast {
        let ok = crate::shell::am_broadcast(
            "zx.azenith.ACTION_MANAGE",
            "zx.azenith/.receiver.ZenithReceiver",
            &["--es", "toasttext", message],
        );
        if !ok {
            log_warn!("notify", "toast broadcast failed message={message}");
        }
    }
}

/// Current foreground user id via Binder `SHELL_COMMAND_TRANSACTION` on
/// `activity` (`get-current-user`), with `am` binary as fallback.
pub fn current_user_id() -> i32 {
    let out = crate::rbinder::shell_command_capture("activity", &["get-current-user"])
        .filter(|r| r.exit_code == 0)
        .map(|r| r.output)
        .or_else(|| crate::shell::capture_tool("am", &["get-current-user"]));
    match out {
        Some(out) => out.trim().parse::<i32>().unwrap_or(0),
        None => {
            log_warn!("util", "am get-current-user failed, defaulting to user 0");
            0
        }
    }
}

// ---------------------------------------------------------------------------
// restart_target_app
// ---------------------------------------------------------------------------
pub fn restart_target_app(pkg: &str) {
    log_info!("daemon", "restarting app pkg={} reason=pending_changes", pkg);
    let user_id = current_user_id();
    // Force-stop via AMS binder, `am` spawn as fallback.
    let mut stopped = false;
    let fs_code = crate::codes::code(crate::codes::Q_AM_FORCESTOP);
    if fs_code != 0 {
        if let Some(svc) = crate::rbinder::service("activity") {
            stopped = crate::rbinder::transact("activity", &svc, fs_code, |parcel| {
                let _ = parcel.write(pkg);
                let _ = parcel.write_i32(user_id);
            })
            .is_some();
        }
    }
    if !stopped {
        crate::shell::run_tool("am", &["force-stop", pkg]);
    }
    // Resolve the launch component directly, then start it — the old
    // form nested this inside one `sh -c` command substitution.
    let resolved =
        crate::rbinder::shell_command_capture("package", &["resolve-activity", "--brief", pkg])
            .filter(|r| r.exit_code == 0)
            .map(|r| r.output)
            .or_else(|| crate::shell::capture_tool("cmd", &["package", "resolve-activity", "--brief", pkg]))
            .and_then(|out| {
                out.lines()
                    .filter_map(|l| {
                        let l = l.trim();
                        if l.is_empty() { None } else { Some(l.to_string()) }
                    })
                    .last()
            });
    match resolved {
        Some(component) => {
            let res = crate::rbinder::shell_command_capture("activity", &["start", "-n", &component])
                .unwrap_or_else(|| crate::shell::capture_tool_both("am", &["start", "-n", &component]));
            if res.exit_code != 0
                || res.output.contains("Error")
                || res.output.contains("Exception")
                || res.output.contains("No activity")
            {
                log_error!(
                    "daemon",
                    "restart_target_app failed pkg={} rc={} out={}",
                    pkg,
                    res.exit_code,
                    res.output
                );
            }
        }
        None => {
            log_error!("daemon", "restart_target_app failed pkg={} reason=no_activity", pkg);
        }
    }
    std::thread::sleep(std::time::Duration::from_millis(700));
}

fn write_module_prop_atomic(content: &[u8], orig_perms: Option<std::fs::Permissions>) {
    let tmp_path = format!("{MODULE_PROP}.tmp.{}", std::process::id());
    let write_res = (|| -> std::io::Result<()> {
        use std::io::Write;
        use std::os::unix::fs::PermissionsExt;

        let mut tmp = std::fs::File::create(&tmp_path)?;
        tmp.write_all(content)?;
        tmp.flush()?;
        let perms = orig_perms.unwrap_or_else(|| std::fs::Permissions::from_mode(0o644));
        let _ = tmp.set_permissions(perms);
        drop(tmp);
        std::fs::rename(&tmp_path, MODULE_PROP)?;
        Ok(())
    })();

    if let Err(e) = write_res {
        let _ = std::fs::remove_file(&tmp_path);
        log_error!("daemon", "module.prop write failed path={} errno={}", MODULE_PROP, e.raw_os_error().unwrap_or(-1));
    }
}

pub fn restore_module_prop() {
    let base = std::path::Path::new("/data/adb/modules/AZenith");
    if base.join("update").exists() || base.join("remove").exists() {
        return;
    }
    let orig_path = format!("{MODULE_PROP}.orig");
    let Ok(content) = std::fs::read(&orig_path) else {
        return;
    };
    if content.is_empty() {
        return;
    }
    let orig_perms = std::fs::metadata(MODULE_PROP).ok().map(|m| m.permissions());
    write_module_prop_atomic(&content, orig_perms);
}

// ---------------------------------------------------------------------------
// update_module_description
// ---------------------------------------------------------------------------
pub fn update_module_description(pid: i32) {
    let fp = match std::fs::File::open(MODULE_PROP) {
        Ok(f) => f,
        Err(e) => {
             log_error!("daemon", "module.prop open failed path={} errno={}", MODULE_PROP, e.raw_os_error().unwrap_or(-1));
            return;
        }
    };

    let orig_perms = fp.metadata().ok().map(|m| m.permissions());

    let lines: Vec<String> = std::io::BufReader::new(fp)
        .lines()
        .filter_map(|l| l.ok())
        .take(128)
        .collect();

    let new_desc = format!(
        "description=[\u{2705}AZenith is Alive with PID : {}] One, Two, Three! AZenith has arrived!\n",
        pid
    );

    let mut replaced = false;
    let mut out = String::new();
    for line in &lines {
        if line.starts_with("description=") {
            out.push_str(&new_desc);
            replaced = true;
        } else {
            out.push_str(line);
            out.push('\n');
        }
    }
    if !replaced {
        out.push_str(&new_desc);
    }

    write_module_prop_atomic(out.as_bytes(), orig_perms);
}

// ---------------------------------------------------------------------------
// runthermalcore
// ---------------------------------------------------------------------------
pub fn runthermalcore() {
    if archconfig::load().thermalcore {
        match crate::thermalcore_bin::spawn_loop_bound() {
            Some(pid) => log_info!("thermal", "thermalcore started pid={pid}"),
            None => log_warn!("thermal", "thermalcore spawn failed"),
        }
    }
}
