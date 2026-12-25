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


use crate::core::DaemonContext;
use crate::fileops;
use crate::{log_info, log_warn};

use super::*;
use super::pending::replay_pending_at;

// ---------------------------------------------------------------------------
// disable_bypass
// ---------------------------------------------------------------------------
pub fn disable_bypass(ctx: &mut DaemonContext) {
    // The write-ahead record is authoritative even when no path is configured:
    // it exists precisely because a node may still be ON.
    if fileops::exists(PENDING_RESTORE_FILE) {
        let _ = replay_pending_at(PENDING_RESTORE_FILE);
    }

    let path_key = ctx.config_bypasspath_str();

    if path_key.is_empty() || path_key == "UNSUPPORTED" {
        return;
    }

    for node in &BYPASS_LIST {
        if node.name == path_key {
            let res = echo_to_file(node.path, node.off_val, 0);
            log_info!("bypass", "bypass disabled node={} path={} result={}", path_key, node.path, res);
            return;
        }
    }
    log_warn!("bypass", "disable requested but node={} not in table", path_key);
}

// ---------------------------------------------------------------------------
// enable_bypass
// ---------------------------------------------------------------------------
pub fn enable_bypass(ctx: &DaemonContext) -> i32 {
    if fileops::exists(PENDING_RESTORE_FILE) {
        log_warn!(
            "bypass",
            "enable refused: an unresolved pending restore still exists path={}",
            PENDING_RESTORE_FILE
        );
        return -3;
    }

    let path_key = ctx.config_bypasspath_str();

    if path_key.is_empty() || path_key == "UNSUPPORTED" {
        return -1;
    }

    for node in &BYPASS_LIST {
        if node.name == path_key {
            if echo_to_file(node.path, node.on_val, 1) == 0 {
                return 0;
            }
            log_warn!("bypass", "enable failed node={} path={}", path_key, node.path);
            return -4;
        }
    }
    -2
}

