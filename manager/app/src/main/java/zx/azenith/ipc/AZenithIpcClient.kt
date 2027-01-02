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

package zx.azenith.ipc

import android.annotation.SuppressLint
import android.os.Build
import android.os.DeadObjectException
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

data class DaemonGameInfo(
    val packageName: String = "",
    val pid: Int = 0,
    val uid: Int = 0
) {
    val isActive: Boolean get() = packageName.isNotBlank() && pid > 0
}

data class DaemonFpsSample(
    val fps: Int = 0,
    val timestampMs: Long = 0L
)

data class DaemonInfo(
    val pid: Int = 0,
    val moduleInstalled: Boolean = false,
    val moduleVersion: String = "",
    val moduleVersionCode: Int = -1,
    val selinuxEnforcing: Int = -1,
    val updateApkAvailable: Boolean = false,
    val moduleUpdatePendingReboot: Boolean = false,
    val rootManager: String = "Superuser",
    val fullMode: Boolean = false
)

/**
 * AIDL Binder client managing two independent single-owner daemon services:
 *
 * - **`azenith.daemon`** (`IAZenithDaemon` + `IAZenithCallback`):
 *   `profileMode`, `autoMode`, `recordState`, `screenRecState`, `bypassActive`,
 *   plus core bootstrap, config, applist, prop, and reboot RPCs.
 * - **`azenith.sysdaemon`** (`IAZenithSysDaemon` + `IAZenithSysCallback`):
 *   `gameInfo`, `fps` (gated by `setFpsStreamWanted`), `systemStatusRaw`, `rrModesJson`,
 *   and `setRefreshRate`.
 *
 * Each service has its own [IBinder.DeathRecipient], backoff reconnect loop,
 * and connection [StateFlow] so partial connectivity works cleanly when either
 * daemon restarts.
 */
object AZenithIpcClient {
    private const val TAG = "AZenithIpcClient"

    private const val DAEMON_SERVICE = "azenith.daemon"
    private const val SYS_SERVICE = "azenith.sysdaemon"

    private const val INITIAL_BACKOFF_MS = 500L
    private const val MAX_BACKOFF_MS = 5_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val started = AtomicBoolean(false)
    private val daemonLock = Any()
    private val sysLock = Any()

    @Volatile
    private var daemonBinder: IBinder? = null

    @Volatile
    private var daemonProxy: IAZenithDaemon? = null

    @Volatile
    private var daemonProtocolVersion: Int = 0

    @Volatile
    private var sysBinder: IBinder? = null

    @Volatile
    private var sysProxy: IAZenithSysDaemon? = null

    private var daemonReconnectJob: Job? = null
    private var sysReconnectJob: Job? = null
    private val fpsStreamHolders = ConcurrentHashMap.newKeySet<String>()

    // Connection states (supports partial connectivity cleanly)
    private val _daemonConnected = MutableStateFlow(false)
    val daemonConnected: StateFlow<Boolean> = _daemonConnected.asStateFlow()

    private val _sysDaemonConnected = MutableStateFlow(false)
    val sysDaemonConnected: StateFlow<Boolean> = _sysDaemonConnected.asStateFlow()

    // Owned by archdaemon (azenith.daemon)
    private val _profileMode = MutableStateFlow(2)
    val profileMode: StateFlow<Int> = _profileMode.asStateFlow()

    private val _autoMode = MutableStateFlow(1)
    val autoMode: StateFlow<Int> = _autoMode.asStateFlow()

    private val _recordState = MutableStateFlow("idle")
    val recordState: StateFlow<String> = _recordState.asStateFlow()

    private val _screenRecState = MutableStateFlow("idle")
    val screenRecState: StateFlow<String> = _screenRecState.asStateFlow()

    private val _bypassActive = MutableStateFlow<Boolean?>(null)
    val bypassActive: StateFlow<Boolean?> = _bypassActive.asStateFlow()

    // Owned by sysdaemon (azenith.sysdaemon)
    private val _gameInfo = MutableStateFlow(DaemonGameInfo())
    val gameInfo: StateFlow<DaemonGameInfo> = _gameInfo.asStateFlow()

    private val _fps = MutableStateFlow(DaemonFpsSample())
    val fps: StateFlow<DaemonFpsSample> = _fps.asStateFlow()

    private val _systemStatusRaw = MutableStateFlow("")
    val systemStatusRaw: StateFlow<String> = _systemStatusRaw.asStateFlow()

    private val _rrModesJson = MutableStateFlow("[]")
    val rrModesJson: StateFlow<String> = _rrModesJson.asStateFlow()

    private val daemonCallbackStub: IAZenithCallback.Stub = object : IAZenithCallback.Stub() {
        override fun onSnapshot(
            protocolVersion: Int,
            profileMode: Int,
            autoMode: Int,
            recordState: String?,
            screenRecState: String?
        ) {
            _profileMode.value = profileMode
            _autoMode.value = autoMode
            _recordState.value = recordState?.ifBlank { "idle" } ?: "idle"
            _screenRecState.value = screenRecState?.ifBlank { "idle" } ?: "idle"
        }

        override fun onProfileChanged(profileMode: Int) {
            _profileMode.value = profileMode
        }

        override fun onAutoModeChanged(autoMode: Int) {
            _autoMode.value = autoMode
        }

        override fun onRecordStateChanged(state: String?) {
            _recordState.value = state?.ifBlank { "idle" } ?: "idle"
        }

        override fun onScreenRecStateChanged(state: String?) {
            _screenRecState.value = state?.ifBlank { "idle" } ?: "idle"
        }

        override fun onBypassStateChanged(enabled: Boolean) {
            _bypassActive.value = enabled
        }
    }

    private val sysCallbackStub: IAZenithSysCallback.Stub = object : IAZenithSysCallback.Stub() {
        override fun onSnapshot(
            protocolVersion: Int,
            gamePackage: String?,
            gamePid: Int,
            gameUid: Int,
            fps: Int,
            fpsTimestampMs: Long,
            systemStatusRaw: String?,
            rrModesJson: String?
        ) {
            _gameInfo.value = DaemonGameInfo(gamePackage.orEmpty(), gamePid, gameUid)
            _fps.value = DaemonFpsSample(fps, fpsTimestampMs)
            _systemStatusRaw.value = systemStatusRaw.orEmpty()
            _rrModesJson.value = rrModesJson?.ifBlank { "[]" } ?: "[]"
        }

        override fun onGameInfoChanged(gamePackage: String?, gamePid: Int, gameUid: Int) {
            _gameInfo.value = DaemonGameInfo(gamePackage.orEmpty(), gamePid, gameUid)
        }

        override fun onFpsUpdated(fps: Int, timestampMs: Long) {
            _fps.value = DaemonFpsSample(fps, timestampMs)
        }

        override fun onSystemStatusChanged(systemStatusRaw: String?) {
            _systemStatusRaw.value = systemStatusRaw.orEmpty()
        }

        override fun onRrModesChanged(rrModesJson: String?) {
            _rrModesJson.value = rrModesJson?.ifBlank { "[]" } ?: "[]"
        }
    }

    private val daemonDeathRecipient = IBinder.DeathRecipient {
        Log.w(TAG, "$DAEMON_SERVICE died; scheduling reconnect")
        handleDaemonDisconnected()
        scheduleDaemonReconnect()
    }

    private val sysDeathRecipient = IBinder.DeathRecipient {
        Log.w(TAG, "$SYS_SERVICE died; scheduling reconnect")
        handleSysDisconnected()
        scheduleSysReconnect()
    }

    fun ensureConnected() {
        started.set(true)
        if (!_daemonConnected.value) scheduleDaemonReconnect(immediate = true)
        if (!_sysDaemonConnected.value) scheduleSysReconnect(immediate = true)
    }

    /**
     * Best-effort synchronous connect helper for background callers (such as
     * BroadcastReceivers or ViewModels) that need `azenith.daemon` immediately.
     */
    private fun getOrConnectDaemon(): IAZenithDaemon? {
        daemonProxy?.let { return it }
        tryConnectDaemonOnce()
        return daemonProxy
    }

    // --- SysDaemon RPCs (azenith.sysdaemon) ---

    fun setFpsStreamWanted(tag: String, wanted: Boolean) {
        val changed = if (wanted) fpsStreamHolders.add(tag) else fpsStreamHolders.remove(tag)
        if (!changed) return
        val wantNow = fpsStreamHolders.isNotEmpty()
        val proxy = sysProxy ?: return
        scope.launch {
            try {
                proxy.setWantFpsStream(sysCallbackStub, wantNow)
            } catch (e: DeadObjectException) {
                Log.w(TAG, "$SYS_SERVICE setWantFpsStream dead binder: ${e.message}")
                handleSysDisconnected()
                scheduleSysReconnect()
            } catch (t: Throwable) {
                Log.d(TAG, "$SYS_SERVICE setWantFpsStream failed: ${t.message}")
            }
        }
    }

    fun setRefreshRate(fps: Int): Boolean {
        val proxy = sysProxy ?: return false
        return try {
            proxy.setRefreshRate(fps)
        } catch (e: DeadObjectException) {
            Log.w(TAG, "$SYS_SERVICE setRefreshRate($fps) dead binder: ${e.message}")
            handleSysDisconnected()
            scheduleSysReconnect()
            false
        } catch (t: Throwable) {
            Log.d(TAG, "$SYS_SERVICE setRefreshRate($fps) unavailable: ${t.message}")
            false
        }
    }

    // --- ArchDaemon RPCs (azenith.daemon) ---

    fun setProfile(mode: Int): Boolean =
        callDaemonBool("setProfile($mode)") { it.setProfile(mode) }

    fun setAutoMode(mode: Int): Boolean =
        callDaemonBool("setAutoMode($mode)") { it.setAutoMode(mode) }

    fun sendRecordCmd(cmd: String): Boolean =
        callDaemonBool("sendRecordCmd") { it.sendRecordCmd(cmd) }

    fun sendScreenRecCmd(cmd: String): Boolean =
        callDaemonBool("sendScreenRecCmd") { it.sendScreenRecCmd(cmd) }

    fun reloadConfig(): Boolean =
        callDaemonBool("reloadConfig") { it.reloadConfig() }

    fun reloadApplist(): Boolean =
        callDaemonBool("reloadApplist") { it.reloadApplist() }

    /**
     * Set temporary session-only standby charge override on `archdaemon`
     * without modifying global `config.json` or per-app `applist.json`.
     */
    fun setSessionBypass(enabled: Boolean): Boolean =
        callDaemonBool("setSessionBypass($enabled)") { it.setSessionBypass(if (enabled) 1 else 0) }

    // --- Phase 1 Core RPCs (protocol v2+) ---

    fun getDaemonInfo(): DaemonInfo? {
        val raw = callDaemonString("getDaemonInfoJson") { it.getDaemonInfoJson() } ?: return null
        if (raw.isBlank()) return null
        return runCatching {
            val obj = JSONObject(raw)
            DaemonInfo(
                pid = obj.optInt("pid", 0),
                moduleInstalled = obj.optBoolean("moduleInstalled", false),
                moduleVersion = obj.optString("moduleVersion", ""),
                moduleVersionCode = obj.optInt("moduleVersionCode", -1),
                selinuxEnforcing = obj.optInt("selinuxEnforcing", -1),
                updateApkAvailable = obj.optBoolean("updateApkAvailable", false),
                moduleUpdatePendingReboot = obj.optBoolean("moduleUpdatePendingReboot", false),
                rootManager = obj.optString("rootManager", "Superuser"),
                fullMode = obj.optBoolean("fullMode", false)
            )
        }.getOrNull()
    }

    fun ensureManagerPermissions(): Boolean =
        callDaemonBool("ensureManagerPermissions") { it.ensureManagerPermissions() }

    fun readConfigJson(): String? =
        callDaemonString("readConfigJson") { it.readConfigJson() }?.takeIf { it.isNotBlank() }

    fun setConfigValue(key: String, value: String): Boolean =
        callDaemonBool("setConfigValue($key)") { it.setConfigValue(key, value) }

    fun setConfigManyJson(updatesJson: String): Boolean =
        callDaemonBool("setConfigManyJson") { it.setConfigManyJson(updatesJson) }

    fun readApplistJson(): String? =
        callDaemonString("readApplistJson") { it.readApplistJson() }

    fun writeApplistJson(json: String): Boolean =
        callDaemonBool("writeApplistJson") { it.writeApplistJson(json) }

    fun upsertApplistEntry(packageName: String, entryJson: String): Boolean =
        callDaemonBool("upsertApplistEntry($packageName)") {
            it.upsertApplistEntry(packageName, entryJson)
        }

    fun setProp(key: String, value: String): Boolean =
        callDaemonBool("setProp($key)") { it.setProp(key, value) }

    fun getPendingRebootKeys(): String? =
        callDaemonString("getPendingRebootKeys") { it.getPendingRebootKeys() }

    fun setPendingRebootKeys(keysNewline: String): Boolean =
        callDaemonBool("setPendingRebootKeys") { it.setPendingRebootKeys(keysNewline) }

    fun reboot(mode: Int = 0): Boolean =
        callDaemonBool("reboot($mode)") { it.reboot(mode) }

    // --- Phase 2 System Controls, Connectivity, Launch, and Touch Macro RPCs (protocol v3+) ---

    fun setBrightness(fraction: Float): Boolean =
        callDaemonBool("setBrightness") { it.setBrightness(fraction) }

    fun setAutoBrightness(enabled: Boolean): Boolean =
        callDaemonBool("setAutoBrightness($enabled)") { it.setAutoBrightness(enabled) }

    fun setVolume(stream: Int, index: Int): Boolean =
        callDaemonBool("setVolume($stream,$index)") { it.setVolume(stream, index) }

    fun setDnd(mode: String): Boolean =
        callDaemonBool("setDnd($mode)") { it.setDnd(mode) }

    fun setWifiEnabled(enabled: Boolean): Boolean =
        callDaemonBool("setWifiEnabled($enabled)") { it.setWifiEnabled(enabled) }

    fun getWifiStateJson(): String? =
        callDaemonString("getWifiStateJson") { it.getWifiStateJson() }?.takeIf { it.isNotBlank() }

    fun triggerWifiScan(): Boolean =
        callDaemonBool("triggerWifiScan") { it.triggerWifiScan() }

    fun connectWifi(ssid: String, isSecured: Boolean, networkId: Int = -1): Boolean =
        callDaemonBool("connectWifi") { it.connectWifi(ssid, isSecured, networkId) }

    fun setBluetoothEnabled(enabled: Boolean): Boolean =
        callDaemonBool("setBluetoothEnabled($enabled)") { it.setBluetoothEnabled(enabled) }

    fun takeScreenshot(outPath: String): Boolean =
        callDaemonBool("takeScreenshot") { it.takeScreenshot(outPath) }

    fun setColorScheme(enabled: Boolean, r: Float, g: Float, b: Float, sat: Float): Boolean =
        callDaemonBool("setColorScheme($enabled)") { it.setColorScheme(enabled, r, g, b, sat) }

    fun clearBackgroundApps(): Boolean =
        callDaemonBool("clearBackgroundApps") { it.clearBackgroundApps() }

    fun prelaunchGame(packageName: String): Boolean =
        callDaemonBool("prelaunchGame($packageName)") { it.prelaunchGame(packageName) }

    fun setStatusBarDisabled(disabled: Boolean, autoRestoreDelayMs: Int = 0): Boolean =
        callDaemonBool("setStatusBarDisabled($disabled)") {
            it.setStatusBarDisabled(disabled, autoRestoreDelayMs)
        }

    fun startMacroRecord(outPath: String, statusPath: String, stopPath: String): Boolean =
        callDaemonBool("startMacroRecord") { it.startMacroRecord(outPath, statusPath, stopPath) }

    fun stopMacroRecord(cancel: Boolean): Boolean =
        callDaemonBool("stopMacroRecord($cancel)") { it.stopMacroRecord(cancel) }

    fun startMacroPlay(filePath: String, speed: Float, loopMode: Boolean, stopPath: String): Boolean =
        callDaemonBool("startMacroPlay") { it.startMacroPlay(filePath, speed, loopMode, stopPath) }

    fun stopMacroPlay(): Boolean =
        callDaemonBool("stopMacroPlay") { it.stopMacroPlay() }

    fun isMacroRunning(isRecord: Boolean): Boolean =
        callDaemonBool("isMacroRunning($isRecord)") { it.isMacroRunning(isRecord) }

    fun deleteMacroFile(path: String): Boolean =
        callDaemonBool("deleteMacroFile") { it.deleteMacroFile(path) }

    // --- Phase 3A Tweaks, ThermalCore, FPS Sessions, and APK Update RPCs (protocol v4+) ---

    fun getTweakCapabilitiesJson(): String? =
        callDaemonString("getTweakCapabilitiesJson") { it.getTweakCapabilitiesJson() }
            ?.takeIf { it.isNotBlank() }

    fun setGovernor(gov: String): Boolean =
        callDaemonBool("setGovernor($gov)") { it.setGovernor(gov) }

    fun setIoScheduler(sched: String): Boolean =
        callDaemonBool("setIoScheduler($sched)") { it.setIoScheduler(sched) }

    fun setMaliGovernor(gov: String): Boolean =
        callDaemonBool("setMaliGovernor($gov)") { it.setMaliGovernor(gov) }

    fun setRenderer(renderer: String): Boolean =
        callDaemonBool("setRenderer($renderer)") { it.setRenderer(renderer) }

    fun setThermalCore(enabled: Boolean): Boolean =
        callDaemonBool("setThermalCore($enabled)") { it.setThermalCore(enabled) }

    fun setProfileNotifications(enabled: Boolean): Boolean =
        callDaemonBool("setProfileNotifications($enabled)") { it.setProfileNotifications(enabled) }

    fun getThermalLiveSnapshot(maxLines: Int): String? =
        callDaemonString("getThermalLiveSnapshot") { it.getThermalLiveSnapshot(maxLines) }
            ?.takeIf { it.isNotBlank() }

    fun replayThermalLog(): String? =
        callDaemonString("replayThermalLog") { it.replayThermalLog() }

    fun exportThermalLog(destPath: String): Boolean =
        callDaemonBool("exportThermalLog") { it.exportThermalLog(destPath) }

    fun resetThermalState(target: Int, restartIfRunning: Boolean): Boolean =
        callDaemonBool("resetThermalState($target)") {
            it.resetThermalState(target, restartIfRunning)
        }

    fun listFpsSessionsJson(): String? =
        callDaemonString("listFpsSessionsJson") { it.listFpsSessionsJson() }
            ?.takeIf { it.isNotBlank() }

    fun readFpsSessionFile(fileBase: String, isCsv: Boolean): String? =
        callDaemonString("readFpsSessionFile($fileBase)") {
            it.readFpsSessionFile(fileBase, isCsv)
        }?.takeIf { it.isNotBlank() }

    fun deleteFpsSession(fileBase: String): Boolean =
        callDaemonBool("deleteFpsSession($fileBase)") { it.deleteFpsSession(fileBase) }

    fun installUpdateApk(): String? =
        callDaemonString("installUpdateApk") { it.installUpdateApk() }
            ?.takeIf { it.isNotBlank() }

    // --- Phase 3B Diagnostics, Wallpaper, Bypass Streaming, and Sysfs RPCs (protocol v5+) ---

    fun collectLogs(
        targetPath: String,
        deviceName: String,
        chipsetName: String,
        appVersion: String,
        saveToDownloads: Boolean
    ): Boolean = callDaemonBool("collectLogs") {
        it.collectLogs(targetPath, deviceName, chipsetName, appVersion, saveToDownloads)
    }

    fun getWallpaperSignature(candidatesNewline: String): String? =
        callDaemonString("getWallpaperSignature") { it.getWallpaperSignature(candidatesNewline) }
            ?.takeIf { it.isNotBlank() }

    fun copyWallpaperToCache(sourcePath: String, destPath: String): Boolean =
        callDaemonBool("copyWallpaperToCache") { it.copyWallpaperToCache(sourcePath, destPath) }

    fun runBypassRestore(): String? =
        callDaemonString("runBypassRestore") { it.runBypassRestore() }

    fun listBypassPaths(): String? =
        callDaemonString("listBypassPaths") { it.listBypassPaths() }

    fun runBypassCheck(
        flagArg: String,
        nodeArg: String,
        onLine: (String) -> Unit,
        onDone: (Int) -> Unit
    ): Boolean {
        val stub = object : IAZenithLineCallback.Stub() {
            override fun onLine(line: String?) {
                if (line != null) onLine(line)
            }

            override fun onDone(exitCode: Int) {
                onDone(exitCode)
            }
        }
        return callDaemonBool("runBypassCheck($flagArg)") {
            it.runBypassCheck(flagArg, nodeArg, stub)
        }
    }

    fun readSysfsFile(path: String): String? =
        callDaemonString("readSysfsFile") { it.readSysfsFile(path) }?.takeIf { it.isNotEmpty() }

    // --- Phase 4A Floating Display, Lifecycle, and Bluetooth Dump RPCs (protocol v6+) ---

    fun getFloatingDisplayBinder(): IBinder? {
        val proxy = getOrConnectDaemon() ?: return null
        return try {
            proxy.getFloatingDisplayBinder()
        } catch (e: DeadObjectException) {
            Log.w(TAG, "$DAEMON_SERVICE getFloatingDisplayBinder dead binder: ${e.message}")
            handleDaemonDisconnected()
            scheduleDaemonReconnect()
            null
        } catch (t: Throwable) {
            Log.d(TAG, "$DAEMON_SERVICE getFloatingDisplayBinder failed: ${t.message}")
            null
        }
    }

    fun stopFloatingDisplay(): Boolean =
        callDaemonBool("stopFloatingDisplay") { it.stopFloatingDisplay() }

    fun rerunDaemon(): Boolean =
        callDaemonBool("rerunDaemon") { it.rerunDaemon() }

    fun uninstallModule(): Boolean =
        callDaemonBool("uninstallModule") { it.uninstallModule() }

    fun getBluetoothManagerDump(): String? =
        callDaemonString("getBluetoothManagerDump") { it.getBluetoothManagerDump() }
            ?.takeIf { it.isNotBlank() }

    fun setGestureLock(enabled: Boolean): Boolean =
        callDaemonBool("setGestureLock($enabled)") { it.setGestureLock(enabled) }

    private inline fun callDaemonBool(label: String, block: (IAZenithDaemon) -> Boolean): Boolean {
        val proxy = getOrConnectDaemon() ?: return false
        return try {
            block(proxy)
        } catch (e: DeadObjectException) {
            Log.w(TAG, "$DAEMON_SERVICE $label dead binder: ${e.message}")
            handleDaemonDisconnected()
            scheduleDaemonReconnect()
            false
        } catch (t: Throwable) {
            Log.d(TAG, "$DAEMON_SERVICE $label failed: ${t.message}")
            false
        }
    }

    private inline fun callDaemonString(label: String, block: (IAZenithDaemon) -> String?): String? {
        val proxy = getOrConnectDaemon() ?: return null
        return try {
            block(proxy)
        } catch (e: DeadObjectException) {
            Log.w(TAG, "$DAEMON_SERVICE $label dead binder: ${e.message}")
            handleDaemonDisconnected()
            scheduleDaemonReconnect()
            null
        } catch (t: Throwable) {
            Log.d(TAG, "$DAEMON_SERVICE $label failed: ${t.message}")
            null
        }
    }

    private fun handleDaemonDisconnected() {
        synchronized(daemonLock) {
            val old = daemonBinder
            daemonBinder = null
            daemonProxy = null
            daemonProtocolVersion = 0
            _daemonConnected.value = false
            if (old != null) runCatching { old.unlinkToDeath(daemonDeathRecipient, 0) }
        }
    }

    private fun handleSysDisconnected() {
        synchronized(sysLock) {
            val old = sysBinder
            sysBinder = null
            sysProxy = null
            _sysDaemonConnected.value = false
            if (old != null) runCatching { old.unlinkToDeath(sysDeathRecipient, 0) }
        }
    }

    private fun scheduleDaemonReconnect(immediate: Boolean = false) {
        synchronized(daemonLock) {
            if (_daemonConnected.value) return
            if (daemonReconnectJob?.isActive == true && !immediate) return
            daemonReconnectJob?.cancel()
            daemonReconnectJob = scope.launch {
                var backoffMs = if (immediate) 0L else INITIAL_BACKOFF_MS
                while (true) {
                    if (backoffMs > 0L) delay(backoffMs)
                    if (tryConnectDaemonOnce()) return@launch
                    backoffMs = if (backoffMs == 0L) INITIAL_BACKOFF_MS else (backoffMs * 2L).coerceAtMost(MAX_BACKOFF_MS)
                }
            }
        }
    }

    private fun scheduleSysReconnect(immediate: Boolean = false) {
        synchronized(sysLock) {
            if (_sysDaemonConnected.value) return
            if (sysReconnectJob?.isActive == true && !immediate) return
            sysReconnectJob?.cancel()
            sysReconnectJob = scope.launch {
                var backoffMs = if (immediate) 0L else INITIAL_BACKOFF_MS
                while (true) {
                    if (backoffMs > 0L) delay(backoffMs)
                    if (tryConnectSysOnce()) return@launch
                    backoffMs = if (backoffMs == 0L) INITIAL_BACKOFF_MS else (backoffMs * 2L).coerceAtMost(MAX_BACKOFF_MS)
                }
            }
        }
    }

    private fun tryConnectDaemonOnce(): Boolean {
        val binder = checkService(DAEMON_SERVICE) ?: return false
        if (!binder.isBinderAlive) return false
        val proxy = IAZenithDaemon.Stub.asInterface(binder) ?: return false
        return try {
            val version = proxy.getProtocolVersion()
            binder.linkToDeath(daemonDeathRecipient, 0)
            proxy.registerCallback(daemonCallbackStub)
            synchronized(daemonLock) {
                daemonBinder = binder
                daemonProxy = proxy
                daemonProtocolVersion = version
                _daemonConnected.value = true
            }
            Log.i(TAG, "Connected to $DAEMON_SERVICE (protocol v$version)")
            true
        } catch (t: Throwable) {
            Log.d(TAG, "Connect to $DAEMON_SERVICE failed: ${t.message}")
            runCatching { binder.unlinkToDeath(daemonDeathRecipient, 0) }
            false
        }
    }

    private fun tryConnectSysOnce(): Boolean {
        val binder = checkService(SYS_SERVICE) ?: return false
        if (!binder.isBinderAlive) return false
        val proxy = IAZenithSysDaemon.Stub.asInterface(binder) ?: return false
        return try {
            val version = proxy.getProtocolVersion()
            binder.linkToDeath(sysDeathRecipient, 0)
            proxy.registerCallback(sysCallbackStub, fpsStreamHolders.isNotEmpty())
            synchronized(sysLock) {
                sysBinder = binder
                sysProxy = proxy
                _sysDaemonConnected.value = true
            }
            Log.i(TAG, "Connected to $SYS_SERVICE (protocol v$version)")
            true
        } catch (t: Throwable) {
            Log.d(TAG, "Connect to $SYS_SERVICE failed: ${t.message}")
            runCatching { binder.unlinkToDeath(sysDeathRecipient, 0) }
            false
        }
    }

    @SuppressLint("PrivateApi")
    private fun checkService(name: String): IBinder? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { HiddenApiBypass.addHiddenApiExemptions("Landroid/os/ServiceManager;") }
            }
            val smClass = Class.forName("android.os.ServiceManager")
            val method = smClass.getDeclaredMethod("checkService", String::class.java)
            method.invoke(null, name) as? IBinder
        } catch (t: Throwable) {
            Log.d(TAG, "ServiceManager.checkService($name) failed: ${t.message}")
            null
        }
    }
}
