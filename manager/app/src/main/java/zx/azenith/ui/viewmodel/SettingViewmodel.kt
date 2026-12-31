/*
 * Copyright (C) 2026-2027 Zexshia
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package zx.azenith.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import zx.azenith.ipc.AZenithIpcClient
import zx.azenith.ui.util.ConfigUtils
import zx.azenith.ui.util.RootUtils
import zx.azenith.ui.util.TapHapticState
import zx.azenith.ui.util.fireConfirmHaptic
import zx.azenith.ui.util.isTapHapticEnabled
import zx.azenith.ui.util.setTapHapticEnabled

data class SettingsUiState(
    val disableTweak: Boolean = false,
    val stateToast: Boolean = false,
    val tapHaptic: Boolean = true,
    val autoMode: Boolean = false,
    val debugMode: Boolean = false,
    val profileTimeout: Boolean = false,
    val profileNotifications: Boolean = false,
    val soundEffects: Boolean = true,
    val isLoaded: Boolean = false
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        loadProps()
        observeAutoModeBus()
    }

    private fun observeAutoModeBus() {
        viewModelScope.launch {
            AutoModeBus.changes.collect { state ->
                // state "1" = auto mode active, "0" = manual. The toggle is
                // "Disable Auto Mode", so it is checked when auto is off.
                val disableAuto = state != "1"
                _uiState.value = _uiState.value.copy(autoMode = disableAuto)
            }
        }
    }

    private fun loadProps() {
        viewModelScope.launch(Dispatchers.IO) {
            val cfg = ConfigUtils.load()
            val disableTweak = cfg.disableTweak
            val stateToast = cfg.showToast
            val tapHaptic = isTapHapticEnabled(getApplication())
            val autoMode = !cfg.autoMode
            val debugMode = cfg.debugMode
            val profileTimeout = cfg.dropForeground
            val profileNotifications = cfg.profileNotifications
            val soundEffects = zx.azenith.ui.util.isSoundEffectsEnabled(getApplication())
    
            TapHapticState.enabled.value = tapHaptic
            zx.azenith.ui.util.SoundEffectsState.enabled.value = soundEffects
            _uiState.value = SettingsUiState(
                disableTweak = disableTweak,
                stateToast = stateToast,
                tapHaptic = tapHaptic,
                autoMode = autoMode,
                debugMode = debugMode,
                profileTimeout = profileTimeout,
                profileNotifications = profileNotifications,
                soundEffects = soundEffects,
                isLoaded = true
            )
        }
    }

    fun setSoundEffects(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(soundEffects = enabled)
        zx.azenith.ui.util.setSoundEffectsEnabled(getApplication(), enabled)
    }

    /** UI-only preference, so it is stored in SharedPreferences, not a system property. */
    fun setTapHaptic(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(tapHaptic = enabled)
        setTapHapticEnabled(getApplication(), enabled)
    }

    /**
     * The toggle owns its own feedback instead of leaning on the window hook. Turning it on pulses
     * through the decor view, which the hook cannot do because the flag is still false while this
     * runs; turning it off stays silent, and [TapHapticState.suppressTap] stands the hook down so
     * switching feedback off cannot be the one action that still buzzes.
     */
    fun onTapHapticToggle(enabled: Boolean) {
        if (enabled) fireConfirmHaptic(getApplication())
        else TapHapticState.suppressTap = true
        setTapHaptic(enabled)
    }
    
    fun setProfileNotifications(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(profileNotifications = enabled)
        viewModelScope.launch(Dispatchers.IO) {
            val flag = if (enabled) "-sn" else "-hn"
            ConfigUtils.setBool("profile_notifications", enabled)
            if (!AZenithIpcClient.setProfileNotifications(enabled)) {
                Shell.cmd("/data/adb/modules/AZenith/system/bin/sys.azenith-service $flag").submit()
            }
        }
    }
    
    fun setShowToast(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(stateToast = enabled)
        viewModelScope.launch(Dispatchers.IO) {
            ConfigUtils.setBool("show_toast", enabled)
        }
    }

    fun setAutoMode(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(autoMode = enabled)
        val state = if (enabled) "0" else "1"
        // Home and Settings are separate ViewModel instances, so the home
        // screen cannot see this state change on its own. Broadcast it.
        AutoModeBus.notify(state)
        viewModelScope.launch(Dispatchers.IO) {
            ConfigUtils.setBool("auto_mode", !enabled)
            if (!AZenithIpcClient.setAutoMode(if (enabled) 0 else 1)) {
                RootUtils.writeRootFile("/data/adb/.config/AZenith/API/current_modes", "$state\n")
            }
        }
    }

    fun setDebugMode(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(debugMode = enabled)
        viewModelScope.launch(Dispatchers.IO) {
            ConfigUtils.setBool("debug_mode", enabled)
        }
    }

    fun setDisableTweak(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(disableTweak = enabled)
        viewModelScope.launch(Dispatchers.IO) {
            ConfigUtils.setBool("disable_tweak", enabled)
        }
    }

    fun setProfileTimeout(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(profileTimeout = enabled)
        viewModelScope.launch(Dispatchers.IO) {
            ConfigUtils.setBool("drop_foreground", enabled)
        }
    }
}
