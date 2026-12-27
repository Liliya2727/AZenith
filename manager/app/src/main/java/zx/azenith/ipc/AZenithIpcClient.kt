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
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.Parcel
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

/**
 * Pure-Kotlin AIDL-wire-compatible Binder client managing two independent
 * single-owner daemon services:
 *
 * - **`azenith.daemon`** (`zx.azenith.ipc.IAZenithDaemon` + `IAZenithCallback`):
 *   `profileMode`, `autoMode`, `recordState`, `screenRecState`, and control RPCs.
 * - **`azenith.sysdaemon`** (`zx.azenith.ipc.IAZenithSysDaemon` + `IAZenithSysCallback`):
 *   `gameInfo`, `fps` (gated by `setFpsStreamWanted`), `systemStatusRaw`, `rrModesJson`.
 *
 * Each service has its own [IBinder.DeathRecipient], backoff reconnect loop,
 * and connection [StateFlow] so partial connectivity works cleanly when either
 * daemon restarts.
 */
object AZenithIpcClient {
    private const val TAG = "AZenithIpcClient"

    // --- Service 1: archdaemon (azenith.daemon) ---
    private const val DAEMON_SERVICE = "azenith.daemon"
    private const val DAEMON_DESCRIPTOR = "zx.azenith.ipc.IAZenithDaemon"
    private const val DAEMON_CB_DESCRIPTOR = "zx.azenith.ipc.IAZenithCallback"

    private const val TX_GET_PROTOCOL_VERSION = IBinder.FIRST_CALL_TRANSACTION
    private const val TX_REGISTER_CALLBACK = IBinder.FIRST_CALL_TRANSACTION + 1
    private const val TX_UNREGISTER_CALLBACK = IBinder.FIRST_CALL_TRANSACTION + 2
    private const val TX_SET_PROFILE = IBinder.FIRST_CALL_TRANSACTION + 3
    private const val TX_SET_AUTO_MODE = IBinder.FIRST_CALL_TRANSACTION + 4
    private const val TX_SEND_RECORD_CMD = IBinder.FIRST_CALL_TRANSACTION + 5
    private const val TX_SEND_SCREENREC_CMD = IBinder.FIRST_CALL_TRANSACTION + 6
    private const val TX_RELOAD_CONFIG = IBinder.FIRST_CALL_TRANSACTION + 7
    private const val TX_RELOAD_APPLIST = IBinder.FIRST_CALL_TRANSACTION + 8
    private const val TX_SET_SESSION_BYPASS = IBinder.FIRST_CALL_TRANSACTION + 9

    private const val CB_ON_SNAPSHOT = IBinder.FIRST_CALL_TRANSACTION
    private const val CB_ON_PROFILE_CHANGED = IBinder.FIRST_CALL_TRANSACTION + 1
    private const val CB_ON_AUTO_MODE_CHANGED = IBinder.FIRST_CALL_TRANSACTION + 2
    private const val CB_ON_RECORD_STATE_CHANGED = IBinder.FIRST_CALL_TRANSACTION + 3
    private const val CB_ON_SCREENREC_STATE_CHANGED = IBinder.FIRST_CALL_TRANSACTION + 4
    private const val CB_ON_BYPASS_STATE_CHANGED = IBinder.FIRST_CALL_TRANSACTION + 5

    // --- Service 2: sysdaemon (azenith.sysdaemon) ---
    private const val SYS_SERVICE = "azenith.sysdaemon"
    private const val SYS_DESCRIPTOR = "zx.azenith.ipc.IAZenithSysDaemon"
    private const val SYS_CB_DESCRIPTOR = "zx.azenith.ipc.IAZenithSysCallback"

    private const val SYS_TX_GET_PROTOCOL_VERSION = IBinder.FIRST_CALL_TRANSACTION
    private const val SYS_TX_REGISTER_CALLBACK = IBinder.FIRST_CALL_TRANSACTION + 1
    private const val SYS_TX_UNREGISTER_CALLBACK = IBinder.FIRST_CALL_TRANSACTION + 2
    private const val SYS_TX_SET_WANT_FPS_STREAM = IBinder.FIRST_CALL_TRANSACTION + 3
    private const val SYS_TX_SET_REFRESH_RATE = IBinder.FIRST_CALL_TRANSACTION + 4

    private const val SYS_CB_ON_SNAPSHOT = IBinder.FIRST_CALL_TRANSACTION
    private const val SYS_CB_ON_GAME_INFO_CHANGED = IBinder.FIRST_CALL_TRANSACTION + 1
    private const val SYS_CB_ON_FPS_UPDATED = IBinder.FIRST_CALL_TRANSACTION + 2
    private const val SYS_CB_ON_SYSTEM_STATUS_CHANGED = IBinder.FIRST_CALL_TRANSACTION + 3
    private const val SYS_CB_ON_RR_MODES_CHANGED = IBinder.FIRST_CALL_TRANSACTION + 4

    private const val INITIAL_BACKOFF_MS = 500L
    private const val MAX_BACKOFF_MS = 5_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val started = AtomicBoolean(false)
    private val daemonLock = Any()
    private val sysLock = Any()

    @Volatile
    private var daemonBinder: IBinder? = null

    @Volatile
    private var sysBinder: IBinder? = null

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

    private val daemonCallbackStub: Binder = object : Binder(DAEMON_CB_DESCRIPTOR) {
        init {
            attachInterface(null, DAEMON_CB_DESCRIPTOR)
        }

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == INTERFACE_TRANSACTION) {
                reply?.writeString(DAEMON_CB_DESCRIPTOR)
                return true
            }
            when (code) {
                CB_ON_SNAPSHOT -> {
                    data.enforceInterface(DAEMON_CB_DESCRIPTOR)
                    val _proto = data.readInt()
                    _profileMode.value = data.readInt()
                    _autoMode.value = data.readInt()
                    _recordState.value = data.readString()?.ifBlank { "idle" } ?: "idle"
                    _screenRecState.value = data.readString()?.ifBlank { "idle" } ?: "idle"
                    return true
                }
                CB_ON_PROFILE_CHANGED -> {
                    data.enforceInterface(DAEMON_CB_DESCRIPTOR)
                    _profileMode.value = data.readInt()
                    return true
                }
                CB_ON_AUTO_MODE_CHANGED -> {
                    data.enforceInterface(DAEMON_CB_DESCRIPTOR)
                    _autoMode.value = data.readInt()
                    return true
                }
                CB_ON_RECORD_STATE_CHANGED -> {
                    data.enforceInterface(DAEMON_CB_DESCRIPTOR)
                    _recordState.value = data.readString()?.ifBlank { "idle" } ?: "idle"
                    return true
                }
                CB_ON_SCREENREC_STATE_CHANGED -> {
                    data.enforceInterface(DAEMON_CB_DESCRIPTOR)
                    _screenRecState.value = data.readString()?.ifBlank { "idle" } ?: "idle"
                    return true
                }
                CB_ON_BYPASS_STATE_CHANGED -> {
                    data.enforceInterface(DAEMON_CB_DESCRIPTOR)
                    _bypassActive.value = data.readInt() != 0
                    return true
                }
                else -> return super.onTransact(code, data, reply, flags)
            }
        }
    }

    private val sysCallbackStub: Binder = object : Binder(SYS_CB_DESCRIPTOR) {
        init {
            attachInterface(null, SYS_CB_DESCRIPTOR)
        }

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == INTERFACE_TRANSACTION) {
                reply?.writeString(SYS_CB_DESCRIPTOR)
                return true
            }
            when (code) {
                SYS_CB_ON_SNAPSHOT -> {
                    data.enforceInterface(SYS_CB_DESCRIPTOR)
                    val _proto = data.readInt()
                    val pkg = data.readString().orEmpty()
                    val pid = data.readInt()
                    val uid = data.readInt()
                    val fps = data.readInt()
                    val fpsTsMs = data.readLong()
                    val status = data.readString().orEmpty()
                    val rr = data.readString()?.ifBlank { "[]" } ?: "[]"
                    _gameInfo.value = DaemonGameInfo(pkg, pid, uid)
                    _fps.value = DaemonFpsSample(fps, fpsTsMs)
                    _systemStatusRaw.value = status
                    _rrModesJson.value = rr
                    return true
                }
                SYS_CB_ON_GAME_INFO_CHANGED -> {
                    data.enforceInterface(SYS_CB_DESCRIPTOR)
                    val pkg = data.readString().orEmpty()
                    val pid = data.readInt()
                    val uid = data.readInt()
                    _gameInfo.value = DaemonGameInfo(pkg, pid, uid)
                    return true
                }
                SYS_CB_ON_FPS_UPDATED -> {
                    data.enforceInterface(SYS_CB_DESCRIPTOR)
                    val fps = data.readInt()
                    val tsMs = data.readLong()
                    _fps.value = DaemonFpsSample(fps, tsMs)
                    return true
                }
                SYS_CB_ON_SYSTEM_STATUS_CHANGED -> {
                    data.enforceInterface(SYS_CB_DESCRIPTOR)
                    _systemStatusRaw.value = data.readString().orEmpty()
                    return true
                }
                SYS_CB_ON_RR_MODES_CHANGED -> {
                    data.enforceInterface(SYS_CB_DESCRIPTOR)
                    _rrModesJson.value = data.readString()?.ifBlank { "[]" } ?: "[]"
                    return true
                }
                else -> return super.onTransact(code, data, reply, flags)
            }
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

    fun setFpsStreamWanted(tag: String, wanted: Boolean) {
        val changed = if (wanted) fpsStreamHolders.add(tag) else fpsStreamHolders.remove(tag)
        if (!changed) return
        val wantNow = fpsStreamHolders.isNotEmpty()
        val binder = sysBinder ?: return
        scope.launch {
            val ok = transactVoid(binder, SYS_DESCRIPTOR, SYS_TX_SET_WANT_FPS_STREAM) { p ->
                p.writeStrongBinder(sysCallbackStub)
                p.writeInt(if (wantNow) 1 else 0)
            }
            if (!ok) {
                handleSysDisconnected()
                scheduleSysReconnect()
            }
        }
    }

    fun setRefreshRate(fps: Int): Boolean {
        val binder = sysBinder ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SYS_DESCRIPTOR)
            data.writeInt(fps)
            if (!binder.transact(SYS_TX_SET_REFRESH_RATE, data, reply, 0)) {
                return false
            }
            reply.readException()
            reply.readInt() != 0
        } catch (e: android.os.DeadObjectException) {
            Log.w(TAG, "$SYS_SERVICE setRefreshRate($fps) dead binder: ${e.message}")
            handleSysDisconnected()
            scheduleSysReconnect()
            false
        } catch (t: Throwable) {
            Log.d(TAG, "$SYS_SERVICE setRefreshRate($fps) unavailable: ${t.message}")
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    // --- Control RPCs (archdaemon / azenith.daemon) ---
    fun setProfile(mode: Int): Boolean =
        transactDaemonBool(TX_SET_PROFILE) { it.writeInt(mode) }

    fun setAutoMode(mode: Int): Boolean =
        transactDaemonBool(TX_SET_AUTO_MODE) { it.writeInt(mode) }

    fun sendRecordCmd(cmd: String): Boolean =
        transactDaemonBool(TX_SEND_RECORD_CMD) { it.writeString(cmd) }

    fun sendScreenRecCmd(cmd: String): Boolean =
        transactDaemonBool(TX_SEND_SCREENREC_CMD) { it.writeString(cmd) }

    fun reloadConfig(): Boolean =
        transactDaemonBool(TX_RELOAD_CONFIG) {}

    fun reloadApplist(): Boolean =
        transactDaemonBool(TX_RELOAD_APPLIST) {}

    /**
     * Set temporary session-only standby charge override on `archdaemon`
     * without modifying global `config.json` or per-app `applist.json`.
     */
    fun setSessionBypass(enabled: Boolean): Boolean {
        val binder = daemonBinder ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DAEMON_DESCRIPTOR)
            data.writeInt(if (enabled) 1 else 0)
            if (!binder.transact(TX_SET_SESSION_BYPASS, data, reply, 0)) {
                return false
            }
            reply.readException()
            reply.readInt() != 0
        } catch (e: android.os.DeadObjectException) {
            Log.w(TAG, "$DAEMON_SERVICE setSessionBypass($enabled) dead binder: ${e.message}")
            handleDaemonDisconnected()
            scheduleDaemonReconnect()
            false
        } catch (t: Throwable) {
            Log.d(TAG, "$DAEMON_SERVICE setSessionBypass($enabled) unavailable: ${t.message}")
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun transactDaemonBool(code: Int, writeArgs: (Parcel) -> Unit): Boolean {
        val binder = daemonBinder ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DAEMON_DESCRIPTOR)
            writeArgs(data)
            if (!binder.transact(code, data, reply, 0)) {
                throw IllegalStateException("transact returned false")
            }
            reply.readException()
            reply.readInt() != 0
        } catch (t: Throwable) {
            Log.w(TAG, "$DAEMON_SERVICE RPC code=$code failed: ${t.message}")
            handleDaemonDisconnected()
            scheduleDaemonReconnect()
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun transactVoid(
        binder: IBinder,
        descriptor: String,
        code: Int,
        writeArgs: (Parcel) -> Unit
    ): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(descriptor)
            writeArgs(data)
            if (!binder.transact(code, data, reply, 0)) return false
            reply.readException()
            true
        } catch (t: Throwable) {
            Log.d(TAG, "transactVoid($descriptor, code=$code) failed: ${t.message}")
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun queryProtocolVersion(binder: IBinder, descriptor: String, code: Int): Int? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(descriptor)
            if (!binder.transact(code, data, reply, 0)) return null
            reply.readException()
            reply.readInt()
        } catch (t: Throwable) {
            Log.d(TAG, "getProtocolVersion($descriptor) failed: ${t.message}")
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun handleDaemonDisconnected() {
        synchronized(daemonLock) {
            val old = daemonBinder
            daemonBinder = null
            _daemonConnected.value = false
            if (old != null) runCatching { old.unlinkToDeath(daemonDeathRecipient, 0) }
        }
    }

    private fun handleSysDisconnected() {
        synchronized(sysLock) {
            val old = sysBinder
            sysBinder = null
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
        return try {
            val version = queryProtocolVersion(binder, DAEMON_DESCRIPTOR, TX_GET_PROTOCOL_VERSION) ?: return false
            binder.linkToDeath(daemonDeathRecipient, 0)
            val registered = transactVoid(binder, DAEMON_DESCRIPTOR, TX_REGISTER_CALLBACK) { p ->
                p.writeStrongBinder(daemonCallbackStub)
            }
            if (!registered) {
                runCatching { binder.unlinkToDeath(daemonDeathRecipient, 0) }
                return false
            }
            synchronized(daemonLock) {
                daemonBinder = binder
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
        return try {
            val version = queryProtocolVersion(binder, SYS_DESCRIPTOR, SYS_TX_GET_PROTOCOL_VERSION) ?: return false
            binder.linkToDeath(sysDeathRecipient, 0)
            val registered = transactVoid(binder, SYS_DESCRIPTOR, SYS_TX_REGISTER_CALLBACK) { p ->
                p.writeStrongBinder(sysCallbackStub)
                p.writeInt(if (fpsStreamHolders.isNotEmpty()) 1 else 0)
            }
            if (!registered) {
                runCatching { binder.unlinkToDeath(sysDeathRecipient, 0) }
                return false
            }
            synchronized(sysLock) {
                sysBinder = binder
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
