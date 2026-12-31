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

package zx.azenith.ui.util


import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import zx.azenith.R
import zx.azenith.ipc.AZenithIpcClient


object RootUtils {
    private const val MODULE_DIR = "/data/adb/modules/AZenith"
    private const val API_DIR_PATH = "/data/data/zx.azenith/API"
    private const val PROFILE_FILE_NAME = "current_profile"
    private const val PROFILE_PATH = "$API_DIR_PATH/$PROFILE_FILE_NAME"
    private const val DAEMON_API_DIR_PATH = "/data/adb/.config/AZenith/API"
    private const val DAEMON_PROFILE_PATH = "$DAEMON_API_DIR_PATH/$PROFILE_FILE_NAME"
    private const val MODES_FILE_NAME = "current_modes"
    private const val MODES_PATH = "$API_DIR_PATH/$MODES_FILE_NAME"
    private const val DAEMON_MODES_PATH = "$DAEMON_API_DIR_PATH/$MODES_FILE_NAME"

    /**
     * Read a file through the root shell. Returns null when the file is missing
     * or unreadable, which is the same branch every `Shell.cmd("cat …").exec()`
     * call site used to take on failure.
     */
    internal fun readRootFile(path: String): String? {
        if (path.startsWith("/sys/") || path.startsWith("/proc/")) {
            AZenithIpcClient.readSysfsFile(path)?.trim()?.let { return it }
        }
        return try {
            val file = File(path)
            if (!file.exists()) return null
            file.readText().trim()
        } catch (e: Exception) {
            null
        }
    }

    /** App-private mirror files can be read directly; only fall back to root. */
    private fun readDirectOrRoot(path: String): String? {
        val direct = try {
            File(path).takeIf { it.exists() }?.readText()?.trim()
        } catch (_: Exception) {
            null
        }
        return direct ?: readRootFile(path)
    }

    /**
     * One poller for both daemon API files, shared by every observer. The old
     * design started a separate 600 ms `SuFile` (root `dd` fork) watcher per
     * collector — roughly 12-14 forks/second with Home and Game Space open.
     */
    private val watcherScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val daemonFileEvents: SharedFlow<String> = flow {
        var lastProfile: String? = null
        var lastModes: String? = null
        while (true) {
            if (AZenithIpcClient.daemonConnected.value) {
                AZenithIpcClient.daemonConnected.first { !it }
                continue
            }
            val profile = (readMirror()?.trim()?.takeIf { it.isNotEmpty() }
                ?: readRootFile(DAEMON_PROFILE_PATH)?.trim())
            if (profile != null && profile != lastProfile) {
                lastProfile = profile
                emit(PROFILE_FILE_NAME)
            }
            val modes = (try {
                File(MODES_PATH).takeIf { it.exists() }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
            } catch (_: Exception) {
                null
            } ?: readRootFile(DAEMON_MODES_PATH)?.trim())
            if (modes != null && modes != lastModes) {
                lastModes = modes
                emit(MODES_FILE_NAME)
            }
            delay(600)
        }
    }.shareIn(watcherScope, SharingStarted.WhileSubscribed(5_000), replay = 0)

    /** One `pidof` poll shared by all liveness collectors. */
    private val serviceStatusEvents: SharedFlow<Pair<Int, String>> = flow {
        var last: Pair<Int, String>? = null
        while (true) {
            val current = getServiceStatusRes()
            if (current != last) {
                emit(current)
                last = current
            }
            delay(2_000)
        }
    }.shareIn(watcherScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    /**
     * Write a file through the root shell. Content is written verbatim -- a
     * caller replacing `Shell.cmd("echo $v > f")` must include the trailing
     * newline itself, because `echo` appended one.
     */
    internal fun writeRootFile(path: String, content: String) {
        try {
            val file = File(path)
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp_" + System.nanoTime())
            tmp.writeText(content)
            tmp.renameTo(file)
        } catch (e: Exception) {
            // no-op
        }
    }

    internal fun touchRootFile(path: String) {
        try {
            val file = File(path)
            if (!file.exists()) {
                file.parentFile?.mkdirs()
                file.createNewFile()
            }
        } catch (e: Exception) {
            // no-op
        }
    }

    internal fun rootFileExists(path: String): Boolean {
        return try {
            File(path).exists()
        } catch (e: Exception) {
            false
        }
    }

    internal fun deleteRootFile(path: String) {
        try {
            File(path).delete()
        } catch (e: Exception) {
            // no-op
        }
    }

    private fun syncProfileState() {
        AZenithIpcClient.ensureConnected()
    }

    private fun readMirror(): String? = try {
        File(PROFILE_PATH).takeIf { it.exists() }?.readText()
    } catch (e: Exception) {
        null
    }

    fun getModuleVersionCode(): Int {
        AZenithIpcClient.getDaemonInfo()?.let { info ->
            if (info.moduleVersionCode >= 0) return info.moduleVersionCode
        }
        // Fallback when daemon is not reachable yet.
        val content = readRootFile("$MODULE_DIR/module.prop")
            ?: return -1
        val line = content.lineSequence()
            .firstOrNull { it.startsWith("versionCode=") }
            ?: return -1
        return line.substringAfter("versionCode=").trim().toIntOrNull() ?: -1
    }

    data class GameInfo(val pkg: String?, val startTime: String?)

    private fun readGameInfoFromDisk(): GameInfo {
        val raw = readDirectOrRoot("/data/data/zx.azenith/API/gameinfo")
            ?.takeIf { it.isNotBlank() }
            ?: readRootFile("$DAEMON_API_DIR_PATH/gameinfo")
        if (raw.isNullOrBlank()) return GameInfo(null, null)
        val lines = raw.lines()
        val firstLine = lines[0].split(" ")
        val pkg = firstLine.getOrNull(0)?.takeIf { it != "NULL" && it.isNotBlank() }
        val time = lines.find { it.startsWith("Time:") }?.substringAfter("Time:")?.trim()
        return GameInfo(pkg, time)
    }

    fun observeGameInfo(): Flow<GameInfo> = callbackFlow {
        AZenithIpcClient.ensureConnected()

        val ipcJob = launch {
            var lastActivePkg: String? = null
            var fallbackStartTime: String? = null
            combine(AZenithIpcClient.sysDaemonConnected, AZenithIpcClient.gameInfo) { connected, info ->
                connected to info
            }.collect { (connected, info) ->
                if (!connected) return@collect
                if (info.isActive) {
                    if (info.packageName != lastActivePkg) {
                        lastActivePkg = info.packageName
                        fallbackStartTime = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
                            .format(java.util.Date())
                    }
                    val startTime = readGameInfoFromDisk()
                        .takeIf { it.pkg == info.packageName }
                        ?.startTime
                        ?.takeIf { it.isNotBlank() }
                        ?: fallbackStartTime
                    trySend(GameInfo(info.packageName, startTime))
                } else {
                    lastActivePkg = null
                    fallbackStartTime = null
                    trySend(GameInfo(null, null))
                }
            }
        }

        val pollJob = launch {
            while (true) {
                if (AZenithIpcClient.sysDaemonConnected.value) {
                    AZenithIpcClient.sysDaemonConnected.first { !it }
                    continue
                }
                trySend(readGameInfoFromDisk())
                delay(2000)
            }
        }

        awaitClose {
            ipcJob.cancel()
            pollJob.cancel()
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    // Raw "0".."3" alongside the resolved label: "1" maps to two different strings depending on
    // litemode, so the dialog cannot match on the label to highlight the active row.
    fun observeProfileValue(): Flow<String> = callbackFlow {
        AZenithIpcClient.ensureConnected()
        if (!AZenithIpcClient.daemonConnected.value) {
            syncProfileState()
        }

        trySend(getCurrentProfileValue())

        val ipcJob = launch {
            combine(AZenithIpcClient.daemonConnected, AZenithIpcClient.profileMode) { connected, mode ->
                connected to mode
            }.collect { (connected, mode) ->
                if (connected) trySend(mode.toString())
            }
        }

        val fileJob = launch {
            daemonFileEvents.collect { file ->
                if (file == PROFILE_FILE_NAME && !AZenithIpcClient.daemonConnected.value) {
                    syncProfileState()
                    trySend(getCurrentProfileValue())
                }
            }
        }

        awaitClose {
            ipcJob.cancel()
            fileJob.cancel()
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /**
     * Auto mode lives in AIenabled but is mirrored to current_modes by whoever
     * flips the toggle, so watch the mirror rather than polling a property the
     * app itself wrote -- that way a change made from the Settings tab or the
     * tile both reach the home screen immediately.
     */
    fun observeAutoMode(): Flow<String> = callbackFlow {
        AZenithIpcClient.ensureConnected()
        trySend(getAutoModeValue())

        val ipcJob = launch {
            combine(AZenithIpcClient.daemonConnected, AZenithIpcClient.autoMode) { connected, mode ->
                connected to mode
            }.collect { (connected, mode) ->
                if (connected) trySend(mode.toString())
            }
        }

        val fileJob = launch {
            daemonFileEvents.collect { file ->
                if (file == MODES_FILE_NAME && !AZenithIpcClient.daemonConnected.value) {
                    trySend(getAutoModeValue())
                }
            }
        }

        awaitClose {
            ipcJob.cancel()
            fileJob.cancel()
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    private fun getAutoModeValue(): String {
        if (AZenithIpcClient.daemonConnected.value) {
            return AZenithIpcClient.autoMode.value.toString()
        }
        return try {
            File(MODES_PATH).takeIf { it.exists() }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        } ?: readRootFile(DAEMON_MODES_PATH)?.trim()
            ?: if (ConfigUtils.load().autoMode) "1" else "0"
    }

    fun getCurrentProfileValue(): String {
        if (AZenithIpcClient.daemonConnected.value) {
            return AZenithIpcClient.profileMode.value.toString()
        }
        // The mirror is the app's own file; a plain read costs nothing, a SuFile read
        // spawns a root shell command every time a profile event lands.
        val appMirror = readMirror()?.trim()
        if (!appMirror.isNullOrEmpty()) return appMirror
        return readRootFile(DAEMON_PROFILE_PATH)?.trim().orEmpty()
    }

    private fun profileCodeToRes(code: String): Int {
        if (code.isBlank()) {
            return R.string.status_unknown
        }
        return when (code) {
            "0" -> R.string.status_initializing
            "1" -> {
                val isLite = PropertyUtils.get("sys.azenith.litemode", "0") == "1"
                if (isLite) R.string.profile_perflite else R.string.Profile_Performance
            }
            "2" -> R.string.Profile_Balanced
            "3" -> R.string.Profile_ECO_mode
            else -> R.string.status_unknown
        }
    }

    fun observeProfileRes(): Flow<Int> =
        observeProfileValue().map { profileCodeToRes(it) }.distinctUntilChanged()

    fun getCurrentProfileRes(): Int = profileCodeToRes(getCurrentProfileValue())

    fun requestRootAccess(): Boolean {
        AZenithIpcClient.ensureConnected()
        return AZenithIpcClient.daemonConnected.value || AZenithIpcClient.getDaemonInfo() != null
    }

    fun observeServiceStatusRes(): Flow<Pair<Int, String>> = serviceStatusEvents

    fun isRootGranted(): Boolean {
        return AZenithIpcClient.daemonConnected.value || AZenithIpcClient.getDaemonInfo() != null
    }

    fun getRootManager(): String {
        return AZenithIpcClient.getDaemonInfo()?.rootManager?.takeIf { it.isNotBlank() } ?: "Superuser"
    }

    fun isModuleInstalled(): Boolean {
        return AZenithIpcClient.getDaemonInfo()?.moduleInstalled ?: false
    }

    fun getServiceStatusRes(): Pair<Int, String> {
        val info = AZenithIpcClient.getDaemonInfo()
        return if (info != null && info.pid > 0) {
            R.string.status_alive to info.pid.toString()
        } else {
            R.string.status_suspended to ""
        }
    }

    fun isUpdateApkAvailable(): Boolean {
        return AZenithIpcClient.getDaemonInfo()?.updateApkAvailable ?: false
    }

    fun isModuleUpdatePendingReboot(): Boolean {
        return AZenithIpcClient.getDaemonInfo()?.moduleUpdatePendingReboot ?: false
    }

    fun ensurePackageVisibility() {
        AZenithIpcClient.ensureManagerPermissions()
    }
}
