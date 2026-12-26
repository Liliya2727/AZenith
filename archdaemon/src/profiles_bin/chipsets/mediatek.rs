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

//! MediaTek-specific tweaks.
//!
//! All three profiles deliberately share the same step order:
//!
//! 1. `apply_ppm_policy_status`
//! 2. FPSGO
//! 3. GED KPI
//! 4. DRAM boost
//! 5. `cpufreq` cci/power mode
//! 6. `apply_gpu_opp_limit`
//! 7. EAS (`/sys/devices/system/cpu/eas/enable`) — MediaTek is the only SoC
//!    where forcing this node is safe, so it is owned here instead of in
//!    `profiles::common`. Every other chipset leaves EAS alone.
//! 8. `apply_gpu_power_limited`
//! 9. battery OC protect
//! 10. EARA thermal
//! 11. `apply_dvfsrc`
//! 12. `apply_mali_power_policy`

use crate::profiles_bin::utils::*;
use std::fs;
use std::path::Path;
use std::sync::OnceLock;

/// Initial `/proc/ppm/policy_status` entries captured once before any profile
/// disables policies, so Balanced/Powersave can restore the exact boot state.
static INITIAL_PPM_POLICIES: OnceLock<Vec<(String, bool)>> = OnceLock::new();

/// Initial `/sys/kernel/fpsgo/fbt/limit_*` values captured once before
/// Performance lifts them, so Balanced/Powersave can restore stock values.
static INITIAL_FPSGO_LIMITS: OnceLock<Vec<(String, String)>> = OnceLock::new();

/// PPM policies that act as frequency limiters and must be disabled in Performance
/// (adopted from Uperf's `disable_kernel_boost`: keep only `HARD_USER_LIMIT` active).
const PPM_LIMIT_POLICIES: [&str; 9] = [
    "PTPOD",
    "UT",
    "FORCE_LIMIT",
    "PWR_THRO",
    "THERMAL",
    "DLPT",
    "USER_LIMIT",
    "LCM_OFF",
    "SYS_BOOST",
];

/// PPM policies re-enabled as fallback when returning to Balanced / Powersave.
const PPM_DEFAULT_POLICIES: [&str; 7] = [
    "PTPOD",
    "FORCE_LIMIT",
    "PWR_THRO",
    "THERMAL",
    "DLPT",
    "HARD_USER_LIMIT",
    "USER_LIMIT",
];

/// Knobs that ignore GPU power/thermal limits.
const GPU_POWER_LIMITED_KNOBS: [&str; 5] = [
    "ignore_batt_oc",
    "ignore_batt_percent",
    "ignore_low_batt",
    "ignore_thermal_protect",
    "ignore_pbm_limited",
];

const DVFSRC_DEVFREQ: &str = "/sys/class/devfreq/mtk-dvfsrc-devfreq";

/// DRAM (dvfsrc devfreq): `true` = pin to max (performance), `false` = full range (balanced/eco).
fn apply_dram_freq(pin_max: bool) {
    if pin_max {
        devfreq_max_perf(DVFSRC_DEVFREQ);
    } else {
        devfreq_unlock(DVFSRC_DEVFREQ);
    }
}

fn parse_ppm_policies(content: &str) -> Vec<(String, bool)> {
    content
        .lines()
        .filter_map(|line| {
            let idx = line.split('[').nth(1)?.split(']').next()?.trim().to_string();
            let enabled = line
                .split(':')
                .nth(1)
                .map(|s| s.trim() == "enabled")
                .unwrap_or(false);
            Some((idx, enabled))
        })
        .collect()
}

fn snapshot_fpsgo_limits() {
    INITIAL_FPSGO_LIMITS.get_or_init(|| {
        let mut entries = Vec::new();
        if let Ok(paths) = glob::glob("/sys/kernel/fpsgo/fbt/limit_*") {
            for path in paths.flatten() {
                if let Some(p_str) = path.to_str() {
                    if let Ok(val) = fs::read_to_string(&path) {
                        let trimmed = val.trim();
                        if !trimmed.is_empty() {
                            entries.push((p_str.to_string(), trimmed.to_string()));
                        }
                    }
                }
            }
        }
        entries
    });
}

fn restore_fpsgo_limits() {
    if let Some(entries) = INITIAL_FPSGO_LIMITS.get() {
        for (path, val) in entries {
            write_unlock(val, path);
        }
    }
}

/// `1` = limits enforced (balanced/eco), `0` = limits lifted (performance).
fn apply_ppm_policy_status(limit: &str, lock: bool) {
    if !Path::new("/proc/ppm/policy_status").exists() {
        return;
    }

    let content = fs::read_to_string("/proc/ppm/policy_status").unwrap_or_default();
    let initial = INITIAL_PPM_POLICIES.get_or_init(|| parse_ppm_policies(&content));

    write_unlock_core("1", "/proc/ppm/enabled", lock);

    if limit == "0" {
        for line in content.lines() {
            let Some(idx_str) = line.split('[').nth(1).and_then(|s| s.split(']').next()) else {
                continue;
            };
            if line.contains("HARD_USER_LIMIT") {
                write_unlock_core(&format!("{} 1", idx_str), "/proc/ppm/policy_status", lock);
            } else if PPM_LIMIT_POLICIES.iter().any(|policy| line.contains(policy)) {
                write_unlock_core(&format!("{} 0", idx_str), "/proc/ppm/policy_status", lock);
            }
        }
    } else if !initial.is_empty() {
        for (idx_str, enabled) in initial {
            let val = if *enabled { "1" } else { "0" };
            write_unlock_core(&format!("{} {}", idx_str, val), "/proc/ppm/policy_status", lock);
        }
    } else {
        for line in content.lines() {
            let Some(idx_str) = line.split('[').nth(1).and_then(|s| s.split(']').next()) else {
                continue;
            };
            if PPM_DEFAULT_POLICIES.iter().any(|policy| line.contains(policy)) {
                write_unlock_core(&format!("{} 1", idx_str), "/proc/ppm/policy_status", lock);
            }
        }
    }
}

/// GPU OPP: `/proc/gpufreq` (legacy) or `/proc/gpufreqv2` (newer).
/// `max_freq` `None` means the `gpufreq_opp_freq` node is intentionally skipped.
fn apply_gpu_opp_limit(max_freq: Option<u64>, fix_index: &str, lock: bool) {
    if Path::new("/proc/gpufreq").exists() {
        if let Some(freq) = max_freq {
            write_unlock_core(&freq.to_string(), "/proc/gpufreq/gpufreq_opp_freq", lock);
        }
    } else if Path::new("/proc/gpufreqv2").exists() {
        write_unlock_core(fix_index, "/proc/gpufreqv2/fix_target_opp_index", lock);
    }
}

/// `1` = ignore limits (performance), `0` = respect limits (balanced/eco).
fn apply_gpu_power_limited(value: &str, lock: bool) {
    if !Path::new("/proc/gpufreq/gpufreq_power_limited").exists() {
        return;
    }

    for knob in GPU_POWER_LIMITED_KNOBS {
        write_unlock_core(
            &format!("{} {}", knob, value),
            "/proc/gpufreq/gpufreq_power_limited",
            lock,
        );
    }
}

/// dvfsrc (Vcore + DDR): `force_opp` for the hard-limit node, `req_opp` for the
/// DDR request, `governor` for both dvfsrc devfreq nodes.
fn apply_dvfsrc(force_opp: &str, req_opp: &str, governor: &str, lock: bool) {
    write_unlock_core(
        force_opp,
        "/sys/kernel/helio-dvfsrc/dvfsrc_force_vcore_dvfs_opp",
        lock,
    );
    write_unlock_core(governor, "/sys/class/devfreq/mtk-dvfsrc-devfreq/governor", lock);

    if let Ok(paths) = glob::glob("/sys/devices/platform/*.dvfsrc") {
        for path in paths.flatten() {
            if let Some(p_str) = path.to_str() {
                write_unlock_core(
                    req_opp,
                    &format!("{}/helio-dvfsrc/dvfsrc_req_ddr_opp", p_str),
                    lock,
                );
            }
        }
    }

    if let Ok(paths) = glob::glob("/sys/devices/platform/soc/*.dvfsrc") {
        for path in paths.flatten() {
            if let Some(p_str) = path.to_str() {
                write_unlock_core(
                    governor,
                    &format!("{}/mtk-dvfsrc-devfreq/devfreq/mtk-dvfsrc-devfreq/governor", p_str),
                    lock,
                );
            }
        }
    }
}

/// Only the first GPU that is found gets touched.
fn apply_mali_power_policy(policy: &str, lock: bool) {
    if let Ok(mut paths) = glob::glob("/sys/devices/platform/*.mali") {
        if let Some(Ok(path)) = paths.next() {
            write_unlock_core(policy, &format!("{}/power_policy", path.display()), lock);
        }
    }
}

pub fn mediatek_balance() {
    apply_ppm_policy_status("1", false);
    write_unlock("2", "/sys/kernel/fpsgo/common/force_onoff");
    restore_fpsgo_limits();
    write_unlock("1", "/sys/module/sspm_v3/holders/ged/parameters/is_GED_KPI_enabled");
    write_unlock("0", "/sys/devices/platform/boot_dramboost/dramboost/dramboost");
    write_unlock("0", "/proc/cpufreq/cpufreq_cci_mode");
    write_unlock("1", "/proc/cpufreq/cpufreq_power_mode");
    apply_gpu_opp_limit(Some(0), "-1", false);
    write_unlock("1", "/sys/devices/system/cpu/eas/enable");
    apply_gpu_power_limited("0", false);

    write_unlock("stop 0", "/proc/mtk_batoc_throttling/battery_oc_protect_stop");
    write_unlock("1", "/sys/kernel/eara_thermal/enable");
    write_unlock("1", "/sys/kernel/fpsgo/fbt/thrm_enable");
    write_unlock("65", "/sys/kernel/fpsgo/fbt/thrm_temp_th");
    write_unlock("-1", "/sys/kernel/fpsgo/fbt/thrm_limit_cpu");
    write_unlock("-1", "/sys/kernel/fpsgo/fbt/thrm_sub_cpu");
    write_unlock("enable", "/proc/gpufreqv2/aging_mode");
    write_unlock("1", "/sys/kernel/ged/hal/fastdvfs_mode");
    write_unlock("1", "/sys/module/mtk_core_ctl/parameters/policy_enable");
    if let Ok(paths) = glob::glob("/sys/devices/system/cpu/cpu*/core_ctl/enable") {
        for path in paths.flatten() {
            if let Some(p_str) = path.to_str() {
                write_unlock("1", p_str);
            }
        }
    }
    apply_dvfsrc("255", "-1", "userspace", false);
    apply_dram_freq(false);
    apply_mali_power_policy("coarse_demand", false);
}

pub fn mediatek_performance() {
    apply_ppm_policy_status("0", true);

    // FPSGO + GED KPI stay enabled together for frame pacing unless the user
    // explicitly disables FPSGO via `use_fpsgo`.
    if !cfg().use_fpsgo {
        write_lock("0", "/sys/kernel/fpsgo/common/force_onoff");
        write_lock("0", "/sys/module/sspm_v3/holders/ged/parameters/is_GED_KPI_enabled");
    } else {
        write_unlock("1", "/sys/module/sspm_v3/holders/ged/parameters/is_GED_KPI_enabled");
    }
    snapshot_fpsgo_limits();
    if let Ok(paths) = glob::glob("/sys/kernel/fpsgo/fbt/limit_*") {
        for path in paths.flatten() {
            if let Some(p_str) = path.to_str() {
                write_lock("9999000", p_str);
            }
        }
    }

    write_lock("1", "/sys/devices/platform/boot_dramboost/dramboost/dramboost");
    write_lock("1", "/proc/cpufreq/cpufreq_cci_mode");
    write_lock("3", "/proc/cpufreq/cpufreq_power_mode");
    apply_gpu_opp_limit(get_mtk_gpu_max_freq(), "0", true);
    write_lock("0", "/sys/devices/system/cpu/eas/enable");
    apply_gpu_power_limited("1", true);

    write_lock("stop 1", "/proc/mtk_batoc_throttling/battery_oc_protect_stop");
    write_lock("0", "/sys/kernel/eara_thermal/enable");
    write_lock("0", "/sys/kernel/fpsgo/fbt/thrm_enable");
    write_lock("300000", "/sys/kernel/fpsgo/fbt/thrm_temp_th");
    write_lock("-1", "/sys/kernel/fpsgo/fbt/thrm_limit_cpu");
    write_lock("-1", "/sys/kernel/fpsgo/fbt/thrm_sub_cpu");
    write_lock("disable", "/proc/gpufreqv2/aging_mode");
    write_lock("0", "/sys/kernel/ged/hal/fastdvfs_mode");
    write_lock("0", "/sys/module/mtk_core_ctl/parameters/policy_enable");
    if let Ok(paths) = glob::glob("/sys/devices/system/cpu/cpu*/core_ctl/enable") {
        for path in paths.flatten() {
            if let Some(p_str) = path.to_str() {
                write_lock("0", p_str);
            }
        }
    }
    apply_dvfsrc("0", "0", "performance", true);
    apply_dram_freq(true);
    apply_mali_power_policy("always_on", true);

    // Re-apply and lock PPM hard_userlimit + cpufreq scaling_min/max after
    // PPM_POLICY_THERMAL/FORCE_LIMIT/USER_LIMIT are disabled so all clusters
    // stay pinned at cpuinfo_max_freq.
    setgamefreqppm();
    setgov("performance");
}

pub fn mediatek_powersave() {
    apply_ppm_policy_status("1", false);
    write_unlock("2", "/sys/kernel/fpsgo/common/force_onoff");
    restore_fpsgo_limits();
    write_unlock("1", "/sys/module/sspm_v3/holders/ged/parameters/is_GED_KPI_enabled");
    write_unlock("0", "/sys/devices/platform/boot_dramboost/dramboost/dramboost");
    write_unlock("0", "/proc/cpufreq/cpufreq_cci_mode");
    write_unlock("1", "/proc/cpufreq/cpufreq_power_mode");
    apply_gpu_opp_limit(Some(0), "-1", false);
    write_unlock("1", "/sys/devices/system/cpu/eas/enable");
    apply_gpu_power_limited("0", false);

    write_unlock("stop 0", "/proc/mtk_batoc_throttling/battery_oc_protect_stop");
    write_unlock("1", "/sys/kernel/eara_thermal/enable");
    write_unlock("1", "/sys/kernel/fpsgo/fbt/thrm_enable");
    write_unlock("65", "/sys/kernel/fpsgo/fbt/thrm_temp_th");
    write_unlock("-1", "/sys/kernel/fpsgo/fbt/thrm_limit_cpu");
    write_unlock("-1", "/sys/kernel/fpsgo/fbt/thrm_sub_cpu");
    write_unlock("enable", "/proc/gpufreqv2/aging_mode");
    write_unlock("1", "/sys/kernel/ged/hal/fastdvfs_mode");
    write_unlock("1", "/sys/module/mtk_core_ctl/parameters/policy_enable");
    if let Ok(paths) = glob::glob("/sys/devices/system/cpu/cpu*/core_ctl/enable") {
        for path in paths.flatten() {
            if let Some(p_str) = path.to_str() {
                write_unlock("1", p_str);
            }
        }
    }
    apply_dvfsrc("255", "-1", "powersave", false);
    apply_dram_freq(false);
    apply_mali_power_policy("coarse_demand", false);
}
