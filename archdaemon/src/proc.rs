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

//! Process utilities.
use crate::sysprop::set;


// ---------------------------------------------------------------------------
// setspid
// ---------------------------------------------------------------------------
pub fn setspid() {
    let pid = std::process::id();
    let _ = set("sys.azenith.service", &pid.to_string());
}

// ---------------------------------------------------------------------------
// set_priority
// ---------------------------------------------------------------------------
pub fn set_priority(pid: i32) {
    unsafe {
        if libc::setpriority(libc::PRIO_PROCESS, pid as u32, -20) == -1 {
            crate::log_error!("priority", "setpriority failed pid={} errno={}", pid, std::io::Error::last_os_error());
        }
        if libc::syscall(
            libc::SYS_ioprio_set as libc::c_long,
            1 as libc::c_long,
            pid as libc::c_long,
            ((1 << 13) | 0) as libc::c_long,
        ) == -1 {
            crate::log_error!("priority", "ioprio_set failed pid={} errno={}", pid, std::io::Error::last_os_error());
        }
    }
}
