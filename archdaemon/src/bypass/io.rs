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


use crate::fileops;
use std::os::raw::c_int;


// ---------------------------------------------------------------------------
// echo_to_file
// ---------------------------------------------------------------------------

/// Write a value to a sysfs/proc node the way `echo` does, including the
/// trailing newline: a few vendor drivers only accept the terminated form.
pub(super) fn write_node(path: &str, value: &str) -> std::io::Result<()> {
    let mut payload = String::with_capacity(value.len() + 1);
    payload.push_str(value);
    payload.push('\n');
    fileops::write_string(path, &payload)
}

pub fn echo_to_file(path: &str, value: &str, lock: i32) -> c_int {
    if access(path) != 0 {
        return -1;
    }
    chmod(path, 0o644);
    let res = write_node(path, value);
    if lock != 0 {
        chmod(path, 0o444);
    }
    if res.is_err() { -1 } else { 0 }
}

pub(super) fn access(path: &str) -> i32 {
    use std::ffi::CString;
    let c = match CString::new(path) {
        Ok(c) => c,
        Err(_) => return -1,
    };
    unsafe { libc::access(c.as_ptr(), 0) } // F_OK
}

pub(super) fn chmod(path: &str, mode: u32) {
    use std::ffi::CString;
    let c = match CString::new(path) {
        Ok(c) => c,
        Err(_) => return,
    };
    unsafe { libc::chmod(c.as_ptr(), mode as libc::mode_t) };
}

