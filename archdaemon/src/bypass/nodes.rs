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


use crate::core::BypassNode;


// ---------------------------------------------------------------------------
// bypass_list
// ---------------------------------------------------------------------------
pub const BYPASS_LIST: [BypassNode; 78] = [
    BypassNode { name: "COMMON_INPUT_SUSPEND", path: "/sys/class/power_supply/battery/input_suspend", on_val: "1", off_val: "0" },
    BypassNode { name: "COMMON_BATT_INPUT_SUSPEND", path: "/sys/class/power_supply/battery/battery_input_suspend", on_val: "1", off_val: "0" },
    BypassNode { name: "COMMON_CHG_CONTROL", path: "/sys/class/power_supply/battery/charger_control", on_val: "0", off_val: "1" },
    BypassNode { name: "COMMON_CHG_DISABLE", path: "/sys/class/power_supply/battery/charge_disable", on_val: "1", off_val: "0" },
    BypassNode { name: "COMMON_CHG_ENABLED_V1", path: "/sys/class/power_supply/battery/charging_enabled", on_val: "0", off_val: "1" },
    BypassNode { name: "COMMON_CHG_ENABLED_V2", path: "/sys/class/power_supply/battery/charge_enabled", on_val: "0", off_val: "1" },
    BypassNode { name: "COMMON_BATT_CHG_ENABLED", path: "/sys/class/power_supply/battery/battery_charging_enabled", on_val: "0", off_val: "1" },
    BypassNode { name: "COMMON_DEVICE_CHG_EN", path: "/sys/class/power_supply/battery/device/Charging_Enable", on_val: "0", off_val: "1" },

    BypassNode { name: "MTK_BYPASS_CHG", path: "/sys/devices/platform/charger/bypass_charger", on_val: "1", off_val: "0" },
    BypassNode { name: "MTK_CURRENT_CMD", path: "/proc/mtk_battery_cmd/current_cmd", on_val: "0 1", off_val: "0 0" },
    BypassNode { name: "TRAN_AICHG_DISABLE", path: "/sys/devices/platform/charger/tran_aichg_disable_charger", on_val: "1", off_val: "0" },
    BypassNode { name: "MTK_DISABLE_BATTERY_CHG", path: "/sys/devices/platform/mt-battery/disable_charger", on_val: "1", off_val: "0" },
    BypassNode { name: "MTK_ADV_PATH", path: "/proc/mtk_battery_cmd/en_power_path", on_val: "0", off_val: "1" },

    BypassNode { name: "OPLUS_MMI_1", path: "/sys/class/oplus_chg/battery/mmi_charging_enable", on_val: "0", off_val: "1" },
    BypassNode { name: "OPLUS_MMI_2", path: "/sys/class/power_supply/battery/mmi_charging_enable", on_val: "0", off_val: "1" },
    BypassNode { name: "OPLUS_MMI_3", path: "/sys/devices/virtual/oplus_chg/battery/mmi_charging_enable", on_val: "0", off_val: "1" },
    BypassNode { name: "OPLUS_MMI_SOC", path: "/sys/devices/platform/soc/soc:oplus,chg_intf/oplus_chg/battery/mmi_charging_enable", on_val: "0", off_val: "1" },
    BypassNode { name: "OPLUS_EXP_CHG_ENABLE", path: "/sys/devices/platform/soc/soc:oplus,chg_intf/oplus_chg/battery/chg_enable", on_val: "0", off_val: "1" },
    BypassNode { name: "OPLUS_COOLDOWN_STATE", path: "/sys/devices/platform/soc/soc:oplus,chg_intf/oplus_chg/battery/cool_down", on_val: "1", off_val: "0" },

    BypassNode { name: "AC_CHG_ENABLED", path: "/sys/class/power_supply/ac/charging_enabled", on_val: "0", off_val: "1" },
    BypassNode { name: "CHG_DATA_ENABLE", path: "/sys/class/power_supply/charge_data/enable_charger", on_val: "0", off_val: "1" },
    BypassNode { name: "DC_CHG_ENABLED", path: "/sys/class/power_supply/dc/charging_enabled", on_val: "0", off_val: "1" },
    BypassNode { name: "OP_DISABLE_CHG", path: "/sys/class/power_supply/battery/op_disable_charge", on_val: "1", off_val: "0" },
    BypassNode { name: "CHGALG_DISABLE_CHG", path: "/sys/class/power_supply/chargalg/disable_charging", on_val: "1", off_val: "0" },
    BypassNode { name: "BATT_CONNECT_DISABLE", path: "/sys/class/power_supply/battery/connect_disable", on_val: "1", off_val: "0" },
    BypassNode { name: "I2C_CHG_ENABLE", path: "/sys/devices/platform/omap/omap_i2c.3/i2c-3/3-005f/charge_enable", on_val: "0", off_val: "1" },
    BypassNode { name: "QPNP_SMB_BATT_EN", path: "/sys/devices/soc/qpnp-smbcharger-18/power_supply/battery/battery_charging_enabled", on_val: "0", off_val: "1" },

    BypassNode { name: "QCOM_SUSPEND", path: "/sys/class/qcom-battery/input_suspend", on_val: "1", off_val: "0" },
    BypassNode { name: "QCOM_EN_CHG", path: "/sys/class/qcom-battery/charging_enabled", on_val: "0", off_val: "1" },
    BypassNode { name: "QCOM_COOL_MODE", path: "/sys/class/qcom-battery/cool_mode", on_val: "1", off_val: "0" },
    BypassNode { name: "QCOM_PROTECT_EN", path: "/sys/class/qcom-battery/batt_protect_en", on_val: "1", off_val: "0" },
    BypassNode { name: "QCOM_BATT_PROTECTED", path: "/sys/class/qcom-battery/battery_protected", on_val: "1", off_val: "0" },
    BypassNode { name: "QCOM_PMIC_GLINK_SUSPEND", path: "/sys/devices/platform/soc/soc:qcom,pmic_glink/soc:qcom,pmic_glink:qcom,battery_charger/force_charger_suspend", on_val: "1", off_val: "0" },

    BypassNode { name: "PM8058_DISABLE", path: "/sys/module/pmic8058_charger/parameters/disabled", on_val: "1", off_val: "0" },
    BypassNode { name: "PM8921_DISABLE", path: "/sys/module/pm8921_charger/parameters/disabled", on_val: "1", off_val: "0" },
    BypassNode { name: "SMB137B_DISABLE", path: "/sys/module/smb137b/parameters/disabled", on_val: "1", off_val: "0" },
    BypassNode { name: "SMB1357_DISABLE_PROC", path: "/proc/smb1357_disable_chrg", on_val: "1", off_val: "0" },
    BypassNode { name: "BQ2589X_EN_CHG", path: "/sys/class/power_supply/bq2589x_charger/enable_charging", on_val: "0", off_val: "1" },

    BypassNode { name: "PIXEL_CHG_DISABLE", path: "/sys/devices/platform/soc/soc:google,charger/charge_disable", on_val: "1", off_val: "0" },
    BypassNode { name: "PIXEL_DEBUG_SUSPEND", path: "/sys/kernel/debug/google_charger/chg_suspend", on_val: "1", off_val: "0" },
    BypassNode { name: "PIXEL_INPUT_SUSPEND", path: "/sys/kernel/debug/google_charger/input_suspend", on_val: "1", off_val: "0" },
    BypassNode { name: "PIXEL_STOP_LEVEL", path: "/sys/devices/platform/google,charger/charge_stop_level", on_val: "5", off_val: "100" },
    BypassNode { name: "PIXEL_CHG_MODE", path: "/sys/kernel/debug/google_charger/chg_mode", on_val: "0", off_val: "1" },

    BypassNode { name: "SAM_STORE_MODE", path: "/sys/class/power_supply/battery/store_mode", on_val: "1", off_val: "0" },
    BypassNode { name: "LGE_CHG_ENABLE", path: "/sys/devices/platform/lge-unified-nodes/charging_enable", on_val: "0", off_val: "1" },
    BypassNode { name: "LGE_CHG_COMPLETED", path: "/sys/devices/platform/lge-unified-nodes/charging_completed", on_val: "1", off_val: "0" },
    BypassNode { name: "LGE_STOP_LEVEL", path: "/sys/module/lge_battery/parameters/charge_stop_level", on_val: "5", off_val: "100" },

    BypassNode { name: "ASUS_LIMIT_EN", path: "/sys/class/asuslib/charger_limit_en", on_val: "1", off_val: "0" },
    BypassNode { name: "ASUS_SUSPEND_EN", path: "/sys/class/asuslib/charging_suspend_en", on_val: "1", off_val: "0" },
    BypassNode { name: "HUAWEI_CHG_EN_1", path: "/sys/devices/platform/huawei_charger/enable_charger", on_val: "0", off_val: "1" },
    BypassNode { name: "HUAWEI_CHG_EN_2", path: "/sys/class/hw_power/charger/charge_data/enable_charger", on_val: "0", off_val: "1" },

    BypassNode { name: "NUBIA_BYPASS_MODE", path: "/sys/kernel/nubia_charge/charger_bypass", on_val: "on", off_val: "off" },
    BypassNode { name: "MANTA_CHG_EN", path: "/sys/devices/virtual/power_supply/manta-battery/charge_enabled", on_val: "0", off_val: "1" },
    BypassNode { name: "CAT_CHG_SWITCH", path: "/sys/devices/platform/battery/CCIChargerSwitch", on_val: "0", off_val: "1" },
    BypassNode { name: "SPREADTRUM_STOP_CHG", path: "/sys/class/power_supply/battery/stop_charge", on_val: "1", off_val: "0" },
    BypassNode { name: "TEGRA_I2C_STATE", path: "/sys/devices/platform/tegra12-i2c.0/i2c-0/0-006b/charging_state", on_val: "disabled", off_val: "enabled" },

    BypassNode { name: "SIOP_LEVEL_CTRL", path: "/sys/class/power_supply/battery/siop_level", on_val: "0", off_val: "100" },
    BypassNode { name: "SMART_INTERRUPT_CHG", path: "/sys/class/power_supply/battery_ext/smart_charging_interruption", on_val: "1", off_val: "0" },
    BypassNode { name: "CHG_LIMIT_ENABLE", path: "/proc/driver/charger_limit_enable", on_val: "1", off_val: "0" },
    BypassNode { name: "CHG_LIMIT_VAL", path: "/proc/driver/charger_limit", on_val: "5", off_val: "100" },
    BypassNode { name: "QPNP_ADAPTIVE_BLOCK", path: "/sys/module/qpnp_adaptive_charge/parameters/blocking", on_val: "1", off_val: "0" },
    BypassNode { name: "BATT_TEST_MODE", path: "/sys/class/power_supply/battery/test_mode", on_val: "1", off_val: "2" },
    BypassNode { name: "BATT_SLATE_MODE", path: "/sys/class/power_supply/battery/batt_slate_mode", on_val: "1", off_val: "0" },
    BypassNode { name: "BATT_DEFENDER_CNT", path: "/sys/class/power_supply/battery/bd_trickle_cnt", on_val: "1", off_val: "0" },
    BypassNode { name: "IDT_PIN_EN", path: "/sys/class/power_supply/idt/pin_enabled", on_val: "1", off_val: "0" },
    BypassNode { name: "CHG_STATE_CTRL", path: "/sys/class/power_supply/battery/charge_charger_state", on_val: "1", off_val: "0" },
    BypassNode { name: "ADAPTER_CC_MODE", path: "/sys/class/power_supply/main/adapter_cc_mode", on_val: "1", off_val: "0" },
    BypassNode { name: "HMT_TA_CHG", path: "/sys/class/power_supply/battery/hmt_ta_charge", on_val: "0", off_val: "1" },
    BypassNode { name: "MAXFG_OFF_CHG", path: "/sys/class/power_supply/maxfg/offmode_charger", on_val: "1", off_val: "0" },
    BypassNode { name: "COOL_MODE_MAIN", path: "/sys/class/power_supply/main/cool_mode", on_val: "1", off_val: "0" },
    BypassNode { name: "RESTRICTED_CHG_BATT", path: "/sys/class/power_supply/battery/restricted_charging", on_val: "1", off_val: "0" },
    BypassNode { name: "RESTRICTED_CHG_WIRELESS", path: "/sys/class/power_supply/wireless/restricted_charging", on_val: "1", off_val: "0" },
    BypassNode { name: "XIAOMI_MCA_INPUT_SUSPEND_V1", path: "/sys/devices/platform/soc/soc:mca_charge_interface/input_suspend", on_val: "1", off_val: "0" },
    BypassNode { name: "XIAOMI_MCA_CHARGE_ENABLE_V1", path: "/sys/devices/platform/soc/soc:mca_charge_interface/charge_enable", on_val: "0", off_val: "1" },
    BypassNode { name: "XIAOMI_MCA_STOP_HANDLE_V1", path: "/sys/devices/platform/soc/soc:mca_business_charger/stop_handle_charge", on_val: "1", off_val: "0" },
    BypassNode { name: "XIAOMI_XM_INPUT_SUSPEND", path: "/sys/class/xm_power/charger/charge_interface/input_suspend", on_val: "1", off_val: "0" },
    BypassNode { name: "XIAOMI_XM_STOP_HANDLE", path: "/sys/class/xm_power/charger/charger_common/stop_handle_charge", on_val: "1", off_val: "0" },
    BypassNode { name: "XIAOMI_XM_CHARGE_ENABLE", path: "/sys/class/xm_power/charger/charge_interface/charge_enable", on_val: "0", off_val: "1" },
];

/// Nodes excluded from automatic full-device compatibility scans (`-cbc`).
///
/// On Samsung devices (e.g. Galaxy S25 Ultra):
/// - `SAM_STORE_MODE` (`store_mode`) can latch charging off until reboot even
///   after rewriting `0`.
/// - `BATT_SLATE_MODE` (`batt_slate_mode`) can trigger an immediate reboot.
/// - `BATT_TEST_MODE` (`test_mode`) is a factory diagnostic switch rather than
///   a safe standby-charge toggle.
///
/// They remain in `BYPASS_LIST` so existing configurations and explicit
/// single-node tests (`--testbypass <name>`) keep working.
pub const AUTO_SCAN_UNSAFE: &[&str] = &[
    "SAM_STORE_MODE",
    "BATT_TEST_MODE",
    "BATT_SLATE_MODE",
];

pub fn is_auto_scan_unsafe(name: &str) -> bool {
    AUTO_SCAN_UNSAFE.contains(&name)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn samsung_hazardous_nodes_excluded_from_auto_scan() {
        assert!(is_auto_scan_unsafe("SAM_STORE_MODE"));
        assert!(is_auto_scan_unsafe("BATT_TEST_MODE"));
        assert!(is_auto_scan_unsafe("BATT_SLATE_MODE"));
        assert!(!is_auto_scan_unsafe("SIOP_LEVEL_CTRL"));
        assert!(!is_auto_scan_unsafe("HMT_TA_CHG"));
    }
}
