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

//! Android C bindings (liblog + bionic system properties + inotify).

use std::ffi::CString;
use std::os::raw::{c_char, c_int, c_uchar, c_uint, c_void};

// ---------------------------------------------------------------------------
// Priorities from <android/log.h>
// ---------------------------------------------------------------------------
pub const ANDROID_LOG_DEBUG: c_int = 3;
pub const ANDROID_LOG_INFO: c_int = 4;
pub const ANDROID_LOG_WARN: c_int = 5;
pub const ANDROID_LOG_ERROR: c_int = 6;
pub const ANDROID_LOG_FATAL: c_int = 7;

// ---------------------------------------------------------------------------
// inotify masks from <sys/inotify.h>
// ---------------------------------------------------------------------------
pub const IN_MODIFY: c_uint = 0x00000002;
pub const IN_CLOSE_WRITE: c_uint = 0x00000008;
pub const IN_MOVED_TO: c_uint = 0x00000080;
pub const IN_CREATE: c_uint = 0x00000100;
pub const IN_DELETE: c_uint = 0x00000200;
pub const IN_DELETE_SELF: c_uint = 0x00000400;
pub const IN_IGNORED: c_uint = 0x00008000;

pub const IN_CLOEXEC: c_int = 0o2000000; // O_CLOEXEC

// ---------------------------------------------------------------------------
// System property limits
// ---------------------------------------------------------------------------
pub const PROP_VALUE_MAX: usize = 92;

// ---------------------------------------------------------------------------
// FFI: liblog
// ---------------------------------------------------------------------------
#[link(name = "log")]
unsafe extern "C" {
    pub fn __android_log_print(
        prio: c_int,
        tag: *const c_char,
        fmt: *const c_char,
        ...
    ) -> c_int;
}

// ---------------------------------------------------------------------------
// FFI: bionic system properties
// ---------------------------------------------------------------------------
#[link(name = "c")]
unsafe extern "C" {
    pub fn __system_property_get(name: *const c_uchar, value: *mut c_uchar) -> c_int;
    pub fn __system_property_set(name: *const c_char, value: *const c_char) -> c_int;
    pub fn __system_property_foreach(callback: *mut c_void, cookie: *mut c_void) -> c_int;
}

/// `__system_property_read_callback` only exists from API 26, so linking it
/// directly fails with a lower NDK API level. Resolve it at runtime instead;
/// without the symbol nothing is read and no prop is flagged.
pub unsafe fn system_property_read_callback(
    pi: *const c_void,
    callback: *mut c_void,
    cookie: *mut c_void,
) {
    type ReadCb = unsafe extern "C" fn(*const c_void, *mut c_void, *mut c_void);
    let sym = unsafe { libc::dlsym(libc::RTLD_DEFAULT, c"__system_property_read_callback".as_ptr()) };
    if sym.is_null() {
        return;
    }
    let f: ReadCb = unsafe { std::mem::transmute(sym) };
    unsafe { f(pi, callback, cookie) };
}

// ---------------------------------------------------------------------------
// FFI: libc / inotify
// ---------------------------------------------------------------------------
#[link(name = "c")]
unsafe extern "C" {
    pub fn _exit(status: c_int);
    pub fn inotify_init1(flags: c_int) -> c_int;
    pub fn inotify_add_watch(fd: c_int, pathname: *const c_char, mask: c_uint) -> c_int;
}

// ---------------------------------------------------------------------------
// Helper: Android log (safe wrapper)
// ---------------------------------------------------------------------------
pub fn logcat(prio: c_int, tag: &str, message: &str) {
    let Ok(c_tag) = CString::new(tag.replace('\0', "")) else { return };
    let Ok(c_msg) = CString::new(message.replace('\0', "")) else { return };
    let fmt = c"%s";
    unsafe {
        __android_log_print(prio, c_tag.as_ptr(), fmt.as_ptr(), c_msg.as_ptr());
    }
}
