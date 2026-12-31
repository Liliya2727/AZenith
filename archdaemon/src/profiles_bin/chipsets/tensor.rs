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
use std::path::PathBuf;

fn find_mali_platform_dir() -> Option<PathBuf> {
    for pattern in ["/sys/devices/platform/*.mali", "/sys/devices/platform/soc/*.mali"] {
        if let Ok(mut paths) = glob::glob(pattern) {
            if let Some(Ok(path)) = paths.next() {
                return Some(path);
            }
        }
    }
    None
}

pub fn tensor_balance() {
    if let Some(path) = find_mali_platform_dir() {
        if let Some(gpu_path) = path.to_str() {
            let avail = format!("{}/available_frequencies", gpu_path);
            if let (Some(max_freq), Some(min_freq)) = (which_maxfreq(&avail), which_minfreq(&avail)) {
                write_lock(&max_freq.to_string(), &format!("{}/scaling_max_freq", gpu_path));
                write_lock(&min_freq.to_string(), &format!("{}/scaling_min_freq", gpu_path));
            }
        }
    }

    if let Ok(paths) = glob::glob("/sys/class/devfreq/*devfreq_mif*") {
        for path in paths.flatten() {
            if let Some(p_str) = path.to_str() {
                devfreq_unlock(p_str);
            }
        }
    }
}

pub fn tensor_performance() {
    let lite_mode = get_litemode();

    if let Some(path) = find_mali_platform_dir() {
        if let Some(gpu_path) = path.to_str() {
            let avail = format!("{}/available_frequencies", gpu_path);
            if let Some(max_freq) = which_maxfreq(&avail) {
                write_lock(&max_freq.to_string(), &format!("{}/scaling_max_freq", gpu_path));

                if lite_mode {
                    if let Some(mid_freq) = which_midfreq(&avail) {
                        write_lock(&mid_freq.to_string(), &format!("{}/scaling_min_freq", gpu_path));
                    }
                } else {
                    write_lock(&max_freq.to_string(), &format!("{}/scaling_min_freq", gpu_path));
                }
            }
        }
    }

    if let Ok(paths) = glob::glob("/sys/class/devfreq/*devfreq_mif*") {
        for path in paths.flatten() {
            if let Some(p_str) = path.to_str() {
                if lite_mode { devfreq_mid_perf(p_str); } else { devfreq_max_perf(p_str); }
            }
        }
    }
}

pub fn tensor_powersave() {
    if let Some(path) = find_mali_platform_dir() {
        if let Some(gpu_path) = path.to_str() {
            let avail = format!("{}/available_frequencies", gpu_path);
            if let Some(freq) = which_minfreq(&avail) {
                write_lock(&freq.to_string(), &format!("{}/scaling_min_freq", gpu_path));
                write_lock(&freq.to_string(), &format!("{}/scaling_max_freq", gpu_path));
            }
        }
    }
}
