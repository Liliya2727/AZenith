/*
 * Copyright (C) 2026-2027 Zexshia
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package zx.azenith.ui.livemonitor

import android.content.SharedPreferences

const val GLOBAL_LM_PREFIX = "gs_global_"
private const val GLOBAL_LM_ENABLED_KEY = "gs_global_lm_enabled"

data class SidePanelLiveMonitorState(
    val enabled: Boolean = false,
    val layoutStyle: String = "line",
    val showFps: Boolean = true,
    val showCpu: Boolean = false,
    val showGpu: Boolean = false,
    val showTemp: Boolean = true,
    val showPing: Boolean = false,
    val showBattery: Boolean = false,
    val showProfile: Boolean = false,
    val opacity: Int = 92,
    val scalePercent: Int = 100,
    val tempSource: String = "battery"
)

fun loadGlobalLiveMonitorState(prefs: SharedPreferences): SidePanelLiveMonitorState =
    loadLiveMonitorState(prefs, GLOBAL_LM_PREFIX)

fun saveGlobalLiveMonitorState(
    prefs: SharedPreferences,
    state: SidePanelLiveMonitorState
) {
    val editor = prefs.edit()
    saveLiveMonitorState(editor, GLOBAL_LM_PREFIX, state)
    editor.apply()
}

fun loadLiveMonitorState(prefs: SharedPreferences, prefix: String): SidePanelLiveMonitorState {
    fun getBool(suffix: String, defaultVal: Boolean): Boolean = when {
        prefs.contains("${prefix}$suffix") -> prefs.getBoolean("${prefix}$suffix", defaultVal)
        prefix != GLOBAL_LM_PREFIX && prefs.contains("${GLOBAL_LM_PREFIX}$suffix") ->
            prefs.getBoolean("${GLOBAL_LM_PREFIX}$suffix", defaultVal)
        else -> defaultVal
    }
    fun getInt(suffix: String, defaultVal: Int): Int = when {
        prefs.contains("${prefix}$suffix") -> prefs.getInt("${prefix}$suffix", defaultVal)
        prefix != GLOBAL_LM_PREFIX && prefs.contains("${GLOBAL_LM_PREFIX}$suffix") ->
            prefs.getInt("${GLOBAL_LM_PREFIX}$suffix", defaultVal)
        else -> defaultVal
    }
    fun getStr(suffix: String, defaultVal: String): String = when {
        prefs.contains("${prefix}$suffix") -> prefs.getString("${prefix}$suffix", defaultVal) ?: defaultVal
        prefix != GLOBAL_LM_PREFIX && prefs.contains("${GLOBAL_LM_PREFIX}$suffix") ->
            prefs.getString("${GLOBAL_LM_PREFIX}$suffix", defaultVal) ?: defaultVal
        else -> defaultVal
    }

    val showFps = getBool("lm_fps", true)
    val showCpu = getBool("lm_cpu", false)
    val showGpu = getBool("lm_gpu", false)
    val showTemp = getBool("lm_temp", true)
    val showPing = getBool("lm_ping", false)
    val showBattery = getBool("lm_battery", false)
    val showProfile = getBool("lm_profile", false)
    val anyMetricEnabled = showFps || showCpu || showGpu || showTemp || showPing || showBattery || showProfile
    val enabled = if (prefs.contains(GLOBAL_LM_ENABLED_KEY)) {
        prefs.getBoolean(GLOBAL_LM_ENABLED_KEY, false)
    } else {
        prefs.getBoolean("${prefix}lm_enabled", false)
    }

    return SidePanelLiveMonitorState(
        enabled = enabled,
        layoutStyle = getStr("lm_style", "line"),
        showFps = if (anyMetricEnabled) showFps else true,
        showCpu = showCpu,
        showGpu = showGpu,
        showTemp = showTemp,
        showPing = showPing,
        showBattery = showBattery,
        showProfile = showProfile,
        opacity = getInt("lm_opacity", 92).coerceIn(40, 100),
        scalePercent = getInt("lm_scale", 100).coerceIn(75, 140),
        tempSource = getStr("lm_temp_src", "battery")
    )
}

fun saveLiveMonitorState(
    editor: SharedPreferences.Editor,
    prefix: String,
    state: SidePanelLiveMonitorState
) {
    editor.putBoolean(GLOBAL_LM_ENABLED_KEY, state.enabled)
    editor.putBoolean("${prefix}lm_enabled", state.enabled)
    editor.putString("${prefix}lm_style", state.layoutStyle)
    editor.putBoolean("${prefix}lm_fps", state.showFps)
    editor.putBoolean("${prefix}lm_cpu", state.showCpu)
    editor.putBoolean("${prefix}lm_gpu", state.showGpu)
    editor.putBoolean("${prefix}lm_temp", state.showTemp)
    editor.putBoolean("${prefix}lm_ping", state.showPing)
    editor.putBoolean("${prefix}lm_battery", state.showBattery)
    editor.putBoolean("${prefix}lm_profile", state.showProfile)
    editor.putInt("${prefix}lm_opacity", state.opacity)
    editor.putInt("${prefix}lm_scale", state.scalePercent)
    editor.putString("${prefix}lm_temp_src", state.tempSource)
}
