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

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package zx.azenith.ui.sidepanel

import zx.azenith.R

import zx.azenith.RefreshRateReceiver
import zx.azenith.ipc.AZenithIpcClient
import zx.azenith.ui.gamespace.ZXFloatingAppManager
import zx.azenith.ui.livemonitor.FloatingMonitorPill
import zx.azenith.ui.livemonitor.LiveMonitorSubscreen
import zx.azenith.ui.util.getSupportedRefreshRatesPicker

import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Choreographer
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.Toast
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.MotionDurationScale
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.min
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import zx.azenith.ui.theme.AZenithTheme
import zx.azenith.ui.component.ResetConfirmDialog
import zx.azenith.ui.util.ConfigUtils
import zx.azenith.ui.util.PropertyUtils
import zx.azenith.ui.util.RootUtils
import zx.azenith.ui.viewmodel.ApplistViewmodel
import zx.azenith.ui.viewmodel.AutoModeBus
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Overlay Service hosting the Material 3 Expressive Game Space Sidepanel, Detached Left Rail,
 * Right Widget Drawer, Floating Monitor, and Crosshair Reticle.
 */
class ZXSidePanelService : Service(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    companion object {
        const val ACTION_SHOW = "zx.azenith.action.SIDE_PANEL_SHOW"
        const val ACTION_HIDE = "zx.azenith.action.SIDE_PANEL_HIDE"
        const val ACTION_STOP = "zx.azenith.action.SIDE_PANEL_STOP"
        const val ACTION_QUIT = "zx.azenith.action.SIDE_PANEL_QUIT"
        const val ACTION_OPEN_FLOATING_APP = "zx.azenith.action.OPEN_FLOATING_APP"
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_APP_LABEL = "extra_app_label"

        // Kept distinct from ZenithReceiver.PROFILE_ID (1001): foreground-service updates and
        // profile posts used to share one slot, so each one silently replaced the other.
        const val NOTIFICATION_ID = 1002

        private const val APPLIST_PATH = "/data/adb/.config/AZenith/gamelist/azenithApplist.json"
        private const val APP_APPLIST_PATH = "/data/data/zx.azenith/API/azenithApplist.json"
        private const val APP_STATUS_PATH = "/data/adb/.config/AZenith/API/system_status"
        private const val APP_STATUS_MIRROR_PATH = "/data/data/zx.azenith/API/system_status"
        private const val DAEMON_BIN = "/data/adb/modules/AZenith/system/bin/sys.azenith-service"
        private const val DAEMON_PROFILE_PATH = "/data/adb/.config/AZenith/API/current_profile"
        private const val APP_PROFILE_PATH = "/data/data/zx.azenith/API/current_profile"
        private const val DAEMON_GAMEINFO_PATH = "/data/adb/.config/AZenith/API/gameinfo"
        private const val APP_GAMEINFO_PATH = "/data/data/zx.azenith/API/gameinfo"
        private const val DAEMON_MODES_PATH = "/data/adb/.config/AZenith/API/current_modes"
        private const val APP_MODES_PATH = "/data/data/zx.azenith/API/current_modes"
        private const val DAEMON_RECORD_CMD_PATH = "/data/adb/.config/AZenith/API/record_cmd"
        private const val DAEMON_RECORD_STATE_PATH = "/data/adb/.config/AZenith/API/record_state"
        private const val APP_RECORD_STATE_PATH = "/data/data/zx.azenith/API/record_state"
        private const val DAEMON_SCREENREC_CMD_PATH = "/data/adb/.config/AZenith/API/screenrec_cmd"
        private const val DAEMON_SCREENREC_STATE_PATH = "/data/adb/.config/AZenith/API/screenrec_state"
        private const val APP_SCREENREC_STATE_PATH = "/data/data/zx.azenith/API/screenrec_state"
        private const val FRAMERATEDATA_DIR = "/data/adb/.config/AZenith/frameratedata"
        private const val LITE_PROP = "sys.azenith.litemode"
        private const val PREF_QUICK_APPS = "gamespace_sidepanel_quick_apps"
        const val PREF_SIDEPANEL_ENABLED = "gamespace_sidepanel_enabled"

        /**
         * System/auth dialogs (Google Sign-In, Play Games, Credential Manager, permissions, etc.)
         * that briefly take focus over a game or floating app. Keep the sidebar and floating
         * windows alive while these are on screen instead of hiding them mid-login.
         */
        private val TRANSIENT_OVERLAY_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.credentialmanager",
            "com.google.android.gms",
            "com.google.android.gms.auth",
            "com.google.android.gsf",
            "com.google.android.play.games",
            "com.android.vending",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.providers.media.module",
            "com.android.documentsui",
            "com.google.android.documentsui",
            "com.android.htmlviewer",
        )

        const val PROP_FORCE_SIDEPANEL_DEBUG = "debug.azenith.force_sidepanel"

        val appsOpenedFromAzenith: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf<String>())

        fun registerAppOpenedFromAzenith(packageName: String) {
            val trimmed = packageName.trim()
            if (trimmed.isNotEmpty() && trimmed != "zx.azenith") {
                appsOpenedFromAzenith.add(trimmed)
            }
        }

        fun isForceSidepanelEnabled(): Boolean {
            if (ConfigUtils.load().forceSidepanel) return true
            val p2 = PropertyUtils.get(PROP_FORCE_SIDEPANEL_DEBUG, "0").trim()
            return p2 == "1" || p2.equals("true", ignoreCase = true)
        }

        /** Experimental master gate for the overlay. Default OFF: no source may show it. */
        fun isSidepanelEnabled(context: Context): Boolean =
            context.getSharedPreferences("settings", Context.MODE_PRIVATE)
                .getBoolean(PREF_SIDEPANEL_ENABLED, false)

        @Volatile
        var isServiceActive = false
            private set

        fun show(context: Context, packageName: String? = null, appLabel: String? = null) {
            // Master gate: when disabled (default), only the force check may show it.
            if (!isSidepanelEnabled(context) && !isForceSidepanelEnabled()) return
            try {
                if (!packageName.isNullOrBlank()) {
                    registerAppOpenedFromAzenith(packageName)
                }
                val intent = Intent(context, ZXSidePanelService::class.java).apply {
                    action = ACTION_SHOW
                    packageName?.let { putExtra(EXTRA_PACKAGE_NAME, it) }
                    appLabel?.let { putExtra(EXTRA_APP_LABEL, it) }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                android.util.Log.e("ZXSidePanelService", "Failed to start service", e)
            }
        }

        fun hide(context: Context) {
            if (!isServiceActive) return
            try {
                val intent = Intent(context, ZXSidePanelService::class.java).apply {
                    action = ACTION_HIDE
                }
                context.startService(intent)
            } catch (e: Exception) {
                android.util.Log.e("ZXSidePanelService", "Failed to hide service", e)
            }
        }

        /**
         * Hides the panel and asks the service to tear down once it is safe to do so.
         *
         * The service only actually stops when the daemon's gameinfo reports no running game;
         * home/recents/manager alone must not kill it while a game is still active.
         */
        fun stop(context: Context) {
            if (!isServiceActive) return
            try {
                val intent = Intent(context, ZXSidePanelService::class.java).apply {
                    action = ACTION_STOP
                }
                context.startService(intent)
            } catch (e: Exception) {
                // Never fall back to context.stopService(): that would bypass the gameinfo gate
                // and kill the overlay while a game is still running.
                android.util.Log.e("ZXSidePanelService", "Failed to stop service", e)
            }
        }

        fun quit(context: Context) {
            if (!isServiceActive) return
            try {
                val intent = Intent(context, ZXSidePanelService::class.java).apply {
                    action = ACTION_QUIT
                }
                context.startService(intent)
            } catch (e: Exception) {
                android.util.Log.e("ZXSidePanelService", "Failed to quit service", e)
            }
        }
    }

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    private var windowManager: WindowManager? = null
    private var audioManager: AudioManager? = null
    private var floatingAppManager: ZXFloatingAppManager? = null
    private var wasFloatingWindowsOpen = false
    private var floatingTeardownGraceUntilMs = 0L
    @Volatile
    private var pendingFloatingLaunchPkg: String? = null
    @Volatile
    private var pendingFloatingLaunchGraceUntilMs: Long = 0L
    private var rootOverlayView: View? = null
    private var crosshairView: ComposeView? = null
    private var hudView: View? = null
    private var hudLayoutParams: WindowManager.LayoutParams? = null
    private var screenRecIndicatorView: View? = null
    private var screenRecIndicatorParams: WindowManager.LayoutParams? = null
    private var screenRecObserverJob: Job? = null
    private var touchRecPillView: View? = null
    private var touchRecPillParams: WindowManager.LayoutParams? = null
    private var touchRecObserverJob: Job? = null
    private var touchRecJob: Job? = null
    private var touchPlayJob: Job? = null
    @Volatile
    private var activeTouchRecStopFlagPath: String? = null
    @Volatile
    private var activeTouchRecOutPath: String? = null
    @Volatile
    private var activeTouchPlayStopFlagPath: String? = null
    @Volatile
    private var activeTouchRecProcess: Process? = null
    @Volatile
    private var activeTouchPlayProcess: Process? = null

    @Volatile
    private var touchPlayStoppedByUser: Boolean = false

    @Volatile
    private var lastTouchPlayStopMs: Long = 0L

    @Volatile
    private var lastTouchPlayStartMs: Long = 0L
    private var pendingTouchRecId: String? = null
    private var pendingTouchRecFilePath: String? = null
    private var pendingTouchRecNumber: Int = 1
    private var touchRecPillTargetVisible by mutableStateOf(false)
    private val touchTriggerViews = mutableMapOf<String, Pair<View, WindowManager.LayoutParams>>()
    @Volatile
    private var lastObservedScreenRecState: String = "idle"
    @Volatile
    private var screenRecTransitioning: Boolean = false
    private var screenRecSavedJob: Job? = null
    private var isViewAttached = false
    private var monitorJob: Job? = null
    private var telemetryJob: Job? = null
    private var ipcSyncJob: Job? = null
    /** stopServiceIfIdle forks `pidof` through root; the monitor tick is 550 ms. */
    private var lastIdleCheckMs = 0L
    private var windowTransitionJob: Job? = null
    private var editModeObserverJob: Job? = null
    private var liveMonitorObserverJob: Job? = null
    private var fpsTrackingActive = false
    private var fpsSamplerJob: Job? = null
    private var fpsHasReading = false

    private val telemetryCollector by lazy { ZXRealTelemetryCollector() }

    private lateinit var prefs: SharedPreferences

    private val panelState = ZXSidePanelStateHolder()
    private var isPanelExpanded by mutableStateOf(false)
    private var isWindowFullScreen by mutableStateOf(false)
    private var isHandleVisible by mutableStateOf(false)
    private var hudTargetVisible by mutableStateOf(false)
    private var recTargetVisible by mutableStateOf(false)
    private var isHandlePressed by mutableStateOf(false)
    private var sideSetting by mutableStateOf("left")
    // Swipe-in sensitivity is fixed at the default (65 -> ~10.9dp trigger);
    // no UI exposes it anymore, and any stale pref value is ignored.
    private val barSensitivity = 65
    private var barLengthPref by mutableIntStateOf(50)
    private var activeGamePackage by mutableStateOf<String?>(null)
    private var activeGameLabel by mutableStateOf<String?>(null)
    private var currentVerticalY by mutableIntStateOf(0)

    @Volatile
    private var pendingLaunchPkg: String? = null

    @Volatile
    private var pendingLaunchGraceUntilMs: Long = 0L

    @Volatile
    private var lastUsageForegroundPkg: String? = null

    @Volatile
    private var lastUsageEventTs: Long = 0L

    @Volatile
    private var cachedApplistPackages: Set<String> = emptySet()

    @Volatile
    private var cachedApplistTimestampMs: Long = 0L

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            "gamespace_sidepanel_side" -> {
                sideSetting = prefs.getString("gamespace_sidepanel_side", "left") ?: "left"
                panelState.panelSide = sideSetting
                updateHandleWindowIfCollapsed()
                if (isWindowFullScreen) {
                    updateExpandedWindowAppearance()
                }
            }
            "gamespace_sidepanel_length" -> {
                barLengthPref = snapSidePanelLength(prefs.getInt("gamespace_sidepanel_length", 50))
                panelState.panelBarLength = barLengthPref
                updateHandleWindowIfCollapsed()
            }
            "gamespace_sidepanel_thickness" -> updateHandleWindowIfCollapsed()
            "gamespace_sidepanel_opacity", "gamespace_sidepanel_blur" -> updateExpandedWindowAppearance()
            "gamespace_sidepanel_enabled" -> {
                if (!isSidepanelEnabled(this)) {
                    serviceScope.launch(Dispatchers.IO) {
                        val forceOn = isForceSidepanelEnabled()
                        if (!forceOn) {
                            withContext(Dispatchers.Main) {
                                stopFpsChoreographer()
                                isHandleVisible = false
                                isPanelExpanded = false
                                isWindowFullScreen = false
                                detachOverlay()
                            }
                            stopServiceIfIdle()
                        }
                    }
                }
            }
            "color_mode" -> panelState.colorMode = prefs.getInt("color_mode", 3)
            "key_color" -> panelState.keyColor = prefs.getInt("key_color", 0)
            "gs_rec_resolution" -> panelState.screenRecResolution = prefs.getString("gs_rec_resolution", "720p") ?: "720p"
            "gs_rec_fps" -> panelState.screenRecFps = prefs.getInt("gs_rec_fps", 60).coerceIn(30, 120)
            "gs_rec_bitrate_mbps" -> panelState.screenRecBitrateMbps = prefs.getInt("gs_rec_bitrate_mbps", 6).coerceIn(4, 24)
            "gs_rec_audio" -> {
                panelState.screenRecAudioMode = loadScreenRecAudioMode(prefs)
                panelState.screenRecAudio = panelState.screenRecAudioMode != "none"
            }
            "gs_rec_audio_mode" -> {
                panelState.screenRecAudioMode = loadScreenRecAudioMode(prefs)
                panelState.screenRecAudio = panelState.screenRecAudioMode != "none"
            }
            "gs_rec_floating_indicator" -> panelState.screenRecFloatingIndicator =
                prefs.getBoolean("gs_rec_floating_indicator", true)
            zx.azenith.ui.subscreens.PREF_EXP_GESTURE_LOCK_ENABLED -> {
                refreshGestureLockFeatureEnabled()
            }
            ZXSidePanelConfigStore.PREF_ACTIVE_WIDGETS,
            ZXSidePanelConfigStore.PREF_LIBRARY_WIDGETS -> {
                serviceScope.launch(Dispatchers.Main) {
                    panelState.loadWidgetLayoutPreferences()
                }
            }
            ZXSidePanelConfigStore.PREF_TOUCH_RECORDS_REV -> {
                serviceScope.launch(Dispatchers.Main) {
                    loadTouchRecords()
                    syncTouchTriggerOverlays()
                }
            }
            ZXSidePanelConfigStore.PREF_PERAPP_REV -> {
                val pkg = activeGamePackage ?: panelState.currentAppPackage
                if (pkg.isNotBlank()) {
                    serviceScope.launch(Dispatchers.Main) {
                        panelState.loadForApp(pkg, applyDisplay = false)
                    }
                }
            }
            else -> {
                if (key != null && key.startsWith("gs_global_lm_")) {
                    serviceScope.launch(Dispatchers.Main) {
                        panelState.liveMonitor = zx.azenith.ui.livemonitor.loadGlobalLiveMonitorState(prefs)
                    }
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isServiceActive = true
        startForegroundNotification()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
        panelState.stringResolver = { getString(it) }
        panelState.bindPreferences(prefs)

        // Override global HUD offset with orientation-specific value so the
        // live monitor keeps its position when rotating portrait <-> landscape.
        val hudOrient = orientationKey()
        val savedHudX = prefs.getFloat("gs_hud_offset_x_$hudOrient", -1f)
        val savedHudY = prefs.getFloat("gs_hud_offset_y_$hudOrient", -1f)
        if (savedHudX >= 0f) panelState.hudOffsetX = savedHudX
        if (savedHudY >= 0f) panelState.hudOffsetY = savedHudY

        sideSetting = prefs.getString("gamespace_sidepanel_side", "left") ?: "left"
        barLengthPref = snapSidePanelLength(prefs.getInt("gamespace_sidepanel_length", 50))
        refreshGestureLockFeatureEnabled()
        prefs.registerOnSharedPreferenceChangeListener(prefListener)

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        floatingAppManager = ZXFloatingAppManager(
            context = this,
            windowManager = windowManager!!,
            lifecycleOwner = this,
            viewModelStoreOwner = this,
            savedStateRegistryOwner = this,
            scope = serviceScope,
            checkRootGranted = { checkRootGranted() },
            resolveAppIcon = { pkg ->
                panelState.installedApps.firstOrNull { it.packageName == pkg }?.iconBitmap
                    ?: runCatching {
                        drawableToImageBitmap(packageManager.getApplicationIcon(pkg), 96)
                    }.getOrNull()
            }
        ).apply {
            isHostForegroundPackage = { pkg -> pkg == activeGamePackage }
            prebindRootServiceIfPossible()
        }

        // Ensure app-local API mirror directory exists and is world-accessible for the daemon
        runCatching {
            val apiDir = File(applicationInfo.dataDir, "API")
            if (!apiDir.exists()) apiDir.mkdirs()
            apiDir.setReadable(true, false)
            apiDir.setWritable(true, false)
            apiDir.setExecutable(true, false)
        }

        restoreHandlePositionForCurrentOrientation()

        panelState.onQuickAppsChanged = { list ->
            prefs.edit().putString(PREF_QUICK_APPS, list.joinToString(",")).apply()
        }
        panelState.onLaunchAppRequest = { pkg ->
            launchExternalApp(pkg)
        }
        panelState.onBrightnessChangedRequest = { pct ->
            applySystemBrightness(pct, isCommit = false)
        }
        panelState.onBrightnessCommittedRequest = { pct ->
            applySystemBrightness(pct, isCommit = true)
        }
        panelState.onAutoBrightnessChangedRequest = { enabled ->
            applyAutoBrightnessSetting(enabled)
        }
        panelState.onVolumeChangedRequest = { pct, isMuted ->
            applySystemVolume(pct, isMuted, isCommit = false)
        }
        panelState.onVolumeCommittedRequest = { pct, isMuted ->
            applySystemVolume(pct, isMuted, isCommit = true)
        }
        panelState.onToggleAutoModeRequest = { enableAuto ->
            applyAutoModeToggle(enableAuto)
        }
        panelState.onToggleRecord = { onMonitorTap() }
        panelState.onToggleScreenRecord = { toggleScreenRecording() }
        panelState.onSelectProfileRequest = { profileCode ->
            applyDaemonProfile(profileCode)
        }
        panelState.onQuickToolActionRequest = { toolId, nextActive ->
            handleQuickToolAction(toolId, nextActive)
        }
        panelState.onAntiInterferenceChangedRequest = { id, active ->
            applyAntiInterferenceSetting(id, active)
        }
        panelState.onDisplayFilterChangedRequest = {
            applyDisplayFilterDebounced()
        }
        panelState.onMediaActionRequest = { action ->
            handleMediaAction(action)
        }
        panelState.onMediaSeekRequest = { posMs ->
            handleMediaSeek(posMs)
        }
        panelState.onRefreshRateSelectedRequest = { hz ->
            applyRefreshRate(hz)
        }
        panelState.onShowToastRequest = { msg ->
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this@ZXSidePanelService, msg, Toast.LENGTH_SHORT).show()
            }
        }
        loadTouchRecords()
        panelState.onStartTouchRecordRequest = { startTouchRecord() }
        panelState.onStopTouchRecordRequest = { cancel -> stopTouchRecord(cancel) }
        panelState.onConfirmSaveTouchRecordRequest = { confirmSavePendingTouchRecord() }
        panelState.onDiscardTouchRecordRequest = { discardPendingTouchRecord() }
        panelState.onRetryTouchRecordRequest = { retryPendingTouchRecord() }
        panelState.onTogglePlayTouchRecordRequest = { item -> togglePlayTouchRecord(item) }
        panelState.onTouchRecordsChanged = {
            saveTouchRecords()
            syncTouchTriggerOverlays()
        }
        panelState.onDeleteTouchRecordRequest = { item -> handleDeleteTouchRecord(item) }

        syncInitialAudioAndBrightness()
        registerHardwareSyncObservers()
        startMediaSessionMonitor()
        startRefreshRateMonitor()
        loadInstalledLauncherApps()
        startIpcStateCollectors()
        startAppMonitorWatcher()
        startRealTelemetryMonitor()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_SHOW
        if (action == ACTION_QUIT) {
            terminateServiceImmediately()
            return START_NOT_STICKY
        }
        if (action == ACTION_STOP) {
            startForegroundNotification()
            serviceScope.launch(Dispatchers.IO) {
                stopServiceIfIdle()
            }
            return START_STICKY
        }
        startForegroundNotification()
        when (action) {
            ACTION_SHOW -> {
                if (!isSidepanelEnabled(this) && !isForceSidepanelEnabled()) {
                    isHandleVisible = false
                    detachOverlay()
                    return START_STICKY
                }
                val pkg = intent?.getStringExtra(EXTRA_PACKAGE_NAME)?.takeIf { it.isNotBlank() && it != packageName }
                val label = intent?.getStringExtra(EXTRA_APP_LABEL)
                sideSetting = prefs.getString("gamespace_sidepanel_side", "left") ?: "left"
                barLengthPref = snapSidePanelLength(prefs.getInt("gamespace_sidepanel_length", 50))
                refreshGestureLockFeatureEnabled()

                if (pkg != null) {
                    registerAppOpenedFromAzenith(pkg)
                    val now = System.currentTimeMillis()
                    pendingLaunchPkg = pkg
                    pendingLaunchGraceUntilMs = now + 6_000L
                    lastUsageForegroundPkg = pkg
                    lastUsageEventTs = now
                    activeGamePackage = pkg
                    panelState.activeGamePackage = pkg
                    activeGameLabel = label ?: resolveAppLabel(pkg)
                    panelState.loadForApp(pkg)
                    attachOverlayIfNeeded()
                    // Restore handle & HUD positions for current device orientation when switching
                    // directly between games (no rotation, so onConfigurationChanged won't fire).
                    restoreHandlePositionForCurrentOrientation()
                    windowManager?.let { restoreHudPositionForCurrentOrientation(it) }
                    isHandleVisible = true
                    startFpsChoreographer()
                } else if (!label.isNullOrBlank()) {
                    val now = System.currentTimeMillis()
                    pendingLaunchGraceUntilMs = now + 6_000L
                    val matchedPkg = panelState.installedApps.firstOrNull {
                        it.packageName == label || it.name.equals(label, ignoreCase = true)
                    }?.packageName ?: label.takeIf { candidate ->
                        candidate.contains('.') &&
                            candidate != packageName &&
                            runCatching { packageManager.getApplicationInfo(candidate, 0) != null }.getOrDefault(false)
                    }
                    if (matchedPkg != null) {
                        registerAppOpenedFromAzenith(matchedPkg)
                        pendingLaunchPkg = matchedPkg
                        lastUsageForegroundPkg = matchedPkg
                        lastUsageEventTs = now
                        val resolvedLabel = if (label == matchedPkg) resolveAppLabel(matchedPkg) else label
                        if (activeGamePackage != matchedPkg) {
                            activeGamePackage = matchedPkg
                            panelState.activeGamePackage = matchedPkg
                            activeGameLabel = resolvedLabel
                            panelState.loadForApp(matchedPkg)
                        }
                    } else {
                        activeGameLabel = label
                    }
                    attachOverlayIfNeeded()
                    isHandleVisible = true
                    startFpsChoreographer()
                } else {
                    serviceScope.launch(Dispatchers.IO) {
                        val forceSidepanel = isForceSidepanelEnabled()
                        val rootGranted = checkRootGranted()
                        val currentFg = resolveActiveGameFromDaemon(rootGranted)
                            ?: lastUsageForegroundPkg
                            ?: queryForegroundPackageFromUsageStats(System.currentTimeMillis())
                        val isConfigured = !currentFg.isNullOrBlank() &&
                            currentFg != packageName &&
                            !isLauncherPackage(currentFg) &&
                            (isConfiguredAzGame(currentFg, rootGranted) || appsOpenedFromAzenith.contains(currentFg) || (forceSidepanel && !isLauncherPackage(currentFg)))

                        withContext(Dispatchers.Main) {
                            if (isConfigured) {
                                val fg = currentFg
                                activeGamePackage = fg
                                panelState.activeGamePackage = fg
                                activeGameLabel = resolveAppLabel(fg)
                                panelState.loadForApp(fg)
                                attachOverlayIfNeeded()
                                restoreHandlePositionForCurrentOrientation()
                                windowManager?.let { restoreHudPositionForCurrentOrientation(it) }
                                isHandleVisible = true
                                startFpsChoreographer()
                            } else {
                                isHandleVisible = false
                                detachOverlay()
                            }
                        }
                    }
                }
            }
            ACTION_HIDE -> {
                pendingLaunchPkg = null
                pendingLaunchGraceUntilMs = 0L
                if (lastUsageForegroundPkg == activeGamePackage) {
                    lastUsageForegroundPkg = packageName
                    lastUsageEventTs = System.currentTimeMillis()
                }
                stopFpsChoreographer()
                isHandleVisible = false
                isPanelExpanded = false
                isWindowFullScreen = false
                detachOverlay()
                serviceScope.launch(Dispatchers.IO) {
                    stopServiceIfIdle()
                }
            }
            ACTION_OPEN_FLOATING_APP -> {
                if (!isSidepanelEnabled(this) && !isForceSidepanelEnabled()) {
                    isHandleVisible = false
                    detachOverlay()
                    return START_STICKY
                }
                val pkg = intent?.getStringExtra(EXTRA_PACKAGE_NAME)
                if (!pkg.isNullOrBlank()) {
                    launchExternalApp(pkg)
                }
                attachOverlayIfNeeded()
                isHandleVisible = true
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isServiceActive = false
        stopRefreshRateMonitor()
        stopMediaSessionMonitor()
        unregisterHardwareSyncObservers()
        stopFpsChoreographer()
        AZenithIpcClient.setFpsStreamWanted("sidepanel", false)
        runCatching { prefs.unregisterOnSharedPreferenceChangeListener(prefListener) }
        ipcSyncJob?.cancel()
        monitorJob?.cancel()
        telemetryJob?.cancel()
        windowTransitionJob?.cancel()
        gestureLockApplyJob?.cancel()
        if (panelState.isScreenRecording) {
            stopScreenRecording(showToast = false)
        }
        if (panelState.touchRecPhase == TouchRecPhase.REVIEW) {
            discardPendingTouchRecord()
        } else if (panelState.touchRecPhase != TouchRecPhase.IDLE) {
            stopTouchRecord(cancel = true)
        }
        stopTouchPlayback()
        floatingAppManager?.destroyAllSessions()
        floatingAppManager = null
        detachOverlay()
        restoreSystemOverrides()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
        serviceScope.cancel()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        super.onDestroy()
    }

    private fun startForegroundNotification() {
        val channelId = "gamespace_overlay_service_channel"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Game Space",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = getString(R.string.sidepanel_notif_channel_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
        val quitIntent = Intent(this, ZXSidePanelService::class.java).apply {
            action = ACTION_QUIT
        }
        val quitPendingIntent = PendingIntent.getService(
            this,
            1001,
            quitIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(zx.azenith.R.mipmap.ic_launcher)
            .setContentTitle("Game Space")
            .setContentText(getString(R.string.sidepanel_notif_overlay_active))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setSilent(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.sidepanel_notif_quit), quitPendingIntent)
            .build()

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                } else {
                    0
                }
                startForeground(NOTIFICATION_ID, notification, fgsType)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure { e ->
            android.util.Log.w("ZXSidePanelService", "startForeground failed: ${e.message}")
        }
    }

    private fun computeHandleBarHeightDp(): Float {
        val dm = resources.displayMetrics
        val minScreenDp = min(dm.widthPixels, dm.heightPixels) / dm.density
        val baseDp = (minScreenDp * 0.145f).coerceIn(40f, 76f)
        val scale = 0.55f + (barLengthPref.coerceIn(20, 100) / 100f) * 0.90f
        return (baseDp * scale).coerceIn(32f, 112f)
    }

    private fun updateHandleWindowIfCollapsed() {
        if (!isViewAttached || isWindowFullScreen) return
        val view = rootOverlayView ?: return
        val wm = windowManager ?: return
        runCatching {
            wm.updateViewLayout(view, createHandleLayoutParams(sideSetting == "left", currentVerticalY))
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        floatingAppManager?.onConfigurationChanged()

        // Always update handle position for the new orientation, even before the overlay
        // is attached (e.g. rotating portrait -> landscape during game launch).
        restoreHandlePositionForCurrentOrientation(newConfig)

        if (!isViewAttached) return
        val wm = windowManager ?: return

        runCatching {
            if (isWindowFullScreen) {
                updateExpandedWindowAppearance()
            } else {
                rootOverlayView?.let { view ->
                    wm.updateViewLayout(view, createHandleLayoutParams(sideSetting == "left", currentVerticalY))
                }
            }
        }

        restoreHudPositionForCurrentOrientation(wm)
    }

    private fun getCurrentScreenBounds(): android.graphics.Rect {
        val wm = windowManager
        return if (wm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            wm.currentWindowMetrics.bounds
        } else {
            val dm = resources.displayMetrics
            android.graphics.Rect(0, 0, dm.widthPixels, dm.heightPixels)
        }
    }

    private fun restoreHandlePositionForCurrentOrientation(config: Configuration? = null) {
        val orient = orientationKey(config)
        val posPct = prefs.getInt(
            "gamespace_sidepanel_pos_$orient",
            prefs.getInt("gamespace_sidepanel_pos", 50)
        ).coerceIn(0, 100)
        val bounds = getCurrentScreenBounds()
        val screenH = if (config != null) {
            val wantPortrait = config.orientation == Configuration.ORIENTATION_PORTRAIT
            val boundsPortrait = bounds.height() >= bounds.width()
            if (wantPortrait == boundsPortrait) bounds.height() else bounds.width()
        } else {
            bounds.height()
        }.coerceAtLeast(1)
        val barPx = (computeHandleBarHeightDp() * resources.displayMetrics.density).roundToInt()
        val maxY = (screenH - barPx - 36).coerceAtLeast(36)
        currentVerticalY = ((screenH * (posPct / 100f)).roundToInt()).coerceIn(36, maxY)
        updateHandleWindowIfCollapsed()
    }

    /// Restore the live monitor HUD position for the current device orientation,
    /// then clamp to the new screen bounds so it never goes off-screen.
    /// Called both on rotation (onConfigurationChanged) and when a new game is
    /// shown (onStartCommand ACTION_SHOW), so switching directly between games
    /// of different orientations also updates the HUD position.
    private fun restoreHudPositionForCurrentOrientation(wm: WindowManager) {
        val hudOrient = orientationKey(null)
        val savedHudX = prefs.getFloat("gs_hud_offset_x_$hudOrient", -1f)
        val savedHudY = prefs.getFloat("gs_hud_offset_y_$hudOrient", -1f)
        if (savedHudX >= 0f) panelState.hudOffsetX = savedHudX
        if (savedHudY >= 0f) panelState.hudOffsetY = savedHudY
        val view = hudView ?: return
        if (!view.isAttachedToWindow) return
        val bounds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            wm.currentWindowMetrics.bounds
        } else {
            val dm = resources.displayMetrics
            android.graphics.Rect(0, 0, dm.widthPixels, dm.heightPixels)
        }
        val viewW = view.width.takeIf { it > 0 } ?: (100 * resources.displayMetrics.density).roundToInt()
        val viewH = view.height.takeIf { it > 0 } ?: (40 * resources.displayMetrics.density).roundToInt()
        hudLayoutParams?.let { params ->
            if (panelState.hudOffsetX >= 0f) {
                params.x = panelState.hudOffsetX.roundToInt().coerceIn(0, (bounds.width() - viewW).coerceAtLeast(0))
            }
            if (panelState.hudOffsetY >= 0f) {
                params.y = panelState.hudOffsetY.roundToInt().coerceIn(0, (bounds.height() - viewH).coerceAtLeast(0))
            }
            runCatching { wm.updateViewLayout(view, params) }
        }
    }

    /// "portrait" or "landscape" based on the given config, or actual display bounds if null.
    private fun orientationKey(config: Configuration? = null): String {
        if (config != null) {
            return if (config.orientation == Configuration.ORIENTATION_PORTRAIT) "portrait" else "landscape"
        }
        val bounds = getCurrentScreenBounds()
        if (bounds.width() > 0 && bounds.height() > 0) {
            return if (bounds.height() >= bounds.width()) "portrait" else "landscape"
        }
        return if (resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT) "portrait" else "landscape"
    }

    private fun launchExternalApp(pkg: String) {
        if (pkg == activeGamePackage) {
            panelState.showToast(getString(R.string.sidepanel_toast_cannot_float_current_game), "block")
            return
        }
        pendingFloatingLaunchPkg = pkg
        pendingFloatingLaunchGraceUntilMs = System.currentTimeMillis() + 3_000L
        collapsePanel()
        serviceScope.launch {
            delay(140)
            floatingAppManager?.openFloatingApp(pkg)
        }
    }

    private fun loadInstalledLauncherApps() {
        serviceScope.launch(Dispatchers.IO) {
            try {
                val pm = packageManager
                val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val resolveInfos = pm.queryIntentActivities(mainIntent, 0)
                val seenPackages = HashSet<String>()
                val loaded = ArrayList<SidePanelAppItem>()

                for (info in resolveInfos) {
                    val pkg = info.activityInfo?.packageName ?: continue
                    if (pkg == packageName || !seenPackages.add(pkg)) continue
                    val label = runCatching { info.loadLabel(pm).toString().trim() }
                        .getOrDefault(pkg)
                        .ifEmpty { pkg }
                    val iconBmp = runCatching {
                        drawableToImageBitmap(info.loadIcon(pm), 96)
                    }.getOrNull()
                    val appInfo = info.activityInfo?.applicationInfo
                    val isSys = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    loaded.add(
                        SidePanelAppItem(
                            packageName = pkg,
                            name = label,
                            iconBitmap = iconBmp,
                            isSystemApp = isSys
                        )
                    )
                }

                loaded.sortBy { it.name.lowercase(Locale.getDefault()) }

                val preferredKeywords = listOf(
                    "whatsapp", "discord", "telegram", "chrome", "browser",
                    "youtube", "spotify", "music", "files", "calculator"
                )
                val defaults = loaded
                    .filter { app ->
                        preferredKeywords.any { kw ->
                            app.packageName.contains(kw, ignoreCase = true) ||
                                app.name.contains(kw, ignoreCase = true)
                        }
                    }
                    .take(3)
                    .map { it.packageName }
                    .ifEmpty { loaded.take(2).map { it.packageName } }

                val savedRaw = prefs.getString(PREF_QUICK_APPS, null)
                val validPkgs = loaded.map { it.packageName }.toSet()
                val initialQuick = if (savedRaw == null) {
                    defaults
                } else {
                    savedRaw.split(",")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() && validPkgs.contains(it) }
                }

                withContext(Dispatchers.Main) {
                    panelState.installedApps.clear()
                    panelState.installedApps.addAll(loaded)
                    panelState.defaultQuickApps = defaults
                    panelState.quickApps.clear()
                    panelState.quickApps.addAll(initialQuick)
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun drawableToImageBitmap(drawable: Drawable, sizePx: Int): androidx.compose.ui.graphics.ImageBitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bmp.asImageBitmap()
    }

    private fun attachOverlayIfNeeded() {
        if (isViewAttached) return
        if (!Settings.canDrawOverlays(this)) return

        val wm = windowManager ?: return
        restoreHandlePositionForCurrentOrientation()
        val isLeft = sideSetting == "left"
        val handleParams = createHandleLayoutParams(isLeft, currentVerticalY)

        val panelComposeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@ZXSidePanelService)
            setViewTreeViewModelStoreOwner(this@ZXSidePanelService)
            setViewTreeSavedStateRegistryOwner(this@ZXSidePanelService)

            setContent {
                AZenithTheme {
                    val barHeightDp = computeHandleBarHeightDp()
                    SidePanelRoot(
                        state = panelState,
                        isLeft = panelState.panelSide == "left",
                        isHandleVisible = isHandleVisible,
                        isHandlePressed = isHandlePressed,
                        isExpanded = isPanelExpanded,
                        isWindowFullScreen = isWindowFullScreen,
                        barHeightDp = barHeightDp,
                        currentVerticalY = currentVerticalY,
                        onCollapseRequest = { handleBackPress() },
                        onHudVisibilityChanged = { visible ->
                            hudTargetVisible = visible
                            syncFpsStreamSubscription()
                            if (visible) {
                                hudView?.visibility = View.VISIBLE
                                hudView?.post { hudView?.requestLayout() }
                            }
                        },
                        onCrosshairVisibilityChanged = { visible ->
                            crosshairView?.visibility = if (visible) View.VISIBLE else View.GONE
                        }
                    )
                }
            }
        }

        // Wrapper FrameLayout that enforces system gesture exclusion on the edge handle bar
        // and processes screen-coordinate (rawX/rawY) swipe-in & vertical-reposition gestures
        val mainContainer = object : FrameLayout(this) {
            private var downRawX = 0f
            private var downRawY = 0f
            private var startVertY = 0
            private var gestureMode = 0 // 0 = undecided, 1 = triggered expand, 2 = vertical drag

            private var edgeSwipeStartX = 0f
            private var edgeSwipeStartY = 0f
            private var isEdgeBackPending = false

            override fun onAttachedToWindow() {
                super.onAttachedToWindow()
                if (isPanelExpanded) {
                    registerBackInvokedCallback(this)
                }
            }

            override fun onDetachedFromWindow() {
                unregisterBackInvokedCallback(this)
                super.onDetachedFromWindow()
            }

            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (isPanelExpanded && (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE)) {
                    if (event.action == KeyEvent.ACTION_UP) {
                        handleBackPress()
                    }
                    return true
                }
                return super.dispatchKeyEvent(event)
            }

            override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
                // Capture system bars + display cutout insets for full-screen edit mode,
                // while consuming them so WindowManager does not create a safe-area gap on the edge.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val safe = insets.getInsets(
                        WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                    )
                    if (panelState.safeInsetLeftPx != safe.left) panelState.safeInsetLeftPx = safe.left
                    if (panelState.safeInsetTopPx != safe.top) panelState.safeInsetTopPx = safe.top
                    if (panelState.safeInsetRightPx != safe.right) panelState.safeInsetRightPx = safe.right
                    if (panelState.safeInsetBottomPx != safe.bottom) panelState.safeInsetBottomPx = safe.bottom
                    return WindowInsets.CONSUMED
                } else {
                    @Suppress("DEPRECATION")
                    val cutout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) insets.displayCutout else null
                    @Suppress("DEPRECATION")
                    val left = maxOf(insets.systemWindowInsetLeft, cutout?.safeInsetLeft ?: 0)
                    @Suppress("DEPRECATION")
                    val top = maxOf(insets.systemWindowInsetTop, cutout?.safeInsetTop ?: 0)
                    @Suppress("DEPRECATION")
                    val right = maxOf(insets.systemWindowInsetRight, cutout?.safeInsetRight ?: 0)
                    @Suppress("DEPRECATION")
                    val bottom = maxOf(insets.systemWindowInsetBottom, cutout?.safeInsetBottom ?: 0)
                    if (panelState.safeInsetLeftPx != left) panelState.safeInsetLeftPx = left
                    if (panelState.safeInsetTopPx != top) panelState.safeInsetTopPx = top
                    if (panelState.safeInsetRightPx != right) panelState.safeInsetRightPx = right
                    if (panelState.safeInsetBottomPx != bottom) panelState.safeInsetBottomPx = bottom
                    @Suppress("DEPRECATION")
                    return insets.consumeSystemWindowInsets()
                }
            }

            override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
                super.onLayout(changed, left, top, right, bottom)
                updateGestureExclusion()
            }

            fun updateGestureExclusion() {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    if (!isWindowFullScreen && width > 0 && height > 0) {
                        systemGestureExclusionRects = listOf(
                            android.graphics.Rect(0, 0, width, height)
                        )
                    } else {
                        systemGestureExclusionRects = emptyList()
                    }
                }
            }

            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                    if (isPanelExpanded && !panelState.editMode) {
                        collapsePanel()
                        return true
                    }
                }
                if (isPanelExpanded) {
                    val dm = resources.displayMetrics
                    val edgeSlopPx = 32f * dm.density
                    val isNearEdge = ev.rawX <= edgeSlopPx || ev.rawX >= (dm.widthPixels - edgeSlopPx)

                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            if (isNearEdge) {
                                edgeSwipeStartX = ev.rawX
                                edgeSwipeStartY = ev.rawY
                                isEdgeBackPending = true
                            } else {
                                isEdgeBackPending = false
                            }
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (isEdgeBackPending) {
                                val dx = abs(ev.rawX - edgeSwipeStartX)
                                val dy = abs(ev.rawY - edgeSwipeStartY)
                                val triggerPx = 36f * dm.density
                                if (dx >= triggerPx && dx > dy * 1.4f) {
                                    isEdgeBackPending = false
                                    handleBackPress()
                                    val cancelEv = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
                                    super.dispatchTouchEvent(cancelEv)
                                    runCatching { cancelEv.recycle() }
                                    return true
                                }
                            }
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            isEdgeBackPending = false
                        }
                    }
                }

                // When collapsed into the edge bar, handle touch directly in screen coordinates
                // so inward swipes immediately open the sidepanel without triggering system Back or notifications.
                if (!isWindowFullScreen && !isPanelExpanded) {
                    val dm = resources.displayMetrics
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            downRawX = ev.rawX
                            downRawY = ev.rawY
                            startVertY = currentVerticalY
                            gestureMode = 0
                            isHandlePressed = true
                            parent?.requestDisallowInterceptTouchEvent(true)
                            return true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dxInward = if (sideSetting == "left") {
                                ev.rawX - downRawX
                            } else {
                                downRawX - ev.rawX
                            }
                            val dy = ev.rawY - downRawY
                            val triggerDp = (14f - (barSensitivity / 100f) * 9f).coerceIn(4f, 13f)
                            val triggerPx = triggerDp * dm.density

                            if (gestureMode == 0) {
                                if (dxInward >= triggerPx && dxInward >= abs(dy) * 0.35f) {
                                    gestureMode = 1
                                    isHandlePressed = false
                                    expandPanel()
                                    return true
                                } else if (abs(dy) >= 22f * dm.density && abs(dy) > dxInward * 2.0f) {
                                    gestureMode = 2
                                }
                            }

                            if (gestureMode == 2) {
                                val barPx = (computeHandleBarHeightDp() * dm.density).roundToInt()
                                val screenH = getCurrentScreenBounds().height().coerceAtLeast(1)
                                val newY = (startVertY + dy).roundToInt()
                                    .coerceIn(36, (screenH - barPx - 36).coerceAtLeast(36))
                                if (newY != currentVerticalY) {
                                    currentVerticalY = newY
                                    if (isViewAttached && !isWindowFullScreen) {
                                        runCatching {
                                            wm.updateViewLayout(
                                                this,
                                                createHandleLayoutParams(sideSetting == "left", currentVerticalY)
                                            )
                                        }
                                    }
                                }
                            }
                            return true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            isHandlePressed = false
                            if (ev.actionMasked == MotionEvent.ACTION_UP && gestureMode == 0) {
                                val dxInward = if (sideSetting == "left") {
                                    ev.rawX - downRawX
                                } else {
                                    downRawX - ev.rawX
                                }
                                val dy = abs(ev.rawY - downRawY)
                                if (dxInward >= 8f * dm.density && dxInward >= dy * 0.6f) {
                                    gestureMode = 0
                                    expandPanel()
                                    return true
                                }
                            }
                            if (gestureMode == 2) {
                                val screenH = getCurrentScreenBounds().height().coerceAtLeast(1)
                                val pct = ((currentVerticalY.toFloat() / screenH) * 100f)
                                    .roundToInt()
                                    .coerceIn(0, 100)
                                prefs.edit()
                                    .putInt("gamespace_sidepanel_pos_${orientationKey()}", pct)
                                    .putInt("gamespace_sidepanel_pos", pct)
                                    .apply()
                            }
                            gestureMode = 0
                            return true
                        }
                    }
                }
                return super.dispatchTouchEvent(ev)
            }
        }.apply {
            fitsSystemWindows = false
            setViewTreeLifecycleOwner(this@ZXSidePanelService)
            setViewTreeViewModelStoreOwner(this@ZXSidePanelService)
            setViewTreeSavedStateRegistryOwner(this@ZXSidePanelService)
            addView(
                panelComposeView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }

        // Single non-touchable Crosshair overlay window (persists whether sidepanel is open or collapsed)
        val chParams = WindowManager.LayoutParams(
            (120 * resources.displayMetrics.density).roundToInt(),
            (120 * resources.displayMetrics.density).roundToInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            applyFullCutoutMode()
        }
        val chView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@ZXSidePanelService)
            setViewTreeViewModelStoreOwner(this@ZXSidePanelService)
            setViewTreeSavedStateRegistryOwner(this@ZXSidePanelService)
            visibility = if (panelState.crosshair.enabled) View.VISIBLE else View.GONE
            setContent {
                AZenithTheme {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CrosshairReticleCanvas(crosshair = panelState.crosshair)
                    }
                }
            }
        }

        // Single draggable Floating System Monitor window (persists whether sidepanel is open or collapsed)
        val dmMetrics = resources.displayMetrics
        val initBounds: android.graphics.Rect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            wm.currentWindowMetrics.bounds
        } else {
            android.graphics.Rect(0, 0, dmMetrics.widthPixels, dmMetrics.heightPixels)
        }
        val initHudX = if (panelState.hudOffsetX >= 0f) {
            panelState.hudOffsetX.roundToInt().coerceIn(0, (initBounds.width() - (100 * dmMetrics.density).roundToInt()).coerceAtLeast(0))
        } else {
            ((initBounds.width() - (220 * dmMetrics.density)) / 2).roundToInt().coerceAtLeast(16)
        }
        val initHudY = if (panelState.hudOffsetY >= 0f) {
            panelState.hudOffsetY.roundToInt().coerceIn(0, (initBounds.height() - (40 * dmMetrics.density).roundToInt()).coerceAtLeast(0))
        } else {
            (16 * dmMetrics.density).roundToInt()
        }

        val hudParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initHudX
            y = initHudY
            alpha = (panelState.liveMonitor.opacity / 100f).coerceIn(0.2f, 1f)
            applyFullCutoutMode()
            disableWindowMoveAnimation()
        }
        hudLayoutParams = hudParams
        val hudComposeView = ComposeView(this).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            setViewTreeLifecycleOwner(this@ZXSidePanelService)
            setViewTreeViewModelStoreOwner(this@ZXSidePanelService)
            setViewTreeSavedStateRegistryOwner(this@ZXSidePanelService)
            setContent {
                AZenithTheme {
                    FloatingOverlayScaleFade(
                        visible = hudTargetVisible,
                        onHidden = {
                            if (!hudTargetVisible) {
                                hudView?.visibility = View.GONE
                            }
                        }
                    ) {
                        FloatingMonitorPill(state = panelState, applyAlpha = false)
                    }
                }
            }
        }
        val hView = object : FrameLayout(this) {
            private var startRawX = 0f
            private var startRawY = 0f
            private var origX = 0
            private var origY = 0
            private var isDraggingHud = false

            init {
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
            }

            private fun getScreenBounds(): android.graphics.Rect {
                return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    wm.currentWindowMetrics.bounds
                } else {
                    val dm = resources.displayMetrics
                    android.graphics.Rect(0, 0, dm.widthPixels, dm.heightPixels)
                }
            }

            private fun syncWindowSizeAndPosition(w: Int, h: Int) {
                if (!isAttachedToWindow || isDraggingHud || w <= 0 || h <= 0) return
                val bounds = getScreenBounds()
                val targetW = w.coerceIn(1, bounds.width())
                val targetH = h.coerceIn(1, bounds.height())
                val maxX = (bounds.width() - targetW).coerceAtLeast(0)
                val maxY = (bounds.height() - targetH).coerceAtLeast(0)
                val clampedX = hudParams.x.coerceIn(0, maxX)
                val clampedY = hudParams.y.coerceIn(0, maxY)
                val targetAlpha = (panelState.liveMonitor.opacity / 100f).coerceIn(0.2f, 1f)

                val needsUpdate = hudParams.width != targetW ||
                    hudParams.height != targetH ||
                    hudParams.x != clampedX ||
                    hudParams.y != clampedY ||
                    hudParams.alpha != targetAlpha

                if (needsUpdate) {
                    hudParams.width = targetW
                    hudParams.height = targetH
                    hudParams.x = clampedX
                    hudParams.y = clampedY
                    hudParams.alpha = targetAlpha
                    panelState.hudOffsetX = clampedX.toFloat()
                    panelState.hudOffsetY = clampedY.toFloat()
                    post {
                        if (isAttachedToWindow) {
                            runCatching { wm.updateViewLayout(this, hudParams) }
                        }
                    }
                }
            }

            override fun onAttachedToWindow() {
                super.onAttachedToWindow()
                post {
                    if (isAttachedToWindow && width > 0 && height > 0) {
                        syncWindowSizeAndPosition(width, height)
                    }
                }
            }

            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val bounds = getScreenBounds()
                val unconstrainedWidthSpec = MeasureSpec.makeMeasureSpec(bounds.width(), MeasureSpec.AT_MOST)
                val unconstrainedHeightSpec = MeasureSpec.makeMeasureSpec(bounds.height(), MeasureSpec.AT_MOST)
                super.onMeasure(unconstrainedWidthSpec, unconstrainedHeightSpec)
                syncWindowSizeAndPosition(measuredWidth, measuredHeight)
            }

            override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
                super.onSizeChanged(w, h, oldw, oldh)
                syncWindowSizeAndPosition(w, h)
            }

            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startRawX = ev.rawX
                        startRawY = ev.rawY
                        origX = hudParams.x
                        origY = hudParams.y
                        isDraggingHud = true
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val bounds = getScreenBounds()
                        val maxX = (bounds.width() - width).coerceAtLeast(0)
                        val maxY = (bounds.height() - height).coerceAtLeast(0)
                        val rawTargetX = (origX + (ev.rawX - startRawX)).roundToInt()
                        val rawTargetY = (origY + (ev.rawY - startRawY)).roundToInt()
                        val clampedX = rawTargetX.coerceIn(0, maxX)
                        val clampedY = rawTargetY.coerceIn(0, maxY)
                        if (clampedX != hudParams.x || clampedY != hudParams.y) {
                            hudParams.x = clampedX
                            hudParams.y = clampedY
                            runCatching { wm.updateViewLayout(this, hudParams) }
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        isDraggingHud = false
                        if (isAttachedToWindow) {
                            runCatching { wm.updateViewLayout(this, hudParams) }
                        }
                        panelState.hudOffsetX = hudParams.x.toFloat()
                        panelState.hudOffsetY = hudParams.y.toFloat()
                        // Save HUD position per-orientation so it survives rotation.
                        val hudKey = orientationKey()
                        prefs.edit()
                            .putFloat("gs_hud_offset_x_$hudKey", hudParams.x.toFloat())
                            .putFloat("gs_hud_offset_y_$hudKey", hudParams.y.toFloat())
                            .apply()
                        panelState.saveWidgetLayoutPreferences()
                        return true
                    }
                }
                return super.dispatchTouchEvent(ev)
            }
        }.apply {
            setViewTreeLifecycleOwner(this@ZXSidePanelService)
            setViewTreeViewModelStoreOwner(this@ZXSidePanelService)
            setViewTreeSavedStateRegistryOwner(this@ZXSidePanelService)
            visibility = if (panelState.floatingHudVisible) View.VISIBLE else View.GONE
            addView(
                hudComposeView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val recComposeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@ZXSidePanelService)
            setViewTreeViewModelStoreOwner(this@ZXSidePanelService)
            setViewTreeSavedStateRegistryOwner(this@ZXSidePanelService)
            setContent {
                AZenithTheme {
                    FloatingOverlayScaleFade(
                        visible = recTargetVisible,
                        onHidden = {
                            if (!recTargetVisible) {
                                screenRecIndicatorView?.visibility = View.GONE
                            }
                        }
                    ) {
                        ScreenRecordFloatingIndicator(
                            state = panelState,
                            onStopClick = { stopScreenRecording() }
                        )
                    }
                }
            }
        }

        val recInitBounds = getCurrentScreenBounds()
        val recDensity = resources.displayMetrics.density
        val recParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            hudParams.type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (recInitBounds.width() - (136 * recDensity).roundToInt()).coerceAtLeast(16)
            y = (28 * recDensity).roundToInt()
            applyFullCutoutMode()
            disableWindowMoveAnimation()
        }
        screenRecIndicatorParams = recParams

        val recView = object : FrameLayout(this) {
            private var startRawX = 0f
            private var startRawY = 0f
            private var origX = 0
            private var origY = 0
            private var dragging = false
            private val touchSlopPx = 8f * resources.displayMetrics.density

            init {
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
            }

            override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startRawX = ev.rawX
                        startRawY = ev.rawY
                        origX = recParams.x
                        origY = recParams.y
                        dragging = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (abs(ev.rawX - startRawX) > touchSlopPx || abs(ev.rawY - startRawY) > touchSlopPx) {
                            dragging = true
                            return true
                        }
                    }
                }
                return super.onInterceptTouchEvent(ev)
            }

            override fun onTouchEvent(ev: MotionEvent): Boolean {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        val bounds = getCurrentScreenBounds()
                        val maxX = (bounds.width() - width).coerceAtLeast(0)
                        val maxY = (bounds.height() - height).coerceAtLeast(0)
                        recParams.x = (origX + (ev.rawX - startRawX)).roundToInt().coerceIn(0, maxX)
                        recParams.y = (origY + (ev.rawY - startRawY)).roundToInt().coerceIn(0, maxY)
                        if (isAttachedToWindow) {
                            runCatching { wm.updateViewLayout(this, recParams) }
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        dragging = false
                        return true
                    }
                }
                return super.onTouchEvent(ev)
            }
        }.apply {
            setViewTreeLifecycleOwner(this@ZXSidePanelService)
            setViewTreeViewModelStoreOwner(this@ZXSidePanelService)
            setViewTreeSavedStateRegistryOwner(this@ZXSidePanelService)
            visibility = if (panelState.isScreenRecording) View.VISIBLE else View.GONE
            addView(
                recComposeView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val touchRecComposeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@ZXSidePanelService)
            setViewTreeViewModelStoreOwner(this@ZXSidePanelService)
            setViewTreeSavedStateRegistryOwner(this@ZXSidePanelService)
            setContent {
                AZenithTheme {
                    FloatingOverlayScaleFade(
                        visible = touchRecPillTargetVisible,
                        onHidden = {
                            if (!touchRecPillTargetVisible) {
                                touchRecPillView?.visibility = View.GONE
                            }
                        }
                    ) {
                        TouchRecordFloatingPill(
                            state = panelState,
                            onStop = { stopTouchRecord(cancel = false) },
                            onCancel = {
                                if (panelState.touchRecPhase == TouchRecPhase.REVIEW) {
                                    discardPendingTouchRecord()
                                } else {
                                    stopTouchRecord(cancel = true)
                                }
                            },
                            onSave = { confirmSavePendingTouchRecord() },
                            onRetry = { retryPendingTouchRecord() }
                        )
                    }
                }
            }
        }

        val touchPillParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            hudParams.type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = (20 * recDensity).roundToInt()
            applyFullCutoutMode()
            disableWindowMoveAnimation()
        }
        touchRecPillParams = touchPillParams

        val touchPillView = FrameLayout(this).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            setViewTreeLifecycleOwner(this@ZXSidePanelService)
            setViewTreeViewModelStoreOwner(this@ZXSidePanelService)
            setViewTreeSavedStateRegistryOwner(this@ZXSidePanelService)
            visibility = if (panelState.touchRecPhase != TouchRecPhase.IDLE) View.VISIBLE else View.GONE
            addView(
                touchRecComposeView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }

        var mainAdded = false
        var chAdded = false
        var hudAdded = false
        var recAdded = false
        var touchPillAdded = false
        try {
            // Fade in sidepanel, crosshair, and live monitor when they appear
            val fadeDuration = zx.azenith.ui.util.FixedMotion.fixedAnimDuration(this, 450L)
            mainContainer.alpha = 0f
            chView.alpha = 0f
            hView.alpha = 0f

            wm.addView(mainContainer, handleParams)
            mainAdded = true
            wm.addView(chView, chParams)
            chAdded = true
            wm.addView(hView, hudParams)
            hudAdded = true
            wm.addView(recView, recParams)
            recAdded = true
            wm.addView(touchPillView, touchPillParams)
            touchPillAdded = true
            rootOverlayView = mainContainer
            crosshairView = chView
            hudView = hView
            screenRecIndicatorView = recView
            touchRecPillView = touchPillView
            isViewAttached = true
            if (panelState.isDisplayFilterModified) {
                applyDisplayFilterDebounced()
            }

            mainContainer.animate().alpha(1f).setDuration(fadeDuration).start()
            chView.animate().alpha(1f).setDuration(fadeDuration).start()
            hView.animate().alpha(1f).setDuration(fadeDuration).start()

            // Show/hide floating recording indicator pill when video screen recording starts/stops
            screenRecObserverJob?.cancel()
            screenRecObserverJob = serviceScope.launch {
                snapshotFlow {
                    !panelState.editMode &&
                        panelState.screenRecFloatingIndicator &&
                        (panelState.isScreenRecording || panelState.screenRecSavedFeedback)
                }.collect { active ->
                    withContext(Dispatchers.Main) {
                        recTargetVisible = active
                        if (active) {
                            screenRecIndicatorView?.visibility = View.VISIBLE
                        }
                    }
                }
            }

            // Show/hide floating touch recording pill and trigger overlays
            touchRecObserverJob?.cancel()
            touchRecObserverJob = serviceScope.launch {
                snapshotFlow {
                    Triple(
                        panelState.touchRecPhase,
                        panelState.editMode,
                        isHandleVisible
                    ) to panelState.touchRecords.map { it.id to it.overlayVisible }
                }.collect { (flags, _) ->
                    val phase = flags.first
                    withContext(Dispatchers.Main) {
                        val pillActive = phase != TouchRecPhase.IDLE
                        touchRecPillTargetVisible = pillActive
                        if (pillActive) {
                            touchRecPillView?.visibility = View.VISIBLE
                        }
                        syncTouchTriggerOverlays()
                    }
                }
            }

            // Dynamically update window layout when switching between sidepanel and full-screen edit mode
            editModeObserverJob?.cancel()
            editModeObserverJob = serviceScope.launch {
                snapshotFlow { panelState.editMode }
                    .collect { _ ->
                        withContext(Dispatchers.Main) {
                            if (isViewAttached && isWindowFullScreen) {
                                updateExpandedWindowAppearance()
                            }
                        }
                    }
            }

            // Dynamically re-measure and update window layout when live monitor configuration or scale changes
            liveMonitorObserverJob?.cancel()
            liveMonitorObserverJob = serviceScope.launch {
                snapshotFlow { panelState.liveMonitor }
                    .collect { lm ->
                        withContext(Dispatchers.Main) {
                            val currentHudView = hudView
                            val currentHudParams = hudLayoutParams
                            if (isViewAttached && currentHudView != null && currentHudView.isAttachedToWindow && currentHudParams != null) {
                                val targetAlpha = (lm.opacity / 100f).coerceIn(0.4f, 1f)
                                currentHudParams.alpha = targetAlpha
                                hudComposeView.requestLayout()
                                currentHudView.requestLayout()
                                runCatching {
                                    wm.updateViewLayout(currentHudView, currentHudParams)
                                }
                            }
                        }
                    }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            if (touchPillAdded) runCatching { wm.removeView(touchPillView) }
            if (recAdded) runCatching { wm.removeView(recView) }
            if (hudAdded) runCatching { wm.removeView(hView) }
            if (chAdded) runCatching { wm.removeView(chView) }
            if (mainAdded) runCatching { wm.removeView(mainContainer) }
            hudLayoutParams = null
            screenRecIndicatorParams = null
            touchRecPillParams = null
        }
    }

    private fun detachOverlay() {
        windowTransitionJob?.cancel()
        windowTransitionJob = null
        editModeObserverJob?.cancel()
        editModeObserverJob = null
        liveMonitorObserverJob?.cancel()
        liveMonitorObserverJob = null
        screenRecObserverJob?.cancel()
        screenRecObserverJob = null
        touchRecObserverJob?.cancel()
        touchRecObserverJob = null

        removeAllTouchTriggerOverlays()
        if (!isViewAttached) return
        touchRecPillView?.let { view -> runCatching { windowManager?.removeView(view) } }
        screenRecIndicatorView?.let { view -> runCatching { windowManager?.removeView(view) } }
        crosshairView?.let { view -> runCatching { windowManager?.removeView(view) } }
        hudView?.let { view -> runCatching { windowManager?.removeView(view) } }
        rootOverlayView?.let { view -> runCatching { windowManager?.removeView(view) } }
        touchRecPillView = null
        touchRecPillParams = null
        screenRecIndicatorView = null
        screenRecIndicatorParams = null
        crosshairView = null
        hudView = null
        hudLayoutParams = null
        rootOverlayView = null
        isViewAttached = false
        isWindowFullScreen = false
        restoreSystemOverrides()
    }

    private fun hasFloatingWindows(): Boolean =
        floatingAppManager?.sessions?.isNotEmpty() == true

    private fun terminateServiceImmediately() {
        pendingLaunchPkg = null
        pendingLaunchGraceUntilMs = 0L
        activeGamePackage = null
        panelState.activeGamePackage = null
        activeGameLabel = null
        synchronized(appsOpenedFromAzenith) {
            appsOpenedFromAzenith.clear()
        }
        stopFpsChoreographer()
        isHandleVisible = false
        isPanelExpanded = false
        isWindowFullScreen = false
        resetGestureLockIfActive()
        if (panelState.isScreenRecording) {
            stopScreenRecording(showToast = false)
        }
        if (panelState.touchRecPhase == TouchRecPhase.REVIEW) {
            discardPendingTouchRecord()
        } else if (panelState.touchRecPhase != TouchRecPhase.IDLE) {
            stopTouchRecord(cancel = true)
        }
        stopTouchPlayback()
        detachOverlay()
        floatingAppManager?.destroyAllSessions()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(NOTIFICATION_ID)
        stopSelf()
    }

    /** @return true when the service was actually torn down. Runs blocking checks on Dispatchers.IO. */
    private suspend fun stopServiceIfIdle(rootGranted: Boolean? = null): Boolean {
        val shouldTerminate = withContext(Dispatchers.IO) {
            val activeFloating = hasFloatingWindows() && floatingAppManager?.isOverlaysHidden() != true
            if (isForceSidepanelEnabled() || activeFloating || panelState.isScreenRecording) return@withContext false
            if (System.currentTimeMillis() < pendingLaunchGraceUntilMs) return@withContext false

            val rooted = rootGranted ?: checkRootGranted()

            // Check if daemon/gameinfo has an active game whose process is alive
            if (isGameActiveInGameInfo(rooted)) return@withContext false

            // Check if currently recorded activeGamePackage is still running
            val currentActive = activeGamePackage
            if (!currentActive.isNullOrBlank() && isPackageRunning(currentActive, rooted)) {
                return@withContext false
            }

            // Clean up closed games from appsOpenedFromAzenith and check if any remain
            val anyLaunchedRunning = synchronized(appsOpenedFromAzenith) {
                appsOpenedFromAzenith.removeAll { !isPackageRunning(it, rooted) }
                appsOpenedFromAzenith.isNotEmpty()
            }
            !anyLaunchedRunning
        }

        if (shouldTerminate) {
            withContext(Dispatchers.Main) {
                terminateServiceImmediately()
            }
            return true
        }
        return false
    }

    private fun resolveActiveGameFromDaemon(rootGranted: Boolean): String? {
        if (AZenithIpcClient.sysDaemonConnected.value) {
            val info = AZenithIpcClient.gameInfo.value
            if (info.isActive && info.packageName.isNotBlank()) {
                val alive = (info.pid > 0 && runCatching { File("/proc/${info.pid}").exists() }.getOrDefault(false)) ||
                    isPackageRunning(info.packageName, rootGranted)
                if (alive) return info.packageName
            }
        }
        for ((path, allowSu) in listOf(APP_GAMEINFO_PATH to false, DAEMON_GAMEINFO_PATH to rootGranted)) {
            val raw = telemetryCollector.readFileTextDirectOrSu(path, allowSu) ?: continue
            val firstLine = raw.lineSequence().firstOrNull()?.trim().orEmpty()
            if (firstLine.isEmpty() || firstLine.equals("NULL", ignoreCase = true)) continue
            val parts = firstLine.split(Regex("\\s+"))
            val pkg = parts.getOrNull(0)?.trim().orEmpty()
            if (pkg.isEmpty() || pkg.equals("NULL", ignoreCase = true)) continue
            val pid = parts.getOrNull(1)?.toIntOrNull() ?: -1
            val alive = (pid > 0 && runCatching { File("/proc/$pid").exists() }.getOrDefault(false)) ||
                isPackageRunning(pkg, rootGranted)
            if (alive) return pkg
        }
        val statusText = AZenithIpcClient.systemStatusRaw.value
            .takeIf { AZenithIpcClient.sysDaemonConnected.value && it.isNotBlank() }
            ?: telemetryCollector.readFileTextDirectOrSu(APP_STATUS_MIRROR_PATH, false)
            ?: telemetryCollector.readFileTextDirectOrSu(APP_STATUS_PATH, rootGranted)
        val focusedLine = statusText?.lineSequence()?.firstOrNull { it.startsWith("focused_app ") }
        return focusedLine?.substringAfter("focused_app ")?.substringBefore(" ")?.trim()
            ?.takeIf { it.isNotEmpty() && it != "unknown" && it != "none" }
    }

    private fun isGameActiveInGameInfo(rootGranted: Boolean): Boolean {
        if (AZenithIpcClient.sysDaemonConnected.value) {
            val info = AZenithIpcClient.gameInfo.value
            if (!info.isActive) return false
            if (info.pid > 0) {
                val procAlive = try {
                    File("/proc/${info.pid}").exists()
                } catch (_: Exception) {
                    false
                }
                if (procAlive) return true
            }
            return isPackageRunning(info.packageName, rootGranted)
        }
        return isGameInfoFileActive(APP_GAMEINFO_PATH, false) ||
            isGameInfoFileActive(DAEMON_GAMEINFO_PATH, rootGranted)
    }

    private fun isGameInfoFileActive(path: String, allowSu: Boolean): Boolean {
        val raw = telemetryCollector.readFileTextDirectOrSu(path, allowSu) ?: return false
        val firstLine = raw.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: return false
        val parts = firstLine.split(Regex("\\s+"))
        val pkg = parts.getOrNull(0)?.takeIf { it.isNotEmpty() } ?: return false
        if (pkg.equals("NULL", ignoreCase = true)) return false

        val pid = parts.getOrNull(1)?.toLongOrNull()
        if (pid != null && pid > 0) {
            val procAlive = try {
                File("/proc/$pid").exists()
            } catch (_: Exception) {
                false
            }
            if (procAlive) return true
        }

        return isPackageRunning(pkg, checkRootGranted())
    }

    private fun isPackageRunning(pkg: String, rootGranted: Boolean): Boolean {
        if (pkg.isBlank() || pkg == packageName) return false
        val activeGame = AZenithIpcClient.gameInfo.value
        if (activeGame.isActive && activeGame.packageName == pkg) return true
        return try {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val running = am?.runningAppProcesses?.any {
                it.processName == pkg || it.processName.startsWith("$pkg:")
            } == true
            if (running) return true
            val p = Runtime.getRuntime().exec(arrayOf("pidof", pkg))
            val line = p.inputStream.bufferedReader().readLine()
            p.waitFor()
            !line.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    private var backInvokedCallback: Any? = null

    private fun handleBackPress() {
        if (panelState.activeSubscreen != null) {
            panelState.closeSubscreen()
        } else if (panelState.editMode) {
            panelState.editMode = false
        } else {
            collapsePanel()
        }
    }

    private fun registerBackInvokedCallback(view: View) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (backInvokedCallback == null) {
                val callback = android.window.OnBackInvokedCallback {
                    handleBackPress()
                }
                backInvokedCallback = callback
                runCatching {
                    view.findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(
                        android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                        callback
                    )
                }
            }
        }
    }

    private fun unregisterBackInvokedCallback(view: View) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val callback = backInvokedCallback as? android.window.OnBackInvokedCallback
            if (callback != null) {
                runCatching {
                    view.findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(callback)
                }
                backInvokedCallback = null
            }
        }
    }

    private fun expandPanel() {
        if (isPanelExpanded) return
        refreshGestureLockFeatureEnabled()
        syncInitialAudioAndBrightness()
        panelState.blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            windowManager?.isCrossWindowBlurEnabled == true
        val view = rootOverlayView ?: return
        val wm = windowManager ?: return
        windowTransitionJob?.cancel()
        try {
            isWindowFullScreen = true
            wm.updateViewLayout(view, createExpandedLayoutParams())
            view.isFocusable = true
            view.isFocusableInTouchMode = true
            view.requestFocus()
            registerBackInvokedCallback(view)
            windowTransitionJob = serviceScope.launch {
                // Allow WindowManager 1 frame to expand surface before starting smooth morph animation
                delay(16)
                isPanelExpanded = true
                syncFpsStreamSubscription()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun collapsePanel() {
        if (!isPanelExpanded && !isWindowFullScreen) return
        val v = rootOverlayView
        if (v != null) {
            unregisterBackInvokedCallback(v)
            v.clearFocus()
            v.isFocusable = false
            v.isFocusableInTouchMode = false
        }
        panelState.cancelWidgetDrag()
        if (panelState.editMode) {
            panelState.editMode = false
        }
        isPanelExpanded = false
        syncFpsStreamSubscription()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val view = rootOverlayView
            val params = view?.layoutParams as? WindowManager.LayoutParams
            if (params != null && (params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND) != 0) {
                params.flags = params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
                params.setBlurBehindRadius(0)
                runCatching { windowManager?.updateViewLayout(view, params) }
            }
        }
        windowTransitionJob?.cancel()
        windowTransitionJob = serviceScope.launch {
            // Wait for the morph-to-bar spring animation to settle before shrinking window bounds
            delay(330)
            if (!isPanelExpanded && isViewAttached) {
                val view = rootOverlayView ?: return@launch
                val wm = windowManager ?: return@launch
                try {
                    isWindowFullScreen = false
                    val handleLp = createHandleLayoutParams(sideSetting == "left", currentVerticalY)
                    wm.updateViewLayout(view, handleLp)
                    view.post {
                        if (!isWindowFullScreen && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val w = view.width.takeIf { it > 0 } ?: handleLp.width
                            val h = view.height.takeIf { it > 0 } ?: handleLp.height
                            if (w > 0 && h > 0) {
                                view.systemGestureExclusionRects = listOf(
                                    android.graphics.Rect(0, 0, w, h)
                                )
                            }
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    private fun WindowManager.LayoutParams.applyFullCutoutMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun WindowManager.LayoutParams.disableWindowMoveAnimation() {
        windowAnimations = 0
        runCatching {
            val field = WindowManager.LayoutParams::class.java.getField("privateFlags")
            val current = field.getInt(this)
            // WindowManager.LayoutParams.PRIVATE_FLAG_NO_MOVE_ANIMATION (0x00000040)
            field.setInt(this, current or 0x00000040)
        }
    }

    private fun createHandleLayoutParams(isLeft: Boolean, yPx: Int): WindowManager.LayoutParams {
        val density = resources.displayMetrics.density
        val barHeightDp = computeHandleBarHeightDp()
        val targetWidth = ((panelState.panelBarThickness + 26).coerceAtLeast(32) * density).roundToInt()
        val targetHeight = ((barHeightDp + 32f) * density).roundToInt()

        return WindowManager.LayoutParams(
            targetWidth,
            targetHeight,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or (if (isLeft) Gravity.START else Gravity.END)
            y = yPx
            x = 0
            applyFullCutoutMode()
            disableWindowMoveAnimation()
        }
    }

    private fun updateExpandedWindowAppearance() {
        if (!isWindowFullScreen) return
        val view = rootOverlayView ?: return
        val wm = windowManager ?: return
        runCatching {
            wm.updateViewLayout(view, createExpandedLayoutParams())
        }
    }

    private fun createExpandedLayoutParams(): WindowManager.LayoutParams {
        val dm = resources.displayMetrics
        val isLeft = sideSetting == "left"
        val isPortrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        val targetWidth = if (panelState.editMode || isPortrait) {
            WindowManager.LayoutParams.MATCH_PARENT
        } else {
            val panelWidthDp = 468f
            min((panelWidthDp * dm.density).roundToInt(), dm.widthPixels)
        }

        @Suppress("DEPRECATION")
        val panelFlags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR

        return WindowManager.LayoutParams(
            targetWidth,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            panelFlags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or (if (isLeft) Gravity.START else Gravity.END)
            x = 0
            y = 0
            val shouldBlur = !panelState.editMode && panelState.blurSupported && panelState.panelBlur > 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (shouldBlur) {
                    flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                    setBlurBehindRadius((panelState.panelBlur * dm.density).roundToInt())
                } else {
                    flags = flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
                    setBlurBehindRadius(0)
                }
            }
            applyFullCutoutMode()
            disableWindowMoveAnimation()
        }
    }

    private fun checkRootGranted(): Boolean {
        return AZenithIpcClient.daemonConnected.value || AZenithIpcClient.getDaemonInfo() != null
    }

    private fun isTransientOverlayPackage(pkg: String): Boolean {
        return pkg in TRANSIENT_OVERLAY_PACKAGES
    }

    private fun queryForegroundPackageFromUsageStats(nowMs: Long): String? {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return lastUsageForegroundPkg
        val lookbackMs = if (lastUsageForegroundPkg == null) 600_000L else 15_000L
        val events = runCatching { usm.queryEvents(nowMs - lookbackMs, nowMs) }.getOrNull()
            ?: return lastUsageForegroundPkg
        val event = UsageEvents.Event()
        var latestTs = lastUsageEventTs
        var latestPkg = lastUsageForegroundPkg
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                val pkg = event.packageName
                val isHostedFloatingApp = floatingAppManager?.isPackageHosted(pkg) == true ||
                    floatingAppManager?.sessions?.any { it.packageName == pkg } == true
                if (!pkg.isNullOrBlank() &&
                    pkg != "android" &&
                    pkg != "com.android.systemui" &&
                    pkg != "com.android.permissioncontroller" &&
                    pkg != "com.google.android.permissioncontroller" &&
                    !isHostedFloatingApp &&
                    event.timeStamp >= latestTs
                ) {
                    latestTs = event.timeStamp
                    latestPkg = pkg
                }
            }
        }
        lastUsageEventTs = latestTs
        lastUsageForegroundPkg = latestPkg
        return latestPkg
    }

    private fun startAppMonitorWatcher() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch(Dispatchers.IO) {
            while (isActive) {
                try {
                    val rootGranted = checkRootGranted()
                    if (rootGranted) {
                        telemetryCollector.unlockSysfsOnceWithRoot(packageName)
                    }
                    val nowMs = System.currentTimeMillis()
                    val inLaunchGrace = nowMs < pendingLaunchGraceUntilMs

                    val hasFloatingWindows = floatingAppManager?.sessions?.isNotEmpty() == true
                    if (wasFloatingWindowsOpen && !hasFloatingWindows) {
                        // The game behind the floating windows needs a beat to be resumed again;
                        // sampling that gap would tear the game panel down with the last window.
                        floatingTeardownGraceUntilMs = nowMs + 2_500L
                    }
                    wasFloatingWindowsOpen = hasFloatingWindows

                    val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                    var screenAwake = pm?.isInteractive ?: true
                    var focusedPkg: String? = null

                    val daemonRunning = PropertyUtils.get("sys.azenith.state", "") == "running"
                    if (daemonRunning || AZenithIpcClient.sysDaemonConnected.value) {
                        val statusText = AZenithIpcClient.systemStatusRaw.value
                            .takeIf { AZenithIpcClient.sysDaemonConnected.value && it.isNotBlank() }
                            ?: telemetryCollector.readFileTextDirectOrSu(APP_STATUS_MIRROR_PATH, false)
                            ?: telemetryCollector.readFileTextDirectOrSu(APP_STATUS_PATH, rootGranted)
                        if (!statusText.isNullOrBlank()) {
                            val focusedLine = statusText.lineSequence().firstOrNull { it.startsWith("focused_app ") }
                            focusedPkg = focusedLine?.substringAfter("focused_app ")?.substringBefore(" ")?.trim()
                                ?.takeIf { it.isNotEmpty() && it != "unknown" && it != "none" }
                            val screenAwakeLine = statusText.lineSequence().firstOrNull { it.startsWith("screen_awake ") }
                            if (screenAwakeLine != null) {
                                screenAwake = screenAwakeLine.substringAfter("screen_awake ").trim() != "0"
                            }
                        }
                    }

                    if (focusedPkg == null) {
                        focusedPkg = queryForegroundPackageFromUsageStats(nowMs)
                    }

                    if (!focusedPkg.isNullOrBlank()) {
                        // Master gate: disabled (default) blocks auto-show,
                        // except when the force check explicitly allows it.
                        val forceSidepanel = isForceSidepanelEnabled()
                        val sidepanelEnabled = prefs.getBoolean(PREF_SIDEPANEL_ENABLED, false) || forceSidepanel
                        val isHostedFloatingApp = sidepanelEnabled &&
                            (floatingAppManager?.isPackageHosted(focusedPkg) == true ||
                                floatingAppManager?.sessions?.any { it.packageName == focusedPkg } == true)
                        val isPendingFloatingLaunch = sidepanelEnabled &&
                            nowMs < pendingFloatingLaunchGraceUntilMs &&
                            focusedPkg == pendingFloatingLaunchPkg
                        val isHomeLauncher = isLauncherPackage(focusedPkg)
                        val isConfiguredGame = focusedPkg != packageName &&
                            !isHomeLauncher &&
                            (isConfiguredAzGame(focusedPkg, rootGranted) || appsOpenedFromAzenith.contains(focusedPkg) || (inLaunchGrace && focusedPkg == pendingLaunchPkg))

                        val shouldShowForForeground = sidepanelEnabled &&
                            (isConfiguredGame || (forceSidepanel && !isHomeLauncher && focusedPkg != packageName))

                        val isTransientOverlay = (isHandleVisible || isViewAttached || hasFloatingWindows) &&
                            isTransientOverlayPackage(focusedPkg)

                        val hasVisibleFloatingWindows = hasFloatingWindows &&
                            floatingAppManager?.isOverlaysHidden() != true
                        val isActiveFloatingContext = sidepanelEnabled &&
                            hasVisibleFloatingWindows &&
                            !isHomeLauncher &&
                            focusedPkg != packageName &&
                            isGameActiveInGameInfo(rootGranted)

                        if (screenAwake && (isHostedFloatingApp || isPendingFloatingLaunch || isTransientOverlay || isActiveFloatingContext)) {
                            withContext(Dispatchers.Main) {
                                floatingAppManager?.setOverlaysHidden(false)
                                attachOverlayIfNeeded()
                                isHandleVisible = true
                                startFpsChoreographer()
                            }
                        } else if (screenAwake && shouldShowForForeground) {
                            val switchedGame = activeGamePackage != focusedPkg
                            val label = if (switchedGame || activeGameLabel == null) resolveAppLabel(focusedPkg) else activeGameLabel
                            withContext(Dispatchers.Main) {
                                sideSetting = prefs.getString("gamespace_sidepanel_side", "left") ?: "left"
                                if (switchedGame) {
                                    activeGamePackage = focusedPkg
                                    panelState.activeGamePackage = focusedPkg
                                    syncTouchTriggerOverlays()
                                    activeGameLabel = label
                                    panelState.loadForApp(focusedPkg)
                                }
                                floatingAppManager?.setOverlaysHidden(false)
                                attachOverlayIfNeeded()
                                isHandleVisible = true
                                startFpsChoreographer()
                            }
                        } else if (screenAwake && nowMs < floatingTeardownGraceUntilMs) {
                            // Last floating window just closed: hold the panel until the game
                            // behind it is resumed, or it vanishes with the floating app.
                        } else {
                            wasFloatingWindowsOpen = false
                            floatingTeardownGraceUntilMs = 0L
                            withContext(Dispatchers.Main) {
                                if (hasFloatingWindows) {
                                    floatingAppManager?.setOverlaysHidden(true)
                                }
                                if (isHandleVisible || isViewAttached) {
                                    stopFpsChoreographer()
                                    isHandleVisible = false
                                    isPanelExpanded = false
                                    isWindowFullScreen = false
                                    detachOverlay()
                                }
                                // The overlay may stay detached while the game is in the
                                // background, but only gameinfo can end the service. Keep the
                                // launch grace intact until it expires so stopServiceIfIdle()
                                // cannot tear down a service that is still within that window.
                                if (nowMs - lastIdleCheckMs >= 5_000L) {
                                    lastIdleCheckMs = nowMs
                                    if (!stopServiceIfIdle(rootGranted)) {
                                        if (nowMs >= pendingLaunchGraceUntilMs) {
                                            pendingLaunchPkg = null
                                            pendingLaunchGraceUntilMs = 0L
                                        }
                                    }
                                }
                            }
                        }
                    } else if (!screenAwake) {
                        if (isHandleVisible || isViewAttached) {
                            withContext(Dispatchers.Main) {
                                stopFpsChoreographer()
                                isHandleVisible = false
                                isPanelExpanded = false
                                isWindowFullScreen = false
                                detachOverlay()
                            }
                        }
                    }
                } catch (_: Exception) {
                }
                delay(550L)
            }
        }
    }

    private fun isLauncherPackage(pkg: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolve = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            resolve?.activityInfo?.packageName == pkg
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Strictly checks whether [pkg] is enabled in AZenith's configured game list
     * (`/data/adb/.config/AZenith/gamelist/azenithApplist.json` or `ApplistViewmodel.apps`).
     * Never falls back to `ApplicationInfo.CATEGORY_GAME` so non-AZenith apps never trigger the overlay.
     */
    private fun isConfiguredAzGame(pkg: String, rootGranted: Boolean): Boolean {
        if (pkg.isBlank() || pkg == packageName) return false

        if (appsOpenedFromAzenith.contains(pkg)) {
            return true
        }

        val inMemoryApps = ApplistViewmodel.apps
        if (inMemoryApps.any { it.packageName == pkg && it.isEnabledInConfig }) {
            return true
        }

        val now = System.currentTimeMillis()
        if (now - cachedApplistTimestampMs > 1_500L) {
            cachedApplistTimestampMs = now
            try {
                val raw = telemetryCollector.readFileTextDirectOrSu(APP_APPLIST_PATH, false)
                    ?: telemetryCollector.readFileTextDirectOrSu(APPLIST_PATH, rootGranted)
                if (!raw.isNullOrBlank()) {
                    val json = JSONObject(raw)
                    val parsed = HashSet<String>()
                    val keys = json.keys()
                    while (keys.hasNext()) {
                        parsed.add(keys.next())
                    }
                    cachedApplistPackages = parsed
                } else {
                    cachedApplistPackages = emptySet()
                }
            } catch (_: Exception) {
            }
        }
        if (cachedApplistPackages.contains(pkg)) {
            return true
        }

        return prefs.contains("gs_app_${pkg}_lm_enabled") ||
            prefs.contains("gs_app_${pkg}_ch_enabled") ||
            prefs.contains("gs_app_${pkg}_disp_filter")
    }

    private fun resolveAppLabel(pkg: String): String {
        return try {
            val pm = packageManager
            val info = pm.getApplicationInfo(pkg, 0)
            info.loadLabel(pm).toString()
        } catch (_: Exception) {
            pkg
        }
    }

    private fun syncFpsStreamSubscription() {
        val wanted = fpsTrackingActive &&
            (isPanelExpanded || hudTargetVisible || panelState.floatingHudVisible)
        AZenithIpcClient.setFpsStreamWanted("sidepanel", wanted)
    }

    private fun startIpcStateCollectors() {
        AZenithIpcClient.ensureConnected()
        ipcSyncJob?.cancel()
        ipcSyncJob = serviceScope.launch(Dispatchers.IO) {
            launch {
                AZenithIpcClient.profileMode.collect { mode ->
                    if (!AZenithIpcClient.daemonConnected.value) return@collect
                    val code = mode.toString()
                    if (code !in listOf("0", "1", "2", "3")) return@collect
                    val mapped = when (code) {
                        "3" -> "saving"
                        "2" -> "balanced"
                        "1" -> "performance"
                        else -> null
                    }
                    withContext(Dispatchers.Main) {
                        panelState.currentProfileCode = code
                        if (mapped != null) panelState.activeProfile = mapped
                    }
                }
            }
            launch {
                AZenithIpcClient.autoMode.collect { mode ->
                    if (!AZenithIpcClient.daemonConnected.value) return@collect
                    val auto = mode == 1
                    withContext(Dispatchers.Main) {
                        panelState.isAutoMode = auto
                    }
                }
            }
            launch {
                AZenithIpcClient.fps.collect { sample ->
                    if (!AZenithIpcClient.sysDaemonConnected.value || !fpsTrackingActive) return@collect
                    if (sample.fps <= 0 || sample.timestampMs <= 0L) return@collect
                    if (System.currentTimeMillis() - sample.timestampMs > 3_000L) return@collect
                    val cap = panelState.fpsCap.coerceAtLeast(60)
                    val clamped = sample.fps.coerceIn(1, cap)
                    withContext(Dispatchers.Main) {
                        panelState.currentFps = clamped
                        fpsHasReading = true
                    }
                }
            }
        }
    }

    private fun startFpsChoreographer() {
        if (fpsTrackingActive) return
        fpsTrackingActive = true
        syncFpsStreamSubscription()
        updateDisplayRefreshRateCap()
        fpsSamplerJob?.cancel()
        fpsSamplerJob = serviceScope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(1_000L)
                val pkg = activeGamePackage
                if (pkg.isNullOrBlank()) {
                    continue
                }
                val cap = panelState.fpsCap.coerceAtLeast(60)
                val sampled = telemetryCollector.sampleFps(pkg, checkRootGranted(), cap)
                withContext(Dispatchers.Main) {
                    if (sampled > 0) {
                        panelState.currentFps = sampled
                        fpsHasReading = true
                    }
                }
            }
        }
    }

    private fun stopFpsChoreographer() {
        if (!fpsTrackingActive) return
        fpsTrackingActive = false
        syncFpsStreamSubscription()
        fpsHasReading = false
        fpsSamplerJob?.cancel()
        fpsSamplerJob = null
    }

    private fun updateDisplayRefreshRateCap() {
        runCatching {
            @Suppress("DEPRECATION")
            val display = windowManager?.defaultDisplay ?: return
            val currentRate = display.refreshRate.roundToInt().coerceAtLeast(60)
            val maxRate = display.supportedModes.maxOfOrNull { it.refreshRate.roundToInt() } ?: currentRate
            panelState.fpsCap = maxRate.coerceAtLeast(currentRate)
            if (fpsHasReading && panelState.currentFps > panelState.fpsCap) {
                panelState.currentFps = panelState.fpsCap
            }
        }
    }

    private var volumeReceiver: BroadcastReceiver? = null
    private var brightnessObserver: ContentObserver? = null
    private var gestureLockObserver: ContentObserver? = null
    private var gestureLockApplyJob: Job? = null
    private val gestureLockIpcLock = Any()

    private fun refreshGestureLockFeatureEnabled() {
        val enabled = zx.azenith.ui.subscreens.isGestureHookInstalled(this) &&
            prefs.getBoolean(zx.azenith.ui.subscreens.PREF_EXP_GESTURE_LOCK_ENABLED, false)
        val wasEnabled = panelState.isGestureLockFeatureEnabled
        panelState.isGestureLockFeatureEnabled = enabled
        if (!enabled && (wasEnabled || panelState.antiInterference.any { it.id == "gesture_lock" && it.active })) {
            resetGestureLockIfActive()
        }
    }

    private fun readSystemGestureLockOn(): Boolean {
        val globalOn = runCatching {
            Settings.Global.getInt(contentResolver, "zx_gaming_gesture_lock", 0) == 1
        }.getOrDefault(false)
        if (globalOn) return true
        return runCatching {
            Settings.Secure.getInt(contentResolver, "zx_gaming_gesture_lock", 0) == 1
        }.getOrDefault(false)
    }

    private fun resetGestureLockIfActive() {
        val isActiveUi = panelState.antiInterference.any { it.id == "gesture_lock" && it.active }
        val wasSelf = gestureLockAppliedBySelf
        desiredGestureLockState = false
        gestureLockAppliedBySelf = false
        if (isActiveUi) {
            panelState.setAntiInterferenceActive("gesture_lock", false)
        }
        if (!isActiveUi && !wasSelf) return
        lastSelfGestureLockWriteMs = android.os.SystemClock.uptimeMillis()
        gestureLockApplyJob?.cancel()
        gestureLockApplyJob = null
        Thread {
            synchronized(gestureLockIpcLock) {
                if (!desiredGestureLockState) {
                    AZenithIpcClient.setGestureLock(false)
                }
            }
        }.start()
    }

    private fun registerHardwareSyncObservers() {
        if (volumeReceiver == null) {
            volumeReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    when (intent?.action) {
                        "android.media.VOLUME_CHANGED_ACTION" -> {
                            if (android.os.SystemClock.uptimeMillis() - lastSelfVolumeWriteMs < 350L) return
                            val streamType = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                            if (streamType == AudioManager.STREAM_MUSIC || streamType == -1) {
                                val am = audioManager ?: return
                                val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                                panelState.volume = ((curVol * 100f) / maxVol).roundToInt().coerceIn(0, 100)
                                panelState.muted = curVol == 0
                            }
                        }
                        NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> {
                            if (android.os.SystemClock.uptimeMillis() - lastSelfDndWriteMs < 1500L) return
                            panelState.syncSystemDndState(readSystemDndOn())
                        }
                        Intent.ACTION_SCREEN_OFF -> {
                            resetGestureLockIfActive()
                        }
                    }
                }
            }
            val filter = IntentFilter().apply {
                addAction("android.media.VOLUME_CHANGED_ACTION")
                addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    registerReceiver(volumeReceiver, filter, Context.RECEIVER_EXPORTED)
                } else {
                    registerReceiver(volumeReceiver, filter)
                }
            }
        }

        if (brightnessObserver == null) {
            brightnessObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    super.onChange(selfChange)
                    if (android.os.SystemClock.uptimeMillis() - lastSelfBrightnessWriteMs < 350L) return
                    runCatching {
                        val rawBrightness = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
                        val maxB = resolveMaxScreenBrightness(rawBrightness)
                        panelState.brightness = ((rawBrightness * 100f) / maxB.toFloat()).roundToInt().coerceIn(5, 100)
                    }
                }
            }
            runCatching {
                contentResolver.registerContentObserver(
                    Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
                    false,
                    brightnessObserver!!
                )
            }
        }

        if (gestureLockObserver == null) {
            gestureLockObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    super.onChange(selfChange)
                    if (android.os.SystemClock.uptimeMillis() - lastSelfGestureLockWriteMs < 350L) return
                    val actual = readSystemGestureLockOn()
                    desiredGestureLockState = actual
                    gestureLockAppliedBySelf = actual
                    panelState.setAntiInterferenceActive("gesture_lock", actual)
                }
            }
            runCatching {
                contentResolver.registerContentObserver(
                    Settings.Global.getUriFor("zx_gaming_gesture_lock"),
                    false,
                    gestureLockObserver!!
                )
            }
            runCatching {
                contentResolver.registerContentObserver(
                    Settings.Secure.getUriFor("zx_gaming_gesture_lock"),
                    false,
                    gestureLockObserver!!
                )
            }
        }
    }

    private fun unregisterHardwareSyncObservers() {
        volumeReceiver?.let {
            runCatching { unregisterReceiver(it) }
            volumeReceiver = null
        }
        brightnessObserver?.let {
            runCatching { contentResolver.unregisterContentObserver(it) }
            brightnessObserver = null
        }
        gestureLockObserver?.let {
            runCatching { contentResolver.unregisterContentObserver(it) }
            gestureLockObserver = null
        }
    }

    private var mediaSessionManager: MediaSessionManager? = null
    private var activeMediaController: MediaController? = null
    private var activeSessionsListener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private val mediaControllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            updateNowPlayingFromController(activeMediaController)
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            updateNowPlayingFromController(activeMediaController)
        }

        override fun onSessionDestroyed() {
            refreshActiveMediaSessions()
        }
    }

    private fun startMediaSessionMonitor() {
        mediaSessionManager = runCatching {
            getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        }.getOrNull()
        serviceScope.launch(Dispatchers.IO) {
            if (!ZXSidePanelMediaListenerService.isEnabled(this@ZXSidePanelService)) {
                AZenithIpcClient.ensureManagerPermissions()
                delay(250L)
            }
            withContext(Dispatchers.Main) {
                attachMediaSessionsListener()
            }
        }
    }

    private fun attachMediaSessionsListener() {
        val msm = mediaSessionManager ?: return
        val enabled = ZXSidePanelMediaListenerService.isEnabled(this)
        if (!enabled) {
            panelState.nowPlaying = SidePanelNowPlayingState(hasMedia = false, listenerEnabled = false)
            return
        }
        val component = ZXSidePanelMediaListenerService.componentName(this)
        if (activeSessionsListener == null) {
            val listener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
                bindBestMediaController(controllers.orEmpty())
            }
            val registered = runCatching {
                msm.addOnActiveSessionsChangedListener(listener, component, Handler(Looper.getMainLooper()))
                true
            }.getOrDefault(false)
            if (registered) {
                activeSessionsListener = listener
            } else {
                panelState.nowPlaying = SidePanelNowPlayingState(hasMedia = false, listenerEnabled = false)
                return
            }
        }
        refreshActiveMediaSessions()
    }

    private fun refreshActiveMediaSessions() {
        val msm = mediaSessionManager ?: return
        val component = ZXSidePanelMediaListenerService.componentName(this)
        val controllers = runCatching { msm.getActiveSessions(component) }.getOrNull()
        if (controllers == null) {
            panelState.nowPlaying = SidePanelNowPlayingState(
                hasMedia = false,
                listenerEnabled = ZXSidePanelMediaListenerService.isEnabled(this)
            )
            return
        }
        bindBestMediaController(controllers)
    }

    private fun bindBestMediaController(controllers: List<MediaController>) {
        val chosen = controllers.firstOrNull { c ->
            c.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers.firstOrNull { c ->
            val meta = c.metadata
            !meta?.getString(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank()
        } ?: controllers.firstOrNull()

        if (activeMediaController?.sessionToken != chosen?.sessionToken) {
            runCatching { activeMediaController?.unregisterCallback(mediaControllerCallback) }
            activeMediaController = chosen
            runCatching { chosen?.registerCallback(mediaControllerCallback, Handler(Looper.getMainLooper())) }
        }
        updateNowPlayingFromController(chosen)
    }

    private fun updateNowPlayingFromController(controller: MediaController?) {
        if (controller == null) {
            panelState.nowPlaying = SidePanelNowPlayingState(
                hasMedia = false,
                listenerEnabled = ZXSidePanelMediaListenerService.isEnabled(this)
            )
            return
        }
        val meta = controller.metadata
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty().trim()
        val artist = (meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)).orEmpty().trim()
        val pb = controller.playbackState
        val pbState = pb?.state ?: PlaybackState.STATE_NONE
        val isPlaying = pbState == PlaybackState.STATE_PLAYING || pbState == PlaybackState.STATE_BUFFERING
        val hasMedia = title.isNotEmpty() || isPlaying
        val durationMs = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L
        val positionMs = pb?.position?.coerceAtLeast(0L) ?: 0L
        val positionUpdateTimeMs = pb?.lastPositionUpdateTime?.takeIf { it > 0L }
            ?: android.os.SystemClock.elapsedRealtime()
        val playbackSpeed = (pb?.playbackSpeed ?: 1f).let { if (it <= 0f) 1f else it }
        val rawArt = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val scaledArt = rawArt?.let { bmp ->
            runCatching {
                val maxDim = 128
                if (bmp.width > maxDim || bmp.height > maxDim) {
                    val scale = maxDim.toFloat() / maxOf(bmp.width, bmp.height).toFloat()
                    Bitmap.createScaledBitmap(
                        bmp,
                        (bmp.width * scale).roundToInt().coerceAtLeast(1),
                        (bmp.height * scale).roundToInt().coerceAtLeast(1),
                        true
                    ).asImageBitmap()
                } else {
                    bmp.asImageBitmap()
                }
            }.getOrNull()
        }

        panelState.nowPlaying = SidePanelNowPlayingState(
            hasMedia = hasMedia,
            title = title,
            artist = artist,
            isPlaying = isPlaying,
            artwork = scaledArt,
            packageName = controller.packageName.orEmpty(),
            listenerEnabled = true,
            positionMs = positionMs,
            durationMs = durationMs,
            positionUpdateTimeMs = positionUpdateTimeMs,
            playbackSpeed = playbackSpeed
        )
    }

    private fun stopMediaSessionMonitor() {
        runCatching { activeMediaController?.unregisterCallback(mediaControllerCallback) }
        activeMediaController = null
        activeSessionsListener?.let { listener ->
            runCatching { mediaSessionManager?.removeOnActiveSessionsChangedListener(listener) }
        }
        activeSessionsListener = null
    }

    private fun handleMediaAction(action: String) {
        if (action == "open_access") {
            runCatching {
                val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
                collapsePanel()
            }
            return
        }

        if (activeMediaController == null && ZXSidePanelMediaListenerService.isEnabled(this)) {
            attachMediaSessionsListener()
        }

        val keyCode = when (action) {
            "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "play_pause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            else -> return
        }

        fun dispatchViaControllerOrAudio(ctrl: MediaController?) {
            val now = android.os.SystemClock.uptimeMillis()
            val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0)
            val up = KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0)
            val handledByController = ctrl != null && runCatching {
                ctrl.dispatchMediaButtonEvent(down) && ctrl.dispatchMediaButtonEvent(up)
            }.getOrDefault(false)
            if (!handledByController) {
                val am = audioManager ?: return
                runCatching {
                    am.dispatchMediaKeyEvent(down)
                    am.dispatchMediaKeyEvent(up)
                }
            }
        }

        val controller = activeMediaController
        if (controller != null) {
            val beforeState = controller.playbackState?.state ?: PlaybackState.STATE_NONE
            val wasPlaying = beforeState == PlaybackState.STATE_PLAYING ||
                beforeState == PlaybackState.STATE_BUFFERING
            val invoked = runCatching {
                when (action) {
                    "prev" -> controller.transportControls.skipToPrevious()
                    "play_pause" -> {
                        if (wasPlaying) controller.transportControls.pause()
                        else controller.transportControls.play()
                    }
                    "next" -> controller.transportControls.skipToNext()
                }
                true
            }.getOrDefault(false)

            if (!invoked) {
                dispatchViaControllerOrAudio(controller)
            } else if (action == "play_pause") {
                serviceScope.launch(Dispatchers.Main) {
                    delay(220L)
                    val curCtrl = activeMediaController ?: controller
                    val afterState = curCtrl.playbackState?.state ?: PlaybackState.STATE_NONE
                    val stillSame = (afterState == PlaybackState.STATE_PLAYING ||
                        afterState == PlaybackState.STATE_BUFFERING) == wasPlaying
                    if (stillSame) {
                        dispatchViaControllerOrAudio(curCtrl)
                    }
                }
            }
            return
        }

        dispatchViaControllerOrAudio(null)
    }

    private fun handleMediaSeek(posMs: Long) {
        val target = posMs.coerceAtLeast(0L)
        val controller = activeMediaController ?: return
        runCatching {
            controller.transportControls.seekTo(target)
        }
        panelState.nowPlaying = panelState.nowPlaying.copy(
            positionMs = target,
            positionUpdateTimeMs = android.os.SystemClock.elapsedRealtime()
        )
    }

    private var displayManager: DisplayManager? = null
    private var refreshRateDisplayListener: DisplayManager.DisplayListener? = null
    private var refreshRateTimeoutJob: Job? = null

    private fun readCurrentDisplayHz(): Int? = runCatching {
        displayManager?.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.mode?.refreshRate?.roundToInt()
            ?.takeIf { it > 0 }
            ?: displayManager?.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.refreshRate?.roundToInt()
                ?.takeIf { it > 0 }
    }.getOrNull()

    private fun startRefreshRateMonitor() {
        displayManager = runCatching {
            getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        }.getOrNull()

        val currentDisplayHz = readCurrentDisplayHz()

        val rates = runCatching {
            getSupportedRefreshRatesPicker(this)
                .mapNotNull { it.toIntOrNull() }
                .distinct()
                .sorted()
        }.getOrDefault(emptyList())

        panelState.supportedRefreshRates.clear()
        val resolvedRates = rates.ifEmpty {
            if (currentDisplayHz != null && currentDisplayHz > 0) listOf(currentDisplayHz) else emptyList()
        }
        panelState.supportedRefreshRates.addAll(resolvedRates)

        fun syncCurrentHz() {
            val hz = readCurrentDisplayHz()
            if (hz != null && hz > 0) {
                panelState.currentRefreshRate = hz
                val pending = panelState.pendingRefreshRateHz
                if (pending != null && kotlin.math.abs(hz - pending) <= 2) {
                    refreshRateTimeoutJob?.cancel()
                    refreshRateTimeoutJob = null
                    panelState.pendingRefreshRateHz = null
                }
            }
        }
        syncCurrentHz()

        if (refreshRateDisplayListener == null) {
            val listener = object : DisplayManager.DisplayListener {
                override fun onDisplayAdded(displayId: Int) {}
                override fun onDisplayRemoved(displayId: Int) {}
                override fun onDisplayChanged(displayId: Int) {
                    if (displayId == android.view.Display.DEFAULT_DISPLAY) {
                        syncCurrentHz()
                    }
                }
            }
            runCatching {
                displayManager?.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
                refreshRateDisplayListener = listener
            }
        }
    }

    private fun stopRefreshRateMonitor() {
        refreshRateTimeoutJob?.cancel()
        refreshRateTimeoutJob = null
        panelState.pendingRefreshRateHz = null
        refreshRateDisplayListener?.let { listener ->
            runCatching { displayManager?.unregisterDisplayListener(listener) }
        }
        refreshRateDisplayListener = null
    }

    private fun applyRefreshRate(hz: Int) {
        refreshRateTimeoutJob?.cancel()
        refreshRateTimeoutJob = serviceScope.launch {
            withContext(Dispatchers.IO) {
                RefreshRateReceiver.applyRefreshRateDirect(hz)
            }

            // Poll active display Hz so we finish promptly even if DisplayListener lags,
            // and retry once after ~600ms if vendor VRR / touch-boost overrode the first switch.
            var retried = false
            for (step in 1..11) {
                delay(200L)
                val actual = readCurrentDisplayHz()
                if (actual != null && actual > 0) {
                    panelState.currentRefreshRate = actual
                    if (kotlin.math.abs(actual - hz) <= 2) {
                        if (panelState.pendingRefreshRateHz == hz) {
                            panelState.pendingRefreshRateHz = null
                        }
                        refreshRateTimeoutJob = null
                        return@launch
                    }
                }
                if (!retried && step == 3) {
                    retried = true
                    withContext(Dispatchers.IO) {
                        RefreshRateReceiver.applyRefreshRateDirect(hz)
                    }
                }
            }

            readCurrentDisplayHz()?.let { actual ->
                panelState.currentRefreshRate = actual
            }
            if (panelState.pendingRefreshRateHz == hz) {
                panelState.pendingRefreshRateHz = null
            }
            refreshRateTimeoutJob = null
        }
    }

    @Volatile
    private var cachedMaxScreenBrightness: Int = 0
    @Volatile
    private var lastSelfBrightnessWriteMs: Long = 0L
    @Volatile
    private var lastSelfVolumeWriteMs: Long = 0L
    @Volatile
    private var lastSelfDndWriteMs: Long = 0L
    @Volatile
    private var lastSelfGestureLockWriteMs: Long = 0L
    @Volatile
    private var gestureLockAppliedBySelf: Boolean = false
    @Volatile
    private var desiredGestureLockState: Boolean = false

    private fun readSystemDndOn(): Boolean {
        return runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            val filter = nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
            filter != NotificationManager.INTERRUPTION_FILTER_ALL
        }.getOrDefault(false)
    }

    private fun resolveMaxScreenBrightness(observedRaw: Int = 0): Int {
        var maxVal = cachedMaxScreenBrightness
        if (maxVal <= 0) {
            // 1. Display.getBrightnessInfo().brightnessMaximum (returns 8191f/4095f on Oplus/Xiaomi extended panels, or 1f on AOSP)
            val displayMax = runCatching {
                val dm = getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager
                val display = dm?.getDisplay(android.view.Display.DEFAULT_DISPLAY)
                val info = display?.javaClass?.getMethod("getBrightnessInfo")?.invoke(display)
                val f = info?.javaClass?.getField("brightnessMaximum")?.getFloat(info) ?: 0f
                if (f > 1.5f) f.roundToInt() else 0
            }.getOrDefault(0)

            // 2. PowerManager.getMaximumScreenBrightnessSetting() (hidden API)
            val pmMax = if (displayMax > 0) displayMax else runCatching {
                val pm = getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
                (pm?.javaClass?.getMethod("getMaximumScreenBrightnessSetting")?.invoke(pm) as? Int) ?: 0
            }.getOrDefault(0)

            // 3. Framework resource config_screenBrightnessSettingMaximum
            val resMax = if (pmMax > 0) pmMax else runCatching {
                val sysRes = android.content.res.Resources.getSystem()
                val resId = sysRes.getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
                if (resId != 0) sysRes.getInteger(resId) else 0
            }.getOrDefault(0)

            maxVal = if (resMax >= 255) resMax else 255
            cachedMaxScreenBrightness = maxVal
        }
        // Safety promotion if device reports raw brightness higher than detected max
        if (observedRaw > maxVal) {
            maxVal = when {
                observedRaw <= 1023 -> 1023
                observedRaw <= 2047 -> 2047
                observedRaw <= 4095 -> 4095
                observedRaw <= 8191 -> 8191
                else -> 16383
            }
            cachedMaxScreenBrightness = maxVal
        }
        return maxVal
    }

    private fun syncInitialAudioAndBrightness() {
        runCatching {
            val rawBrightness = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 200)
            val maxB = resolveMaxScreenBrightness(rawBrightness)
            panelState.brightness = ((rawBrightness * 100f) / maxB.toFloat()).roundToInt().coerceIn(5, 100)
            val mode = Settings.System.getInt(
                contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
            )
            panelState.autoBrightness = mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        }
        runCatching {
            val am = audioManager ?: return@runCatching
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            panelState.volume = ((curVol * 100f) / maxVol).roundToInt().coerceIn(0, 100)
            panelState.muted = curVol == 0
        }
        panelState.syncSystemDndState(readSystemDndOn())
        val gestureLockOn = readSystemGestureLockOn()
        desiredGestureLockState = gestureLockOn
        gestureLockAppliedBySelf = gestureLockOn
        panelState.setAntiInterferenceActive("gesture_lock", gestureLockOn)
    }

    private var brightnessApplyJob: Job? = null
    private fun applySystemBrightness(pct: Int, isCommit: Boolean = false) {
        val fraction = (pct.coerceIn(5, 100) / 100f)
        val maxB = resolveMaxScreenBrightness()
        val minB = (maxB * 0.02f).roundToInt().coerceAtLeast(1)
        val sysVal = (fraction * maxB.toFloat()).roundToInt().coerceIn(minB, maxB)
        lastSelfBrightnessWriteMs = android.os.SystemClock.uptimeMillis()

        val isAutoBrightness = runCatching {
            Settings.System.getInt(
                contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            ) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        }.getOrDefault(false)

        val wroteDirect = if (isAutoBrightness) {
            false
        } else {
            runCatching {
                if (Settings.System.canWrite(this@ZXSidePanelService)) {
                    Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, sysVal)
                } else {
                    false
                }
            }.getOrDefault(false)
        }

        if (!wroteDirect) {
            val clampedFrac = fraction.coerceIn(0.01f, 1f)
            brightnessApplyJob?.cancel()
            brightnessApplyJob = serviceScope.launch(Dispatchers.IO) {
                if (!isCommit) delay(24)
                lastSelfBrightnessWriteMs = android.os.SystemClock.uptimeMillis()
                AZenithIpcClient.setBrightness(clampedFrac)
            }
        }
    }

    private var volumeApplyJob: Job? = null
    private fun applySystemVolume(pct: Int, isMuted: Boolean, isCommit: Boolean = false) {
        val am = audioManager ?: return
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val clampedTarget = if (isMuted) {
            0
        } else {
            ((pct.coerceIn(0, 100) / 100f) * maxVol).roundToInt().coerceIn(0, maxVol)
        }
        lastSelfVolumeWriteMs = android.os.SystemClock.uptimeMillis()

        val appliedDirectly = runCatching {
            if (!isMuted && clampedTarget > 0 && am.isStreamMute(AudioManager.STREAM_MUSIC)) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
            }
            am.setStreamVolume(AudioManager.STREAM_MUSIC, clampedTarget, 0)
            am.getStreamVolume(AudioManager.STREAM_MUSIC) == clampedTarget &&
                (isMuted || clampedTarget == 0 || !am.isStreamMute(AudioManager.STREAM_MUSIC))
        }.getOrDefault(false)

        if (!appliedDirectly) {
            volumeApplyJob?.cancel()
            volumeApplyJob = serviceScope.launch(Dispatchers.IO) {
                if (!isCommit) delay(24)
                lastSelfVolumeWriteMs = android.os.SystemClock.uptimeMillis()
                AZenithIpcClient.setVolume(AudioManager.STREAM_MUSIC, clampedTarget)
            }
        }
    }

    private fun applyAutoModeToggle(enableAuto: Boolean) {
        serviceScope.launch(Dispatchers.IO) {
            val stateStr = if (enableAuto) "1" else "0"
            ConfigUtils.setBool("auto_mode", enableAuto)
            AutoModeBus.notify(stateStr)
            if (!AZenithIpcClient.setAutoMode(if (enableAuto) 1 else 0)) {
                runCatching { File(APP_MODES_PATH).writeText("$stateStr\n") }
                if (checkRootGranted()) {
                    RootUtils.writeRootFile(DAEMON_MODES_PATH, "$stateStr\n")
                }
            }
        }
    }

    private fun applyDaemonProfile(profileCode: String) {
        serviceScope.launch(Dispatchers.IO) {
            profileCode.toIntOrNull()?.let { AZenithIpcClient.setProfile(it) }
        }
    }

    @Volatile
    private var savedBrightnessMode: Int? = null

    @Volatile
    private var displayFilterApplied = false

    private var displayFilterJob: Job? = null

    private fun readMemAvailableKb(): Long {
        return runCatching {
            File("/proc/meminfo").useLines { lines ->
                lines.firstOrNull { it.startsWith("MemAvailable:") }
                    ?.substringAfter(':')
                    ?.trim()
                    ?.substringBefore(' ')
                    ?.toLongOrNull() ?: 0L
            }
        }.getOrDefault(0L)
    }

    private val isCleaningMemory = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun handleQuickToolAction(toolId: String, nextActive: Boolean) {
        when (toolId) {
            "cleanup" -> {
                if (!isCleaningMemory.compareAndSet(false, true)) return
                panelState.setQuickToolActive("cleanup", true)
                serviceScope.launch(Dispatchers.IO) {
                    try {
                        val beforeKb = readMemAvailableKb()
                        AZenithIpcClient.clearBackgroundApps()
                        delay(400L)
                        val afterKb = readMemAvailableKb()
                        val freedMb = ((afterKb - beforeKb) / 1024L).coerceAtLeast(0L)
                        val msg = if (freedMb > 0L) {
                            getString(R.string.sidepanel_memory_cleaned_freed, freedMb)
                        } else {
                            getString(R.string.sidepanel_memory_cleaned)
                        }
                        withContext(Dispatchers.Main) {
                            panelState.showToast(msg, "cleaning_services")
                        }
                    } finally {
                        isCleaningMemory.set(false)
                        withContext(Dispatchers.Main) {
                            panelState.setQuickToolActive("cleanup", false)
                        }
                    }
                }
            }
            "bypass_charging" -> {
                panelState.isBypassChargingActive = nextActive
                panelState.setQuickToolActive("bypass_charging", nextActive)
                serviceScope.launch(Dispatchers.IO) {
                    val appliedViaSession = AZenithIpcClient.setSessionBypass(nextActive)
                    if (!appliedViaSession) {
                        ConfigUtils.setBool("standby_chg", nextActive)
                    }
                }
            }
            "screenshot" -> {
                collapsePanel()
                serviceScope.launch(Dispatchers.IO) {
                    delay(280L)
                    val ts = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                        .format(java.util.Date())
                    val outDir = "/sdcard/Pictures/Screenshots"
                    val outPath = "$outDir/AZenith_$ts.png"
                    val saved = AZenithIpcClient.takeScreenshot(outPath)
                    if (saved && File(outPath).exists()) {
                        runCatching {
                            android.media.MediaScannerConnection.scanFile(
                                this@ZXSidePanelService,
                                arrayOf(outPath),
                                arrayOf("image/png"),
                                null
                            )
                        }
                    }
                    withContext(Dispatchers.Main) {
                        panelState.showToast(
                            if (saved) "Screenshot saved" else "Screenshot requires root",
                            "screenshot_region"
                        )
                    }
                }
            }
            "record" -> toggleScreenRecording()
        }
    }

    private fun applyAutoBrightnessSetting(enabled: Boolean) {
        val targetMode = if (enabled) {
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        } else {
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        }
        val wroteDirect = runCatching {
            if (Settings.System.canWrite(this@ZXSidePanelService)) {
                Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, targetMode) &&
                    Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, -1) == targetMode
            } else {
                false
            }
        }.getOrDefault(false)

        if (!wroteDirect) {
            serviceScope.launch(Dispatchers.IO) {
                AZenithIpcClient.setAutoBrightness(targetMode == 1)
            }
        }
    }

    private fun applyAntiInterferenceSetting(id: String, active: Boolean) {
        when (id) {
            "dnd" -> {
                lastSelfDndWriteMs = android.os.SystemClock.uptimeMillis()
                serviceScope.launch(Dispatchers.IO) {
                    val mode = if (active) "priority" else "off"
                    AZenithIpcClient.setDnd(mode)
                    delay(150L)
                    val actual = readSystemDndOn()
                    withContext(Dispatchers.Main) {
                        panelState.syncSystemDndState(actual)
                    }
                }
            }
            "gesture_lock" -> {
                desiredGestureLockState = active
                lastSelfGestureLockWriteMs = android.os.SystemClock.uptimeMillis()
                gestureLockApplyJob?.cancel()
                gestureLockApplyJob = serviceScope.launch(Dispatchers.IO) {
                    val (target, ok) = synchronized(gestureLockIpcLock) {
                        val currentTarget = desiredGestureLockState
                        currentTarget to AZenithIpcClient.setGestureLock(currentTarget)
                    }
                    if (ok) {
                        gestureLockAppliedBySelf = target
                    } else if (desiredGestureLockState == target) {
                        val actual = readSystemGestureLockOn()
                        desiredGestureLockState = actual
                        gestureLockAppliedBySelf = actual
                        withContext(Dispatchers.Main) {
                            panelState.setAntiInterferenceActive("gesture_lock", actual)
                            panelState.showToast(
                                getString(R.string.sidepanel_toast_gesture_lock_failed),
                                "warning"
                            )
                        }
                    }
                }
            }
        }
    }

    private fun buildRestoreGlobalColorSchemeCmds(): List<String> {
        val raw = runCatching { ConfigUtils.load().schemeConfig.trim() }.getOrDefault("")
        if (raw.isNotEmpty()) {
            val parts = raw.split(Regex("\\s+")).mapNotNull { it.toFloatOrNull() }
            if (parts.size >= 4) {
                val rRaw = parts[0].toInt()
                val gRaw = parts[1].toInt()
                val bRaw = parts[2].toInt()
                val sRaw = parts[3].toInt()
                if (rRaw != 1000 || gRaw != 1000 || bRaw != 1000 || sRaw != 1000) {
                    val r = (parts[0] / 1000f).coerceIn(0.2f, 1.5f)
                    val g = (parts[1] / 1000f).coerceIn(0.2f, 1.5f)
                    val b = (parts[2] / 1000f).coerceIn(0.2f, 1.5f)
                    val s = (parts[3] / 1000f).coerceIn(0f, 2.0f)
                    return listOf(
                        String.format(
                            Locale.US,
                            "service call SurfaceFlinger 1015 i32 1 f %.4f f 0 f 0 f 0 f 0 f %.4f f 0 f 0 f 0 f 0 f %.4f f 0 f 0 f 0 f 0 f 1",
                            r, g, b
                        ),
                        String.format(Locale.US, "service call SurfaceFlinger 1022 f %.3f", s)
                    )
                }
            }
        }
        return listOf(
            "service call SurfaceFlinger 1015 i32 0",
            "service call SurfaceFlinger 1022 f 1.0"
        )
    }

    private fun restoreGlobalColorSchemeViaIpc(): Boolean {
        val raw = runCatching { ConfigUtils.load().schemeConfig.trim() }.getOrDefault("")
        if (raw.isNotEmpty()) {
            val parts = raw.split(Regex("\\s+")).mapNotNull { it.toFloatOrNull() }
            if (parts.size >= 4) {
                val rRaw = parts[0].toInt()
                val gRaw = parts[1].toInt()
                val bRaw = parts[2].toInt()
                val sRaw = parts[3].toInt()
                if (rRaw != 1000 || gRaw != 1000 || bRaw != 1000 || sRaw != 1000) {
                    return AZenithIpcClient.setColorScheme(
                        true,
                        (parts[0] / 1000f).coerceIn(0.2f, 1.5f),
                        (parts[1] / 1000f).coerceIn(0.2f, 1.5f),
                        (parts[2] / 1000f).coerceIn(0.2f, 1.5f),
                        (parts[3] / 1000f).coerceIn(0f, 2.0f)
                    )
                }
            }
        }
        return AZenithIpcClient.setColorScheme(false, 1f, 1f, 1f, 1f)
    }

    private fun applyDisplayFilterDebounced() {
        displayFilterJob?.cancel()
        displayFilterJob = serviceScope.launch(Dispatchers.IO) {
            delay(80L)
            val rPct = panelState.rgbRed
            val gPct = panelState.rgbGreen
            val bPct = panelState.rgbBlue
            val satPct = panelState.saturation

            val isDefault = !panelState.isDisplayFilterModified
            if (isDefault) {
                if (displayFilterApplied) {
                    restoreGlobalColorSchemeViaIpc()
                    displayFilterApplied = false
                }
                return@launch
            }

            val r = (rPct / 100f).coerceIn(0f, 2.0f)
            val g = (gPct / 100f).coerceIn(0f, 2.0f)
            val b = (bPct / 100f).coerceIn(0f, 2.0f)
            val sat = (satPct / 100f).coerceIn(0f, 2.0f)

            AZenithIpcClient.setColorScheme(true, r, g, b, sat)
            displayFilterApplied = true
        }
    }

    private fun restoreSystemOverrides() {
        displayFilterJob?.cancel()
        displayFilterJob = null
        resetGestureLockIfActive()

        val brightnessModeToRestore = savedBrightnessMode
        savedBrightnessMode = null
        val shouldRestoreDisplay = displayFilterApplied
        if (shouldRestoreDisplay) {
            displayFilterApplied = false
        }
        if (brightnessModeToRestore != null || shouldRestoreDisplay) {
            Thread {
                if (brightnessModeToRestore != null) {
                    AZenithIpcClient.setAutoBrightness(brightnessModeToRestore == 1)
                }
                if (shouldRestoreDisplay) {
                    restoreGlobalColorSchemeViaIpc()
                }
            }.start()
        }
    }

    private var onRecordLastTapMs: Long = 0L

    private fun onMonitorTap() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - onRecordLastTapMs < 500L) return
        onRecordLastTapMs = now
        val wasRecording = panelState.recordState.startsWith("recording")
        // Optimistic UI flip so the pill responds immediately; the telemetry loop
        // reconciles with the daemon's real record_state.
        if (wasRecording) {
            panelState.recordState = "idle"
        } else {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            panelState.recordState = "recording FPS_optimistic_${stamp}.csv"
            panelState.recordFinishedOutcome = null
            panelState.recordFinishedUntilMs = 0L
            // Match screen recording: collapse the panel shortly after starting.
            serviceScope.launch(Dispatchers.Main) {
                delay(500L)
                if (isPanelExpanded || isWindowFullScreen) {
                    collapsePanel()
                }
            }
        }
        serviceScope.launch(Dispatchers.IO) {
            val cmdRaw = if (wasRecording) "stop" else "start"
            if (!AZenithIpcClient.sendRecordCmd(cmdRaw)) {
                val rootGranted = checkRootGranted()
                if (rootGranted) {
                    RootUtils.writeRootFile(DAEMON_RECORD_CMD_PATH, "$cmdRaw\n")
                }
            }
        }
    }

    /**
     * Outcome check for a just-stopped session: backed by the daemon's files.
     * - session <30s → CSV discarded, no JSON → "too_short"
     * - JSON exists → parse incomplete; if ok → "saved", if incomplete → "incomplete"
     * - JSON missing but CSV exists → "incomplete" (crash path)
     */
    private fun readRecordOutcomeFor(sessionBase: String): String {
        val jsonText = AZenithIpcClient.readFpsSessionFile(sessionBase, false)
        if (jsonText != null) {
            val incomplete = runCatching {
                val o = JSONObject(jsonText)
                o.optBoolean("incomplete", false)
            }.getOrDefault(false)
            return if (incomplete) "incomplete" else "saved"
        }
        val csvExists = AZenithIpcClient.readFpsSessionFile(sessionBase, true) != null
        return if (csvExists) "incomplete" else "too_short"
    }

    private fun startRealTelemetryMonitor() {
        telemetryJob?.cancel()
        telemetryJob = serviceScope.launch(Dispatchers.IO) {
            var lastPingAtMs = 0L
            var lastObservedProfileCode = ""
            var lastObservedGamePkg = ""
            var lastParsedStartTimeStr = ""
            var lastObservedRecordState = ""

            while (isActive) {
                if (isHandleVisible || panelState.floatingHudVisible) {
                    val rootGranted = checkRootGranted()
                    if (rootGranted) {
                        telemetryCollector.unlockSysfsOnceWithRoot(packageName)
                    }

                    // 1. Latest FPS from the sampler loop, which owns the value
                    val realFps = telemetryCollector.lastFps.takeIf { it > 0 }

                    // 2. Read CPU & GPU load via direct File IO (no inline shell commands)
                    val cpuPct = telemetryCollector.readCpuLoadPercent(rootGranted)
                    val gpuPct = telemetryCollector.readGpuLoadPercent(
                        rootGranted = rootGranted,
                        currentFps = realFps ?: panelState.currentFps,
                        fpsCap = panelState.fpsCap,
                        cpuLoad = cpuPct
                    )

                    // 3. Read Battery Level, Charging & Thermal Temperature
                    val batteryInfo = readBatteryAndThermal(rootGranted)

                    // 3. Read AZenith Auto Mode, Running Profile, and Profile Duration
                    val cfg = ConfigUtils.load()
                    val daemonIpcUp = AZenithIpcClient.daemonConnected.value
                    val sysIpcUp = AZenithIpcClient.sysDaemonConnected.value
                    val daemonRunning = daemonIpcUp || PropertyUtils.get("sys.azenith.state", "") == "running"
                    val modesFileVal = if (daemonIpcUp) {
                        AZenithIpcClient.autoMode.value.toString()
                    } else {
                        (telemetryCollector.readFileTextDirectOrSu(APP_MODES_PATH, false)
                            ?: telemetryCollector.readFileTextDirectOrSu(DAEMON_MODES_PATH, rootGranted))?.trim()
                    }
                    val resolvedAuto = when {
                        !modesFileVal.isNullOrEmpty() -> modesFileVal == "1"
                        else -> cfg.autoMode
                    }
                    val liteEnabled = PropertyUtils.get(LITE_PROP, "0") == "1"
                    val standbyPath = cfg.standbyPath.trim()
                    val standbySupported = standbyPath.isNotEmpty() &&
                        !standbyPath.equals("UNSUPPORTED", ignoreCase = true) &&
                        !standbyPath.equals("NEED_SETUP", ignoreCase = true)
                    val bypassActive = if (daemonIpcUp) {
                        AZenithIpcClient.bypassActive.value ?: cfg.standbyChg
                    } else {
                        cfg.standbyChg
                    }

                    // Video screen recorder state (archdaemon-owned via Binder IPC or API/screenrec_state).
                    val screenRecStateText = if (daemonIpcUp) {
                        AZenithIpcClient.screenRecState.value.trim()
                    } else {
                        (telemetryCollector.readFileTextDirectOrSu(APP_SCREENREC_STATE_PATH, false)
                            ?: telemetryCollector.readFileTextDirectOrSu(DAEMON_SCREENREC_STATE_PATH, rootGranted))?.trim()
                    }
                    if (!screenRecStateText.isNullOrEmpty() && screenRecStateText != lastObservedScreenRecState) {
                        val prevSr = lastObservedScreenRecState
                        lastObservedScreenRecState = screenRecStateText
                        when {
                            screenRecStateText.startsWith("recording ") -> {
                                val parts = screenRecStateText.split(" ", limit = 4)
                                val startMs = parts.getOrNull(2)?.toLongOrNull() ?: System.currentTimeMillis()
                                withContext(Dispatchers.Main) {
                                    panelState.screenRecordStartMs = startMs
                                    panelState.isScreenRecording = true
                                    panelState.setQuickToolActive("record", true)
                                }
                            }
                            screenRecStateText.startsWith("saved ") -> {
                                val savedPath = screenRecStateText.removePrefix("saved ").trim()
                                if (savedPath.isNotEmpty()) {
                                    runCatching {
                                        android.media.MediaScannerConnection.scanFile(
                                            applicationContext,
                                            arrayOf(savedPath),
                                            arrayOf("video/mp4"),
                                            null
                                        )
                                    }
                                }
                                withContext(Dispatchers.Main) {
                                    panelState.isScreenRecording = false
                                    panelState.screenRecordStartMs = 0L
                                    panelState.setQuickToolActive("record", false)
                                    if (prevSr.startsWith("recording ")) {
                                        showScreenRecSavedFeedback()
                                        if (!panelState.screenRecFloatingIndicator) {
                                            panelState.showToast(getString(R.string.sidepanel_toast_recording_saved), "videocam")
                                        }
                                    }
                                }
                            }
                            screenRecStateText.startsWith("error ") -> {
                                val errMsg = screenRecStateText.removePrefix("error ").trim().take(48)
                                withContext(Dispatchers.Main) {
                                    panelState.isScreenRecording = false
                                    panelState.screenRecordStartMs = 0L
                                    panelState.setQuickToolActive("record", false)
                                    panelState.showToast(
                                        if (errMsg.isNotEmpty()) "Record failed: $errMsg" else "Screen record failed",
                                        "warning"
                                    )
                                }
                            }
                            screenRecStateText == "idle" -> {
                                withContext(Dispatchers.Main) {
                                    panelState.isScreenRecording = false
                                    panelState.screenRecordStartMs = 0L
                                    panelState.setQuickToolActive("record", false)
                                }
                            }
                        }
                    }

                    // FPS Recorder status (archdaemon-owned via Binder IPC or state file).
                    val recordStateText = if (daemonIpcUp) {
                        AZenithIpcClient.recordState.value.trim()
                    } else {
                        (telemetryCollector.readFileTextDirectOrSu(APP_RECORD_STATE_PATH, false)
                            ?: telemetryCollector.readFileTextDirectOrSu(DAEMON_RECORD_STATE_PATH, rootGranted))?.trim()
                    }
                    var nextRecordState: String? = null
                    var updateRecordOutcome = false
                    var nextRecordOutcome: String? = null
                    var nextRecordFinishedUntilMs = 0L
                    if (!recordStateText.isNullOrEmpty()) {
                        val previous = lastObservedRecordState
                        val isRecording = recordStateText.startsWith("recording")
                        if (previous.startsWith("recording") && !isRecording) {
                            val lastFile = previous.removePrefix("recording ").trim()
                            if (lastFile.isNotEmpty()) {
                                val base = lastFile.removeSuffix(".csv")
                                val outcome = readRecordOutcomeFor(base)
                                updateRecordOutcome = true
                                nextRecordOutcome = outcome
                                nextRecordFinishedUntilMs =
                                    android.os.SystemClock.elapsedRealtime() + 3000L
                                val (toastMsg, toastIcon) = when (outcome) {
                                    "saved" -> "Record saved" to "videocam"
                                    "too_short" -> "Record discarded (too short)" to "warning"
                                    else -> "Record incomplete" to "warning"
                                }
                                withContext(Dispatchers.Main) {
                                    panelState.showToast(toastMsg, toastIcon)
                                }
                            }
                        } else if (isRecording) {
                            updateRecordOutcome = true
                            nextRecordOutcome = null
                            nextRecordFinishedUntilMs = 0L
                        }
                        nextRecordState = recordStateText
                        lastObservedRecordState = recordStateText
                    }
                    val nextRecordGameActive = isGameActiveInGameInfo(rootGranted)

                    val rawProfileCode = if (daemonIpcUp) {
                        AZenithIpcClient.profileMode.value.toString()
                    } else if (daemonRunning) {
                        telemetryCollector.readFileTextDirectOrSu(APP_PROFILE_PATH, false)?.trim()
                            ?.takeIf { it.isNotEmpty() }
                            ?: telemetryCollector.readFileTextDirectOrSu(DAEMON_PROFILE_PATH, rootGranted)?.trim()
                            ?: panelState.currentProfileCode
                    } else {
                        panelState.currentProfileCode
                    }

                    val normalizedCode = if (rawProfileCode in listOf("0", "1", "2", "3")) {
                        rawProfileCode
                    } else {
                        panelState.currentProfileCode
                    }

                    val mappedActiveProfile = when (normalizedCode) {
                        "3" -> "saving"
                        "2" -> "balanced"
                        "1" -> "performance"
                        else -> panelState.activeProfile
                    }

                    var nextProfileSessionStartMs = panelState.profileSessionStartMs
                    if (daemonRunning) {
                        val currentIpcGamePkg = if (sysIpcUp) AZenithIpcClient.gameInfo.value.packageName else ""
                        val shouldCheckStartTime = !sysIpcUp ||
                            normalizedCode != lastObservedProfileCode ||
                            currentIpcGamePkg != lastObservedGamePkg
                        val startTimeLine = if (shouldCheckStartTime) {
                            val gameInfoRaw = telemetryCollector.readFileTextDirectOrSu(APP_GAMEINFO_PATH, false)
                                ?.takeIf { it.isNotBlank() }
                                ?: telemetryCollector.readFileTextDirectOrSu(DAEMON_GAMEINFO_PATH, rootGranted)
                            gameInfoRaw?.lineSequence()
                                ?.firstOrNull { it.startsWith("Time:") }
                                ?.substringAfter("Time:")
                                ?.trim()
                                .orEmpty()
                        } else {
                            lastParsedStartTimeStr
                        }
                        if (sysIpcUp) lastObservedGamePkg = currentIpcGamePkg

                        if (normalizedCode != lastObservedProfileCode ||
                            (startTimeLine.isNotEmpty() && startTimeLine != lastParsedStartTimeStr)
                        ) {
                            lastObservedProfileCode = normalizedCode
                            lastParsedStartTimeStr = startTimeLine
                            val parsedEpoch = parseTodayTimeStrToEpochMs(startTimeLine)
                            nextProfileSessionStartMs = parsedEpoch ?: System.currentTimeMillis()
                        }
                    } else if (normalizedCode != lastObservedProfileCode) {
                        lastObservedProfileCode = normalizedCode
                        nextProfileSessionStartMs = System.currentTimeMillis()
                    }

                    val elapsedMs = (System.currentTimeMillis() - nextProfileSessionStartMs).coerceAtLeast(0L)
                    val totalSec = elapsedMs / 1000L
                    val hours = totalSec / 3600L
                    val mins = (totalSec % 3600L) / 60L
                    val secs = totalSec % 60L
                    val durationFormatted = String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)

                    // 4. Periodically measure network latency & sync external brightness/volume changes.
                    // Time-based, not tick-based: at 400 ms HUD cadence the old `tick % 3`
                    // opened a socket roughly every 1.2 s and kept the radio awake.
                    var measuredPing = panelState.pingMs
                    val nowPingMs = System.currentTimeMillis()
                    if (nowPingMs - lastPingAtMs >= 30_000L) {
                        lastPingAtMs = nowPingMs
                        telemetryCollector.measureTcpPingMs()?.let { measuredPing = it }
                    }

                    val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                    val activeNet = cm?.activeNetwork
                    val caps = cm?.getNetworkCapabilities(activeNet)
                    val isWifi = caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
                    val isCellular = caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) == true

                    withContext(Dispatchers.Main) {
                        updateDisplayRefreshRateCap()
                        if (updateRecordOutcome) {
                            panelState.recordFinishedOutcome = nextRecordOutcome
                            panelState.recordFinishedUntilMs = nextRecordFinishedUntilMs
                        }
                        if (nextRecordState != null) {
                            panelState.recordState = nextRecordState
                        }
                        panelState.recordGameActive = nextRecordGameActive
                        panelState.profileSessionStartMs = nextProfileSessionStartMs
                        panelState.isRootAvailable = rootGranted
                        panelState.cpuLoad = cpuPct
                        panelState.gpuLoad = gpuPct
                        panelState.batteryLevel = batteryInfo.first
                        panelState.isBatteryCharging = batteryInfo.second
                        panelState.tempCelsius = batteryInfo.third
                        panelState.isWifiNetwork = isWifi
                        panelState.isCellularNetwork = isCellular
                        panelState.isAutoMode = resolvedAuto
                        panelState.isLiteMode = liteEnabled
                        panelState.isStandbySupported = standbySupported
                        panelState.isBypassChargingActive = bypassActive
                        panelState.setQuickToolActive("bypass_charging", bypassActive)
                        panelState.setQuickToolActive("record", panelState.isScreenRecording)
                        panelState.currentProfileCode = normalizedCode
                        panelState.activeProfile = mappedActiveProfile
                        panelState.profileDurationText = durationFormatted
                        panelState.pingMs = measuredPing
                    }
                }
                delay(if (panelState.floatingHudVisible) 400L else 1000L)
            }
        }
    }

    private fun readBatteryAndThermal(rootGranted: Boolean): Triple<Int, Boolean, Int> {
        var levelPct = panelState.batteryLevel
        var charging = panelState.isBatteryCharging
        var batteryTempC: Int? = null

        runCatching {
            val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (intent != null) {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                if (level >= 0) {
                    levelPct = ((level * 100f) / scale).roundToInt().coerceIn(0, 100)
                }
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
                val rawBatteryTemp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)
                if (rawBatteryTemp > 0) {
                    batteryTempC = (rawBatteryTemp / 10f).roundToInt().coerceIn(15, 95)
                }
            }
        }

        val requestedSource = panelState.liveMonitor.tempSource
        val resolvedTemp = telemetryCollector.readSpecificThermalCelsius(
            source = requestedSource,
            rootGranted = rootGranted,
            batteryTempFallback = batteryTempC
        )

        return Triple(levelPct, charging, resolvedTemp)
    }

    private fun parseTodayTimeStrToEpochMs(timeStr: String): Long? {
        if (timeStr.isBlank()) return null
        return try {
            val sdf = SimpleDateFormat("HH:mm:ss", Locale.US)
            val parsed = sdf.parse(timeStr) ?: return null
            val now = Calendar.getInstance()
            val start = Calendar.getInstance().apply {
                time = parsed
                set(Calendar.YEAR, now.get(Calendar.YEAR))
                set(Calendar.MONTH, now.get(Calendar.MONTH))
                set(Calendar.DAY_OF_MONTH, now.get(Calendar.DAY_OF_MONTH))
            }
            var targetMs = start.timeInMillis
            if (targetMs > now.timeInMillis + 2000L) {
                targetMs -= 24L * 60L * 60L * 1000L
            }
            targetMs
        } catch (_: Exception) {
            null
        }
    }

    private fun toggleScreenRecording() {
        if (!ZXSidePanelStateHolder.isScreenRecordSupported) return
        if (screenRecTransitioning) return
        if (panelState.isScreenRecording) {
            stopScreenRecording(showToast = true)
        } else {
            startScreenRecording()
        }
    }

    private fun writeScreenRecCmd(cmd: String): Boolean {
        if (AZenithIpcClient.sendScreenRecCmd(cmd)) {
            return true
        }
        return try {
            val f = File(DAEMON_SCREENREC_CMD_PATH)
            if (f.canWrite()) {
                f.writeText("$cmd\n")
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun showScreenRecSavedFeedback() {
        if (!panelState.screenRecFloatingIndicator) return
        screenRecSavedJob?.cancel()
        panelState.screenRecSavedFeedback = true
        screenRecSavedJob = serviceScope.launch(Dispatchers.Main) {
            delay(1400L)
            panelState.screenRecSavedFeedback = false
        }
    }

    private fun startScreenRecording() {
        if (screenRecTransitioning || panelState.isScreenRecording) return
        screenRecTransitioning = true
        screenRecSavedJob?.cancel()
        panelState.screenRecSavedFeedback = false
        serviceScope.launch(Dispatchers.IO) {
            try {
                if (PropertyUtils.get("sys.azenith.state", "") != "running") {
                    withContext(Dispatchers.Main) {
                        panelState.showToast(getString(R.string.sidepanel_toast_daemon_not_running), "warning")
                    }
                    return@launch
                }

                val bounds = getCurrentScreenBounds()
                var recW = bounds.width().coerceAtLeast(360)
                var recH = bounds.height().coerceAtLeast(360)
                val targetShort = when (panelState.screenRecResolution) {
                    "1080p" -> 1080
                    "native" -> Int.MAX_VALUE
                    else -> 720
                }
                val shortSide = minOf(recW, recH)
                if (shortSide > targetShort) {
                    val ratio = targetShort.toFloat() / shortSide.toFloat()
                    recW = (recW * ratio).roundToInt()
                    recH = (recH * ratio).roundToInt()
                }
                recW = (recW and 15.inv()).coerceAtLeast(352)
                recH = (recH and 15.inv()).coerceAtLeast(352)

                val fps = panelState.screenRecFps.coerceIn(30, 120)
                val bitrate = panelState.screenRecBitrateMbps.coerceIn(4, 24) * 1_000_000
                val audioFlag = when (normalizeScreenRecAudioMode(panelState.screenRecAudioMode)) {
                    "none" -> 0
                    "mic" -> 2
                    "both" -> 3
                    else -> 1
                }

                val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val outPath = "/sdcard/Movies/AZenith/AZenith_Rec_$ts.mp4"

                val sent = writeScreenRecCmd("start $recW $recH $bitrate $fps $audioFlag $outPath")
                if (!sent) {
                    withContext(Dispatchers.Main) {
                        panelState.showToast(getString(R.string.sidepanel_toast_screenrec_requires_root), "warning")
                    }
                    return@launch
                }

                withContext(Dispatchers.Main) {
                    panelState.screenRecordStartMs = System.currentTimeMillis()
                    panelState.isScreenRecording = true
                    panelState.setQuickToolActive("record", true)
                    if (!panelState.screenRecFloatingIndicator) {
                        panelState.showToast(getString(R.string.sidepanel_toast_recording_started), "videocam")
                    }
                }
                serviceScope.launch(Dispatchers.Main) {
                    delay(500L)
                    if (isPanelExpanded || isWindowFullScreen) {
                        collapsePanel()
                    }
                }
            } finally {
                screenRecTransitioning = false
            }
        }
    }

    private fun stopScreenRecording(showToast: Boolean = true) {
        val wasRecording = panelState.isScreenRecording
        panelState.isScreenRecording = false
        panelState.screenRecordStartMs = 0L
        panelState.setQuickToolActive("record", false)
        if (showToast && wasRecording) {
            showScreenRecSavedFeedback()
        } else {
            screenRecSavedJob?.cancel()
            panelState.screenRecSavedFeedback = false
        }

        serviceScope.launch(Dispatchers.IO) {
            writeScreenRecCmd("stop")
            if (!showToast) {
                lastObservedScreenRecState = "idle"
            }
        }
    }

    // -------------------------------------------------------------------------
    // Touch Recording & Playback (evdev / uinput via archdaemon --touchrec)
    // -------------------------------------------------------------------------

    private fun touchRecordDir(): File =
        File(filesDir, "touch_records").apply { if (!exists()) mkdirs() }

    private fun loadTouchRecords() {
        val indexFile = File(touchRecordDir(), "index.json")
        if (!indexFile.exists()) return
        runCatching {
            val arr = JSONArray(indexFile.readText())
            val loaded = mutableListOf<SidePanelTouchRecordItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val filePath = obj.optString("filePath", "")
                if (filePath.isBlank() || !File(filePath).exists()) continue
                val enabledPkgs = buildSet {
                    val pkgArr = obj.optJSONArray("enabledPackages")
                    if (pkgArr != null) {
                        for (j in 0 until pkgArr.length()) {
                            val p = pkgArr.optString(j, "").trim()
                            if (p.isNotEmpty()) add(p)
                        }
                    }
                }
                loaded.add(
                    SidePanelTouchRecordItem(
                        id = obj.optString("id", "rec_$i"),
                        name = obj.optString("name", "Record ${i + 1}"),
                        filePath = filePath,
                        durationMs = obj.optLong("durationMs", 0L),
                        label = obj.optString("label", "R${i + 1}"),
                        overlayVisible = obj.optBoolean("overlayVisible", true),
                        overlayX = obj.optDouble("overlayX", 0.85).toFloat().coerceIn(0f, 1f),
                        overlayY = obj.optDouble("overlayY", 0.45).toFloat().coerceIn(0f, 1f),
                        sizeDp = obj.optInt("sizeDp", 44).coerceIn(34, 64),
                        opacity = obj.optInt("opacity", 85).coerceIn(35, 100),
                        speed = obj.optDouble("speed", 1.0).toFloat().coerceIn(0.5f, 2.0f),
                        loopMode = obj.optBoolean("loopMode", false),
                        enabledPackages = enabledPkgs
                    )
                )
            }
            panelState.touchRecords.clear()
            panelState.touchRecords.addAll(loaded)
        }
    }

    private fun saveTouchRecords() {
        val snapshot = panelState.touchRecords.toList()
        serviceScope.launch(Dispatchers.IO) {
            runCatching {
                val arr = JSONArray()
                for (item in snapshot) {
                    arr.put(
                        JSONObject().apply {
                            put("id", item.id)
                            put("name", item.name)
                            put("filePath", item.filePath)
                            put("durationMs", item.durationMs)
                            put("label", item.label)
                            put("overlayVisible", item.overlayVisible)
                            put("overlayX", item.overlayX.toDouble())
                            put("overlayY", item.overlayY.toDouble())
                            put("sizeDp", item.sizeDp)
                            put("opacity", item.opacity)
                            put("speed", item.speed.toDouble())
                            put("loopMode", item.loopMode)
                            put("enabledPackages", JSONArray(item.enabledPackages.sorted()))
                        }
                    )
                }
                File(touchRecordDir(), "index.json").writeText(arr.toString())
                getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
                    .putLong(ZXSidePanelConfigStore.PREF_TOUCH_RECORDS_REV, System.currentTimeMillis())
                    .apply()
            }
        }
    }

    private fun nextTouchRecordNumber(): Int {
        val used = panelState.touchRecords.mapNotNull { rec ->
            val trimmed = rec.name.removePrefix("Record ").trim()
            trimmed.toIntOrNull()
        }.toSet()
        var n = 1
        while (n in used) n++
        return n
    }

    private fun startTouchRecord() {
        if (panelState.touchRecPhase != TouchRecPhase.IDLE) return
        stopTouchPlayback()
        if (isPanelExpanded || isWindowFullScreen) {
            collapsePanel()
        }

        val nextNum = nextTouchRecordNumber()
        val id = "rec_${System.currentTimeMillis()}"
        val dir = touchRecordDir()
        val outFile = File(dir, "$id.json")
        val statusFile = File(dir, "$id.status")
        val stopFlagFile = File(dir, "$id.stop")
        activeTouchRecStopFlagPath = stopFlagFile.absolutePath
        activeTouchRecOutPath = outFile.absolutePath
        panelState.touchRecStartMs = 0L
        panelState.touchRecPhase = TouchRecPhase.STANDBY

        touchRecJob?.cancel()
        touchRecJob = serviceScope.launch(Dispatchers.IO) {
            runCatching {
                statusFile.delete()
                stopFlagFile.delete()
                outFile.delete()
            }

            val startedViaIpc = AZenithIpcClient.startMacroRecord(
                outFile.absolutePath,
                statusFile.absolutePath,
                stopFlagFile.absolutePath
            )
            if (!startedViaIpc) {
                activeTouchRecStopFlagPath = null
                activeTouchRecOutPath = null
                withContext(Dispatchers.Main) {
                    panelState.touchRecPhase = TouchRecPhase.IDLE
                    panelState.showToast(getString(R.string.sidepanel_toast_touchrec_requires_root), "touch_app")
                }
                return@launch
            }

            var enteredRecording = false
            while (isActive && AZenithIpcClient.isMacroRunning(true)) {
                delay(60L)
                if (!enteredRecording) {
                    val st = runCatching {
                        if (statusFile.exists() && statusFile.canRead()) statusFile.readText().trim() else ""
                    }.getOrDefault("")
                    if (st == "recording") {
                        enteredRecording = true
                        withContext(Dispatchers.Main) {
                            if (panelState.touchRecPhase == TouchRecPhase.STANDBY) {
                                panelState.touchRecStartMs = SystemClock.elapsedRealtime()
                                panelState.touchRecPhase = TouchRecPhase.RECORDING
                            }
                        }
                    }
                }
            }

            val finalStatus = runCatching {
                if (statusFile.exists()) statusFile.readText().trim() else ""
            }.getOrDefault("")

            runCatching {
                statusFile.delete()
                stopFlagFile.delete()
                AZenithIpcClient.deleteMacroFile(statusFile.absolutePath)
                AZenithIpcClient.deleteMacroFile(stopFlagFile.absolutePath)
            }
            activeTouchRecStopFlagPath = null
            activeTouchRecOutPath = null

            if (finalStatus == "done") {
                if (outFile.exists() && outFile.length() > 2L) {
                    val durationMs = runCatching {
                        JSONObject(outFile.readText()).optLong("duration_ms", 0L)
                    }.getOrDefault(0L)
                    withContext(Dispatchers.Main) {
                        pendingTouchRecId = id
                        pendingTouchRecFilePath = outFile.absolutePath
                        pendingTouchRecNumber = nextNum
                        panelState.pendingTouchRecDurationMs = durationMs
                        panelState.touchRecStartMs = 0L
                        panelState.touchRecPhase = TouchRecPhase.REVIEW
                    }
                    return@launch
                }
            }

            runCatching {
                outFile.delete()
                AZenithIpcClient.deleteMacroFile(outFile.absolutePath)
            }
            withContext(Dispatchers.Main) {
                panelState.touchRecPhase = TouchRecPhase.IDLE
                panelState.touchRecStartMs = 0L
                if (finalStatus.startsWith("error:")) {
                    panelState.showToast(finalStatus.removePrefix("error:").trim(), "touch_app")
                }
            }
        }
    }

    private fun confirmSavePendingTouchRecord() {
        val id = pendingTouchRecId
        val path = pendingTouchRecFilePath
        val num = pendingTouchRecNumber
        val dur = panelState.pendingTouchRecDurationMs
        pendingTouchRecId = null
        pendingTouchRecFilePath = null
        panelState.pendingTouchRecDurationMs = 0L
        panelState.touchRecPhase = TouchRecPhase.IDLE
        panelState.touchRecStartMs = 0L
        if (id == null || path == null || !File(path).exists()) return

        val idx = panelState.touchRecords.size
        val initialPackages = panelState.activeGamePackage
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { setOf(it) }
            ?: emptySet()
        val newItem = SidePanelTouchRecordItem(
            id = id,
            name = "Record $num",
            filePath = path,
            durationMs = dur,
            label = "R$num",
            overlayVisible = true,
            overlayX = 0.85f,
            overlayY = (0.28f + (idx % 5) * 0.11f).coerceIn(0.15f, 0.82f),
            enabledPackages = initialPackages
        )
        panelState.touchRecords.add(newItem)
        saveTouchRecords()
        syncTouchTriggerOverlays()
        panelState.showToast(getString(R.string.touchmacro_saved_toast, newItem.name), "touch_app")
    }

    private fun discardPendingTouchRecord() {
        val path = pendingTouchRecFilePath
        pendingTouchRecId = null
        pendingTouchRecFilePath = null
        panelState.pendingTouchRecDurationMs = 0L
        panelState.touchRecPhase = TouchRecPhase.IDLE
        panelState.touchRecStartMs = 0L
        if (path != null) {
            serviceScope.launch(Dispatchers.IO) {
                runCatching { File(path).delete() }
                AZenithIpcClient.deleteMacroFile(path)
            }
        }
    }

    private fun retryPendingTouchRecord() {
        discardPendingTouchRecord()
        startTouchRecord()
    }

    private fun stopTouchRecord(cancel: Boolean) {
        val stopPath = activeTouchRecStopFlagPath
        val outPath = activeTouchRecOutPath
        val proc = activeTouchRecProcess
        if (stopPath != null) {
            runCatching { File(stopPath).createNewFile() }
        }
        if (cancel) {
            touchRecJob?.cancel()
            touchRecJob = null
            activeTouchRecStopFlagPath = null
            activeTouchRecOutPath = null
            activeTouchRecProcess = null
            panelState.touchRecPhase = TouchRecPhase.IDLE
            panelState.touchRecStartMs = 0L
            serviceScope.launch(Dispatchers.IO) {
                AZenithIpcClient.stopMacroRecord(true)
                runCatching { proc?.destroy() }
                if (stopPath != null) runCatching { File(stopPath).delete() }
                if (outPath != null) runCatching { File(outPath).delete() }
            }
        } else {
            serviceScope.launch(Dispatchers.IO) {
                AZenithIpcClient.stopMacroRecord(false)
            }
        }
    }

    private fun togglePlayTouchRecord(item: SidePanelTouchRecordItem) {
        if (panelState.touchRecPhase != TouchRecPhase.IDLE) return
        val currentlyPlaying = panelState.playingTouchRecordId
        if (currentlyPlaying != null) {
            if (SystemClock.elapsedRealtime() - lastTouchPlayStartMs < 450L) {
                // Ignore accidental bounce/double-tap right after playback started.
                return
            }
            stopTouchPlayback()
            if (currentlyPlaying == item.id) return
        } else if (SystemClock.elapsedRealtime() - lastTouchPlayStopMs < 500L) {
            // Ignore synthetic/residual tap-up right after user stopped playback.
            return
        }

        if (!File(item.filePath).exists()) {
            panelState.showToast(getString(R.string.sidepanel_toast_recording_missing), "touch_app")
            return
        }

        val wasExpanded = isPanelExpanded || isWindowFullScreen
        if (wasExpanded) {
            collapsePanel()
        }

        val playStopFile = File(touchRecordDir(), "play_${System.currentTimeMillis()}.stop")
        runCatching { playStopFile.delete() }
        touchPlayStoppedByUser = false
        lastTouchPlayStartMs = SystemClock.elapsedRealtime()
        activeTouchPlayStopFlagPath = playStopFile.absolutePath
        panelState.playingTouchRecordId = item.id
        panelState.playingTouchRecordStartMs = SystemClock.elapsedRealtime() + (if (wasExpanded) 220L else 50L)
        touchPlayJob?.cancel()
        touchPlayJob = serviceScope.launch(Dispatchers.IO) {
            if (wasExpanded) {
                delay(220L)
            }
            if (touchPlayStoppedByUser) {
                runCatching { playStopFile.delete() }
                return@launch
            }
            val clampedSpeed = item.speed.coerceIn(0.5f, 2.0f)
            val startedViaIpc = AZenithIpcClient.startMacroPlay(
                item.filePath,
                clampedSpeed,
                item.loopMode,
                playStopFile.absolutePath
            )
            val exitCode = if (startedViaIpc) 0 else -1
            val errText = if (startedViaIpc) "" else "Touch playback requires daemon"
            if (startedViaIpc) {
                while (isActive && AZenithIpcClient.isMacroRunning(false)) {
                    delay(60L)
                }
            }
            if (activeTouchPlayStopFlagPath == playStopFile.absolutePath) {
                activeTouchPlayStopFlagPath = null
            }
            runCatching { playStopFile.delete() }
            val stoppedByUser = touchPlayStoppedByUser
            withContext(Dispatchers.Main) {
                if (panelState.playingTouchRecordId == item.id) {
                    panelState.playingTouchRecordId = null
                    panelState.playingTouchRecordStartMs = 0L
                    if (exitCode != 0 && !stoppedByUser && isActive) {
                        val errMsg = errText.lineSequence().firstOrNull { it.isNotBlank() }
                            ?: "Touch playback failed"
                        panelState.showToast(errMsg, "touch_app")
                    }
                }
            }
        }
    }

    private fun stopTouchPlayback() {
        val wasPlaying = panelState.playingTouchRecordId != null ||
            touchPlayJob?.isActive == true ||
            activeTouchPlayProcess != null
        val stopPath = activeTouchPlayStopFlagPath
        val proc = activeTouchPlayProcess
        val prevJob = touchPlayJob
        touchPlayStoppedByUser = true
        lastTouchPlayStopMs = SystemClock.elapsedRealtime()
        if (stopPath != null) {
            runCatching { File(stopPath).createNewFile() }
        }
        touchPlayJob = null
        activeTouchPlayStopFlagPath = null
        activeTouchPlayProcess = null
        panelState.playingTouchRecordId = null
        panelState.playingTouchRecordStartMs = 0L
        if (wasPlaying) {
            serviceScope.launch(Dispatchers.IO) {
                AZenithIpcClient.stopMacroPlay()
                prevJob?.cancel()
                if (stopPath != null) {
                    runCatching { File(stopPath).delete() }
                }
            }
        } else {
            prevJob?.cancel()
        }
    }

    private fun handleDeleteTouchRecord(item: SidePanelTouchRecordItem) {
        if (panelState.playingTouchRecordId == item.id) {
            stopTouchPlayback()
        }
        serviceScope.launch(Dispatchers.IO) {
            runCatching { File(item.filePath).delete() }
            AZenithIpcClient.deleteMacroFile(item.filePath)
        }
        saveTouchRecords()
        syncTouchTriggerOverlays()
    }

    private fun removeAllTouchTriggerOverlays() {
        val wm = windowManager
        touchTriggerViews.values.forEach { (view, _) ->
            runCatching { wm?.removeView(view) }
        }
        touchTriggerViews.clear()
    }

    private fun syncTouchTriggerOverlays() {
        val wm = windowManager ?: return
        val showTriggers = isViewAttached &&
            isHandleVisible &&
            !panelState.editMode &&
            panelState.touchRecPhase == TouchRecPhase.IDLE

        val currentPkg = panelState.activeGamePackage
        val desired = if (showTriggers) {
            panelState.touchRecords.filter { it.isEnabledForPackage(currentPkg) }
        } else {
            emptyList()
        }
        val desiredIds = desired.map { it.id }.toSet()

        val staleIds = touchTriggerViews.keys.filter { it !in desiredIds }
        for (id in staleIds) {
            val removed = touchTriggerViews.remove(id)
            if (removed != null) {
                runCatching { wm.removeView(removed.first) }
            }
        }

        val bounds = getCurrentScreenBounds()
        val density = resources.displayMetrics.density
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        for (rec in desired) {
            if (touchTriggerViews.containsKey(rec.id)) continue
            val recId = rec.id
            val sizePx = (rec.sizeDp * density).roundToInt().coerceAtLeast(1)
            val maxX = (bounds.width() - sizePx).coerceAtLeast(0)
            val maxY = (bounds.height() - sizePx).coerceAtLeast(0)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (rec.overlayX.coerceIn(0f, 1f) * maxX).roundToInt()
                y = (rec.overlayY.coerceIn(0f, 1f) * maxY).roundToInt()
                applyFullCutoutMode()
                disableWindowMoveAnimation()
            }

            val composeView = ComposeView(this).apply {
                setViewTreeLifecycleOwner(this@ZXSidePanelService)
                setViewTreeViewModelStoreOwner(this@ZXSidePanelService)
                setViewTreeSavedStateRegistryOwner(this@ZXSidePanelService)
                setContent {
                    val liveRec = panelState.touchRecords.firstOrNull { it.id == recId } ?: rec
                    val playing = panelState.playingTouchRecordId == recId
                    AZenithTheme {
                        TouchRecordTriggerBubble(
                            record = liveRec,
                            isPlaying = playing,
                            playbackStartMs = if (playing) panelState.playingTouchRecordStartMs else 0L
                        )
                    }
                }
            }

            val container = object : FrameLayout(this) {
                private var startRawX = 0f
                private var startRawY = 0f
                private var origX = 0
                private var origY = 0
                private var dragging = false
                private var stoppedOnDown = false
                private val touchSlopPx = 8f * resources.displayMetrics.density

                init {
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                }

                override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                            startRawX = ev.rawX
                            startRawY = ev.rawY
                            origX = params.x
                            origY = params.y
                            dragging = false
                            stoppedOnDown = false
                            if (panelState.playingTouchRecordId == recId) {
                                stoppedOnDown = true
                                val nowMs = SystemClock.elapsedRealtime()
                                if (ev.actionMasked == MotionEvent.ACTION_DOWN &&
                                    nowMs - lastTouchPlayStartMs >= 450L
                                ) {
                                    stopTouchPlayback()
                                }
                            } else if (SystemClock.elapsedRealtime() - lastTouchPlayStopMs < 500L) {
                                stoppedOnDown = true
                            }
                            return true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (stoppedOnDown) return true
                            val dx = ev.rawX - startRawX
                            val dy = ev.rawY - startRawY
                            if (!dragging && (dx * dx + dy * dy) > touchSlopPx * touchSlopPx) {
                                dragging = true
                            }
                            if (dragging) {
                                val b = getCurrentScreenBounds()
                                val mx = (b.width() - width).coerceAtLeast(0)
                                val my = (b.height() - height).coerceAtLeast(0)
                                val nx = (origX + dx).roundToInt().coerceIn(0, mx)
                                val ny = (origY + dy).roundToInt().coerceIn(0, my)
                                if (nx != params.x || ny != params.y) {
                                    params.x = nx
                                    params.y = ny
                                    runCatching { wm.updateViewLayout(this, params) }
                                }
                            }
                            return true
                        }
                        MotionEvent.ACTION_UP -> {
                            if (stoppedOnDown) {
                                stoppedOnDown = false
                                dragging = false
                                return true
                            }
                            val liveRec = panelState.touchRecords.firstOrNull { it.id == recId }
                            if (dragging && liveRec != null) {
                                val b = getCurrentScreenBounds()
                                val mx = (b.width() - width).coerceAtLeast(1)
                                val my = (b.height() - height).coerceAtLeast(1)
                                val normX = (params.x.toFloat() / mx.toFloat()).coerceIn(0f, 1f)
                                val normY = (params.y.toFloat() / my.toFloat()).coerceIn(0f, 1f)
                                panelState.updateTouchRecord(
                                    liveRec.copy(overlayX = normX, overlayY = normY)
                                )
                            } else if (liveRec != null) {
                                togglePlayTouchRecord(liveRec)
                            }
                            dragging = false
                            return true
                        }
                        MotionEvent.ACTION_CANCEL -> {
                            stoppedOnDown = false
                            dragging = false
                            return true
                        }
                    }
                    return super.dispatchTouchEvent(ev)
                }
            }.apply {
                setViewTreeLifecycleOwner(this@ZXSidePanelService)
                setViewTreeViewModelStoreOwner(this@ZXSidePanelService)
                setViewTreeSavedStateRegistryOwner(this@ZXSidePanelService)
                addView(
                    composeView,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT
                    )
                )
            }

            runCatching {
                wm.addView(container, params)
                touchTriggerViews[recId] = container to params
            }
        }
    }
}

private object FixedOverlayMotionScale : MotionDurationScale {
    override val scaleFactor: Float = 1f
}

@Composable
private fun FloatingOverlayScaleFade(
    visible: Boolean,
    onHidden: () -> Unit,
    content: @Composable () -> Unit
) {
    val progress = remember { Animatable(if (visible) 1f else 0f) }
    LaunchedEffect(visible) {
        withContext(FixedOverlayMotionScale) {
            progress.animateTo(
                targetValue = if (visible) 1f else 0f,
                animationSpec = tween(
                    durationMillis = if (visible) 180 else 140,
                    easing = FastOutSlowInEasing
                )
            )
        }
        if (!visible) {
            onHidden()
        }
    }
    val p = progress.value
    Box(
        modifier = Modifier.graphicsLayer {
            val s = 0.86f + 0.14f * p
            scaleX = s
            scaleY = s
            alpha = p
        }
    ) {
        content()
    }
}
