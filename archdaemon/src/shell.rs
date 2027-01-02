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

//! Shell execution.

use crate::core::MY_PATH;
use crate::log_error;

use std::os::raw::{c_char, c_int};
use std::process::{Command, Stdio};

// ---------------------------------------------------------------------------
// systemv — fork + execle("/system/bin/sh", "sh", "-c", command, NULL, env)
// ---------------------------------------------------------------------------
pub fn systemv(command: &str) -> c_int {
    unsafe {
        let c_command = match std::ffi::CString::new(command) {
            Ok(c) => c,
            Err(_) => return -1,
        };
        let c_command_ptr = c_command.as_ptr();

        let pid = libc::fork();
        if pid == -1 {
            log_error!("shell", "fork failed errno={}", std::io::Error::last_os_error());
            return -1;
        }

        if pid == 0 {
            let env = std::ffi::CString::new(format!("PATH={MY_PATH}")).unwrap();
            let envp = [env.as_ptr(), std::ptr::null()];
            // execle: path, arg0, arg1, ..., argn, NULL, envp
            libc::execle(
                b"/system/bin/sh\0".as_ptr() as *const c_char,
                b"sh\0".as_ptr() as *const c_char,
                b"-c\0".as_ptr() as *const c_char,
                c_command_ptr,
                std::ptr::null::<c_char>(),
                envp.as_ptr(),
            );
            libc::_exit(127);
        }

        let mut status: c_int = 0;
        if libc::waitpid(pid, &mut status, 0) == -1 {
            return -1;
        }

        if libc::WIFEXITED(status) {
            libc::WEXITSTATUS(status)
        } else {
            -1
        }
    }
}

// ---------------------------------------------------------------------------
// CmdResult — captured output of a direct tool run
// ---------------------------------------------------------------------------
#[derive(Debug, Clone)]
pub struct CmdResult {
    pub exit_code: c_int,
    pub output: String,
}

// ---------------------------------------------------------------------------
// Direct tool execution (no shell): for tools whose arguments are built
// in Rust, bypassing `sh -c` removes quoting/injection hazards entirely.
// ---------------------------------------------------------------------------
fn tool_path(program: &str) -> String {
    if program.contains('/') {
        return program.to_string();
    }
    let abs = format!("/system/bin/{program}");
    if std::path::Path::new(&abs).exists() {
        abs
    } else {
        program.to_string()
    }
}

/// Run `program args…` directly, discarding output. True on exit 0.
pub fn run_tool(program: &str, args: &[&str]) -> bool {
    Command::new(tool_path(program))
        .args(args)
        .stdin(Stdio::null())
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .status()
        .map(|s| s.success())
        .unwrap_or(false)
}

/// Direct tool run capturing both streams: merges stdout and
/// stderr, reports the exit code, but with no 1 KiB truncation — output
/// is bounded at 64 KiB only as a sanity cap.
pub fn capture_tool_both(program: &str, args: &[&str]) -> CmdResult {
    match Command::new(tool_path(program))
        .args(args)
        .stdin(Stdio::null())
        .output()
    {
        Ok(output) => {
            let mut text = String::from_utf8_lossy(&output.stdout).into_owned();
            text.push_str(&String::from_utf8_lossy(&output.stderr));
            if text.len() > 65536 {
                text.truncate(65536);
            }
            CmdResult {
                exit_code: output.status.code().unwrap_or(-1),
                output: text.trim_end_matches(['\n', '\r']).to_string(),
            }
        }
        Err(e) => {
            log_error!("shell", "capture_tool_both failed program={program} err={e}");
            CmdResult {
                exit_code: -1,
                output: String::new(),
            }
        }
    }
}

/// Run `program args…` directly, capturing stdout (lossy UTF-8, trailing
/// newlines trimmed). `None` on spawn failure or
/// non-zero exit; stderr is discarded.
pub fn capture_tool(program: &str, args: &[&str]) -> Option<String> {
    let output = Command::new(tool_path(program))
        .args(args)
        .stdin(Stdio::null())
        .stderr(Stdio::null())
        .output()
        .ok()?;
    if !output.status.success() {
        return None;
    }
    Some(
        String::from_utf8_lossy(&output.stdout)
            .trim_end_matches('\n')
            .to_string(),
    )
}

/// `am broadcast -a <action> -n <component> <extras…>` via native Binder
/// (`SHELL_COMMAND_TRANSACTION` on `activity`), falling back to spawning `am`.
pub fn am_broadcast(action: &str, component: &str, extras: &[&str]) -> bool {
    // Use FLAG_RECEIVER_FOREGROUND (0x10000000) | FLAG_RECEIVER_INCLUDE_BACKGROUND (0x01000000)
    // without FLAG_INCLUDE_STOPPED_PACKAGES (0x20), so force-stopping zx.azenith is respected
    // while active/background receiver delivery stays prompt on OEM ROMs.
    let mut args: Vec<&str> = vec![
        "broadcast", "-a", action, "-n", component, "-f", "0x11000000",
    ];
    args.extend_from_slice(extras);
    if crate::rbinder::shell_command("activity", &args) {
        return true;
    }
    run_tool("am", &args)
}
