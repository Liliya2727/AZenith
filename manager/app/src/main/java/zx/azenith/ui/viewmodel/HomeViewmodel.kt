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

package zx.azenith.ui.viewmodel


import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import zx.azenith.R
import zx.azenith.ipc.AZenithIpcClient
import zx.azenith.ui.util.ConfigUtils
import zx.azenith.ui.util.RootUtils
import zx.azenith.ui.util.isBannerImageEnabled

enum class RootStatusState { Checking, Granted, NotGranted }

/** Ordered startup handshake behind the banner; the module check needs the shell, so root comes first. */
enum class StartupStage { WaitingForRoot, RootGranted, FetchingModule, Ready, RootUnavailable }

/** The transient stages finish in microseconds, so they need a floor to be readable at all. */
private const val STARTUP_STAGE_DWELL_MS = 600L


data class HomeUiState(
    val isBannerEnabled: Boolean = false,
    val moduleInstalled: Boolean = false,
    val autoMode: String? = null,
    val rootStatus: Boolean = false,
    val rootStatusState: RootStatusState = RootStatusState.Checking,
    val startupStage: StartupStage = StartupStage.WaitingForRoot,
    val serviceStatusRes: Int = R.string.status_initializing,
    val servicePid: String = "",
    val currentProfileRes: Int = R.string.status_initializing,
    val currentProfileValue: String = "",
    val isProfileApplying: Boolean = false,
    val pendingProfileValue: String = "",
    val runningGamePkg: String? = null,
    val runningGameStartTime: String? = null
)


class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()
    private var profileApplyTimeoutJob: Job? = null

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "enable_banner_image") {
            _uiState.update { it.copy(isBannerEnabled = context.isBannerImageEnabled()) }
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        _uiState.update { it.copy(isBannerEnabled = context.isBannerImageEnabled()) }
        
        observeRootUtils()
        observeAutoModeBus()
        fetchInitialSystemData()
    }

    private fun observeAutoModeBus() {
        viewModelScope.launch {
            AutoModeBus.changes.collect { state ->
                _uiState.update { it.copy(autoMode = state) }
            }
        }
    }

    private fun observeRootUtils() {
        viewModelScope.launch(Dispatchers.IO) {
            RootUtils.observeServiceStatusRes().collect { (statusRes, pid) ->
                _uiState.update { it.copy(serviceStatusRes = statusRes, servicePid = pid) }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            RootUtils.observeProfileRes().collect { profileRes ->
                _uiState.update { it.copy(currentProfileRes = profileRes) }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            RootUtils.observeProfileValue().collect { value ->
                _uiState.update { state ->
                    val doneApplying = state.isProfileApplying && value == state.pendingProfileValue
                    if (doneApplying) profileApplyTimeoutJob?.cancel()
                    state.copy(
                        currentProfileValue = value,
                        // The daemon has confirmed the switch, so the spinner has done its job.
                        // Resolving on value rather than on the call returning is what keeps it
                        // honest: applyProfile returns before the profile actually changes.
                        isProfileApplying = if (doneApplying) false else state.isProfileApplying
                    )
                }
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            AutoModeBus.changes.collect { mode ->
                _uiState.update { it.copy(autoMode = mode) }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            RootUtils.observeAutoMode().collect { mode ->
                _uiState.update { it.copy(autoMode = mode) }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            RootUtils.observeGameInfo().collect { info ->
                _uiState.update {
                    it.copy(
                        runningGamePkg = info.pkg,
                        runningGameStartTime = info.startTime
                    )
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            AZenithIpcClient.daemonConnected.collect { connected ->
                val cur = _uiState.value
                if (connected && cur.rootStatusState == RootStatusState.NotGranted) {
                    fetchInitialSystemData()
                } else if (!connected && cur.rootStatusState == RootStatusState.Granted) {
                    _uiState.update {
                        it.copy(
                            rootStatus = false,
                            rootStatusState = RootStatusState.NotGranted,
                            moduleInstalled = false,
                            startupStage = StartupStage.RootUnavailable
                        )
                    }
                }
            }
        }
    }


    private fun fetchInitialSystemData() {
        viewModelScope.launch(Dispatchers.IO) {
            // One ordered handshake. requestRootAccess() blocks on the su prompt, so the
            // module check and the property read must not run before it returns -- reading
            // them first is what produced a bogus "module not installed" on a rooted device.
            val isRooted = RootUtils.requestRootAccess()
            delay(STARTUP_STAGE_DWELL_MS)

            if (!isRooted) {
                _uiState.update {
                    it.copy(
                        rootStatus = false,
                        rootStatusState = RootStatusState.NotGranted,
                        moduleInstalled = false,
                        startupStage = StartupStage.RootUnavailable
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    rootStatus = true,
                    rootStatusState = RootStatusState.Granted,
                    startupStage = StartupStage.RootGranted
                )
            }
            delay(STARTUP_STAGE_DWELL_MS)

            _uiState.update { it.copy(startupStage = StartupStage.FetchingModule) }
            val isModuleInstalled = RootUtils.isModuleInstalled()
            val mode = if (ConfigUtils.load().autoMode) "1" else "0"
            delay(STARTUP_STAGE_DWELL_MS)

            _uiState.update {
                it.copy(
                    moduleInstalled = isModuleInstalled,
                    autoMode = mode,
                    startupStage = StartupStage.Ready
                )
            }
        }
    }

    fun refreshRootStatus(onResult: (changed: Boolean) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val isRooted = RootUtils.requestRootAccess()
            val isModuleInstalled = RootUtils.isModuleInstalled()
            val before = _uiState.value
            val afterState = if (isRooted) RootStatusState.Granted else RootStatusState.NotGranted
            val afterStage = when {
                !isRooted -> StartupStage.RootUnavailable
                before.startupStage == StartupStage.RootUnavailable ||
                    before.startupStage == StartupStage.WaitingForRoot -> StartupStage.Ready
                else -> before.startupStage
            }
            _uiState.update {
                it.copy(
                    rootStatus = isRooted,
                    rootStatusState = afterState,
                    moduleInstalled = isModuleInstalled,
                    startupStage = afterStage
                )
            }
            viewModelScope.launch(Dispatchers.Main) {
                onResult(before.rootStatusState != afterState ||
                        before.moduleInstalled != isModuleInstalled)
            }
        }
    }

    fun applyProfile(profileReason: String, onSuccess: () -> Unit) {
        if (profileReason == _uiState.value.currentProfileValue) return
        profileApplyTimeoutJob?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update {
                it.copy(
                    isProfileApplying = true,
                    pendingProfileValue = profileReason
                )
            }
            profileApplyTimeoutJob = viewModelScope.launch(Dispatchers.IO) {
                delay(5_000L)
                _uiState.update { state ->
                    if (state.isProfileApplying && state.pendingProfileValue == profileReason) {
                        state.copy(isProfileApplying = false)
                    } else {
                        state
                    }
                }
            }
            profileReason.toIntOrNull()?.let { AZenithIpcClient.setProfile(it) }
            viewModelScope.launch(Dispatchers.Main) { onSuccess() }
        }
    }

    fun rebootDevice(reason: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val ipcMode = when (reason) {
                "" -> 0
                "recovery" -> 1
                "bootloader" -> 2
                "soft_reboot" -> 3
                "edl" -> 4
                "fastboot" -> 5
                else -> 0
            }
            AZenithIpcClient.reboot(ipcMode)
        }
    }

    override fun onCleared() {
        super.onCleared()
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
    }
    


    fun refreshAiMode() {
        viewModelScope.launch(Dispatchers.IO) {
            val mode = if (ConfigUtils.load().autoMode) "1" else "0"
            _uiState.update { it.copy(autoMode = mode) }
        }
    }

    /**
     * Hold action on the home profile tile: flip between auto and manual mode
     * through the same writes Settings uses, so every observer (home state,
     * sidepanel, gamespace) converges via AutoModeBus / the modes file.
     */
    fun toggleAutoMode() {
        viewModelScope.launch(Dispatchers.IO) {
            val nextAuto = !ConfigUtils.load().autoMode
            val state = if (nextAuto) "1" else "0"
            ConfigUtils.setBool("auto_mode", nextAuto)
            AutoModeBus.notify(state)
            if (!AZenithIpcClient.setAutoMode(if (nextAuto) 1 else 0)) {
                RootUtils.writeRootFile("/data/adb/.config/AZenith/API/current_modes", "$state\n")
            }
            _uiState.update { it.copy(autoMode = state) }
        }
    }

}

