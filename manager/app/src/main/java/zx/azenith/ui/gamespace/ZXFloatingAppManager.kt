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

import zx.azenith.R
import androidx.compose.ui.res.stringResource
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import android.util.Log
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.ipc.RootService
import zx.azenith.ipc.AZenithIpcClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import zx.azenith.ui.theme.AZenithTheme
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

enum class FloatingSizeState {
    LARGE,
    NORMAL,
    SMALL,
    MINI,
    MINIMIZED
}

class ZXFloatingAppSession(
    val sessionId: Int,
    val packageName: String,
    val iconBitmap: ImageBitmap?,
    initialSizeState: FloatingSizeState = FloatingSizeState.NORMAL,
    initialX: Int = 48,
    initialY: Int = 96,
    initialWidthPx: Int = 540,
    initialHeightPx: Int = 920
) {
    var sizeState by mutableStateOf(initialSizeState)
    var windowX by mutableIntStateOf(initialX)
    var windowY by mutableIntStateOf(initialY)
    var widthPx by mutableIntStateOf(initialWidthPx)
    var heightPx by mutableIntStateOf(initialHeightPx)
    var isResizing by mutableStateOf(false)
    var isDragging by mutableStateOf(false)
    var isPendingMinimizeToIcon by mutableStateOf(false)
    var resizeModeHint by mutableStateOf<String?>(null)
    var lastResizeModeKey: String? = null
    var lastResizeTier: FloatingSizeState? = null
    var hasLaunchedApp = false
    var lastActiveTimestampMs by mutableLongStateOf(System.currentTimeMillis())
    var isClosing: Boolean = false
    var isAnimatedVisible by mutableStateOf(true)

    // The app declared a landscape-only orientation in its manifest, so its virtual display is
    // created landscape and the portrait lock is skipped for it.
    var prefersLandscape by mutableStateOf(false)

    // The app declared a portrait-only orientation, so its virtual display is hard-locked and
    // never watched for runtime orientation requests.
    var lockPortrait by mutableStateOf(true)

    var isFreeform by mutableStateOf(false)
    var virtualWidth: Int = 720
    var virtualHeight: Int = 1280
    var renderTextureView: TextureView? = null

    var virtualDisplayId: Int = -1
    var localVirtualDisplay: VirtualDisplay? = null
    var renderSurface: Surface? = null
    var hostView: FrameLayout? = null
    var layoutParams: WindowManager.LayoutParams? = null
}

class ZXFloatingAppManager(
    private val context: Context,
    private val windowManager: WindowManager,
    private val lifecycleOwner: LifecycleOwner,
    private val viewModelStoreOwner: ViewModelStoreOwner,
    private val savedStateRegistryOwner: SavedStateRegistryOwner,
    private val scope: CoroutineScope,
    private val checkRootGranted: () -> Boolean,
    private val resolveAppIcon: (String) -> ImageBitmap?
) {
    companion object {
        private const val MAX_FLOATING_WINDOWS = 2
        private const val MAX_MINIMIZED_ICONS = 2
        const val VIRTUAL_PORTRAIT_WIDTH = 720
        const val VIRTUAL_PORTRAIT_HEIGHT = 1080
        const val VIRTUAL_PORTRAIT_DPI = 320
        const val PORTRAIT_ASPECT_RATIO = VIRTUAL_PORTRAIT_WIDTH.toFloat() / VIRTUAL_PORTRAIT_HEIGHT.toFloat()
        const val LANDSCAPE_ASPECT_RATIO = 16f / 9f

        const val VIRTUAL_LANDSCAPE_WIDTH = 1280
        const val VIRTUAL_LANDSCAPE_HEIGHT = 720

        /** Manifest orientations that only make sense turned sideways. */
        private val LANDSCAPE_ORIENTATIONS = setOf(
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
        )

        /** Manifest orientations that promise the app never wants to be turned. */
        private val PORTRAIT_ORIENTATIONS = setOf(
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
            ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT,
            ActivityInfo.SCREEN_ORIENTATION_LOCKED
        )

        private const val ORIENTATION_POLL_MS = 400L
        private const val ORIENTATION_DEBOUNCE_MS = 600L

        private const val GESTURE_NONE = 0
        private const val GESTURE_TOPBAR_PENDING = 1
        private const val GESTURE_TOPBAR_DRAG = 2
        private const val GESTURE_MINI_MOVE = 3
        private const val GESTURE_RESIZE_LEFT = 4
        private const val GESTURE_RESIZE_RIGHT = 5
    }

    init {
        prebindRootServiceIfPossible()
    }

    val sessions = mutableStateListOf<ZXFloatingAppSession>()

    var stackSide by mutableStateOf("right")
    var stackY by mutableIntStateOf(260)
    var isStackExpanded by mutableStateOf(false)
    var isHostForegroundPackage: ((String) -> Boolean)? = null

    private var nextSessionId = 1
    private var rootClient: ZXFloatingDisplayRootClient? = null
    private var rootBindingInFlight = false
    /** Last root `input motionevent` fallback injection, to coalesce MOVE floods. */
    private var lastFallbackInjectMs = 0L
    private val orientationWatchJobs = mutableMapOf<Int, Job>()
    private var minimizedStackHostView: FrameLayout? = null
    private var minimizedStackParams: WindowManager.LayoutParams? = null
    private var snapAnimator: ValueAnimator? = null
    private var overlaysHidden = false

    fun isOverlaysHidden(): Boolean = overlaysHidden

    /**
     * Temporarily hides/shows floating window overlays and the minimized dock without
     * destroying their VirtualDisplay sessions, so they resume when returning to the game.
     */
    fun setOverlaysHidden(hidden: Boolean) {
        if (overlaysHidden == hidden) return
        overlaysHidden = hidden
        val visibility = if (hidden) View.GONE else View.VISIBLE
        sessions.forEach { session ->
            if (hidden) {
                rootClient?.hideIme(session.virtualDisplayId)
            }
            session.hostView?.let { view ->
                view.visibility = visibility
            }
        }
        minimizedStackHostView?.let { view ->
            view.visibility = visibility
        }
    }

    private val rootConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            rootBindingInFlight = false
            if (service != null) {
                rootClient = ZXFloatingDisplayRootClient(service)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            rootBindingInFlight = false
            rootClient = null
        }
    }

    fun isPackageHosted(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        return sessions.any { it.packageName == pkg }
    }

    /**
     * True when the launcher activity promises a portrait-only orientation. Such an app never
     * asks for landscape at runtime, so its display can be hard-locked and left unwatched.
     */
    fun appDeclaresPortrait(pkg: String): Boolean {
        val orientation = launcherOrientationOf(pkg) ?: return false
        return orientation in PORTRAIT_ORIENTATIONS
    }

    private fun launcherOrientationOf(pkg: String): Int? {
        if (pkg.isBlank()) return null
        return try {
            val pm = context.packageManager
            val info = pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES)
            val activities = info.activities ?: return null
            val launchClass = pm.getLaunchIntentForPackage(pkg)?.component?.className
            (activities.firstOrNull { it.name == launchClass } ?: activities.firstOrNull { it.enabled })
                ?.screenOrientation
        } catch (_: Exception) {
            null
        }
    }

    /**
     * True when the package's launcher activity declares a landscape-only orientation.
     * Deliberately avoids scanning secondary activities (video players, camera, ads) so
     * responsive portrait apps open upright and rotate dynamically via startOrientationWatch.
     */
    fun appNeedsLandscape(pkg: String): Boolean {
        val orientation = launcherOrientationOf(pkg) ?: return false
        return orientation in LANDSCAPE_ORIENTATIONS
    }

    fun prebindRootServiceIfPossible() {
        scope.launch(Dispatchers.IO) {
            if (AZenithIpcClient.daemonConnected.value || checkRootGranted()) {
                withContext(Dispatchers.Main) {
                    bindRootServiceIfNeeded()
                }
            }
        }
    }

    private fun bindRootServiceIfNeeded() {
        if (rootClient?.isBinderAlive == true || rootBindingInFlight) return
        rootBindingInFlight = true
        scope.launch(Dispatchers.IO) {
            val ipcBinder = AZenithIpcClient.getFloatingDisplayBinder()
            if (ipcBinder != null && ipcBinder.isBinderAlive) {
                rootClient = ZXFloatingDisplayRootClient(ipcBinder)
                rootBindingInFlight = false
                return@launch
            }
            withContext(Dispatchers.Main) {
                runCatching {
                    val intent = Intent(context, ZXFloatingAppRootService::class.java)
                    RootService.bind(intent, rootConnection)
                }.onFailure {
                    rootBindingInFlight = false
                }
            }
        }
    }

    fun openFloatingApp(pkg: String) {
        if (pkg.isBlank() || pkg == context.packageName || isHostForegroundPackage?.invoke(pkg) == true) return
        scope.launch(Dispatchers.Main) {
            val existing = sessions.firstOrNull { it.packageName == pkg }
            if (existing != null) {
                if (existing.sizeState == FloatingSizeState.MINIMIZED) {
                    restoreSessionFromIcon(existing, targetSize = FloatingSizeState.NORMAL)
                } else {
                    if (existing.sizeState == FloatingSizeState.MINI) {
                        applySizePreset(existing, FloatingSizeState.NORMAL)
                    }
                    bringSessionToFront(existing)
                }
                return@launch
            }

            enforceWindowCapacityBeforeAdding()

            val prefersLandscape = appNeedsLandscape(pkg)
            val lockPortrait = !prefersLandscape && appDeclaresPortrait(pkg)
            val (normW, normH) = computeDimensionsForState(FloatingSizeState.NORMAL, landscape = prefersLandscape)
            val dm = context.resources.displayMetrics
            val openWindowsCount = sessions.count { it.sizeState != FloatingSizeState.MINIMIZED }
            val cascadeOffset = (openWindowsCount * (26 * dm.density)).roundToInt()
            val startX = (((dm.widthPixels - normW) / 2) + cascadeOffset)
                .coerceIn(12, (dm.widthPixels - normW - 12).coerceAtLeast(12))
            val startY = (((dm.heightPixels - normH) / 2) + cascadeOffset)
                .coerceIn(12, (dm.heightPixels - normH - 12).coerceAtLeast(12))

            val session = ZXFloatingAppSession(
                sessionId = nextSessionId++,
                packageName = pkg,
                iconBitmap = resolveAppIcon(pkg),
                initialSizeState = FloatingSizeState.NORMAL,
                initialX = startX,
                initialY = startY,
                initialWidthPx = normW,
                initialHeightPx = normH
            ).apply {
                this.prefersLandscape = prefersLandscape
                this.lockPortrait = lockPortrait
                this.virtualWidth = if (prefersLandscape) VIRTUAL_LANDSCAPE_WIDTH else VIRTUAL_PORTRAIT_WIDTH
                this.virtualHeight = if (prefersLandscape) VIRTUAL_LANDSCAPE_HEIGHT else VIRTUAL_PORTRAIT_HEIGHT
            }
            sessions.add(session)
            attachSessionWindow(session)
            syncMinimizedStackWindow()
        }
    }

    private fun enforceWindowCapacityBeforeAdding() {
        val activeWindows = sessions
            .filter { it.sizeState != FloatingSizeState.MINIMIZED }
            .sortedBy { it.lastActiveTimestampMs }

        if (activeWindows.size >= MAX_FLOATING_WINDOWS) {
            val oldestWindow = activeWindows.first()
            minimizeSessionToIcon(oldestWindow)
        }
    }

    fun minimizeSessionToIcon(session: ZXFloatingAppSession) {
        val currentMinimized = sessions
            .filter { it.sizeState == FloatingSizeState.MINIMIZED && it.sessionId != session.sessionId }
            .sortedBy { it.lastActiveTimestampMs }

        // Enforce max 2 minimized icons at once
        if (currentMinimized.size >= MAX_MINIMIZED_ICONS) {
            val oldestMin = currentMinimized.first()
            closeSession(oldestMin)
        }

        // First minimized icon determines initial stack side; second icon automatically follows it
        if (currentMinimized.isEmpty()) {
            val dm = context.resources.displayMetrics
            val windowCenterX = session.windowX + (session.widthPx / 2)
            stackSide = if (windowCenterX < dm.widthPixels / 2) "left" else "right"
            stackY = session.windowY.coerceIn(
                (48 * dm.density).roundToInt(),
                (dm.heightPixels - (96 * dm.density).roundToInt()).coerceAtLeast((48 * dm.density).roundToInt())
            )
        }

        isStackExpanded = false
        rootClient?.hideIme(session.virtualDisplayId)
        val wasVisible = session.sizeState != FloatingSizeState.MINIMIZED
        session.isAnimatedVisible = false
        val commitMinimize = {
            if (!session.isClosing && sessions.contains(session)) {
                session.sizeState = FloatingSizeState.MINIMIZED
                session.lastActiveTimestampMs = System.currentTimeMillis()
                updateSessionWindowLayout(session)
                syncMinimizedStackWindow()
            }
        }
        if (wasVisible) {
            scope.launch(Dispatchers.Main) {
                delay(145L)
                commitMinimize()
            }
        } else {
            commitMinimize()
        }
    }

    fun restoreSessionFromIcon(
        session: ZXFloatingAppSession,
        targetSize: FloatingSizeState = FloatingSizeState.SMALL
    ) {
        val otherActiveWindows = sessions
            .filter { it.sizeState != FloatingSizeState.MINIMIZED && it.sessionId != session.sessionId }
            .sortedBy { it.lastActiveTimestampMs }

        // Maintain max 2 floating windows by swapping oldest open window into the icon stack
        if (otherActiveWindows.size >= MAX_FLOATING_WINDOWS) {
            val oldestOpen = otherActiveWindows.first()
            rootClient?.hideIme(oldestOpen.virtualDisplayId)
            oldestOpen.sizeState = FloatingSizeState.MINIMIZED
            oldestOpen.lastActiveTimestampMs = System.currentTimeMillis()
            updateSessionWindowLayout(oldestOpen)
        }

        isStackExpanded = false
        val dm = context.resources.displayMetrics
        val (targetW, targetH) = if (session.isFreeform && session.widthPx > 100 && session.heightPx > 100) {
            Pair(
                session.widthPx.coerceIn(140, (dm.widthPixels - 12).coerceAtLeast(140)),
                session.heightPx.coerceIn(140, (dm.heightPixels - 12).coerceAtLeast(140))
            )
        } else {
            computeDimensionsForState(targetSize, landscape = session.prefersLandscape)
        }
        session.sizeState = targetSize
        session.isAnimatedVisible = true
        session.widthPx = targetW
        session.heightPx = targetH
        session.windowX = session.windowX.coerceIn(8, (dm.widthPixels - targetW - 8).coerceAtLeast(8))
        session.windowY = session.windowY.coerceIn(8, (dm.heightPixels - targetH - 8).coerceAtLeast(8))
        session.lastActiveTimestampMs = System.currentTimeMillis()

        updateSessionWindowLayout(session)
        bringSessionToFront(session)
        val displayId = session.virtualDisplayId
        if (displayId > 0 && !session.hasLaunchedApp) {
            session.hasLaunchedApp = true
            rootClient?.launchAppOnDisplay(session.packageName, displayId, !session.lockPortrait)
        }
        syncMinimizedStackWindow()
    }

    fun expandSessionToFullscreen(session: ZXFloatingAppSession) {
        val pkg = session.packageName
        closeSession(session)
        scope.launch(Dispatchers.Main) {
            delay(80)
            runCatching {
                val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
                if (launchIntent != null) {
                    val opts = ActivityOptions.makeBasic().apply {
                        launchDisplayId = 0
                    }
                    context.startActivity(launchIntent, opts.toBundle())
                }
            }
        }
    }

    fun closeSession(session: ZXFloatingAppSession) {
        if (session.isClosing) return
        session.isClosing = true
        val wasVisible = session.sizeState != FloatingSizeState.MINIMIZED && session.hostView != null
        session.isAnimatedVisible = false
        orientationWatchJobs.remove(session.sessionId)?.cancel()
        rootClient?.hideIme(session.virtualDisplayId)

        val finishClose = {
            sessions.remove(session)
            releaseSessionDisplay(session)
            session.hostView?.let { view ->
                runCatching { windowManager.removeView(view) }
            }
            session.hostView = null
            session.layoutParams = null
            if (sessions.count { it.sizeState == FloatingSizeState.MINIMIZED } <= 1) {
                isStackExpanded = false
            }
            syncMinimizedStackWindow()
        }

        if (wasVisible) {
            scope.launch(Dispatchers.Main) {
                delay(145L)
                finishClose()
            }
        } else {
            finishClose()
        }
    }

    fun destroyAllSessions() {
        overlaysHidden = false
        snapAnimator?.cancel()
        orientationWatchJobs.values.forEach { it.cancel() }
        orientationWatchJobs.clear()
        val copy = sessions.toList()
        sessions.clear()
        copy.forEach { session ->
            releaseSessionDisplay(session)
            session.hostView?.let { view ->
                runCatching { windowManager.removeView(view) }
            }
            session.hostView = null
            session.layoutParams = null
        }
        minimizedStackHostView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        minimizedStackHostView = null
        minimizedStackParams = null
        // Release the root service binding so the root process (zx.azenith:root:0)
        // does not linger in the background after the overlay service is torn down.
        unbindRootService()
    }

    /// Unbind and stop ZXFloatingAppRootService so the root process (zx.azenith:root:0) terminates.
    fun unbindRootService() {
        rootBindingInFlight = false
        rootClient = null
        scope.launch(Dispatchers.IO) {
            AZenithIpcClient.stopFloatingDisplay()
        }
        runCatching {
            RootService.unbind(rootConnection)
        }
        runCatching {
            val intent = Intent(context, ZXFloatingAppRootService::class.java)
            RootService.stop(intent)
        }
    }

    fun onConfigurationChanged() {
        val dm = context.resources.displayMetrics
        sessions.forEach { session ->
            if (session.sizeState != FloatingSizeState.MINIMIZED) {
                val (w, h) = computeDimensionsForState(session.sizeState)
                session.widthPx = w
                session.heightPx = h
                session.windowX = session.windowX.coerceIn(8, (dm.widthPixels - w - 8).coerceAtLeast(8))
                session.windowY = session.windowY.coerceIn(8, (dm.heightPixels - h - 8).coerceAtLeast(8))
                updateSessionWindowLayout(session)
            }
        }
        snapMinimizedStackToEdge(animate = false)
    }

    fun computeDimensionsForState(
        state: FloatingSizeState,
        landscape: Boolean = false
    ): Pair<Int, Int> {
        val dm = context.resources.displayMetrics
        val density = dm.density
        val screenW = dm.widthPixels
        val screenH = dm.heightPixels
        val isLandscapeScreen = screenW > screenH

        val availW = (screenW - (24 * density)).coerceAtLeast(200 * density)
        val availH = (screenH - (24 * density)).coerceAtLeast(200 * density)

        val isMini = state == FloatingSizeState.MINI
        val borderPx = if (isMini) (4f * density).roundToInt() else (16f * density).roundToInt()
        val bottomGutterPx = if (isMini) 0 else (10f * density).roundToInt()
        val topBarPx = when {
            isMini -> 0
            landscape -> (28f * density).roundToInt()
            else -> (22f * density).roundToInt()
        }

        if (state == FloatingSizeState.MINIMIZED) return Pair(1, 1)

        if (landscape) {
            val widthFraction = when (state) {
                FloatingSizeState.MINI -> if (isLandscapeScreen) 0.34f else 0.48f
                FloatingSizeState.SMALL -> if (isLandscapeScreen) 0.48f else 0.68f
                FloatingSizeState.NORMAL -> if (isLandscapeScreen) 0.64f else 0.84f
                FloatingSizeState.LARGE -> if (isLandscapeScreen) 0.82f else 0.94f
                FloatingSizeState.MINIMIZED -> 0f
            }
            val maxContentH = (availH - bottomGutterPx - topBarPx).coerceAtLeast(100 * density)
            var contentW = (availW * widthFraction).coerceIn(160 * density, availW - borderPx)
            var contentH = contentW / LANDSCAPE_ASPECT_RATIO
            if (contentH > maxContentH) {
                contentH = maxContentH
                contentW = (contentH * LANDSCAPE_ASPECT_RATIO).coerceAtMost(availW - borderPx)
            }
            return Pair(contentW.roundToInt() + borderPx, contentH.roundToInt() + bottomGutterPx + topBarPx)
        }

        val contentH = when (state) {
            FloatingSizeState.MINI -> {
                if (isLandscapeScreen) {
                    (availH * 0.34f).coerceIn(130 * density, 200 * density)
                } else {
                    ((availW * 0.34f) / PORTRAIT_ASPECT_RATIO).coerceIn(130 * density, 200 * density)
                }
            }
            FloatingSizeState.SMALL -> {
                if (isLandscapeScreen) {
                    (availH * 0.48f).coerceIn(190 * density, 310 * density)
                } else {
                    ((availW * 0.48f) / PORTRAIT_ASPECT_RATIO).coerceIn(190 * density, 310 * density)
                }
            }
            FloatingSizeState.NORMAL -> {
                if (isLandscapeScreen) {
                    (availH * 0.64f).coerceIn(260 * density, 410 * density)
                } else {
                    ((availW * 0.64f) / PORTRAIT_ASPECT_RATIO).coerceIn(260 * density, 410 * density)
                }
            }
            FloatingSizeState.LARGE -> {
                if (isLandscapeScreen) {
                    (availH * 0.78f).coerceIn(310 * density, 490 * density)
                } else {
                    ((availW * 0.78f) / PORTRAIT_ASPECT_RATIO).coerceIn(310 * density, 490 * density)
                }
            }
            FloatingSizeState.MINIMIZED -> return Pair(1, 1)
        }

        val contentW = (contentH * PORTRAIT_ASPECT_RATIO).roundToInt()
        val totalW = contentW + borderPx
        val totalH = contentH.roundToInt() + bottomGutterPx + topBarPx

        return Pair(totalW, totalH)
    }

    fun applySizePreset(session: ZXFloatingAppSession, targetState: FloatingSizeState) {
        if (targetState == FloatingSizeState.MINIMIZED) {
            minimizeSessionToIcon(session)
            return
        }
        val dm = context.resources.displayMetrics
        val (newW, newH) = computeDimensionsForState(targetState, landscape = session.prefersLandscape)
        val centerX = session.windowX + session.widthPx / 2
        session.sizeState = targetState
        session.widthPx = newW
        session.heightPx = newH
        session.windowX = (centerX - newW / 2).coerceIn(6, (dm.widthPixels - newW - 6).coerceAtLeast(6))
        session.windowY = session.windowY.coerceIn(6, (dm.heightPixels - newH - 6).coerceAtLeast(6))
        updateSessionWindowLayout(session)
    }

    fun bringSessionToFront(session: ZXFloatingAppSession) {
        session.lastActiveTimestampMs = System.currentTimeMillis()
        // Avoid redundant list mutation & WindowManager relayout when already front-most
        // (doing so on every ACTION_DOWN causes Compose recomposition and scroll stalls).
        if (sessions.lastOrNull() === session) return
        if (sessions.contains(session)) {
            sessions.remove(session)
            sessions.add(session)
        }
        val host = session.hostView ?: return
        val lp = session.layoutParams ?: return
        runCatching {
            windowManager.updateViewLayout(host, lp)
        }
    }

    private fun startOrientationWatch(session: ZXFloatingAppSession) {
        orientationWatchJobs.remove(session.sessionId)?.cancel()
        orientationWatchJobs[session.sessionId] = scope.launch(Dispatchers.IO) {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return@launch
            var pendingSince = 0L
            while (isActive && !session.isClosing) {
                delay(ORIENTATION_POLL_MS)
                val rotation = runCatching { dm.getDisplay(session.virtualDisplayId)?.rotation }
                    .getOrNull() ?: continue
                val sideways = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
                // A display sitting at ROTATION_0 is already happy, whichever way it is shaped;
                // only a *sideways* display is an app asking to be turned.
                val displayIsLandscape = session.virtualWidth > session.virtualHeight
                val wants = when {
                    !sideways -> null
                    displayIsLandscape -> false
                    else -> true
                }
                if (wants == null || wants == session.prefersLandscape) {
                    pendingSince = 0L
                    continue
                }
                val now = System.currentTimeMillis()
                if (pendingSince == 0L) pendingSince = now
                if (now - pendingSince < ORIENTATION_DEBOUNCE_MS) continue
                pendingSince = 0L
                withContext(Dispatchers.Main) { applyObservedOrientation(session, wants) }
            }
        }
    }

    /** Follow an orientation the app asked for on its own, by resizing display and window. */
    private fun applyObservedOrientation(session: ZXFloatingAppSession, landscape: Boolean) {
        if (session.prefersLandscape == landscape) return
        session.prefersLandscape = landscape
        val virtW: Int
        val virtH: Int
        if (landscape) {
            virtW = VIRTUAL_LANDSCAPE_WIDTH
            virtH = VIRTUAL_LANDSCAPE_HEIGHT
        } else {
            virtW = VIRTUAL_PORTRAIT_WIDTH
            virtH = VIRTUAL_PORTRAIT_HEIGHT
        }
        session.virtualWidth = virtW
        session.virtualHeight = virtH

        val dm = context.resources.displayMetrics
        val density = dm.density
        val borderPx = (4f * density).roundToInt()
        val topBarPx = (34f * density).roundToInt()
        val contentH = (session.heightPx - borderPx - topBarPx).coerceAtLeast((72 * density).roundToInt())
        val targetW = (((contentH + topBarPx + borderPx) * virtW.toFloat() / virtH).roundToInt())
            .coerceIn((120 * density).roundToInt(), dm.widthPixels - 8)
        session.widthPx = targetW
        session.windowX = session.windowX.coerceIn(8, (dm.widthPixels - targetW - 8).coerceAtLeast(8))

        if (session.isFreeform) {
            // freeform derives the display size from the window, so moving the window is enough
            commitFreeformDimensions(session)
        } else {
            rootClient?.resizeVirtualDisplay(session.virtualDisplayId, virtW, virtH, VIRTUAL_PORTRAIT_DPI)
            session.renderTextureView?.surfaceTexture?.setDefaultBufferSize(virtW, virtH)
            updateSessionWindowLayout(session)
        }
    }

    private fun WindowManager.LayoutParams.disableWindowMoveAnimation() {
        windowAnimations = 0
        runCatching {
            val field = WindowManager.LayoutParams::class.java.getField("privateFlags")
            val current = field.getInt(this)
            field.setInt(this, current or 0x00000040) // PRIVATE_FLAG_NO_MOVE_ANIMATION
        }
    }

    private fun attachSessionWindow(session: ZXFloatingAppSession) {
        val lp = WindowManager.LayoutParams(
            session.widthPx,
            session.heightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = session.windowX
            y = session.windowY
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
            disableWindowMoveAnimation()
        }

        val composeView = ComposeView(context).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(viewModelStoreOwner)
            setViewTreeSavedStateRegistryOwner(savedStateRegistryOwner)
            setContent {
                AZenithTheme {
                    FloatingAppWindowContent(
                        session = session,
                        manager = this@ZXFloatingAppManager
                    )
                }
            }
        }

        val container = object : FrameLayout(context) {
            private var gestureMode = GESTURE_NONE
            private var downRawX = 0f
            private var downRawY = 0f
            private var startWinX = 0
            private var startWinY = 0
            private var startWinW = 0
            private var startWinH = 0
            private val density = resources.displayMetrics.density
            private val touchSlopPx = 8f * density

            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                if (session.sizeState == FloatingSizeState.MINIMIZED) {
                    return false
                }
                val isPortraitOverlayBar = !session.prefersLandscape
                val topBarHeightPx = 28f * density
                val topPillHitHeightPx = 26f * density
                val outerCornerThickPx = 14f * density
                val outerCornerSpanPx = 36f * density
                val miniCornerZonePx = 24f * density

                when (ev.actionMasked) {
                    MotionEvent.ACTION_OUTSIDE -> {
                        // With DISPLAY_IME_POLICY_FALLBACK_DISPLAY the full keyboard sits on the
                        // main display (bottom ~44% of screen). Ignore taps inside that band and on
                        // screen gesture edges so typing or swipe-back never triggers a duplicate hide.
                        val metrics = context.resources.displayMetrics
                        val screenW = metrics.widthPixels
                        val screenH = metrics.heightPixels
                        val edgePx = 32f * metrics.density
                        val inGestureEdge = ev.rawX < edgePx || ev.rawX > (screenW - edgePx)
                        if (!inGestureEdge && ev.rawY < screenH * 0.56f) {
                            rootClient?.hideIme(session.virtualDisplayId)
                        }
                        return false
                    }
                    MotionEvent.ACTION_DOWN -> {
                        session.lastActiveTimestampMs = System.currentTimeMillis()
                        bringSessionToFront(session)
                        downRawX = ev.rawX
                        downRawY = ev.rawY
                        startWinX = session.windowX
                        startWinY = session.windowY
                        startWinW = session.widthPx
                        startWinH = session.heightPx

                        val lx = ev.x
                        val ly = ev.y
                        val w = width.toFloat().coerceAtLeast(1f)
                        val h = height.toFloat().coerceAtLeast(1f)

                        val inBottomLeftHandle = if (session.sizeState == FloatingSizeState.MINI) {
                            ly >= h - miniCornerZonePx && lx <= miniCornerZonePx
                        } else {
                            (ly >= h - outerCornerThickPx && lx <= outerCornerSpanPx) ||
                                (lx <= outerCornerThickPx && ly >= h - outerCornerSpanPx)
                        }
                        val inBottomRightHandle = if (session.sizeState == FloatingSizeState.MINI) {
                            ly >= h - miniCornerZonePx && lx >= w - miniCornerZonePx
                        } else {
                            (ly >= h - outerCornerThickPx && lx >= w - outerCornerSpanPx) ||
                                (lx >= w - outerCornerThickPx && ly >= h - outerCornerSpanPx)
                        }
                        val inTopDragHandle = if (isPortraitOverlayBar) {
                            ly <= topPillHitHeightPx
                        } else {
                            ly <= topBarHeightPx
                        }

                        if (inBottomLeftHandle) {
                            gestureMode = GESTURE_RESIZE_LEFT
                            session.isResizing = true
                            return true
                        } else if (inBottomRightHandle) {
                            gestureMode = GESTURE_RESIZE_RIGHT
                            session.isResizing = true
                            return true
                        } else if (session.sizeState == FloatingSizeState.MINI) {
                            // MINI mode contents are non-tappable; dragging anywhere moves the square box
                            gestureMode = GESTURE_MINI_MOVE
                            return true
                        } else if (inTopDragHandle) {
                            gestureMode = GESTURE_TOPBAR_PENDING
                            super.dispatchTouchEvent(ev)
                            return true
                        } else {
                            gestureMode = GESTURE_NONE
                            return super.dispatchTouchEvent(ev)
                        }
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val dx = ev.rawX - downRawX
                        val dy = ev.rawY - downRawY

                        when (gestureMode) {
                            GESTURE_RESIZE_LEFT -> {
                                resizeSessionAbsolute(
                                    session = session,
                                    startX = startWinX,
                                    startY = startWinY,
                                    startW = startWinW,
                                    startH = startWinH,
                                    dxPx = dx,
                                    dyPx = dy,
                                    fromLeftCorner = true
                                )
                                return true
                            }
                            GESTURE_RESIZE_RIGHT -> {
                                resizeSessionAbsolute(
                                    session = session,
                                    startX = startWinX,
                                    startY = startWinY,
                                    startW = startWinW,
                                    startH = startWinH,
                                    dxPx = dx,
                                    dyPx = dy,
                                    fromLeftCorner = false
                                )
                                return true
                            }
                            GESTURE_MINI_MOVE -> {
                                if (!session.isDragging && hypot(dx, dy) > touchSlopPx) {
                                    session.isDragging = true
                                }
                                if (session.isDragging) {
                                    moveSessionAbsolute(
                                        session = session,
                                        targetX = startWinX + dx.roundToInt(),
                                        targetY = startWinY + dy.roundToInt()
                                    )
                                }
                                return true
                            }
                            GESTURE_TOPBAR_PENDING -> {
                                if (hypot(dx, dy) > touchSlopPx) {
                                    val cancelEv = MotionEvent.obtain(ev).apply {
                                        action = MotionEvent.ACTION_CANCEL
                                    }
                                    super.dispatchTouchEvent(cancelEv)
                                    gestureMode = GESTURE_TOPBAR_DRAG
                                    session.isDragging = true
                                    moveSessionAbsolute(
                                        session = session,
                                        targetX = startWinX + dx.roundToInt(),
                                        targetY = startWinY + dy.roundToInt()
                                    )
                                } else {
                                    super.dispatchTouchEvent(ev)
                                }
                                return true
                            }
                            GESTURE_TOPBAR_DRAG -> {
                                moveSessionAbsolute(
                                    session = session,
                                    targetX = startWinX + dx.roundToInt(),
                                    targetY = startWinY + dy.roundToInt()
                                )
                                return true
                            }
                        }
                    }

                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        when (gestureMode) {
                            GESTURE_RESIZE_LEFT, GESTURE_RESIZE_RIGHT -> {
                                session.isResizing = false
                                gestureMode = GESTURE_NONE
                                if (ev.action == MotionEvent.ACTION_CANCEL) {
                                    session.isPendingMinimizeToIcon = false
                                }
                                settleSessionResize(session)
                                return true
                            }
                            GESTURE_MINI_MOVE -> {
                                session.isDragging = false
                                gestureMode = GESTURE_NONE
                                return true
                            }
                            GESTURE_TOPBAR_DRAG -> {
                                session.isDragging = false
                                gestureMode = GESTURE_NONE
                                return true
                            }
                            GESTURE_TOPBAR_PENDING -> {
                                gestureMode = GESTURE_NONE
                                super.dispatchTouchEvent(ev)
                                return true
                            }
                        }
                    }
                }
                return super.dispatchTouchEvent(ev)
            }
        }.apply {
            elevation = 0f
            outlineProvider = null
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(viewModelStoreOwner)
            setViewTreeSavedStateRegistryOwner(savedStateRegistryOwner)
            addView(
                composeView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }

        session.hostView = container
        session.layoutParams = lp
        runCatching {
            windowManager.addView(container, lp)
        }
    }

    fun updateSessionWindowLayout(session: ZXFloatingAppSession) {
        val host = session.hostView ?: return
        val lp = session.layoutParams ?: return
        if (session.sizeState == FloatingSizeState.MINIMIZED) {
            // Keep 1x1 invisible surface alive so TextureView & VirtualDisplay are never destroyed while minimized
            lp.width = 1
            lp.height = 1
            lp.x = -10
            lp.y = -10
            lp.alpha = 0f
            lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        } else {
            lp.width = session.widthPx
            lp.height = session.heightPx
            lp.x = session.windowX
            lp.y = session.windowY
            lp.alpha = 1f
            lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
            lp.disableWindowMoveAnimation()
        }
        runCatching {
            windowManager.updateViewLayout(host, lp)
        }
    }

    fun moveSessionAbsolute(session: ZXFloatingAppSession, targetX: Int, targetY: Int) {
        val dm = context.resources.displayMetrics
        val maxX = (dm.widthPixels - session.widthPx - 6).coerceAtLeast(6)
        val maxY = (dm.heightPixels - session.heightPx - 6).coerceAtLeast(6)
        val clampedX = targetX.coerceIn(6, maxX)
        val clampedY = targetY.coerceIn(6, maxY)
        if (clampedX != session.windowX || clampedY != session.windowY) {
            session.windowX = clampedX
            session.windowY = clampedY
            updateSessionWindowLayout(session)
        }
    }

    fun resizeSessionAbsolute(
        session: ZXFloatingAppSession,
        startX: Int,
        startY: Int,
        startW: Int,
        startH: Int,
        dxPx: Float,
        dyPx: Float,
        fromLeftCorner: Boolean
    ) {
        val dm = context.resources.displayMetrics
        val density = dm.density
        val signedDx = if (fromLeftCorner) -dxPx else dxPx

        if (session.isFreeform) {
            val rawTargetW = startW + signedDx
            val rawTargetH = startH + dyPx
            val iconThresholdPx = (115 * density).roundToInt()
            val isShrunkToIcon = rawTargetW < iconThresholdPx || rawTargetH < iconThresholdPx
            val minW = (if (isShrunkToIcon) 96 * density else 140 * density).roundToInt()
            val minH = (if (isShrunkToIcon) 96 * density else 140 * density).roundToInt()
            val maxW = (dm.widthPixels - 12).coerceAtLeast(minW)
            val maxH = (dm.heightPixels - 12).coerceAtLeast(minH)

            val targetW = rawTargetW.roundToInt().coerceIn(minW, maxW)
            val targetH = rawTargetH.roundToInt().coerceIn(minH, maxH)
            session.isPendingMinimizeToIcon = isShrunkToIcon

            val currentModeKey = if (isShrunkToIcon) "ICON" else "FREEFORM"
            if (session.lastResizeModeKey != currentModeKey) {
                session.lastResizeModeKey = currentModeKey
                session.hostView?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            session.resizeModeHint = if (isShrunkToIcon) {
                "Release to minimize"
            } else {
                "Freeform (${(targetW / density).roundToInt()}×${(targetH / density).roundToInt()})"
            }

            session.widthPx = targetW
            session.heightPx = targetH
            session.windowX = if (fromLeftCorner) {
                (startX + (startW - targetW)).coerceIn(6, (dm.widthPixels - targetW - 6).coerceAtLeast(6))
            } else {
                startX.coerceIn(6, (dm.widthPixels - targetW - 6).coerceAtLeast(6))
            }
            session.windowY = startY.coerceIn(6, (dm.heightPixels - targetH - 6).coerceAtLeast(6))
            updateSessionWindowLayout(session)
            return
        }

        val landscape = session.prefersLandscape
        val (_, miniH) = computeDimensionsForState(FloatingSizeState.MINI, landscape = landscape)
        val (_, smallH) = computeDimensionsForState(FloatingSizeState.SMALL, landscape = landscape)
        val (_, normalH) = computeDimensionsForState(FloatingSizeState.NORMAL, landscape = landscape)
        val (_, largeH) = computeDimensionsForState(FloatingSizeState.LARGE, landscape = landscape)

        val deltaH = (signedDx * 0.45f + dyPx * 0.85f).roundToInt()
        val rawTargetH = startH + deltaH
        val minAllowableH = (miniH * 0.70f).roundToInt()
        val maxAllowableH = (largeH * 1.15f).roundToInt()
        val targetH = rawTargetH.coerceIn(minAllowableH, maxAllowableH)

        // Shrinking past 86% of mini height visually indicates intent to minimize to icon.
        // It does NOT minimize immediately: it displays the icon preview.
        // If user enlarges it again, isPendingMinimizeToIcon cancels!
        val iconThresholdH = (miniH * 0.86f).roundToInt()
        val isShrunkToIcon = targetH < iconThresholdH
        session.isPendingMinimizeToIcon = isShrunkToIcon

        // Smooth continuous scaling during drag; no preset snapping on release.
        val effectiveH = targetH
        val targetTier = if (isShrunkToIcon) FloatingSizeState.MINI else FloatingSizeState.NORMAL

        // Haptic tick only when crossing the minimize-to-icon threshold
        val currentModeKey = if (isShrunkToIcon) "ICON" else "RESIZE"
        if (session.lastResizeModeKey != currentModeKey) {
            session.lastResizeModeKey = currentModeKey
            session.hostView?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        session.resizeModeHint = if (isShrunkToIcon) "Release to minimize" else null

        val isMini = targetTier == FloatingSizeState.MINI
        val borderPx = if (isMini) (4f * density).roundToInt() else (16f * density).roundToInt()
        val bottomGutterPx = if (isMini) 0 else (10f * density).roundToInt()
        val topBarPx = when {
            isMini || isShrunkToIcon -> 0
            landscape -> (28f * density).roundToInt()
            else -> (22f * density).roundToInt()
        }
        val contentH = (effectiveH - bottomGutterPx - topBarPx).coerceAtLeast((72 * density).roundToInt())
        val aspect = if (landscape) LANDSCAPE_ASPECT_RATIO else PORTRAIT_ASPECT_RATIO
        val maxTargetW = (dm.widthPixels - 12).coerceAtLeast((120 * density).roundToInt())
        val targetW = ((contentH * aspect).roundToInt() + borderPx).coerceAtMost(maxTargetW)

        session.widthPx = targetW
        session.heightPx = effectiveH

        session.windowX = if (fromLeftCorner) {
            (startX + (startW - targetW)).coerceIn(6, (dm.widthPixels - targetW - 6).coerceAtLeast(6))
        } else {
            startX.coerceIn(6, (dm.widthPixels - targetW - 6).coerceAtLeast(6))
        }
        session.windowY = startY.coerceIn(6, (dm.heightPixels - effectiveH - 6).coerceAtLeast(6))
        session.sizeState = targetTier
        updateSessionWindowLayout(session)
    }

    private var lastModeToast: Toast? = null

    private fun showModeToast(message: String) {
        Handler(Looper.getMainLooper()).post {
            lastModeToast?.cancel()
            val t = Toast.makeText(context, message, Toast.LENGTH_SHORT)
            lastModeToast = t
            t.show()
        }
    }

    fun settleSessionResize(session: ZXFloatingAppSession) {
        val willMinimize = session.isPendingMinimizeToIcon
        session.isPendingMinimizeToIcon = false
        session.resizeModeHint = null
        session.lastResizeModeKey = null

        val hapticConstant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        session.hostView?.performHapticFeedback(hapticConstant)

        if (willMinimize) {
            showModeToast("Minimized to icon")
            minimizeSessionToIcon(session)
        } else if (session.isFreeform) {
            commitFreeformDimensions(session)
        } else {
            // Keep the exact user-resized dimensions without snapping to small/standard/expanded presets
            session.sizeState = FloatingSizeState.NORMAL
            updateSessionWindowLayout(session)
        }
    }

    private fun commitFreeformDimensions(session: ZXFloatingAppSession) {
        val density = context.resources.displayMetrics.density
        val borderPx = (4f * density).roundToInt()
        val topBarPx = (34f * density).roundToInt()
        val contentW = (session.widthPx - borderPx).coerceAtLeast((72 * density).roundToInt())
        val contentH = (session.heightPx - borderPx - topBarPx).coerceAtLeast((72 * density).roundToInt())

        val ratio = (contentW.toFloat() / contentH.toFloat()).coerceIn(0.35f, 2.6f)
        val base = VIRTUAL_PORTRAIT_WIDTH
        val rawVirtW: Int
        val rawVirtH: Int
        if (ratio <= 1f) {
            rawVirtW = base
            rawVirtH = (base / ratio).roundToInt().coerceIn(base, 2048)
        } else {
            rawVirtH = base
            rawVirtW = (base * ratio).roundToInt().coerceIn(base, 2048)
        }
        // Align to 8px multiples for GPU/SurfaceFlinger compatibility
        val virtW = (rawVirtW / 8) * 8
        val virtH = (rawVirtH / 8) * 8
        val dynamicDpi = (density * 160f * (virtW.toFloat() / contentW.toFloat()))
            .roundToInt()
            .coerceIn(220, 420)
        session.virtualWidth = virtW
        session.virtualHeight = virtH

        val client = rootClient
        if (client != null && client.isBinderAlive) {
            client.enforcePortrait(session.virtualDisplayId, locked = false)
            client.resizeVirtualDisplay(session.virtualDisplayId, virtW, virtH, dynamicDpi)
        }
        session.renderTextureView?.surfaceTexture?.setDefaultBufferSize(virtW, virtH)
        updateSessionWindowLayout(session)
    }

    fun toggleFreeformMode(session: ZXFloatingAppSession) {
        val nextFreeform = !session.isFreeform
        session.isFreeform = nextFreeform
        val density = context.resources.displayMetrics.density

        if (nextFreeform) {
            showModeToast("Freeform enabled")
            commitFreeformDimensions(session)
        } else {
            val landscape = session.prefersLandscape
            showModeToast(if (landscape) "Landscape locked" else "Portrait locked")
            val dm = context.resources.displayMetrics
            val borderPx = (4f * density).roundToInt()
            val topBarPx = (34f * density).roundToInt()
            val contentH = (session.heightPx - borderPx - topBarPx).coerceAtLeast((72 * density).roundToInt())
            val virtW: Int
            val virtH: Int
            val targetW: Int
            if (landscape) {
                virtW = VIRTUAL_LANDSCAPE_WIDTH
                virtH = VIRTUAL_LANDSCAPE_HEIGHT
                targetW = (((contentH + topBarPx + borderPx) *
                    VIRTUAL_LANDSCAPE_WIDTH.toFloat() / VIRTUAL_LANDSCAPE_HEIGHT).roundToInt())
                    .coerceIn((120 * density).roundToInt(), dm.widthPixels - 8)
            } else {
                virtW = VIRTUAL_PORTRAIT_WIDTH
                virtH = VIRTUAL_PORTRAIT_HEIGHT
                val contentW = (contentH * PORTRAIT_ASPECT_RATIO).roundToInt()
                targetW = contentW + borderPx
            }
            session.widthPx = targetW
            session.virtualWidth = virtW
            session.virtualHeight = virtH

            val client = rootClient
            if (client != null && client.isBinderAlive) {
                client.resizeVirtualDisplay(
                    session.virtualDisplayId,
                    virtW,
                    virtH,
                    VIRTUAL_PORTRAIT_DPI
                )
                client.enforcePortrait(session.virtualDisplayId, locked = session.lockPortrait)
            }
            session.renderTextureView?.surfaceTexture?.setDefaultBufferSize(virtW, virtH)
            updateSessionWindowLayout(session)
        }
    }

    private fun resolveNearestSizeTier(currentHeightPx: Int, landscape: Boolean = false): FloatingSizeState {
        val (_, miniH) = computeDimensionsForState(FloatingSizeState.MINI, landscape = landscape)
        val (_, smallH) = computeDimensionsForState(FloatingSizeState.SMALL, landscape = landscape)
        val (_, normalH) = computeDimensionsForState(FloatingSizeState.NORMAL, landscape = landscape)
        val (_, largeH) = computeDimensionsForState(FloatingSizeState.LARGE, landscape = landscape)

        val midMiniSmall = (miniH + smallH) / 2
        val midSmallNormal = (smallH + normalH) / 2
        val midNormalLarge = (normalH + largeH) / 2

        return when {
            currentHeightPx < midMiniSmall -> FloatingSizeState.MINI
            currentHeightPx < midSmallNormal -> FloatingSizeState.SMALL
            currentHeightPx < midNormalLarge -> FloatingSizeState.NORMAL
            else -> FloatingSizeState.LARGE
        }
    }

    fun bindSessionSurface(session: ZXFloatingAppSession, surfaceTexture: SurfaceTexture) {
        val landscape = session.prefersLandscape
        val baseW = if (landscape) VIRTUAL_LANDSCAPE_WIDTH else VIRTUAL_PORTRAIT_WIDTH
        val baseH = if (landscape) VIRTUAL_LANDSCAPE_HEIGHT else VIRTUAL_PORTRAIT_HEIGHT
        val virtW = if (session.isFreeform && session.virtualWidth > 0) session.virtualWidth else baseW
        val virtH = if (session.isFreeform && session.virtualHeight > 0) session.virtualHeight else baseH
        session.virtualWidth = virtW
        session.virtualHeight = virtH
        surfaceTexture.setDefaultBufferSize(virtW, virtH)
        val surface = Surface(surfaceTexture)
        session.renderSurface = surface

        scope.launch(Dispatchers.IO) {
            val hasPrivileged = AZenithIpcClient.daemonConnected.value || checkRootGranted()
            if (hasPrivileged && rootClient == null) {
                withContext(Dispatchers.Main) {
                    bindRootServiceIfNeeded()
                }
                var waitTicks = 0
                while (rootClient == null && waitTicks < 45) {
                    delay(100)
                    waitTicks++
                }
            }

            val client = rootClient
            if (session.virtualDisplayId > 0) {
                if (client != null && client.isBinderAlive) {
                    client.setSurface(session.virtualDisplayId, surface)
                } else {
                    session.localVirtualDisplay?.surface = surface
                }
                return@launch
            }

            var createdDisplayId = -1
            if (client != null && client.isBinderAlive) {
                createdDisplayId = client.createVirtualDisplay(
                    name = "AZenithFloat_${session.sessionId}",
                    width = baseW,
                    height = baseH,
                    dpi = VIRTUAL_PORTRAIT_DPI,
                    surface = surface
                )
                if (createdDisplayId > 0) {
                    session.virtualDisplayId = createdDisplayId
                    if (!session.hasLaunchedApp) {
                        session.hasLaunchedApp = true
                        client.launchAppOnDisplay(session.packageName, createdDisplayId, !session.lockPortrait)
                    }
                    if (!session.lockPortrait) startOrientationWatch(session)
                }
            }

            if (createdDisplayId <= 0) {
                withContext(Dispatchers.Main) {
                    runCatching {
                        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
                        // Private virtual display with no OWN_CONTENT_ONLY restrictions
                        val vd = dm.createVirtualDisplay(
                            "AZenithFloat_${session.sessionId}",
                            baseW,
                            baseH,
                            VIRTUAL_PORTRAIT_DPI,
                            surface,
                            0
                        )
                        if (vd != null) {
                            session.localVirtualDisplay = vd
                            val displayId = vd.display.displayId
                            session.virtualDisplayId = displayId
                            if (!session.lockPortrait) startOrientationWatch(session)
                            val launchIntent = context.packageManager
                                .getLaunchIntentForPackage(session.packageName)
                            val component = launchIntent?.component?.flattenToShortString()

                            if (component != null && hasPrivileged && !session.hasLaunchedApp) {
                                session.hasLaunchedApp = true
                                scope.launch(Dispatchers.IO) {
                                    runCatching {
                                        val orientationCmds = if (session.lockPortrait) {
                                            arrayOf(
                                                "cmd window set-ignore-orientation-request -d $displayId true",
                                                "cmd window fixed-to-user-rotation -d $displayId enabled",
                                                "cmd window user-rotation -d $displayId lock 0"
                                            )
                                        } else {
                                            arrayOf(
                                                "cmd window set-ignore-orientation-request -d $displayId false",
                                                "cmd window fixed-to-user-rotation -d $displayId disabled",
                                                "cmd window user-rotation -d $displayId lock 0"
                                            )
                                        }
                                        Shell.cmd(
                                            *orientationCmds,
                                            "cmd activity start-activity --user 0 --display $displayId --windowingMode 1 --activity-reorder-to-front -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10000000 -n $component"
                                        ).exec()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun unbindSessionSurface(session: ZXFloatingAppSession) {
        if (!session.isClosing && sessions.contains(session)) {
            return
        }
        val id = session.virtualDisplayId
        if (id > 0) {
            rootClient?.setSurface(id, null)
            runCatching { session.localVirtualDisplay?.surface = null }
        }
        runCatching { session.renderSurface?.release() }
        session.renderSurface = null
    }

    private fun releaseSessionDisplay(session: ZXFloatingAppSession) {
        val id = session.virtualDisplayId
        session.virtualDisplayId = -1
        if (id > 0) {
            rootClient?.releaseDisplay(id)
        }
        runCatching { session.localVirtualDisplay?.release() }
        session.localVirtualDisplay = null
        runCatching { session.renderSurface?.release() }
        session.renderSurface = null
    }

    fun dispatchTouchToVirtualDisplay(
        session: ZXFloatingAppSession,
        viewWidth: Int,
        viewHeight: Int,
        rawEvent: MotionEvent
    ) {
        if (session.sizeState == FloatingSizeState.MINI ||
            session.sizeState == FloatingSizeState.MINIMIZED
        ) {
            return
        }
        val displayId = session.virtualDisplayId
        val client = rootClient
        if (displayId <= 0 || client == null || !client.isBinderAlive) return

        val bufferW = when {
            session.virtualWidth > 0 -> session.virtualWidth.toFloat()
            session.prefersLandscape -> VIRTUAL_LANDSCAPE_WIDTH.toFloat()
            else -> VIRTUAL_PORTRAIT_WIDTH.toFloat()
        }
        val bufferH = when {
            session.virtualHeight > 0 -> session.virtualHeight.toFloat()
            session.prefersLandscape -> VIRTUAL_LANDSCAPE_HEIGHT.toFloat()
            else -> VIRTUAL_PORTRAIT_HEIGHT.toFloat()
        }

        val safeViewW = viewWidth.coerceAtLeast(1).toFloat()
        val safeViewH = viewHeight.coerceAtLeast(1).toFloat()
        val scaleX = bufferW / safeViewW
        val scaleY = bufferH / safeViewH

        val pointerCount = rawEvent.pointerCount
        val props = Array(pointerCount) { idx ->
            MotionEvent.PointerProperties().also { rawEvent.getPointerProperties(idx, it) }
        }
        val historySize = rawEvent.historySize

        fun mapCoordsAt(histIdx: Int): Array<MotionEvent.PointerCoords> {
            return Array(pointerCount) { idx ->
                MotionEvent.PointerCoords().also { pc ->
                    if (histIdx >= 0) {
                        rawEvent.getHistoricalPointerCoords(idx, histIdx, pc)
                        pc.x = (rawEvent.getHistoricalX(idx, histIdx) * scaleX).coerceIn(0f, bufferW - 1f)
                        pc.y = (rawEvent.getHistoricalY(idx, histIdx) * scaleY).coerceIn(0f, bufferH - 1f)
                    } else {
                        rawEvent.getPointerCoords(idx, pc)
                        pc.x = (rawEvent.getX(idx) * scaleX).coerceIn(0f, bufferW - 1f)
                        pc.y = (rawEvent.getY(idx) * scaleY).coerceIn(0f, bufferH - 1f)
                    }
                }
            }
        }

        val firstTime = if (historySize > 0) rawEvent.getHistoricalEventTime(0) else rawEvent.eventTime
        val firstCoords = if (historySize > 0) mapCoordsAt(0) else mapCoordsAt(-1)

        val mapped = MotionEvent.obtain(
            rawEvent.downTime,
            firstTime,
            rawEvent.action,
            pointerCount,
            props,
            firstCoords,
            rawEvent.metaState,
            rawEvent.buttonState,
            rawEvent.xPrecision,
            rawEvent.yPrecision,
            0,
            0,
            InputDevice.SOURCE_TOUCHSCREEN,
            0
        )
        if (historySize > 0) {
            for (h in 1 until historySize) {
                mapped.addBatch(rawEvent.getHistoricalEventTime(h), mapCoordsAt(h), rawEvent.metaState)
            }
            mapped.addBatch(rawEvent.eventTime, mapCoordsAt(-1), rawEvent.metaState)
        }
        try {
            client.injectMotionEvent(displayId, mapped)
        } finally {
            runCatching { mapped.recycle() }
        }
    }

    private fun closeIfAppExited(session: ZXFloatingAppSession) {
        scope.launch(Dispatchers.IO) {
            repeat(5) {
                delay(350)
                val id = session.virtualDisplayId
                val client = rootClient
                if (session.isClosing || id <= 0 || client == null || !client.isBinderAlive) return@launch
                if (!client.hasTasksOnDisplay(id)) {
                    withContext(Dispatchers.Main) { if (!session.isClosing) closeSession(session) }
                    return@launch
                }
            }
        }
    }

    fun dispatchBackToSession(session: ZXFloatingAppSession) {
        val displayId = session.virtualDisplayId
        if (displayId > 0) {
            closeIfAppExited(session)
            val client = rootClient
            if (client != null && client.isBinderAlive) {
                client.injectBack(displayId)
            } else {
                scope.launch(Dispatchers.IO) {
                    runCatching { Shell.cmd("input -d $displayId keyevent 4").exec() }
                }
            }
        }
    }

    private fun syncMinimizedStackWindow() {
        val hasMinimized = sessions.any { it.sizeState == FloatingSizeState.MINIMIZED }
        if (!hasMinimized) {
            minimizedStackHostView?.visibility = View.GONE
            return
        }

        if (minimizedStackHostView == null) {
            val dm = context.resources.displayMetrics
            val bubbleW = (48 * dm.density).roundToInt()
            val initialX = if (stackSide == "left") 0 else (dm.widthPixels - bubbleW)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = initialX
                y = stackY
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
            }

            val composeView = ComposeView(context).apply {
                setViewTreeLifecycleOwner(lifecycleOwner)
                setViewTreeViewModelStoreOwner(viewModelStoreOwner)
                setViewTreeSavedStateRegistryOwner(savedStateRegistryOwner)
                setContent {
                    AZenithTheme {
                        MinimizedIconStackOverlay(manager = this@ZXFloatingAppManager)
                    }
                }
            }

            val host = object : FrameLayout(context) {
                private var downRawX = 0f
                private var downRawY = 0f
                private var startParamX = 0
                private var startParamY = 0
                private var draggingStack = false
                private val touchSlopPx = 10f * resources.displayMetrics.density

                override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
                    super.onSizeChanged(w, h, oldw, oldh)
                    if (!draggingStack && w > 0 && w != oldw && !isStackExpanded) {
                        post { snapMinimizedStackToEdge(animate = false) }
                    }
                }

                override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                    val p = minimizedStackParams ?: return super.dispatchTouchEvent(ev)
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            snapAnimator?.cancel()
                            downRawX = ev.rawX
                            downRawY = ev.rawY
                            startParamX = p.x
                            startParamY = p.y
                            draggingStack = false
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = ev.rawX - downRawX
                            val dy = ev.rawY - downRawY
                            if (!draggingStack && hypot(dx, dy) > touchSlopPx && !isStackExpanded) {
                                draggingStack = true
                            }
                            if (draggingStack) {
                                val dmMetrics = resources.displayMetrics
                                val maxX = (dmMetrics.widthPixels - width).coerceAtLeast(0)
                                val maxY = (dmMetrics.heightPixels - height).coerceAtLeast(0)
                                p.x = (startParamX + dx.roundToInt()).coerceIn(0, maxX)
                                p.y = (startParamY + dy.roundToInt()).coerceIn(0, maxY)
                                stackY = p.y
                                runCatching { windowManager.updateViewLayout(this, p) }
                                return true
                            }
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            if (draggingStack) {
                                draggingStack = false
                                snapMinimizedStackToEdge(animate = true)
                                return true
                            }
                        }
                    }
                    return super.dispatchTouchEvent(ev)
                }
            }.apply {
                elevation = 0f
                outlineProvider = null
                setViewTreeLifecycleOwner(lifecycleOwner)
                setViewTreeViewModelStoreOwner(viewModelStoreOwner)
                setViewTreeSavedStateRegistryOwner(savedStateRegistryOwner)
                addView(
                    composeView,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT
                    )
                )
            }

            minimizedStackParams = params
            minimizedStackHostView = host
            runCatching { windowManager.addView(host, params) }
        } else {
            minimizedStackHostView?.visibility = View.VISIBLE
        }

        snapMinimizedStackToEdge(animate = false)
    }

    fun snapMinimizedStackToEdge(animate: Boolean) {
        val host = minimizedStackHostView ?: return
        val params = minimizedStackParams ?: return
        val dm = context.resources.displayMetrics

        val minimizedCount = sessions.count { it.sizeState == FloatingSizeState.MINIMIZED }
        if (isStackExpanded && minimizedCount > 1) {
            params.width = WindowManager.LayoutParams.MATCH_PARENT
            params.height = WindowManager.LayoutParams.MATCH_PARENT
            params.x = 0
            params.y = 0
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            runCatching { windowManager.updateViewLayout(host, params) }
            return
        }

        params.width = WindowManager.LayoutParams.WRAP_CONTENT
        params.height = WindowManager.LayoutParams.WRAP_CONTENT
        params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

        val viewW = (32 * dm.density).roundToInt()
        val viewH = (32 * dm.density).roundToInt()

        val centerX = params.x + viewW / 2
        stackSide = if (centerX < dm.widthPixels / 2) "left" else "right"
        val targetX = if (stackSide == "left") {
            0
        } else {
            (dm.widthPixels - viewW).coerceAtLeast(0)
        }
        val targetY = stackY.coerceIn(
            (16 * dm.density).roundToInt(),
            (dm.heightPixels - viewH - (16 * dm.density).roundToInt()).coerceAtLeast((16 * dm.density).roundToInt())
        )
        stackY = targetY
        params.y = targetY

        snapAnimator?.cancel()
        if (animate && abs(params.x - targetX) > 2) {
            val startX = params.x
            snapAnimator = ValueAnimator.ofInt(startX, targetX).apply {
                duration = zx.azenith.ui.util.FixedMotion.fixedAnimDuration(context, 180L)
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    params.x = anim.animatedValue as Int
                    runCatching { windowManager.updateViewLayout(host, params) }
                }
                start()
            }
        } else {
            params.x = targetX
            runCatching { windowManager.updateViewLayout(host, params) }
        }
    }
}

private object FixedFloatingMotionScale : MotionDurationScale {
    override val scaleFactor: Float = 1f
}

@SuppressLint("ClickableViewAccessibility")
@Composable
private fun FloatingAppWindowContent(
    session: ZXFloatingAppSession,
    manager: ZXFloatingAppManager
) {
    val scheme = MaterialTheme.colorScheme
    val isMini = session.sizeState == FloatingSizeState.MINI
    val isPendingIcon = session.isPendingMinimizeToIcon
    var menuExpanded by remember(session.packageName) { mutableStateOf(false) }

    LaunchedEffect(isMini, isPendingIcon, session.isDragging, session.isResizing) {
        if (isMini || isPendingIcon || session.isDragging || session.isResizing) {
            menuExpanded = false
        }
    }

    val cornerRadius by animateDpAsState(
        targetValue = if (isPendingIcon) 26.dp else if (isMini) 18.dp else 22.dp,
        label = "cornerRadius"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isPendingIcon -> scheme.primary
            session.isResizing || session.isDragging -> scheme.primary.copy(alpha = 0.88f)
            else -> scheme.outlineVariant.copy(alpha = 0.35f)
        },
        animationSpec = tween(150),
        label = "floatingBorderColor"
    )
    val borderThickness by animateDpAsState(
        targetValue = when {
            isPendingIcon -> 2.5.dp
            session.isResizing || session.isDragging -> 2.dp
            else -> 1.dp
        },
        label = "floatingBorderThickness"
    )
    val isShown = session.isAnimatedVisible && session.sizeState != FloatingSizeState.MINIMIZED
    val windowProgress = remember { Animatable(0f) }
    LaunchedEffect(isShown) {
        withContext(FixedFloatingMotionScale) {
            if (isShown) {
                windowProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.80f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            } else {
                windowProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = 140,
                        easing = FastOutSlowInEasing
                    )
                )
            }
        }
    }
    val animP = windowProgress.value.coerceIn(0f, 1.04f)
    val resizeArcColor by animateColorAsState(
        targetValue = if (session.isResizing) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.42f),
        animationSpec = tween(150),
        label = "resizeArcColor"
    )
    val resizeArcStroke by animateDpAsState(
        targetValue = if (session.isResizing) 3.2.dp else 2.2.dp,
        animationSpec = tween(150),
        label = "resizeArcStroke"
    )

    val useOverlayPill = !session.prefersLandscape
    val useOuterHandles = !isMini && !isPendingIcon
    val sideGutter = if (useOuterHandles) 8.dp else 0.dp
    val bottomGutter = if (useOuterHandles) 10.dp else 0.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val s = 0.90f + 0.10f * animP
                scaleX = s
                scaleY = s
                alpha = animP.coerceIn(0f, 1f)
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = sideGutter, end = sideGutter, bottom = bottomGutter)
                .clip(RoundedCornerShape(cornerRadius))
                .background(scheme.surfaceContainerLowest)
                .border(borderThickness, borderColor, RoundedCornerShape(cornerRadius))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Portrait: slim consistent top safe strip inside the card so Chrome/other apps never collide with 3-dot icon.
                // Landscape: dedicated top bar outside the app.
                if (!isMini && !isPendingIcon) {
                    if (useOverlayPill) {
                        FloatingOverlayOptionsPill(
                            menuExpanded = menuExpanded,
                            onToggleMenu = { menuExpanded = !menuExpanded }
                        )
                    } else {
                        FloatingWindowTopBar(
                            menuExpanded = menuExpanded,
                            onToggleMenu = { menuExpanded = !menuExpanded }
                        )
                    }
                }

            // Hosted App Portrait VirtualDisplay Surface
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(scheme.surfaceContainerLowest),
                contentAlignment = Alignment.Center
            ) {
                var hasDrawnFrame by remember { mutableStateOf(false) }

                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (hasDrawnFrame) 1f else 0f),
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            session.renderTextureView = this
                            isOpaque = false
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(
                                    surface: SurfaceTexture,
                                    width: Int,
                                    height: Int
                                ) {
                                    val virtW = when {
                                        session.virtualWidth > 0 -> session.virtualWidth
                                        session.prefersLandscape -> ZXFloatingAppManager.VIRTUAL_LANDSCAPE_WIDTH
                                        else -> ZXFloatingAppManager.VIRTUAL_PORTRAIT_WIDTH
                                    }
                                    val virtH = when {
                                        session.virtualHeight > 0 -> session.virtualHeight
                                        session.prefersLandscape -> ZXFloatingAppManager.VIRTUAL_LANDSCAPE_HEIGHT
                                        else -> ZXFloatingAppManager.VIRTUAL_PORTRAIT_HEIGHT
                                    }
                                    surface.setDefaultBufferSize(virtW, virtH)
                                    manager.bindSessionSurface(session, surface)
                                }

                                override fun onSurfaceTextureSizeChanged(
                                    surface: SurfaceTexture,
                                    width: Int,
                                    height: Int
                                ) {
                                    val virtW = when {
                                        session.virtualWidth > 0 -> session.virtualWidth
                                        session.prefersLandscape -> ZXFloatingAppManager.VIRTUAL_LANDSCAPE_WIDTH
                                        else -> ZXFloatingAppManager.VIRTUAL_PORTRAIT_WIDTH
                                    }
                                    val virtH = when {
                                        session.virtualHeight > 0 -> session.virtualHeight
                                        session.prefersLandscape -> ZXFloatingAppManager.VIRTUAL_LANDSCAPE_HEIGHT
                                        else -> ZXFloatingAppManager.VIRTUAL_PORTRAIT_HEIGHT
                                    }
                                    surface.setDefaultBufferSize(virtW, virtH)
                                }

                                override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                                    if (session.renderTextureView == this@apply) {
                                        session.renderTextureView = null
                                    }
                                    manager.unbindSessionSurface(session)
                                    hasDrawnFrame = false
                                    return true
                                }

                                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                                    if (!hasDrawnFrame) {
                                        hasDrawnFrame = true
                                    }
                                }
                            }

                            setOnTouchListener { v, event ->
                                if (session.sizeState == FloatingSizeState.MINI || session.isPendingMinimizeToIcon) {
                                    false
                                } else {
                                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                                        v.parent?.requestDisallowInterceptTouchEvent(true)
                                    }
                                    manager.dispatchTouchToVirtualDisplay(
                                        session = session,
                                        viewWidth = v.width,
                                        viewHeight = v.height,
                                        rawEvent = event
                                    )
                                    true
                                }
                            }
                        }
                    }
                )

                // Placeholder / Loading before first frame is drawn (prevents black/blank screen or recursive mirror)
                if (!hasDrawnFrame) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(scheme.surfaceContainerLowest),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(64.dp),
                                color = scheme.primary,
                                trackColor = scheme.surfaceContainerHigh,
                                strokeWidth = 2.dp
                            )
                            if (session.iconBitmap != null) {
                                Image(
                                    bitmap = session.iconBitmap,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Apps,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // ColorOS-inspired in-window action sheet overlay (Material 3 colors, responsive for small windows)
        AnimatedVisibility(
            visible = menuExpanded && !isMini && !isPendingIcon,
            enter = fadeIn(animationSpec = tween(150)),
            exit = fadeOut(animationSpec = tween(120))
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scheme.surfaceContainerHigh.copy(alpha = 0.94f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { menuExpanded = false }
                    )
            ) {
                val isCompact = maxHeight < 250.dp || maxWidth < 185.dp
                val useTwoColumns = maxHeight < 195.dp && maxWidth >= 220.dp
                val outerHPad = if (isCompact) 10.dp else 18.dp
                val outerVPad = if (isCompact) 8.dp else 12.dp

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = maxHeight)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = outerHPad, vertical = outerVPad),
                    verticalArrangement = Arrangement.spacedBy(if (isCompact) 2.dp else 4.dp, Alignment.CenterVertically)
                ) {
                    if (useTwoColumns) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FloatingMenuActionRow(
                                icon = Icons.Rounded.OpenInFull,
                                label = stringResource(R.string.floating_fullscreen),
                                compact = true,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    menuExpanded = false
                                    manager.expandSessionToFullscreen(session)
                                }
                            )
                            FloatingMenuActionRow(
                                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                                label = "Back",
                                compact = true,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    menuExpanded = false
                                    manager.dispatchBackToSession(session)
                                }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FloatingMenuActionRow(
                                icon = Icons.Rounded.AspectRatio,
                                label = if (session.isFreeform) stringResource(R.string.floating_lock_ratio) else stringResource(R.string.floating_freeform),
                                trailingIcon = if (session.isFreeform) Icons.Rounded.Check else null,
                                accentColor = if (session.isFreeform) scheme.primary else scheme.onSurface,
                                compact = true,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    menuExpanded = false
                                    manager.toggleFreeformMode(session)
                                }
                            )
                            FloatingMenuActionRow(
                                icon = Icons.Rounded.Remove,
                                label = stringResource(R.string.floating_minimize),
                                compact = true,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    menuExpanded = false
                                    manager.minimizeSessionToIcon(session)
                                }
                            )
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 2.dp),
                            thickness = 0.5.dp,
                            color = scheme.outlineVariant.copy(alpha = 0.45f)
                        )
                        FloatingMenuActionRow(
                            icon = Icons.Rounded.Close,
                            label = stringResource(R.string.common_close),
                            accentColor = scheme.error,
                            compact = true,
                            onClick = {
                                menuExpanded = false
                                manager.closeSession(session)
                            }
                        )
                    } else {
                        FloatingMenuActionRow(
                            icon = Icons.Rounded.OpenInFull,
                            label = stringResource(R.string.floating_fullscreen),
                            compact = isCompact,
                            onClick = {
                                menuExpanded = false
                                manager.expandSessionToFullscreen(session)
                            }
                        )
                        FloatingMenuActionRow(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            label = "Back",
                            compact = isCompact,
                            onClick = {
                                menuExpanded = false
                                manager.dispatchBackToSession(session)
                            }
                        )
                        FloatingMenuActionRow(
                            icon = Icons.Rounded.AspectRatio,
                            label = if (session.isFreeform) stringResource(R.string.floating_lock_aspect_ratio) else stringResource(R.string.floating_enable_freeform),
                            trailingIcon = if (session.isFreeform) Icons.Rounded.Check else null,
                            accentColor = if (session.isFreeform) scheme.primary else scheme.onSurface,
                            compact = isCompact,
                            onClick = {
                                menuExpanded = false
                                manager.toggleFreeformMode(session)
                            }
                        )
                        FloatingMenuActionRow(
                            icon = Icons.Rounded.Remove,
                            label = stringResource(R.string.floating_minimize),
                            compact = isCompact,
                            onClick = {
                                menuExpanded = false
                                manager.minimizeSessionToIcon(session)
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = if (isCompact) 2.dp else 4.dp),
                            thickness = 0.5.dp,
                            color = scheme.outlineVariant.copy(alpha = 0.45f)
                        )
                        FloatingMenuActionRow(
                            icon = Icons.Rounded.Close,
                            label = stringResource(R.string.common_close),
                            accentColor = scheme.error,
                            compact = isCompact,
                            onClick = {
                                menuExpanded = false
                                manager.closeSession(session)
                            }
                        )
                    }
                }
            }
        }

        // Pending Minimize to Icon Visual Preview Overlay
        AnimatedVisibility(
            visible = isPendingIcon,
            enter = fadeIn(animationSpec = tween(120)),
            exit = fadeOut(animationSpec = tween(120))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scheme.scrim.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = scheme.surfaceContainerHigh.copy(alpha = 0.95f),
                    border = BorderStroke(2.dp, scheme.primary),
                    modifier = Modifier.size(54.dp),
                    shadowElevation = 8.dp
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        if (session.iconBitmap != null) {
                            Image(
                                bitmap = session.iconBitmap,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Apps,
                                contentDescription = null,
                                tint = scheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }
        }

        // Resizing Mode Feedback Pill (Centered above bottom edge)
        AnimatedVisibility(
            visible = session.isResizing && !isPendingIcon && session.resizeModeHint != null,
            enter = fadeIn(animationSpec = tween(100)),
            exit = fadeOut(animationSpec = tween(100)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = scheme.surfaceContainerHighest.copy(alpha = 0.94f),
                shadowElevation = 6.dp
            ) {
                Text(
                    text = session.resizeModeHint.orEmpty(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
        }

        // Outer corner resize arcs drawn outside the app card so app bottom corners stay fully tappable
        if (useOuterHandles) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokePx = resizeArcStroke.toPx()
                val inset = strokePx / 2f + 1.dp.toPx()
                val arcDiameter = (cornerRadius * 2f + 12.dp).toPx().coerceAtMost(size.minDimension * 0.42f)
                val arcSize = Size(arcDiameter, arcDiameter)
                val style = Stroke(width = strokePx, cap = StrokeCap.Round)

                // Outer bottom-left arc
                drawArc(
                    color = resizeArcColor,
                    startAngle = 110f,
                    sweepAngle = 50f,
                    useCenter = false,
                    topLeft = Offset(inset, size.height - arcDiameter - inset),
                    size = arcSize,
                    style = style
                )
                // Outer bottom-right arc
                drawArc(
                    color = resizeArcColor,
                    startAngle = 20f,
                    sweepAngle = 50f,
                    useCenter = false,
                    topLeft = Offset(size.width - arcDiameter - inset, size.height - arcDiameter - inset),
                    size = arcSize,
                    style = style
                )
            }
        }
    }
}

private fun applyPortraitTransform(textureView: TextureView, viewW: Int, viewH: Int) {
    if (viewW <= 0 || viewH <= 0) return
    textureView.surfaceTexture?.setDefaultBufferSize(
        ZXFloatingAppManager.VIRTUAL_PORTRAIT_WIDTH,
        ZXFloatingAppManager.VIRTUAL_PORTRAIT_HEIGHT
    )
}

@Composable
private fun FloatingOverlayOptionsPill(
    menuExpanded: Boolean,
    onToggleMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val dotTint by animateColorAsState(
        targetValue = if (menuExpanded) scheme.primary else scheme.onSurfaceVariant,
        animationSpec = tween(140),
        label = "floatingOverlayDotTint"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(22.dp)
            .background(scheme.surfaceContainerLowest),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 40.dp, height = 22.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onToggleMenu
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreHoriz,
                contentDescription = stringResource(R.string.cd_floating_window_options),
                tint = dotTint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun FloatingWindowTopBar(
    menuExpanded: Boolean,
    onToggleMenu: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val dotTint by animateColorAsState(
        targetValue = if (menuExpanded) scheme.primary else scheme.onSurfaceVariant,
        animationSpec = tween(140),
        label = "floatingTopBarDotTint"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(scheme.surfaceContainerHigh.copy(alpha = 0.92f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(width = 42.dp, height = 26.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggleMenu
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = stringResource(R.string.cd_floating_window_options),
                    tint = dotTint,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        HorizontalDivider(
            thickness = 0.5.dp,
            color = scheme.outlineVariant.copy(alpha = 0.28f)
        )
    }
}

@Composable
private fun FloatingMenuActionRow(
    icon: ImageVector,
    label: String,
    trailingIcon: ImageVector? = null,
    accentColor: Color = MaterialTheme.colorScheme.onSurface,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (compact) 10.dp else 12.dp))
            .clickable(onClick = onClick)
            .padding(
                horizontal = if (compact) 8.dp else 12.dp,
                vertical = if (compact) 6.dp else 10.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(if (compact) 15.dp else 18.dp)
        )
        Text(
            text = label,
            style = (if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium)
                .copy(fontWeight = FontWeight.Medium),
            color = accentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(if (compact) 15.dp else 18.dp)
            )
        }
    }
}

@Composable
private fun TopBarIconButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(scheme.surfaceContainerHighest.copy(alpha = 0.85f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun MinimizedIconStackOverlay(manager: ZXFloatingAppManager) {
    val scheme = MaterialTheme.colorScheme
    val minimized = manager.sessions.filter { it.sizeState == FloatingSizeState.MINIMIZED }
    if (minimized.isEmpty()) return

    val isExpanded = manager.isStackExpanded && minimized.size > 1
    val isRightSide = manager.stackSide == "right"

    val dockShape = if (isRightSide) {
        RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 0.dp, bottomEnd = 0.dp)
    } else {
        RoundedCornerShape(topStart = 0.dp, bottomStart = 0.dp, topEnd = 18.dp, bottomEnd = 18.dp)
    }

    val dockContent = @Composable {
        Box(
            modifier = Modifier
                .clip(dockShape)
                .background(scheme.surfaceContainerHigh.copy(alpha = 0.96f))
                .border(1.dp, scheme.outlineVariant.copy(alpha = 0.40f), dockShape)
                .padding(
                    start = if (isRightSide) 6.dp else 2.dp,
                    end = if (isRightSide) 2.dp else 6.dp,
                    top = 4.dp,
                    bottom = 4.dp
                )
        ) {
            if (minimized.size == 1) {
                val single = minimized.first()
                MinimizedAppIconTile(
                    iconBitmap = single.iconBitmap,
                    modifier = Modifier
                        .size(38.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            manager.restoreSessionFromIcon(single, targetSize = FloatingSizeState.SMALL)
                        }
                )
            } else if (!isExpanded) {
                Box(
                    modifier = Modifier
                        .size(width = 44.dp, height = 40.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            manager.isStackExpanded = true
                            manager.snapMinimizedStackToEdge(animate = false)
                        }
                ) {
                    val backSession = minimized[1]
                    val frontSession = minimized[0]

                    MinimizedAppIconTile(
                        iconBitmap = backSession.iconBitmap,
                        modifier = Modifier
                            .size(28.dp)
                            .align(Alignment.BottomEnd)
                            .offset(x = (-2).dp, y = (-2).dp)
                    )
                    MinimizedAppIconTile(
                        iconBitmap = frontSession.iconBitmap,
                        modifier = Modifier
                            .size(32.dp)
                            .align(Alignment.TopStart)
                            .border(1.5.dp, scheme.surfaceContainerHigh, RoundedCornerShape(10.dp))
                    )
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    minimized.take(2).forEach { item ->
                        MinimizedAppIconTile(
                            iconBitmap = item.iconBitmap,
                            modifier = Modifier
                                .size(36.dp)
                                .clickable {
                                    manager.isStackExpanded = false
                                    manager.restoreSessionFromIcon(item, targetSize = FloatingSizeState.SMALL)
                                }
                        )
                    }
                }
            }
        }
    }

    if (isExpanded) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures {
                        manager.isStackExpanded = false
                        manager.snapMinimizedStackToEdge(animate = true)
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .align(if (isRightSide) Alignment.TopEnd else Alignment.TopStart)
                    .offset { IntOffset(0, manager.stackY) }
            ) {
                dockContent()
            }
        }
    } else {
        dockContent()
    }
}

@Composable
private fun MinimizedAppIconTile(
    iconBitmap: ImageBitmap?,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(scheme.surfaceContainerHighest)
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (iconBitmap != null) {
            Image(
                bitmap = iconBitmap,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Apps,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
