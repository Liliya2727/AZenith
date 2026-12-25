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

//! Status log writer for the profiler.
//!
//! Delegates to the archdaemon logger's external interface, which owns the
//! rotating log files, flock and the profile logcat tag — the same on-disk
//! shape this module used to produce with its own implementation. DEBUG
//! lines go to the verbose log and are gated on debug mode, as before.

use crate::log::external_log;
use crate::profiles_bin::utils::props::get_debugmode;

pub fn log_debug(component: &str, message: &str) {
    if get_debugmode() {
        external_log(0, component, message, format_args!(""));
    }
}

pub fn log_info(component: &str, message: &str) {
    external_log(1, component, message, format_args!(""));
}

pub fn log_warn(component: &str, message: &str) {
    external_log(2, component, message, format_args!(""));
}

pub fn log_error(component: &str, message: &str) {
    external_log(3, component, message, format_args!(""));
}
