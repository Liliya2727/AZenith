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
    val layoutStyle: String = "default",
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

fun normalizeLiveMonitorLayoutStyle(raw: String?): String = when (raw?.trim()?.lowercase()) {
    "stacked" -> "stacked"
    "minimal" -> "minimal"
    "default", "line", null, "" -> "default"
    else -> "default"
}

fun loadLiveMonitorState(prefs: SharedPreferences, prefix: String = GLOBAL_LM_PREFIX): SidePanelLiveMonitorState {
    val g = GLOBAL_LM_PREFIX
    fun getBool(suffix: String, defaultVal: Boolean): Boolean =
        prefs.getBoolean("${g}$suffix", defaultVal)
    fun getInt(suffix: String, defaultVal: Int): Int =
        prefs.getInt("${g}$suffix", defaultVal)
    fun getStr(suffix: String, defaultVal: String): String =
        prefs.getString("${g}$suffix", defaultVal) ?: defaultVal

    val showCpu = getBool("lm_cpu", false)
    val showGpu = getBool("lm_gpu", false)
    val showTemp = getBool("lm_temp", true)
    val showPing = getBool("lm_ping", false)
    val showBattery = getBool("lm_battery", false)
    val showProfile = getBool("lm_profile", false)
    val enabled = prefs.getBoolean(GLOBAL_LM_ENABLED_KEY, false)

    return SidePanelLiveMonitorState(
        enabled = enabled,
        layoutStyle = normalizeLiveMonitorLayoutStyle(getStr("lm_style", "default")),
        showFps = true,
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
    prefix: String = GLOBAL_LM_PREFIX,
    state: SidePanelLiveMonitorState
) {
    val g = GLOBAL_LM_PREFIX
    val normalizedStyle = normalizeLiveMonitorLayoutStyle(state.layoutStyle)
    editor.putBoolean(GLOBAL_LM_ENABLED_KEY, state.enabled)
    editor.putString("${g}lm_style", normalizedStyle)
    editor.putBoolean("${g}lm_fps", true)
    editor.putBoolean("${g}lm_cpu", state.showCpu)
    editor.putBoolean("${g}lm_gpu", state.showGpu)
    editor.putBoolean("${g}lm_temp", state.showTemp)
    editor.putBoolean("${g}lm_ping", state.showPing)
    editor.putBoolean("${g}lm_battery", state.showBattery)
    editor.putBoolean("${g}lm_profile", state.showProfile)
    editor.putInt("${g}lm_opacity", state.opacity)
    editor.putInt("${g}lm_scale", state.scalePercent)
    editor.putString("${g}lm_temp_src", state.tempSource)
}
