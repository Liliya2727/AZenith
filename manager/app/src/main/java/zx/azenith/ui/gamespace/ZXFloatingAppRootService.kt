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

package zx.azenith.ui.gamespace

import android.app.ActivityOptions
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.hardware.input.InputManager
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.SystemClock
import android.system.Os
import android.util.Log
import android.view.Display
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import com.topjohnwu.superuser.ipc.RootService
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@SuppressLint("BlockedPrivateApi", "DiscouragedPrivateApi")
class ZXFloatingAppRootService : RootService() {

    companion object {
        private const val DESCRIPTOR = "zx.azenith.ui.gamespace.IZXFloatingDisplayRoot"
        const val TRANSACTION_CREATE_DISPLAY = IBinder.FIRST_CALL_TRANSACTION + 1
        const val TRANSACTION_SET_SURFACE = IBinder.FIRST_CALL_TRANSACTION + 2
        const val TRANSACTION_RELEASE_DISPLAY = IBinder.FIRST_CALL_TRANSACTION + 3
        const val TRANSACTION_INJECT_MOTION = IBinder.FIRST_CALL_TRANSACTION + 4
        const val TRANSACTION_INJECT_BACK = IBinder.FIRST_CALL_TRANSACTION + 5
        const val TRANSACTION_LAUNCH_APP = IBinder.FIRST_CALL_TRANSACTION + 6
        const val TRANSACTION_ENFORCE_PORTRAIT = IBinder.FIRST_CALL_TRANSACTION + 7
        const val TRANSACTION_HAS_TASKS = IBinder.FIRST_CALL_TRANSACTION + 8
        const val TRANSACTION_RESIZE_DISPLAY = IBinder.FIRST_CALL_TRANSACTION + 9
        const val TRANSACTION_HIDE_IME = IBinder.FIRST_CALL_TRANSACTION + 10
        const val TRANSACTION_SET_IME_POLICY = IBinder.FIRST_CALL_TRANSACTION + 11

        const val DISPLAY_IME_POLICY_LOCAL = 0
        const val DISPLAY_IME_POLICY_FALLBACK_DISPLAY = 1
        const val DISPLAY_IME_POLICY_HIDE = 2

        private const val SYSTEM_UID = 1000
        private const val FLAG_PUBLIC = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
        private const val FLAG_PRESENTATION = DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
        private const val FLAG_OWN_CONTENT_ONLY = DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
        private const val FLAG_CAN_SHOW_WITH_INSECURE_KEYGUARD = 1 shl 5
        private const val FLAG_SUPPORTS_TOUCH = 1 shl 6
        private const val FLAG_ROTATES_WITH_CONTENT = 1 shl 7
        private const val FLAG_DESTROY_CONTENT_ON_REMOVAL = 1 shl 8
        private const val FLAG_SHOULD_SHOW_SYSTEM_DECORATIONS = 1 shl 9
        private const val FLAG_TRUSTED = 1 shl 10
        private const val FLAG_OWN_DISPLAY_GROUP = 1 shl 11
        private const val FLAG_ALWAYS_UNLOCKED = 1 shl 12
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newCachedThreadPool()
    private val virtualDisplays = ConcurrentHashMap<Int, VirtualDisplay>()
    private val displayCallbacks = ConcurrentHashMap<Int, Any>()

    private var iDisplayManagerInstance: Any? = null
    private var iWindowManagerInstance: Any? = null
    private var iInputMethodManagerInstance: Any? = null
    private var sysContext: Context? = null
    private var inputManagerInstance: Any? = null
    private var injectInputMethod: java.lang.reflect.Method? = null
    private var setDisplayIdMethod: java.lang.reflect.Method? = null

    override fun onCreate() {
        super.onCreate()
        initInternal(standalone = false)
    }

    internal fun initStandalone() {
        initInternal(standalone = true)
    }

    private fun initInternal(standalone: Boolean) {
        runCatching { HiddenApiBypass.addHiddenApiExemptions("") }
        runCatching {
            val ctx: Context = if (standalone) {
                val atClass = Class.forName("android.app.ActivityThread")
                val at = atClass.getDeclaredMethod("systemMain").invoke(null)
                atClass.getDeclaredMethod("getSystemContext").invoke(at) as Context
            } else {
                createPackageContext("android", Context.CONTEXT_IGNORE_SECURITY)
            }
            // Patch ContextImpl fields so DisplayManager transactions pass "android" matching UID 1000
            runCatching {
                val fOp = ctx.javaClass.getDeclaredField("mOpPackageName").apply { isAccessible = true }
                fOp.set(ctx, "android")
            }
            runCatching {
                val fBase = ctx.javaClass.getDeclaredField("mBasePackageName").apply { isAccessible = true }
                fBase.set(ctx, "android")
            }
            runCatching {
                val fAttr = ctx.javaClass.getDeclaredField("mAttributionSource").apply { isAccessible = true }
                val attrBuilder = android.content.AttributionSource.Builder(SYSTEM_UID)
                    .setPackageName("android")
                    .build()
                fAttr.set(ctx, attrBuilder)
            }
            sysContext = ctx
        }.onFailure {
            Log.e("ZXFloatRoot", "Failed to patch sysContext", it)
        }
        runCatching {
            val imClass = InputManager::class.java
            inputManagerInstance = runCatching {
                if (standalone) {
                    sysContext?.getSystemService(Context.INPUT_SERVICE)
                } else {
                    getSystemService(Context.INPUT_SERVICE)
                }
            }.getOrNull() ?: runCatching {
                imClass.getDeclaredMethod("getInstance").invoke(null)
            }.getOrNull()
            injectInputMethod = imClass.getDeclaredMethod(
                "injectInputEvent",
                InputEvent::class.java,
                Int::class.javaPrimitiveType
            ).apply { isAccessible = true }
            setDisplayIdMethod = InputEvent::class.java.getDeclaredMethod(
                "setDisplayId",
                Int::class.javaPrimitiveType
            ).apply { isAccessible = true }
        }
    }

    override fun onBind(intent: Intent): IBinder = createDisplayBinder()

    internal fun createDisplayBinder(): IBinder {
        return object : Binder() {
            override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
                when (code) {
                    TRANSACTION_CREATE_DISPLAY -> {
                        data.enforceInterface(DESCRIPTOR)
                        val name = data.readString() ?: "AZenithFloating"
                        val width = data.readInt()
                        val height = data.readInt()
                        val dpi = data.readInt()
                        val surface = if (data.readInt() != 0) Surface.CREATOR.createFromParcel(data) else null
                        val displayId = createTrustedVirtualDisplay(name, width, height, dpi, surface)
                        reply?.writeNoException()
                        reply?.writeInt(displayId)
                        return true
                    }
                    TRANSACTION_SET_SURFACE -> {
                        data.enforceInterface(DESCRIPTOR)
                        val displayId = data.readInt()
                        val surface = if (data.readInt() != 0) Surface.CREATOR.createFromParcel(data) else null
                        setVirtualDisplaySurface(displayId, surface)
                        reply?.writeNoException()
                        return true
                    }
                    TRANSACTION_RELEASE_DISPLAY -> {
                        data.enforceInterface(DESCRIPTOR)
                        val displayId = data.readInt()
                        releaseVirtualDisplay(displayId)
                        reply?.writeNoException()
                        return true
                    }
                    TRANSACTION_INJECT_MOTION -> {
                        data.enforceInterface(DESCRIPTOR)
                        val displayId = data.readInt()
                        val event = MotionEvent.CREATOR.createFromParcel(data)
                        try {
                            injectMotionOnDisplay(displayId, event)
                        } finally {
                            runCatching { event.recycle() }
                        }
                        return true
                    }
                    TRANSACTION_INJECT_BACK -> {
                        data.enforceInterface(DESCRIPTOR)
                        val displayId = data.readInt()
                        injectBackKeyOnDisplay(displayId)
                        reply?.writeNoException()
                        return true
                    }
                    TRANSACTION_LAUNCH_APP -> {
                        data.enforceInterface(DESCRIPTOR)
                        val pkg = data.readString().orEmpty()
                        val displayId = data.readInt()
                        val allowLandscape = data.readInt() != 0
                        launchPackageOnDisplay(pkg, displayId, allowLandscape)
                        reply?.writeNoException()
                        return true
                    }
                    TRANSACTION_ENFORCE_PORTRAIT -> {
                        data.enforceInterface(DESCRIPTOR)
                        val displayId = data.readInt()
                        val locked = data.readInt() != 0
                        enforcePortraitOnDisplay(displayId, locked)
                        reply?.writeNoException()
                        return true
                    }
                    TRANSACTION_HAS_TASKS -> {
                        data.enforceInterface(DESCRIPTOR)
                        val displayId = data.readInt()
                        val has = hasTasksOnDisplay(displayId)
                        reply?.writeNoException()
                        reply?.writeInt(if (has) 1 else 0)
                        return true
                    }
                    TRANSACTION_RESIZE_DISPLAY -> {
                        data.enforceInterface(DESCRIPTOR)
                        val displayId = data.readInt()
                        val width = data.readInt()
                        val height = data.readInt()
                        val dpi = data.readInt()
                        resizeVirtualDisplay(displayId, width, height, dpi)
                        reply?.writeNoException()
                        return true
                    }
                    TRANSACTION_HIDE_IME -> {
                        data.enforceInterface(DESCRIPTOR)
                        val displayId = data.readInt()
                        hideImeIfShownOnDisplay(displayId)
                        return true
                    }
                    TRANSACTION_SET_IME_POLICY -> {
                        data.enforceInterface(DESCRIPTOR)
                        val displayId = data.readInt()
                        val policy = data.readInt()
                        // Apply synchronously on the binder thread so policy switches are ordered
                        // strictly before the following injectMotionEvent(ACTION_UP).
                        if (displayId > 0) {
                            getIWindowManager()?.let { wm ->
                                setDisplayImePolicyOnBinder(wm, displayId, policy)
                            }
                        }
                        reply?.writeNoException()
                        return true
                    }
                }
                return super.onTransact(code, data, reply, flags)
            }
        }
    }

    override fun onDestroy() {
        // Drop queued surface/resize/release posts first: they retain Surface
        // and callback proxies and would otherwise outlive the service.
        mainHandler.removeCallbacksAndMessages(null)
        (virtualDisplays.keys + displayCallbacks.keys).toSet().forEach { id ->
            runCatching { releaseDisplayResources(id) }
        }
        virtualDisplays.clear()
        displayCallbacks.clear()
        ioExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun getIDisplayManager(): Any? {
        if (iDisplayManagerInstance != null) return iDisplayManagerInstance
        return runCatching {
            val smClass = Class.forName("android.os.ServiceManager")
            val getService = smClass.getMethod("getService", String::class.java)
            val binder = getService.invoke(null, Context.DISPLAY_SERVICE) as? IBinder ?: return null
            val stubClass = Class.forName("android.hardware.display.IDisplayManager\$Stub")
            val asInterface = stubClass.getMethod("asInterface", IBinder::class.java)
            val instance = asInterface.invoke(null, binder)
            iDisplayManagerInstance = instance
            instance
        }.onFailure { Log.e("ZXFloatRoot", "Failed to get IDisplayManager", it) }.getOrNull()
    }

    private fun createDisplayViaBinder(
        name: String,
        width: Int,
        height: Int,
        dpi: Int,
        surface: Surface?,
        flags: Int
    ): Int {
        val iDm = getIDisplayManager() ?: return -1
        return runCatching {
            val cbInterface = Class.forName("android.hardware.display.IVirtualDisplayCallback")
            val stubBinder = object : Binder() {
                override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
                    return true
                }
            }
            val callbackLoader = cbInterface.classLoader ?: javaClass.classLoader ?: ClassLoader.getSystemClassLoader()
            val callback = java.lang.reflect.Proxy.newProxyInstance(
                callbackLoader,
                arrayOf(cbInterface)
            ) { _, method, args ->
                when (method.name) {
                    "asBinder" -> stubBinder
                    "equals" -> args?.firstOrNull() === stubBinder
                    "hashCode" -> stubBinder.hashCode()
                    "toString" -> "IVirtualDisplayCallbackProxy"
                    else -> null
                }
            }

            // Path A: Android 14+ (VirtualDisplayConfig)
            val hasVdConfig = runCatching {
                Class.forName("android.hardware.display.VirtualDisplayConfig\$Builder")
            }.isSuccess

            if (hasVdConfig) {
                val builderClass = Class.forName("android.hardware.display.VirtualDisplayConfig\$Builder")
                val constructor = builderClass.getConstructor(
                    String::class.java,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType
                )
                val builder = constructor.newInstance(name, width, height, dpi)
                builderClass.getMethod("setFlags", Int::class.javaPrimitiveType).invoke(builder, flags)
                if (surface != null) {
                    builderClass.getMethod("setSurface", Surface::class.java).invoke(builder, surface)
                }
                runCatching {
                    builderClass.getMethod("setPackageName", String::class.java).invoke(builder, "android")
                }
                val config = builderClass.getMethod("build").invoke(builder)

                val methods = iDm.javaClass.methods.filter { it.name == "createVirtualDisplay" }
                for (m in methods) {
                    val params = m.parameterTypes
                    if (params.isEmpty() || !params[0].name.contains("VirtualDisplayConfig")) continue
                    m.isAccessible = true
                    val args = arrayOfNulls<Any>(params.size)
                    args[0] = config
                    if (params.size > 1) {
                        args[1] = callback
                    }
                    if (params.last() == String::class.java) {
                        args[params.size - 1] = "android"
                    }
                    val res = m.invoke(iDm, *args)
                    val displayId = (res as? Number)?.toInt() ?: -1
                    if (displayId > 0) {
                        Log.i("ZXFloatRoot", "createDisplayViaBinder (A14+) SUCCESS: id=$displayId flags=0x${flags.toString(16)}")
                        displayCallbacks[displayId] = callback
                        return displayId
                    }
                }
            }

            // Path B: Android 10-13 (Legacy IDisplayManager.createVirtualDisplay overloads)
            val methods = iDm.javaClass.methods.filter { it.name == "createVirtualDisplay" }
            for (m in methods) {
                val params = m.parameterTypes
                if (params.any { it.name.contains("VirtualDisplayConfig") }) continue
                m.isAccessible = true
                val args = arrayOfNulls<Any>(params.size)
                var intCount = 0
                for (i in params.indices) {
                    val p = params[i]
                    when {
                        p.name.contains("IVirtualDisplayCallback") || p.isAssignableFrom(cbInterface) -> args[i] = callback
                        p.name.contains("Surface") -> args[i] = surface
                        p == Int::class.javaPrimitiveType || p == Int::class.javaObjectType -> {
                            when (intCount) {
                                0 -> args[i] = width
                                1 -> args[i] = height
                                2 -> args[i] = dpi
                                3 -> args[i] = flags
                                else -> args[i] = 0
                            }
                            intCount++
                        }
                        p == String::class.java -> {
                            if (i == 0 || i == 2) {
                                args[i] = "android"
                            } else {
                                args[i] = name
                            }
                        }
                        else -> args[i] = null
                    }
                }
                val res = runCatching { m.invoke(iDm, *args) }.getOrNull()
                val displayId = (res as? Number)?.toInt() ?: -1
                if (displayId > 0) {
                    Log.i("ZXFloatRoot", "createDisplayViaBinder (legacy A10-13) SUCCESS: id=$displayId flags=0x${flags.toString(16)}")
                    displayCallbacks[displayId] = callback
                    return displayId
                }
            }
            -1
        }.onFailure {
            val cause = if (it is java.lang.reflect.InvocationTargetException) it.targetException else it
            Log.w("ZXFloatRoot", "createDisplayViaBinder failed: ${cause?.message}", cause)
        }.getOrDefault(-1)
    }

    private fun createTrustedVirtualDisplay(
        name: String,
        width: Int,
        height: Int,
        dpi: Int,
        surface: Surface?
    ): Int {
        Log.i("ZXFloatRoot", "createTrustedVirtualDisplay: $name (${width}x${height}@$dpi)")
        val flagCandidates = intArrayOf(
            FLAG_PUBLIC or FLAG_OWN_CONTENT_ONLY or FLAG_TRUSTED or FLAG_SUPPORTS_TOUCH or FLAG_DESTROY_CONTENT_ON_REMOVAL or FLAG_ALWAYS_UNLOCKED or FLAG_OWN_DISPLAY_GROUP,
            FLAG_PUBLIC or FLAG_OWN_CONTENT_ONLY or FLAG_TRUSTED or FLAG_SUPPORTS_TOUCH or FLAG_DESTROY_CONTENT_ON_REMOVAL or FLAG_ALWAYS_UNLOCKED,
            FLAG_PUBLIC or FLAG_OWN_CONTENT_ONLY or FLAG_TRUSTED or FLAG_SUPPORTS_TOUCH or FLAG_DESTROY_CONTENT_ON_REMOVAL,
            FLAG_PUBLIC or FLAG_OWN_CONTENT_ONLY or FLAG_DESTROY_CONTENT_ON_REMOVAL,
            FLAG_OWN_CONTENT_ONLY or FLAG_DESTROY_CONTENT_ON_REMOVAL,
            FLAG_OWN_CONTENT_ONLY,
            0
        )

        // 1. Direct IDisplayManager IPC passing "android" to match UID 1000
        val shouldLockPortrait = height >= width
        for (flags in flagCandidates) {
            val id = createDisplayViaBinder(name, width, height, dpi, surface, flags)
            if (id > 0) {
                configureVirtualDisplayPolicy(id, lockPortrait = shouldLockPortrait)
                return id
            }
        }

        // 2. Fallback via DisplayManager with patched sysContext
        val dm = (sysContext ?: this).getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        if (dm != null) {
            for (flags in flagCandidates) {
                val vd = runCatching {
                    dm.createVirtualDisplay(name, width, height, dpi, surface, flags)
                }.onFailure {
                    Log.w("ZXFloatRoot", "Failed to create display with flags 0x${flags.toString(16)}: ${it.message}")
                }.getOrNull()

                if (vd != null) {
                    val id = vd.display.displayId
                    Log.i("ZXFloatRoot", "VirtualDisplay created: id=$id flags=0x${flags.toString(16)}")
                    virtualDisplays[id] = vd
                    configureVirtualDisplayPolicy(id, lockPortrait = shouldLockPortrait)
                    return id
                }
            }
        }
        Log.e("ZXFloatRoot", "All VirtualDisplay candidates failed")
        return -1
    }

    private fun setVirtualDisplaySurface(displayId: Int, surface: Surface?) {
        mainHandler.post {
            virtualDisplays[displayId]?.surface = surface
            displayCallbacks[displayId]?.let { cb ->
                val iDm = getIDisplayManager() ?: return@let
                runCatching {
                    val m = iDm.javaClass.methods.firstOrNull { it.name == "setVirtualDisplaySurface" }
                    m?.isAccessible = true
                    m?.invoke(iDm, cb, surface)
                }
            }
        }
    }

    private fun releaseVirtualDisplay(displayId: Int) {
        mainHandler.post { releaseDisplayResources(displayId) }
    }

    /** Symmetric release of both the VirtualDisplay and its display callback. */
    private fun releaseDisplayResources(displayId: Int) {
        virtualDisplays.remove(displayId)?.let { vd ->
            runCatching { vd.surface = null }
            runCatching { vd.release() }
        }
        displayCallbacks.remove(displayId)?.let { cb ->
            val iDm = getIDisplayManager() ?: return@let
            runCatching {
                val m = iDm.javaClass.methods.firstOrNull { it.name == "releaseVirtualDisplay" }
                m?.isAccessible = true
                m?.invoke(iDm, cb)
            }
        }
    }

    private fun resizeVirtualDisplay(displayId: Int, width: Int, height: Int, dpi: Int) {
        if (displayId <= 0 || width <= 0 || height <= 0) return
        mainHandler.post {
            virtualDisplays[displayId]?.resize(width, height, dpi)
            displayCallbacks[displayId]?.let { cb ->
                val iDm = getIDisplayManager() ?: return@let
                runCatching {
                    val m = iDm.javaClass.methods.firstOrNull { it.name == "resizeVirtualDisplay" }
                    m?.isAccessible = true
                    m?.invoke(iDm, cb, width, height, dpi)
                }
            }
        }
    }

    private fun injectMotionOnDisplay(displayId: Int, event: MotionEvent) {
        try {
            setDisplayIdMethod?.invoke(event, displayId)
            val im = inputManagerInstance ?: return
            injectInputMethod?.invoke(im, event, 0)
        } catch (_: Exception) {
        }
    }

    private fun injectBackKeyOnDisplay(displayId: Int) {
        ioExecutor.execute {
            try {
                val now = SystemClock.uptimeMillis()
                val down = KeyEvent(
                    now,
                    now,
                    KeyEvent.ACTION_DOWN,
                    KeyEvent.KEYCODE_BACK,
                    0,
                    0,
                    KeyCharacterMap.VIRTUAL_KEYBOARD,
                    0,
                    KeyEvent.FLAG_FROM_SYSTEM,
                    InputDevice.SOURCE_KEYBOARD
                )
                val up = KeyEvent(
                    now,
                    now + 10L,
                    KeyEvent.ACTION_UP,
                    KeyEvent.KEYCODE_BACK,
                    0,
                    0,
                    KeyCharacterMap.VIRTUAL_KEYBOARD,
                    0,
                    KeyEvent.FLAG_FROM_SYSTEM,
                    InputDevice.SOURCE_KEYBOARD
                )
                setDisplayIdMethod?.invoke(down, displayId)
                setDisplayIdMethod?.invoke(up, displayId)
                val im = inputManagerInstance ?: return@execute
                injectInputMethod?.invoke(im, down, 0)
                injectInputMethod?.invoke(im, up, 0)
            } catch (_: Exception) {
            }
        }
    }

    private fun getIWindowManager(): Any? {
        iWindowManagerInstance?.let { return it }
        return runCatching {
            val smClass = Class.forName("android.os.ServiceManager")
            val getService = smClass.getDeclaredMethod("getService", String::class.java)
            val binder = getService.invoke(null, "window") as? IBinder ?: return null
            val stubClass = Class.forName("android.view.IWindowManager\$Stub")
            val asInterface = stubClass.getDeclaredMethod("asInterface", IBinder::class.java)
            asInterface.invoke(null, binder).also { iWindowManagerInstance = it }
        }.getOrNull()
    }

    private fun getIInputMethodManager(): Any? {
        iInputMethodManagerInstance?.let { return it }
        return runCatching {
            val smClass = Class.forName("android.os.ServiceManager")
            val getService = smClass.getDeclaredMethod("getService", String::class.java)
            val binder = getService.invoke(null, "input_method") as? IBinder ?: return null
            val stubClass = Class.forName("com.android.internal.view.IInputMethodManager\$Stub")
            val asInterface = stubClass.getDeclaredMethod("asInterface", IBinder::class.java)
            asInterface.invoke(null, binder).also { iInputMethodManagerInstance = it }
        }.getOrNull()
    }

    /**
     * Configure display policy directly via IWindowManager Binder:
     * - Disable system decorations (status bar / nav bar insets = 0) so apps render edge-to-edge fullscreen.
     * - Set DISPLAY_IME_POLICY_FALLBACK_DISPLAY (1) so typing opens the full normal keyboard on the main display.
     */
    private fun configureVirtualDisplayPolicy(displayId: Int, lockPortrait: Boolean) {
        if (displayId <= 0) return
        ioExecutor.execute {
            val wm = getIWindowManager()
            if (wm != null) {
                // 1. Disable system decors (no status bar / nav bar inset padding inside floating apps)
                runCatching {
                    wm.javaClass.getMethod(
                        "setShouldShowSystemDecors",
                        Int::class.javaPrimitiveType,
                        Boolean::class.javaPrimitiveType
                    ).invoke(wm, displayId, false)
                }
                // 2. Use the main display's full normal keyboard instead of cramming it inside the floating window
                setDisplayImePolicyOnBinder(wm, displayId, DISPLAY_IME_POLICY_FALLBACK_DISPLAY)
                // 3. Allow showing above insecure keyguard
                runCatching {
                    wm.javaClass.getMethod(
                        "setShouldShowWithInsecureKeyguard",
                        Int::class.javaPrimitiveType,
                        Boolean::class.javaPrimitiveType
                    ).invoke(wm, displayId, true)
                }
                // 4. Orientation policy via Binder where supported
                runCatching {
                    wm.javaClass.getMethod(
                        "setIgnoreOrientationRequest",
                        Int::class.javaPrimitiveType,
                        Boolean::class.javaPrimitiveType
                    ).invoke(wm, displayId, lockPortrait)
                }
            }
            enforcePortraitOnDisplay(displayId, locked = lockPortrait)
        }
    }

    private fun setDisplayImePolicyOnBinder(wm: Any, displayId: Int, policy: Int) {
        runCatching {
            wm.javaClass.getMethod(
                "setDisplayImePolicy",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            ).invoke(wm, displayId, policy)
        }
    }

    private fun setDisplayImePolicy(displayId: Int, policy: Int) {
        if (displayId <= 0) return
        ioExecutor.execute {
            val wm = getIWindowManager() ?: return@execute
            setDisplayImePolicyOnBinder(wm, displayId, policy)
        }
    }

    private fun hideImeIfShownOnDisplay(displayId: Int) {
        if (displayId <= 0) return
        ioExecutor.execute {
            val imm = getIInputMethodManager() ?: return@execute
            // Dismiss the active IME directly through InputMethodManagerService binder:
            // - Never injects KEYCODE_BACK (so it cannot pop the floating app or exit the game on display 0).
            // - Never switches DISPLAY_IME_POLICY_HIDE (so tapping an input field reopens the IME cleanly).
            val hidden = runCatching {
                imm.javaClass.getMethod("hideSoftInputFromServerForTest").invoke(imm)
                true
            }.getOrDefault(false)
            if (!hidden) {
                val removed = runCatching {
                    imm.javaClass.getMethod("removeImeSurface", Int::class.javaPrimitiveType)
                        .invoke(imm, Display.DEFAULT_DISPLAY)
                    true
                }.getOrDefault(false)
                if (!removed) {
                    runCatching {
                        imm.javaClass.getMethod("removeImeSurface").invoke(imm)
                    }
                }
            }
        }
    }

    private fun enforcePortraitOnDisplay(displayId: Int, locked: Boolean = true) {
        if (displayId <= 0) return
        ioExecutor.execute {
            runCatching {
                val cmd = if (locked) {
                    "cmd window set-ignore-orientation-request -d $displayId true >/dev/null 2>&1; " +
                        "cmd window fixed-to-user-rotation -d $displayId enabled >/dev/null 2>&1; " +
                        "cmd window user-rotation -d $displayId lock 0 >/dev/null 2>&1"
                } else {
                    // Orientation-agnostic app: pin the user rotation but stop discarding the
                    // app's own requests, so a landscape request can rotate the display.
                    "cmd window set-ignore-orientation-request -d $displayId false >/dev/null 2>&1; " +
                        "cmd window fixed-to-user-rotation -d $displayId disabled >/dev/null 2>&1; " +
                        "cmd window user-rotation -d $displayId lock 0 >/dev/null 2>&1"
                }
                Runtime.getRuntime().exec(arrayOf("/system/bin/sh", "-c", cmd)).waitFor(1200, TimeUnit.MILLISECONDS)
            }
        }
    }

    private fun launchPackageOnDisplay(pkg: String, displayId: Int, allowLandscape: Boolean = false) {
        if (pkg.isBlank() || displayId <= 0) return
        Log.i("ZXFloatRoot", "launchPackageOnDisplay: pkg=$pkg displayId=$displayId")
        ioExecutor.execute {
            try {
                val pm = packageManager
                val launchIntent = pm.getLaunchIntentForPackage(pkg)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                }
                var component = launchIntent?.component?.flattenToShortString()
                if (component == null) {
                    val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
                    val resolve = pm.queryIntentActivities(query, 0).firstOrNull()
                    if (resolve != null) {
                        component = "${resolve.activityInfo.packageName}/${resolve.activityInfo.name}"
                    }
                }

                // 1. Configure virtual display policy (no system decors, local IME, orientation)
                configureVirtualDisplayPolicy(displayId, lockPortrait = !allowLandscape)

                // 2. Single combined shell call for windowing mode + launch (avoids 3 sequential forks)
                val orientationSetup = if (!allowLandscape) {
                    "cmd window set-ignore-orientation-request -d $displayId true >/dev/null 2>&1; " +
                        "cmd window fixed-to-user-rotation -d $displayId enabled >/dev/null 2>&1; " +
                        "cmd window user-rotation -d $displayId lock 0 >/dev/null 2>&1; "
                } else {
                    "cmd window set-ignore-orientation-request -d $displayId false >/dev/null 2>&1; " +
                        "cmd window fixed-to-user-rotation -d $displayId disabled >/dev/null 2>&1; " +
                        "cmd window user-rotation -d $displayId lock 0 >/dev/null 2>&1; "
                }
                val launchSegment = if (component != null) {
                    "cmd activity start-activity --user 0 --display $displayId --windowingMode 1 " +
                        "--activity-reorder-to-front -a android.intent.action.MAIN -c android.intent.category.LAUNCHER " +
                        "-f 0x10000000 -n $component"
                } else {
                    "am start --user 0 --display $displayId --windowingMode 1 --activity-reorder-to-front " +
                        "-a android.intent.action.MAIN -c android.intent.category.LAUNCHER -p $pkg"
                }
                val fullCmd = orientationSetup +
                    "cmd window set-display-windowing-mode -d $displayId 1 >/dev/null 2>&1; " +
                    launchSegment

                var launched = false
                Log.i("ZXFloatRoot", "Executing launch on display $displayId: $launchSegment")
                val proc = Runtime.getRuntime().exec(arrayOf("/system/bin/sh", "-c", fullCmd))
                val finished = proc.waitFor(1400, TimeUnit.MILLISECONDS)
                if (finished && proc.exitValue() == 0) {
                    launched = true
                }

                // 3. Fallback launch via sysContext only if cmd activity failed
                if (!launched) {
                    val opts = ActivityOptions.makeBasic().apply {
                        launchDisplayId = displayId
                    }
                    val intent = (launchIntent ?: Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_LAUNCHER)
                        setPackage(pkg)
                        if (component != null) {
                            setComponent(ComponentName.unflattenFromString(component))
                        }
                    }).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    }
                    runCatching {
                        (sysContext ?: this@ZXFloatingAppRootService).startActivity(intent, opts.toBundle())
                    }
                }
            } catch (e: Exception) {
                Log.e("ZXFloatRoot", "Error in launchPackageOnDisplay", e)
            }
        }
    }

    private fun hasTasksOnDisplay(displayId: Int): Boolean {
        if (displayId <= 0) return false
        return runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("/system/bin/sh", "-c", "dumpsys activity activities"))
            val out = proc.inputStream.bufferedReader().readText()
            proc.waitFor(800, TimeUnit.MILLISECONDS)
            val sectionRegex = Regex("""Display #$displayId\b.*?(?=Display #|\z)""", RegexOption.DOT_MATCHES_ALL)
            val section = sectionRegex.find(out)?.value.orEmpty()
            if (section.isEmpty()) return false
            section.contains("Task{") || section.contains("TaskRecord{")
        }.getOrDefault(true)
    }
}

class ZXFloatingDisplayRootClient(private val remote: IBinder) {

    companion object {
        private const val DESCRIPTOR = "zx.azenith.ui.gamespace.IZXFloatingDisplayRoot"
    }

    val isBinderAlive: Boolean
        get() = remote.isBinderAlive

    fun createVirtualDisplay(
        name: String,
        width: Int,
        height: Int,
        dpi: Int,
        surface: Surface?
    ): Int {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeString(name)
            data.writeInt(width)
            data.writeInt(height)
            data.writeInt(dpi)
            if (surface != null) {
                data.writeInt(1)
                surface.writeToParcel(data, 0)
            } else {
                data.writeInt(0)
            }
            remote.transact(ZXFloatingAppRootService.TRANSACTION_CREATE_DISPLAY, data, reply, 0)
            reply.readException()
            reply.readInt()
        } catch (_: Exception) {
            -1
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun setSurface(displayId: Int, surface: Surface?) {
        if (displayId <= 0) return
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(displayId)
            if (surface != null) {
                data.writeInt(1)
                surface.writeToParcel(data, 0)
            } else {
                data.writeInt(0)
            }
            remote.transact(ZXFloatingAppRootService.TRANSACTION_SET_SURFACE, data, reply, 0)
            reply.readException()
        } catch (_: Exception) {
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun releaseDisplay(displayId: Int) {
        if (displayId <= 0) return
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(displayId)
            remote.transact(ZXFloatingAppRootService.TRANSACTION_RELEASE_DISPLAY, data, reply, 0)
            reply.readException()
        } catch (_: Exception) {
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun injectMotionEvent(displayId: Int, event: MotionEvent) {
        if (displayId <= 0) return
        val data = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(displayId)
            event.writeToParcel(data, 0)
            remote.transact(
                ZXFloatingAppRootService.TRANSACTION_INJECT_MOTION,
                data,
                null,
                IBinder.FLAG_ONEWAY
            )
        } catch (_: Exception) {
        } finally {
            data.recycle()
        }
    }

    fun injectBack(displayId: Int) {
        if (displayId <= 0) return
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(displayId)
            remote.transact(ZXFloatingAppRootService.TRANSACTION_INJECT_BACK, data, reply, 0)
            reply.readException()
        } catch (_: Exception) {
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun launchAppOnDisplay(pkg: String, displayId: Int, allowLandscape: Boolean = false) {
        if (displayId <= 0 || pkg.isBlank()) return
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeString(pkg)
            data.writeInt(displayId)
            data.writeInt(if (allowLandscape) 1 else 0)
            remote.transact(ZXFloatingAppRootService.TRANSACTION_LAUNCH_APP, data, reply, 0)
            reply.readException()
        } catch (_: Exception) {
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun enforcePortrait(displayId: Int, locked: Boolean = true) {
        if (displayId <= 0) return
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(displayId)
            data.writeInt(if (locked) 1 else 0)
            remote.transact(ZXFloatingAppRootService.TRANSACTION_ENFORCE_PORTRAIT, data, reply, 0)
            reply.readException()
        } catch (_: Exception) {
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun hasTasksOnDisplay(displayId: Int): Boolean {
        if (displayId <= 0) return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(displayId)
            remote.transact(
                ZXFloatingAppRootService.TRANSACTION_HAS_TASKS,
                data,
                reply,
                0
            )
            reply.readException()
            reply.readInt() != 0
        } catch (_: Exception) {
            true
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun resizeVirtualDisplay(displayId: Int, width: Int, height: Int, dpi: Int) {
        if (displayId <= 0) return
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(displayId)
            data.writeInt(width)
            data.writeInt(height)
            data.writeInt(dpi)
            remote.transact(ZXFloatingAppRootService.TRANSACTION_RESIZE_DISPLAY, data, reply, 0)
            reply.readException()
        } catch (_: Exception) {
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun hideIme(displayId: Int) {
        if (displayId <= 0) return
        val data = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(displayId)
            remote.transact(
                ZXFloatingAppRootService.TRANSACTION_HIDE_IME,
                data,
                null,
                IBinder.FLAG_ONEWAY
            )
        } catch (_: Exception) {
        } finally {
            data.recycle()
        }
    }

    fun setImePolicy(displayId: Int, policy: Int) {
        if (displayId <= 0) return
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(displayId)
            data.writeInt(policy)
            remote.transact(
                ZXFloatingAppRootService.TRANSACTION_SET_IME_POLICY,
                data,
                reply,
                0
            )
            reply.readException()
        } catch (_: Exception) {
        } finally {
            reply.recycle()
            data.recycle()
        }
    }
}

/**
 * Standalone `app_process` entry point spawned on-demand by `archdaemon`
 * (`CLASSPATH=<manager.apk> /system/bin/app_process /system/bin zx.azenith.ui.gamespace.ZXFloatingDisplayMain`).
 * Registers its `IZXFloatingDisplayRoot` binder with `azenith.daemon` (UID 0 only)
 * so AZenith Manager can host trusted virtual displays without `libsu`.
 */
object ZXFloatingDisplayMain {
    @SuppressLint("PrivateApi")
    @JvmStatic
    fun main(args: Array<String>) {
        try {
            Looper.prepareMainLooper()
            runCatching { HiddenApiBypass.addHiddenApiExemptions("") }
            val service = ZXFloatingAppRootService()
            service.initStandalone()
            val displayBinder = service.createDisplayBinder()

            val smClass = Class.forName("android.os.ServiceManager")
            val checkMethod = smClass.getDeclaredMethod("checkService", String::class.java)
            var daemonBinder: IBinder? = null
            for (i in 0 until 20) {
                daemonBinder = checkMethod.invoke(null, "azenith.daemon") as? IBinder
                if (daemonBinder != null && daemonBinder.isBinderAlive) break
                Thread.sleep(100L)
            }
            if (daemonBinder == null) {
                Log.e("ZXFloatMain", "azenith.daemon not available; exiting")
                android.os.Process.killProcess(android.os.Process.myPid())
                return
            }
            runCatching {
                daemonBinder.linkToDeath(
                    { android.os.Process.killProcess(android.os.Process.myPid()) },
                    0
                )
            }
            val daemon = zx.azenith.ipc.IAZenithDaemon.Stub.asInterface(daemonBinder)
            daemon?.registerFloatingDisplayBinder(displayBinder)
            Looper.loop()
        } catch (t: Throwable) {
            Log.e("ZXFloatMain", "Floating display helper crashed", t)
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }
}
