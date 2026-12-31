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

use crate::profiles_bin::utils::*;

pub fn unisoc_balance() {
    if let Ok(mut paths) = glob::glob("/sys/class/devfreq/*.gpu") {
        if let Some(Ok(path)) = paths.next() {
            if let Some(p_str) = path.to_str() {
                devfreq_unlock(p_str);
            }
        }
    }
}

pub fn unisoc_performance() {
    let lite_mode = get_litemode();
    if let Ok(mut paths) = glob::glob("/sys/class/devfreq/*.gpu") {
        if let Some(Ok(path)) = paths.next() {
            if let Some(p_str) = path.to_str() {
                if lite_mode { devfreq_mid_perf(p_str); } else { devfreq_max_perf(p_str); }
            }
        }
    }
}

pub fn unisoc_powersave() {
    if let Ok(mut paths) = glob::glob("/sys/class/devfreq/*.gpu") {
        if let Some(Ok(path)) = paths.next() {
            if let Some(p_str) = path.to_str() {
                devfreq_min_perf(p_str);
            }
        }
    }
}
