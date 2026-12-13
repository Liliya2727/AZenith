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

data class SidePanelLiveMonitorState(
    val enabled: Boolean = false,
    val layoutStyle: String = "line",
    val showFps: Boolean = true,
    val showCpu: Boolean = true,
    val showGpu: Boolean = true,
    val showTemp: Boolean = false,
    val showPing: Boolean = false,
    val showBattery: Boolean = false,
    val showProfile: Boolean = false,
    val opacity: Int = 92,
    val scalePercent: Int = 100,
    val tempSource: String = "soc"
)

fun loadLiveMonitorState(prefs: SharedPreferences, prefix: String): SidePanelLiveMonitorState {
    val showFps = prefs.getBoolean("${prefix}lm_fps", true)
    val showCpu = prefs.getBoolean("${prefix}lm_cpu", true)
    val showGpu = prefs.getBoolean("${prefix}lm_gpu", true)
    val showTemp = prefs.getBoolean("${prefix}lm_temp", false)
    val showPing = prefs.getBoolean("${prefix}lm_ping", false)
    val showBattery = prefs.getBoolean("${prefix}lm_battery", false)
    val showProfile = prefs.getBoolean("${prefix}lm_profile", false)
    val anyMetricEnabled = showFps || showCpu || showGpu || showTemp || showPing || showBattery || showProfile

    return SidePanelLiveMonitorState(
        enabled = prefs.getBoolean("${prefix}lm_enabled", false),
        layoutStyle = prefs.getString("${prefix}lm_style", "line") ?: "line",
        showFps = if (anyMetricEnabled) showFps else true,
        showCpu = showCpu,
        showGpu = showGpu,
        showTemp = showTemp,
        showPing = showPing,
        showBattery = showBattery,
        showProfile = showProfile,
        opacity = prefs.getInt("${prefix}lm_opacity", 92).coerceIn(40, 100),
        scalePercent = prefs.getInt("${prefix}lm_scale", 100).coerceIn(75, 140),
        tempSource = prefs.getString("${prefix}lm_temp_src", "soc") ?: "soc"
    )
}

fun saveLiveMonitorState(
    editor: SharedPreferences.Editor,
    prefix: String,
    state: SidePanelLiveMonitorState
) {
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
