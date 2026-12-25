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

//! Profile **performance** (gaming).
//!
//! Follows the taxonomy order defined in [`super::common`]:
//! guard → resolve governor → apply governor → freq → log freq →
//! common tweaks → touchpanel → clear bg apps → chipset → drop caches → log.

use super::common::{
    apply_common_tweaks, apply_cpu_freq, apply_drop_caches, apply_touchpanel,
    clear_background_apps_if_enabled, BlockIoTweaks, CommonTweaks, CpuFreqMode,
};
use crate::profiles_bin::chipsets::{apply_chipset, ChipsetProfile};
use crate::profiles_bin::utils::*;

const BLOCK_IO: BlockIoTweaks = BlockIoTweaks {
    read_ahead_kb: "32",
    nr_requests: "32",
};

const TWEAKS: CommonTweaks = CommonTweaks {
    vfs_cache_pressure: "80",
    drop_caches: None,
    power_efficient: "N",
    stune_boost: "1",
    stune_boost_enabled: "1",
    stune_prefer_idle: "1",
    uclamp_top_min: "20",
    uclamp_top_latency_sensitive: "1",
    uclamp_fg_min: "0",
    uclamp_bg_max: "50",
    lock_sched_groups: true,
    restrict_bg_cpuset: true,
    battery_saver: "0",
    battery_saver_bool: "N",
    split_lock_mitigate: "0",
    sched_features: &["NEXT_BUDDY", "NO_TTWU_QUEUE"],
    block_io: Some(BLOCK_IO),
};

pub fn performance_profile() {
    // 1. Guard
    if is_tweak_disabled() {
        return;
    }

    let lite_mode = get_litemode();

    // 2. Resolve governor CPU / I/O scheduler / Mali GPU
    let c = cfg();
    let cpu_gov = if lite_mode {
        first_or(
            &[
                &c.custom_performance_cpu_gov,
                &c.custom_default_cpu_gov,
                &c.default_cpu_gov,
            ],
            "schedutil",
        )
    } else {
        first_or(&[&c.custom_performance_cpu_gov], "performance")
    };
    let io_scheduler = first_or(
        &[
            &c.custom_performance_io,
            &c.custom_default_io,
            &c.default_io,
        ],
        "none",
    );
    let mali_gov = first_non_empty(&[
        &c.custom_performance_mali_gov,
        &c.custom_default_mali_gov,
        &c.default_mali_gov,
    ]);

    // 3. Apply governor
    apply_custom_governor_io(&cpu_gov, &io_scheduler, &mali_gov);

    // 4. CPU frequency
    apply_cpu_freq(CpuFreqMode::MaxAvailable);

    // 5. Log frequency mode
    if !lite_mode {
        log_info("cpu", "set freq mode=max_available");
    } else {
        log_info("cpu", "set freq mode=normal");
    }

    // 6. Shared tweaks
    apply_common_tweaks(&TWEAKS);

    // 6.5 Touch panel latency
    apply_touchpanel(true);

    // 7. Clear background apps
    clear_background_apps_if_enabled();

    // 8. Chipset-specific tweaks (skipped in Lite Mode)
    if !lite_mode {
        apply_chipset(ChipsetProfile::Performance);
    }

    // 9. Drop caches last, once every other node has been written
    apply_drop_caches(TWEAKS.drop_caches);

    // 10. Done
    log_info("profiles", "performance profile applied");
}
