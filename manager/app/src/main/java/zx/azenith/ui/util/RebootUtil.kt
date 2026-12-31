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

import android.app.NotificationManager
import android.content.Context
import com.topjohnwu.superuser.Shell
import zx.azenith.ipc.AZenithIpcClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference

/**
 * Tracks boolean settings whose changes require a device reboot to take effect.
 *
 * Dirty keys are persisted one-per-line in `/data/adb/modules/AZenith/reboot`,
 * which `service.sh` deletes on a normal boot (skipped on `--rerun`).
 * When the app restarts before a reboot, any key still present in the flag file
 * has its baseline inverted from the current config value so reverting it clears
 * the flag accurately.
 */
object RebootManager {
    data class TrackedSetting(
        val configKey: String,
        val label: String,
        val readValue: (AZenithConfig) -> Boolean
    )

    val TRACKED_SETTINGS: Map<String, TrackedSetting> = mapOf(
        "disable_tweak" to TrackedSetting("disable_tweak", "Disable Tweaks") { it.disableTweak },
        "pref_schedtunes" to TrackedSetting("schedtunes", "SchedTune") { it.schedtunes },
        "pref_walttunes" to TrackedSetting("walttunes", "WALT Tune") { it.walttunes },
        "pref_SFL" to TrackedSetting("sfl", "SurfaceFlinger Latency") { it.sfl },
        "pref_justintime" to TrackedSetting("justintime", "JIT Compilation") { it.justintime },
        "pref_disabletrace" to TrackedSetting("disable_trace", "Disable Trace") { it.disableTrace },
        "pref_logd" to TrackedSetting("kill_logd", "Disable Logging") { it.killLogd },
        "pref_malisched" to TrackedSetting("mali_sched", "Mali GPU Scheduler") { it.maliSched }
    )

    private const val FLAG_PATH = "/data/adb/modules/AZenith/reboot"
    private const val DAEMON_INFO_NOTIF_TITLE = "Daemon Info"

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val dirtyKeySet = linkedSetOf<String>()
    private val baselineValues = mutableMapOf<String, Boolean>()
    private var moduleFlagWithoutKeys = false
    @Volatile
    private var appContextRef: WeakReference<Context>? = null

    private val _dirtyKeys = MutableStateFlow<Set<String>>(emptySet())
    val dirtyKeys: StateFlow<Set<String>> = _dirtyKeys.asStateFlow()

    private val _pendingReboot = MutableStateFlow(false)
    val pendingReboot: StateFlow<Boolean> = _pendingReboot.asStateFlow()

    private val _revertVersion = MutableStateFlow(0)
    val revertVersion: StateFlow<Int> = _revertVersion.asStateFlow()

    fun attachContext(context: Context) {
        appContextRef = WeakReference(context.applicationContext)
    }

    private fun cancelConfigUpdatedNotification() {
        val ctx = appContextRef?.get() ?: return
        runCatching {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(DAEMON_INFO_NOTIF_TITLE.hashCode())
        }
    }

    fun labelFor(key: String): String = TRACKED_SETTINGS[key]?.label ?: key

    fun captureBaselineOnce(key: String, value: Boolean) = synchronized(lock) {
        if (!baselineValues.containsKey(key)) {
            // If this key survived in the reboot flag across an app restart,
            // the pre-change boot baseline is the inverse of the current value.
            baselineValues[key] = if (dirtyKeySet.contains(key)) !value else value
        }
    }

    fun checkAgainstBaseline(key: String, value: Boolean) {
        val snapshotToWrite: List<String> = synchronized(lock) {
            val base = baselineValues[key] ?: return
            if (value != base) {
                dirtyKeySet.add(key)
            } else {
                dirtyKeySet.remove(key)
            }
            if (dirtyKeySet.isEmpty()) moduleFlagWithoutKeys = false
            recomputeLocked()
            dirtyKeySet.toList()
        }
        if (snapshotToWrite.isEmpty()) {
            cancelConfigUpdatedNotification()
        }
        persistFlagAsync(snapshotToWrite)
    }

    fun wouldRequireReboot(key: String, value: Boolean): Boolean = synchronized(lock) {
        val base = baselineValues[key] ?: return@synchronized false
        value != base
    }

    private fun persistFlagAsync(keys: List<String>) {
        ioScope.launch {
            val payload = if (keys.isNotEmpty()) keys.joinToString("\n") + "\n" else ""
            if (!AZenithIpcClient.setPendingRebootKeys(payload)) {
                if (keys.isNotEmpty()) {
                    RootUtils.writeRootFile(FLAG_PATH, payload)
                } else {
                    RootUtils.deleteRootFile(FLAG_PATH)
                }
            }
        }
    }

    private fun recomputeLocked() {
        _dirtyKeys.value = dirtyKeySet.toSet()
        _pendingReboot.value = dirtyKeySet.isNotEmpty() || moduleFlagWithoutKeys
    }

    suspend fun refreshModuleFlag() = withContext(Dispatchers.IO) {
        val ipcRaw = AZenithIpcClient.getPendingRebootKeys()
        val raw = if (ipcRaw != null) {
            if (ipcRaw.isEmpty()) {
                synchronized(lock) {
                    dirtyKeySet.clear()
                    moduleFlagWithoutKeys = false
                    recomputeLocked()
                }
                return@withContext
            }
            ipcRaw
        } else {
            val exists = RootUtils.rootFileExists(FLAG_PATH)
            if (!exists) {
                synchronized(lock) {
                    dirtyKeySet.clear()
                    moduleFlagWithoutKeys = false
                    recomputeLocked()
                }
                return@withContext
            }
            RootUtils.readRootFile(FLAG_PATH).orEmpty()
        }
        val parsed = raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        val cfg = ConfigUtils.load()
        synchronized(lock) {
            dirtyKeySet.clear()
            if (parsed.isEmpty()) {
                moduleFlagWithoutKeys = true
            } else {
                moduleFlagWithoutKeys = false
                for (key in parsed) {
                    dirtyKeySet.add(key)
                    val spec = TRACKED_SETTINGS[key]
                    if (spec != null && !baselineValues.containsKey(key)) {
                        baselineValues[key] = !spec.readValue(cfg)
                    }
                }
            }
            recomputeLocked()
        }
    }

    /**
     * Reverts every pending key back to its pre-change baseline value in config.json
     * and removes the reboot flag file.
     */
    suspend fun cancelAllChanges() = withContext(Dispatchers.IO) {
        val toRevert: List<Pair<String, Boolean>> = synchronized(lock) {
            dirtyKeySet.mapNotNull { key ->
                val base = baselineValues[key] ?: return@mapNotNull null
                val spec = TRACKED_SETTINGS[key] ?: return@mapNotNull null
                spec.configKey to base
            }
        }
        for ((cfgKey, value) in toRevert) {
            ConfigUtils.setBool(cfgKey, value)
        }
        if (!AZenithIpcClient.setPendingRebootKeys("")) {
            RootUtils.deleteRootFile(FLAG_PATH)
        }
        cancelConfigUpdatedNotification()
        synchronized(lock) {
            dirtyKeySet.clear()
            moduleFlagWithoutKeys = false
            recomputeLocked()
        }
        _revertVersion.value = _revertVersion.value + 1
    }

    fun rebootNow() {
        ioScope.launch {
            if (!AZenithIpcClient.reboot(0)) {
                Shell.cmd("svc power reboot || reboot").submit()
            }
        }
    }

    fun resetAll() = synchronized(lock) {
        dirtyKeySet.clear()
        baselineValues.clear()
        moduleFlagWithoutKeys = false
        recomputeLocked()
        persistFlagAsync(emptyList())
    }
}
