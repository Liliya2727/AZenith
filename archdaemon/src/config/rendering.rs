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

//! Rendering / HWUI.

use crate::{log_debug, log_info};
use crate::sysprop::get_or_default;

// ---------------------------------------------------------------------------
// apply_smart_renderer
// ---------------------------------------------------------------------------
pub fn apply_smart_renderer(target_type: &str, saved_ref: &mut [u8], saved_sys: &mut [u8]) -> bool {
    if target_type == "default" || target_type.is_empty() {
        return false;
    }

    let sdk = get_or_default("ro.build.version.sdk", "31")
        .trim()
        .parse::<u32>()
        .unwrap_or(31);
    let Some((target_hwui, target_re, _)) =
        crate::profiles_bin::utility::resolve_renderer_props(target_type, sdk)
    else {
        return false;
    };

    let current_renderer = get_or_default("debug.hwui.renderer", "");
    let current_re = get_or_default("debug.renderengine.backend", "");
    let current_sys_renderer = archconfig::load().renderer;

    let current_renderer = if current_renderer.is_empty() { "default".to_string() } else { current_renderer };
    let current_sys_renderer = if current_sys_renderer.is_empty() { "default".to_string() } else { current_sys_renderer };

    let saved_ref_len = saved_ref.iter().position(|&b| b == 0).unwrap_or(saved_ref.len());
    if saved_ref_len == 0 {
        let bytes = current_renderer.as_bytes();
        let n = bytes.len().min(saved_ref.len() - 1);
        saved_ref[..n].copy_from_slice(&bytes[..n]);
        saved_ref[n] = 0;
    }

    let saved_sys_len = saved_sys.iter().position(|&b| b == 0).unwrap_or(saved_sys.len());
    if saved_sys_len == 0 {
        let bytes = current_sys_renderer.as_bytes();
        let n = bytes.len().min(saved_sys.len() - 1);
        saved_sys[..n].copy_from_slice(&bytes[..n]);
        saved_sys[n] = 0;
    }

    let hwui_changed = current_renderer != target_hwui;
    let re_changed = current_re != target_re;

    if hwui_changed || re_changed {
        log_info!(
            "render",
            "renderer changed from={} to={} target_hwui={} target_re={}",
            current_renderer,
            target_type,
            target_hwui,
            target_re
        );
        crate::profiles_bin::utility::setrender(target_type);
        return hwui_changed;
    }

    log_debug!("render", "renderer already matches value={}", current_renderer);
    false
}
