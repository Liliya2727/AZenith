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

//! Refresh rate helpers.
use std::io::BufRead;

use crate::core::SYSTEM_STATUS_FILE;
use crate::log_info;

// ---------------------------------------------------------------------------
// get_current_refresh_rate
// ---------------------------------------------------------------------------
pub fn get_current_refresh_rate() -> i32 {
    let Ok(fp) = std::fs::File::open(SYSTEM_STATUS_FILE) else {
        return -1;
    };

    let mut refresh_rate = -1i32;
    for line in std::io::BufReader::new(fp).lines().flatten() {
        if let Some(rest) = line.strip_prefix("refresh_rate ") {
            refresh_rate = rest.trim().parse::<i32>().unwrap_or(-1);
            break;
        }
    }

    refresh_rate
}

const RR_MODES_PATH: &str = "/data/adb/.config/AZenith/rr_modes.json";

fn distinct_rr_mode_count() -> Option<usize> {
    let raw = std::fs::read_to_string(RR_MODES_PATH).ok()?;
    let val: serde_json::Value = serde_json::from_str(raw.trim()).ok()?;
    let arr = val.as_array()?;
    let mut rates: Vec<i64> = arr
        .iter()
        .filter_map(|item| item.get("hz").and_then(|v| v.as_i64()))
        .filter(|&hz| hz > 0)
        .collect();
    rates.sort_unstable();
    rates.dedup();
    if rates.is_empty() {
        None
    } else {
        Some(rates.len())
    }
}

// ---------------------------------------------------------------------------
// apply_dynamic_refresh_rate
// ---------------------------------------------------------------------------
pub fn apply_dynamic_refresh_rate(target_rr: i32) {
    if let Some(count) = distinct_rr_mode_count() {
        if count <= 1 {
            log_info!(
                "refresh",
                "skip refresh rate change target={}Hz (single-mode display count={})",
                target_rr,
                count
            );
            return;
        }
    }
    // No hardware-max capping (explicitly dropped per user request): the
    // value requested is applied as-is. The profile utility clamps
    // unsupported rates itself if needed.
    log_info!("refresh", "refresh rate changed target={}Hz applied={}Hz", target_rr, target_rr);
    crate::profiles_bin::utility::setrefreshrates(&target_rr.to_string());
}
