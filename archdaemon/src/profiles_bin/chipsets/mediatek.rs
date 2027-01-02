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

/// Initial `/proc/gpufreqv2/limit_table` (or v1) entries captured once before
/// Performance disables throttle rows, so Balanced/Powersave can restore stock values.
static INITIAL_GPU_LIMITS: OnceLock<(String, Vec<(usize, u8, u8)>)> = OnceLock::new();

const GPU_POWER_LIMITED_PATHS: [&str; 3] = [
    "/proc/gpufreq/gpufreq_power_limited",
    "/proc/gpufreqv2/power_limited",
    "/proc/gpufreqv2/gpufreq_power_limited",
];

const GPU_LIMIT_TABLE_PATHS: [&str; 2] = [
    "/proc/gpufreqv2/limit_table",
    "/proc/gpufreq/gpufreq_limit_table",
];

const GPU_LIMIT_DISABLE_NAMES: [&str; 9] = [
    "THERMAL_AP",
    "THERMAL_EB",
    "THERMAL_PROTECT",
    "BATT_OC",
    "BATT_PERCENT",
    "LOW_BATT",
    "PBM",
    "POWERHAL",
    "PEAK_POWER",
];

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
    for path in GPU_POWER_LIMITED_PATHS {
        if !Path::new(path).exists() {
            continue;
        }
        for knob in GPU_POWER_LIMITED_KNOBS {
            write_unlock_core(&format!("{} {}", knob, value), path, lock);
        }
    }
}

fn parse_gpu_limit_table(content: &str) -> Vec<(usize, String, u8, u8)> {
    let mut rows = Vec::new();
    for line in content.lines() {
        let Some(bracket_start) = line.find('[') else { continue };
        let Some(bracket_end) = line[bracket_start + 1..].find(']') else { continue };
        let id_str = line[bracket_start + 1..bracket_start + 1 + bracket_end].trim();
        let Ok(id) = id_str.parse::<usize>() else { continue };
        let rest = &line[bracket_start + 1 + bracket_end + 1..];
        let mut tokens = rest.split_whitespace();
        let Some(name_tok) = tokens.next() else { continue };
        let name = name_tok.trim_end_matches(':').trim().to_string();
        let mut nums = Vec::new();
        for tok in rest.split(|c: char| !c.is_ascii_digit()) {
            if !tok.is_empty() {
                if let Ok(n) = tok.parse::<u8>() {
                    nums.push(n);
                }
            }
        }
        let (c_en, f_en) = if nums.len() >= 2 {
            (nums[nums.len() - 2], nums[nums.len() - 1])
        } else {
            (1, 1)
        };
        rows.push((id, name, c_en, f_en));
    }
    rows
}

fn apply_gpu_limit_table(disable: bool) {
    let Some(path) = GPU_LIMIT_TABLE_PATHS.iter().copied().find(|p| Path::new(p).exists()) else {
        return;
    };
    let Ok(content) = fs::read_to_string(path) else {
        return;
    };
    let rows = parse_gpu_limit_table(&content);
    if rows.is_empty() {
        return;
    }

    let (saved_path, saved_entries) = INITIAL_GPU_LIMITS.get_or_init(|| {
        let targets = rows
            .iter()
            .filter(|(_, name, _, _)| GPU_LIMIT_DISABLE_NAMES.iter().any(|k| name == k))
            .map(|(id, _, c_en, f_en)| (*id, *c_en, *f_en))
            .collect();
        (path.to_string(), targets)
    });

    if disable {
        for (id, _, _) in saved_entries {
            write_unlock(&format!("{} 0 0", id), saved_path);
        }
    } else {
        for (id, c_en, f_en) in saved_entries {
            write_unlock(&format!("{} {} {}", id, c_en, f_en), saved_path);
        }
    }
}

fn apply_mtk_extra_limiters(perf: bool, lock: bool) {
    let dis = if perf { "1" } else { "0" };
    let en = if perf { "0" } else { "1" };
    write_unlock_core(dis, "/proc/perfmgr/syslimiter/syslimiter_force_disable", lock);
    write_unlock_core(en, "/proc/ppm/cobra_limit_to_budget", lock);
    write_unlock_core(en, "/proc/ppm/cobra_budget_to_limit", lock);
    write_unlock_core(
        if perf { "enable 0" } else { "enable 1" },
        "/proc/perfmgr/tchbst/user/usrtch",
        lock,
    );
}

fn apply_fpsgo_deep_tuning(perf: bool, eco: bool, lock: bool) {
    let on = if perf { "1" } else { "0" };
    let off = if perf { "0" } else { "1" };
    let bhr = if perf { "1" } else if eco { "8" } else { "5" };

    write_unlock_core(if perf { "100" } else { "0" }, "/sys/kernel/fpsgo/common/gpu_block_boost", lock);
    for (node, val) in [
        ("enable_ceiling", off),
        ("engine_cooler_enable", off),
        ("boost_ta", on),
        ("boost_VIP", on),
        ("ultra_rescue", on),
        ("rescue_enhance_f", on),
        ("bhr_opp", bhr),
        ("switch_idleprefer", off),
    ] {
        write_unlock_core(val, &format!("/sys/kernel/fpsgo/fbt/{node}"), lock);
    }
    write_unlock_core(off, "/sys/kernel/fpsgo/fstb/adopt_low_fps", lock);
    write_unlock_core(on, "/sys/kernel/fpsgo/xgf/xgf_uboost", lock);
}

fn apply_ged_parameters(perf: bool, eco: bool, lock: bool) {
    let boost = if perf { "1" } else { "0" };
    let smart = if eco { "0" } else { "1" };
    for (node, val) in [
        ("gx_game_mode", boost),
        ("gx_3D_benchmark_on", boost),
        ("ged_boost_enable", boost),
        ("boost_gpu_enable", boost),
        ("enable_gpu_boost", boost),
        ("boost_extra", boost),
        ("ged_smart_boost", smart),
        ("gpu_dvfs_enable", "1"),
    ] {
        write_unlock_core(val, &format!("/sys/module/ged/parameters/{node}"), lock);
    }
}

fn apply_sugov_ext(up_us: &str, down_us: &str, lock: bool) {
    if let Ok(paths) = glob::glob("/sys/devices/system/cpu/cpufreq/policy*/sugov_ext") {
        for path in paths.flatten() {
            if let Some(base) = path.to_str() {
                write_unlock_core(up_us, &format!("{base}/up_rate_limit_us"), lock);
                write_unlock_core(down_us, &format!("{base}/down_rate_limit_us"), lock);
            }
        }
    }
}

/// Boot-time stock sysfs snapshots stored in tmpfs (`/dev/`) so they persist
/// across `--profiles-run` child processes and reset automatically on reboot.
const MTK_STOCK_THRM_TH_CACHE: &str = "/dev/.azenith_mtk_thrm_th";
const MTK_STOCK_DVFSRC_GOV_CACHE: &str = "/dev/.azenith_mtk_dvfsrc_gov";
const MTK_THRM_TH_PATH: &str = "/sys/kernel/fpsgo/fbt/thrm_temp_th";
const MTK_DVFSRC_GOV_PATH: &str = "/sys/class/devfreq/mtk-dvfsrc-devfreq/governor";

/// Snapshot a sysfs node's boot-time stock value once per boot before any
/// profile mutates it, returning the cached stock value (or `fallback`).
fn snapshot_or_read_stock(sysfs_path: &str, cache_path: &str, fallback: &str) -> String {
    if let Ok(cached) = fs::read_to_string(cache_path) {
        let v = cached.trim();
        if !v.is_empty() {
            return v.to_string();
        }
    }
    if let Ok(current) = fs::read_to_string(sysfs_path) {
        let v = current.trim();
        if !v.is_empty() {
            let _ = fs::write(cache_path, v);
            return v.to_string();
        }
    }
    fallback.to_string()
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
    apply_gpu_limit_table(false);
    apply_mtk_extra_limiters(false, false);
    apply_fpsgo_deep_tuning(false, false, false);
    apply_ged_parameters(false, false, false);
    apply_sugov_ext("1000", "1000", false);

    let stock_thrm_th = snapshot_or_read_stock(MTK_THRM_TH_PATH, MTK_STOCK_THRM_TH_CACHE, "65");
    let stock_dvfsrc_gov =
        snapshot_or_read_stock(MTK_DVFSRC_GOV_PATH, MTK_STOCK_DVFSRC_GOV_CACHE, "userspace");

    write_unlock("stop 0", "/proc/mtk_batoc_throttling/battery_oc_protect_stop");
    write_unlock("1", "/sys/kernel/eara_thermal/enable");
    write_unlock("1", "/sys/kernel/fpsgo/fbt/thrm_enable");
    write_unlock(&stock_thrm_th, MTK_THRM_TH_PATH);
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
    apply_dvfsrc("255", "-1", &stock_dvfsrc_gov, false);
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
    apply_gpu_limit_table(true);
    apply_mtk_extra_limiters(true, true);
    apply_fpsgo_deep_tuning(true, false, true);
    apply_ged_parameters(true, false, true);
    apply_sugov_ext("0", "4000", true);

    // Capture boot-time stock values before Performance overrides them.
    let _ = snapshot_or_read_stock(MTK_THRM_TH_PATH, MTK_STOCK_THRM_TH_CACHE, "65");
    let _ = snapshot_or_read_stock(MTK_DVFSRC_GOV_PATH, MTK_STOCK_DVFSRC_GOV_CACHE, "userspace");

    write_lock("stop 1", "/proc/mtk_batoc_throttling/battery_oc_protect_stop");
    write_lock("0", "/sys/kernel/eara_thermal/enable");
    write_lock("0", "/sys/kernel/fpsgo/fbt/thrm_enable");
    write_lock("300000", MTK_THRM_TH_PATH);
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
    apply_gpu_limit_table(false);
    apply_mtk_extra_limiters(false, false);
    apply_fpsgo_deep_tuning(false, true, false);
    apply_ged_parameters(false, true, false);
    apply_sugov_ext("4000", "500", false);

    let stock_thrm_th = snapshot_or_read_stock(MTK_THRM_TH_PATH, MTK_STOCK_THRM_TH_CACHE, "65");

    write_unlock("stop 0", "/proc/mtk_batoc_throttling/battery_oc_protect_stop");
    write_unlock("1", "/sys/kernel/eara_thermal/enable");
    write_unlock("1", "/sys/kernel/fpsgo/fbt/thrm_enable");
    write_unlock(&stock_thrm_th, MTK_THRM_TH_PATH);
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
