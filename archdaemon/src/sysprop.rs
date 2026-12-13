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

//! System property operations, centralized wrapper around `__system_property_get/set`.
//!
//! Mirrors bionic `<sys/system_properties.h>` usage from the C codebase.

use crate::android_ffi::{
    __system_property_foreach, __system_property_get, __system_property_set,
    system_property_read_callback, PROP_VALUE_MAX,
};
use std::ffi::CString;
use std::os::raw::{c_char, c_uchar, c_void};

// ---------------------------------------------------------------------------
// Internal: read a property into a byte buffer
// ---------------------------------------------------------------------------
fn prop_get_raw(name: &str) -> Option<String> {
    let c_name = match CString::new(name) {
        Ok(s) => s,
        Err(_) => return None,
    };
    let mut buf = [0u8; PROP_VALUE_MAX];
    let len = unsafe {
        __system_property_get(c_name.as_ptr() as *const c_uchar, buf.as_mut_ptr() as *mut c_uchar)
    };
    if len <= 0 {
        return None;
    }
    let cstr = unsafe { std::ffi::CStr::from_ptr(buf.as_ptr() as *const c_char) };
    Some(cstr.to_string_lossy().into_owned())
}

// ---------------------------------------------------------------------------
// Internal: write a property
// ---------------------------------------------------------------------------
fn prop_set_raw(name: &str, value: &str) -> bool {
    let Ok(c_name) = CString::new(name) else { return false };
    let Ok(c_value) = CString::new(value) else { return false };
    unsafe { __system_property_set(c_name.as_ptr(), c_value.as_ptr()) == 0 }
}

// ---------------------------------------------------------------------------
// Public API
// ---------------------------------------------------------------------------

/// Get a system property value as String.
pub fn get(name: &str) -> Option<String> {
    prop_get_raw(name)
}

/// Get a system property value, or a default if not set.
pub fn get_or_default(name: &str, default: &str) -> String {
    prop_get_raw(name).unwrap_or_else(|| default.to_string())
}

/// Set a system property value.
pub fn set(name: &str, value: &str) -> bool {
    prop_set_raw(name, value)
}

extern "C" fn all_names_read_cb(
    cookie: *mut c_void,
    name: *const c_char,
    _value: *const c_char,
    _serial: u32,
) {
    if cookie.is_null() || name.is_null() {
        return;
    }
    let names: &mut Vec<String> = unsafe { &mut *(cookie as *mut Vec<String>) };
    let c_name = unsafe { std::ffi::CStr::from_ptr(name) };
    names.push(c_name.to_string_lossy().into_owned());
}

extern "C" fn all_names_foreach_cb(pi: *const c_void, cookie: *mut c_void) {
    if pi.is_null() || cookie.is_null() {
        return;
    }
    unsafe {
        system_property_read_callback(pi, all_names_read_cb as *mut c_void, cookie);
    }
}

/// Names of every property currently set, via `__system_property_foreach`
/// (the native replacement for spawning `getprop` and parsing `[k]: [v]`).
pub fn all_names() -> Vec<String> {
    let mut names: Vec<String> = Vec::new();
    unsafe {
        __system_property_foreach(
            all_names_foreach_cb as *mut c_void,
            &mut names as *mut Vec<String> as *mut c_void,
        );
    }
    names
}

/// Read a property into a fixed-size byte buffer (mirrors C `extract_string_value`-style usage).
/// Returns the number of bytes written (excluding null terminator), or -1 on error.
pub fn get_into(name: &str, buf: &mut [u8]) -> i32 {
    let c_name = match CString::new(name) {
        Ok(s) => s,
        Err(_) => return -1,
    };
    let len = unsafe {
        __system_property_get(c_name.as_ptr() as *const c_uchar, buf.as_mut_ptr() as *mut c_uchar)
    };
    if len <= 0 {
        return -1;
    }
    // Clamp to buffer size - 1 for null terminator
    let copy_len: usize = len.min(buf.len().saturating_sub(1) as i32) as usize;
    buf[copy_len] = 0;
    copy_len as i32
}
