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

@file:OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalSharedTransitionApi::class,
    ExperimentalFoundationApi::class
)

package zx.azenith.ui.gamespace

import android.app.Activity
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.view.Display
import android.media.AudioManager
import android.net.ConnectivityManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoNotDisturbOff
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.DisplaySettings
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.ExperimentalMaterial3Api
import zx.azenith.ui.util.AudioUtil
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import zx.azenith.ipc.AZenithIpcClient
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import zx.azenith.R
import zx.azenith.ui.component.BlurCrossfadeText
import zx.azenith.ui.component.GamepadInput
import zx.azenith.ui.component.GamepadShortcuts
import zx.azenith.ui.component.HorizontalNav
import zx.azenith.ui.component.LocalAppHazeState
import zx.azenith.ui.component.LocalSharedTransitionScope
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.appBarFade
import zx.azenith.ui.component.gamepadFocusOutline
import zx.azenith.RefreshRateReceiver
import zx.azenith.ui.util.getSupportedRefreshRates

/**
 * Material 3 Expressive Quick Settings panel anchored to the right edge.
 *
 * Displays real-time Network and Bluetooth status, dynamic Input Mode hero,
 * and draggable Media Volume and Screen Brightness sliders.
 */
@Composable
internal fun ZXGameSpaceQuickSettingsOverlay(
    visible: Boolean,
    onClose: () -> Unit,
    bottomInset: Dp = 0.dp
) {
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val context = LocalContext.current
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val connectivityManager = remember(context) { context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager }
    val inputManager = remember(context) { context.getSystemService(Context.INPUT_SERVICE) as? InputManager }
    val bluetoothManager = remember(context) { context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager }
    val notificationManager = remember(context) { context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager }
    val haptic = LocalHapticFeedback.current

    // Volume control state (0f..1f fraction matching ZenithSlider)
    val maxVol = remember(audioManager) { audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15 }
    val readVolFraction: () -> Float = {
        val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 8
        (curVol.toFloat() / maxVol.coerceAtLeast(1)).coerceIn(0f, 1f)
    }
    var volFraction by remember(audioManager) { mutableFloatStateOf(readVolFraction()) }
    var lastNonZeroVol by remember {
        mutableFloatStateOf(if (volFraction > 0.01f) volFraction else 0.5f)
    }
    val isMuted = volFraction <= 0.005f

    // Display brightness control state (0.01f..1f fraction matching ZenithSlider)
    val activity = context as? Activity
    val readAutoBrightness: () -> Boolean = {
        val mode = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE)
        }.getOrDefault(Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
    }
    val readSystemBrightnessFraction: () -> Float = {
        runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
        }.getOrDefault(0.5f).coerceIn(0.01f, 1f)
    }
    var autoBrightness by remember(context, visible) { mutableStateOf(readAutoBrightness()) }
    var brightnessFraction by remember(activity) {
        val windowAttr = activity?.window?.attributes?.screenBrightness ?: -1f
        val currentBrightness = if (windowAttr >= 0f) windowAttr else readSystemBrightnessFraction()
        mutableFloatStateOf(currentBrightness.coerceIn(0.01f, 1f))
    }

    // DND state (reads NotificationManager filter + live broadcast + optimistic override)
    val readSystemDndOn: () -> Boolean = {
        runCatching {
            val filter = notificationManager?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
            filter != NotificationManager.INTERRUPTION_FILTER_ALL
        }.getOrDefault(false)
    }
    var dndOverride by remember { mutableStateOf<Boolean?>(null) }
    var systemDndOn by remember(notificationManager) { mutableStateOf(readSystemDndOn()) }
    LaunchedEffect(visible) {
        if (visible) {
            val v = readVolFraction()
            volFraction = v
            if (v > 0.01f) lastNonZeroVol = v
            autoBrightness = readAutoBrightness()
            brightnessFraction = readSystemBrightnessFraction()
            systemDndOn = readSystemDndOn()
        }
    }
    LaunchedEffect(systemDndOn) {
        if (dndOverride == systemDndOn) dndOverride = null
    }
    LaunchedEffect(dndOverride) {
        if (dndOverride != null) {
            delay(2000L)
            systemDndOn = readSystemDndOn()
            dndOverride = null
        }
    }
    val isDndOn = dndOverride ?: systemDndOn
    val setDndEnabled: (Boolean) -> Unit = { next ->
        dndOverride = next
        playGameSpaceToggleSfx(context, next)
        val mode = if (next) "priority" else "off"
        CoroutineScope(Dispatchers.IO).launch {
            if (!AZenithIpcClient.setDnd(mode)) {
                Shell.cmd("cmd notification set_dnd $mode").exec()
            }
            val actual = readSystemDndOn()
            withContext(Dispatchers.Main) {
                systemDndOn = actual
                if (dndOverride == systemDndOn) dndOverride = null
            }
        }
    }

    // Live observers: volume, brightness/auto-brightness, and DND changes from the system.
    DisposableEffect(context, visible) {
        if (!visible) return@DisposableEffect onDispose {}

        val sysReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    "android.media.VOLUME_CHANGED_ACTION" -> {
                        val stream = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                        if (stream == -1 || stream == AudioManager.STREAM_MUSIC) {
                            val v = readVolFraction()
                            volFraction = v
                            if (v > 0.01f) lastNonZeroVol = v
                        }
                    }
                    NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> {
                        val dnd = readSystemDndOn()
                        systemDndOn = dnd
                        if (dndOverride == dnd) dndOverride = null
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction("android.media.VOLUME_CHANGED_ACTION")
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        }
        ContextCompat.registerReceiver(context, sysReceiver, filter, ContextCompat.RECEIVER_EXPORTED)

        val mainHandler = Handler(Looper.getMainLooper())
        val brightnessObserver = object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean) {
                val auto = readAutoBrightness()
                val sysFrac = readSystemBrightnessFraction()
                autoBrightness = auto
                brightnessFraction = sysFrac
                if (auto) {
                    activity?.window?.let { window ->
                        val attrs = window.attributes
                        if (attrs.screenBrightness >= 0f) {
                            attrs.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                            window.attributes = attrs
                        }
                    }
                }
            }
        }
        val cr = context.contentResolver
        cr.registerContentObserver(
            Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
            false,
            brightnessObserver
        )
        cr.registerContentObserver(
            Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE),
            false,
            brightnessObserver
        )

        onDispose {
            runCatching { context.unregisterReceiver(sysReceiver) }
            runCatching { cr.unregisterContentObserver(brightnessObserver) }
        }
    }

    // Refresh Rate quick cycle state
    val supportedHz = remember(context) {
        getSupportedRefreshRates(context)
            .mapNotNull { it.trim().toIntOrNull() }
            .distinct()
            .sorted()
    }
    val canChangeRefreshRate = supportedHz.size > 1
    // The panel's *actual* active mode, read from DisplayManager's default display. The old
    // code preferred Settings.System "peak_refresh_rate", which is only a policy cap (it stays
    // at 120 while AZenith locks the panel to 60/90 through SurfaceFlinger), and the activity
    // window's display, which can carry per-window overrides. Neither is the live mode.
    val displayManager = remember(context) {
        context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
    }
    val readActiveHz: () -> Int = {
        val display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        val raw = display?.mode?.refreshRate ?: display?.refreshRate ?: 0f
        if (raw > 0f) {
            val rounded = raw.roundToInt()
            supportedHz.minByOrNull { kotlin.math.abs(it - rounded) } ?: rounded
        } else {
            supportedHz.firstOrNull() ?: 60
        }
    }
    var activeHz by remember(context) { mutableIntStateOf(readActiveHz()) }
    var hzOverride by remember { mutableStateOf<Int?>(null) }

    // Display mode changes arrive as callbacks; the poll below covers SurfaceFlinger mode
    // switches that do not always raise one (AZenith locks the mode with a direct SF call).
    DisposableEffect(displayManager, visible) {
        if (!visible || displayManager == null) return@DisposableEffect onDispose {}
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {}
            override fun onDisplayRemoved(displayId: Int) {}
            override fun onDisplayChanged(displayId: Int) {
                if (displayId == Display.DEFAULT_DISPLAY) activeHz = readActiveHz()
            }
        }
        displayManager.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        onDispose { runCatching { displayManager.unregisterDisplayListener(listener) } }
    }
    LaunchedEffect(visible) {
        while (visible) {
            activeHz = readActiveHz()
            delay(1500L)
        }
    }
    LaunchedEffect(activeHz) {
        if (hzOverride == activeHz) hzOverride = null
    }
    LaunchedEffect(hzOverride) {
        if (hzOverride != null) {
            // Hold the optimistic value while the mode switch lands, then trust the panel.
            delay(3000L)
            activeHz = readActiveHz()
            hzOverride = null
        }
    }
    val currentHz = hzOverride ?: activeHz

    var showRefreshRateDialog by remember { mutableStateOf(false) }
    val applyRefreshRate: (Int) -> Unit = { nextHz ->
        hzOverride = nextHz
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        AudioUtil.playOk(context)
        val intent = Intent(context, RefreshRateReceiver::class.java).apply {
            action = "zx.azenith.SET_FPS"
            putExtra("fps", nextHz)
        }
        context.sendBroadcast(intent)
        showRefreshRateDialog = false
    }

    // Hardware status monitoring
    val network = rememberQuickNetworkState(connectivityManager)
    val systemWifiEnabled = rememberQuickWifiEnabled(context, refreshKey = visible)
    var wifiSsidRefreshTick by remember { mutableIntStateOf(0) }
    var wifiSsidOverride by remember { mutableStateOf<String?>(null) }
    val resolvedWifiSsid = rememberQuickWifiSsid(
        active = visible,
        isWifiConnected = systemWifiEnabled && network.isWifi,
        apiLabel = network.label,
        refreshKey = network.revision + wifiSsidRefreshTick
    )
    LaunchedEffect(resolvedWifiSsid, systemWifiEnabled) {
        if (!systemWifiEnabled) {
            wifiSsidOverride = null
        } else if (resolvedWifiSsid != null && resolvedWifiSsid == wifiSsidOverride) {
            wifiSsidOverride = null
        }
    }
    val activeWifiSsid = wifiSsidOverride ?: resolvedWifiSsid
    val bluetoothEndpoints = rememberQuickBluetoothEndpoints(audioManager, bluetoothManager)
    val systemBtEnabled = rememberQuickBluetoothEnabled(context, bluetoothManager)
    val inputDevices = rememberQuickInputDevices(inputManager)

    // Optimistic toggle overrides so taps feel instant while `svc` updates the system state.
    var wifiOverride by remember { mutableStateOf<Boolean?>(null) }
    var btOverride by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(systemWifiEnabled) {
        if (wifiOverride == systemWifiEnabled) wifiOverride = null
    }
    LaunchedEffect(wifiOverride) {
        if (wifiOverride != null) {
            delay(3000L)
            wifiOverride = null
        }
    }
    LaunchedEffect(systemBtEnabled) {
        if (btOverride == systemBtEnabled) btOverride = null
    }
    LaunchedEffect(btOverride) {
        if (btOverride != null) {
            delay(3000L)
            btOverride = null
        }
    }

    val isWifiOn = wifiOverride ?: systemWifiEnabled
    val isBtOn = btOverride ?: (systemBtEnabled || bluetoothEndpoints.isNotEmpty())
    val connectedBtNames = rememberQuickConnectedBluetoothNames(
        active = visible,
        isBtOn = isBtOn,
        audioEndpoints = bluetoothEndpoints,
        inputDevices = inputDevices
    )

    val sharedScope = LocalSharedTransitionScope.current
    val wifiDialogSharedKey = "qs_wifi_dialog"
    val btDialogSharedKey = "qs_bluetooth_dialog"
    val refreshRateDialogSharedKey = "qs_refresh_rate_dialog"
    var showWifiDialog by remember { mutableStateOf(false) }
    var showBluetoothDialog by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (!visible) {
            showWifiDialog = false
            showBluetoothDialog = false
            showRefreshRateDialog = false
        }
    }

    val setWifiEnabled: (Boolean) -> Unit = { next ->
        wifiOverride = next
        CoroutineScope(Dispatchers.IO).launch {
            if (!AZenithIpcClient.setWifiEnabled(next)) {
                Shell.cmd("svc wifi ${if (next) "enable" else "disable"}").submit()
            }
        }
    }
    val setBluetoothEnabled: (Boolean) -> Unit = { next ->
        btOverride = next
        CoroutineScope(Dispatchers.IO).launch {
            if (!AZenithIpcClient.setBluetoothEnabled(next)) {
                Shell.cmd("svc bluetooth ${if (next) "enable" else "disable"}").submit()
            }
        }
    }

    val cutoutInsets = WindowInsets.displayCutout.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current
    val endSafePad = maxOf(24.dp, cutoutInsets.calculateEndPadding(layoutDirection))

    GameSpacePopupContainer(
        visible = visible,
        name = "QuickSettings",
        modifier = Modifier.fillMaxSize()
    ) {
        // Scrim overlay - dismiss on tap outside
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(animationSpec = motion.defaultEffectsSpec()),
            exit = fadeOut(animationSpec = motion.defaultEffectsSpec())
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scheme.scrim.copy(alpha = 0.35f))
                    .focusProperties { canFocus = false }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClose
                    )
            )
        }

        // Floating panel sliding in from right side with spring bouncy animation
        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(
                initialOffsetX = { fullWidth -> fullWidth },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) + fadeIn(animationSpec = motion.defaultEffectsSpec()),
            exit = slideOutHorizontally(
                targetOffsetX = { fullWidth -> fullWidth },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ) + fadeOut(animationSpec = motion.defaultEffectsSpec()),
            modifier = Modifier.fillMaxSize()
        ) {
            val scrollState = rememberScrollState()
            RegisterGamepadActions(
                enabled = visible,
                columnScrollState = scrollState
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = endSafePad, top = 16.dp, bottom = 16.dp + bottomInset),
                contentAlignment = Alignment.CenterEnd
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = scheme.surfaceContainerLow,
                    modifier = Modifier
                        .width(360.dp)
                        .fillMaxHeight()
                        .focusProperties { canFocus = false }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {} // Prevent click-through from dismissing panel
                ) {
                    val panelHazeState = remember { HazeState() }
                    val topOverlap by remember(scrollState) {
                        derivedStateOf { (scrollState.value / 48f).coerceIn(0f, 1f) }
                    }
                    val bottomFadeAlpha by remember(scrollState) {
                        derivedStateOf {
                            if (scrollState.maxValue <= 0) 0f
                            else ((scrollState.maxValue - scrollState.value) / 48f).coerceIn(0f, 1f)
                        }
                    }

                    Box(modifier = Modifier.fillMaxSize()) {
                        // Bento Widgets Scrollable Container (scrolls behind top bar & bottom fade)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .hazeSource(panelHazeState)
                                .verticalScroll(scrollState)
                                .padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 72.dp,
                                    bottom = 24.dp
                                ),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                        // Bento Row 1: Network (Wi-Fi Toggle / Hold for Dialog) & Bluetooth (BT Toggle / Hold for Dialog)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Wi-Fi / Network Bento Card (tap to toggle Wi-Fi, hold to open Wi-Fi dialog)
                            val netCategory = when {
                                isWifiOn -> stringResource(R.string.quick_settings_net_wifi)
                                network.isCellular -> stringResource(R.string.quick_settings_net_cellular)
                                else -> stringResource(R.string.quick_settings_net_wifi)
                            }
                            val netHeadline = when {
                                network.isWifi && isWifiOn -> activeWifiSsid ?: network.label
                                isWifiOn -> stringResource(R.string.quick_settings_value_active)
                                network.isCellular -> network.label
                                else -> stringResource(R.string.quick_settings_offline)
                            }
                            val toggleWifi = {
                                val next = !isWifiOn
                                playGameSpaceToggleSfx(context, next)
                                setWifiEnabled(next)
                            }
                            val openWifiDialog = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                AudioUtil.playOk(context)
                                showWifiDialog = true
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = !showWifiDialog,
                                    enter = fadeIn(animationSpec = tween(180)),
                                    exit = fadeOut(animationSpec = tween(120))
                                ) {
                                    val tileAnimScope = this
                                    val tileShape = RoundedCornerShape(20.dp)
                                    val sharedWifiMod = if (sharedScope != null) {
                                        with(sharedScope) {
                                            Modifier.sharedBounds(
                                                sharedContentState = rememberSharedContentState(key = wifiDialogSharedKey),
                                                animatedVisibilityScope = tileAnimScope,
                                                enter = fadeIn(animationSpec = tween(180)),
                                                exit = fadeOut(animationSpec = tween(120)),
                                                zIndexInOverlay = if (showWifiDialog) 2f else 0f,
                                                clipInOverlayDuringTransition = OverlayClip(tileShape)
                                            )
                                        }
                                    } else Modifier

                                    BentoStatCard(
                                        icon = when {
                                            isWifiOn -> Icons.Rounded.Wifi
                                            network.isCellular -> Icons.Rounded.SignalCellularAlt
                                            else -> Icons.Rounded.WifiOff
                                        },
                                        iconContainerColor = if (isWifiOn) scheme.primaryContainer else scheme.surfaceContainerHigh,
                                        iconTint = if (isWifiOn) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                        category = netCategory,
                                        headline = netHeadline,
                                        active = isWifiOn,
                                        activeContainerColor = scheme.primaryContainer.copy(alpha = 0.28f),
                                        horizontalNav = HorizontalNav.BLOCK_LEFT,
                                        onClick = toggleWifi,
                                        onLongClick = openWifiDialog,
                                        modifier = Modifier.fillMaxWidth().then(sharedWifiMod)
                                    )
                                }
                            }

                            // Bluetooth Bento Card (tap to toggle Bluetooth, hold to open Bluetooth dialog)
                            val btHeadline = when {
                                !isBtOn -> stringResource(R.string.quick_settings_value_none)
                                connectedBtNames.size == 1 -> connectedBtNames[0]
                                connectedBtNames.size > 1 -> stringResource(
                                    R.string.quick_settings_bt_connected_count,
                                    connectedBtNames.size
                                )
                                else -> stringResource(R.string.quick_settings_value_active)
                            }
                            val toggleBluetooth = {
                                val next = !isBtOn
                                playGameSpaceToggleSfx(context, next)
                                setBluetoothEnabled(next)
                            }
                            val openBluetoothDialog = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                AudioUtil.playOk(context)
                                showBluetoothDialog = true
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = !showBluetoothDialog,
                                    enter = fadeIn(animationSpec = tween(180)),
                                    exit = fadeOut(animationSpec = tween(120))
                                ) {
                                    val tileAnimScope = this
                                    val tileShape = RoundedCornerShape(20.dp)
                                    val sharedBtMod = if (sharedScope != null) {
                                        with(sharedScope) {
                                            Modifier.sharedBounds(
                                                sharedContentState = rememberSharedContentState(key = btDialogSharedKey),
                                                animatedVisibilityScope = tileAnimScope,
                                                enter = fadeIn(animationSpec = tween(180)),
                                                exit = fadeOut(animationSpec = tween(120)),
                                                zIndexInOverlay = if (showBluetoothDialog) 2f else 0f,
                                                clipInOverlayDuringTransition = OverlayClip(tileShape)
                                            )
                                        }
                                    } else Modifier

                                    BentoStatCard(
                                        icon = when {
                                            isBtOn && connectedBtNames.isNotEmpty() -> Icons.Rounded.BluetoothConnected
                                            isBtOn -> Icons.Rounded.Bluetooth
                                            else -> Icons.Rounded.BluetoothDisabled
                                        },
                                        iconContainerColor = if (isBtOn) scheme.secondaryContainer else scheme.surfaceContainerHigh,
                                        iconTint = if (isBtOn) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                                        category = stringResource(R.string.quick_settings_bluetooth),
                                        headline = btHeadline,
                                        active = isBtOn,
                                        activeContainerColor = scheme.secondaryContainer.copy(alpha = 0.32f),
                                        horizontalNav = HorizontalNav.BLOCK_RIGHT,
                                        onClick = toggleBluetooth,
                                        onLongClick = openBluetoothDialog,
                                        modifier = Modifier.fillMaxWidth().then(sharedBtMod)
                                    )
                                }
                            }
                        }

                        // Bento Row 2: DND & Refresh Rate quick toggles
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            BentoStatCard(
                                icon = if (isDndOn) Icons.Rounded.DoNotDisturbOn else Icons.Rounded.DoNotDisturbOff,
                                iconContainerColor = if (isDndOn) scheme.tertiaryContainer else scheme.surfaceContainerHigh,
                                iconTint = if (isDndOn) scheme.onTertiaryContainer else scheme.onSurfaceVariant,
                                category = "Do Not Disturb",
                                headline = if (isDndOn) "Active" else "Off",
                                active = isDndOn,
                                activeContainerColor = scheme.tertiaryContainer.copy(alpha = 0.28f),
                                horizontalNav = HorizontalNav.BLOCK_LEFT,
                                onClick = { setDndEnabled(!isDndOn) },
                                modifier = Modifier.weight(1f)
                            )
                            Box(modifier = Modifier.weight(1f)) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = !showRefreshRateDialog,
                                    enter = fadeIn(animationSpec = tween(180)),
                                    exit = fadeOut(animationSpec = tween(120))
                                ) {
                                    val tileAnimScope = this
                                    val tileShape = RoundedCornerShape(20.dp)
                                    val sharedRefreshMod = if (sharedScope != null) {
                                        with(sharedScope) {
                                            Modifier.sharedBounds(
                                                sharedContentState = rememberSharedContentState(key = refreshRateDialogSharedKey),
                                                animatedVisibilityScope = tileAnimScope,
                                                enter = fadeIn(animationSpec = tween(180)),
                                                exit = fadeOut(animationSpec = tween(120)),
                                                zIndexInOverlay = if (showRefreshRateDialog) 2f else 0f,
                                                clipInOverlayDuringTransition = OverlayClip(tileShape)
                                            )
                                        }
                                    } else Modifier

                                    val openRefreshRateDialog = {
                                        AudioUtil.playOk(context)
                                        showRefreshRateDialog = true
                                    }
                                    BentoStatCard(
                                        icon = Icons.Rounded.DisplaySettings,
                                        iconContainerColor = if (canChangeRefreshRate) scheme.primaryContainer else scheme.surfaceContainerHighest,
                                        iconTint = if (canChangeRefreshRate) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                        category = "Refresh Rate",
                                        headline = "$currentHz Hz",
                                        isLoading = hzOverride != null,
                                        active = canChangeRefreshRate,
                                        activeContainerColor = scheme.primaryContainer.copy(alpha = 0.22f),
                                        horizontalNav = HorizontalNav.BLOCK_RIGHT,
                                        onClick = if (canChangeRefreshRate) openRefreshRateDialog else null,
                                        modifier = Modifier.fillMaxWidth().then(sharedRefreshMod)
                                    )
                                }
                            }
                        }

                        // Bento Row 3: Input Mode Hero Bento Card
                        val connectedGamepad = inputDevices.firstOrNull {
                            it.kind == QuickInputKind.Controller
                        }
                        val isGamepadActive = GamepadInput.dpadMode || (connectedGamepad != null && GamepadInput.active)
                        BentoInputHeroCard(
                            isGamepad = isGamepadActive,
                            controllerName = connectedGamepad?.name?.takeIf { it.isNotBlank() },
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Bento Row 4: Media Volume Slider + Mute Toggle
                        val toggleMute: () -> Unit = {
                            if (isMuted) {
                                val restore = lastNonZeroVol.coerceIn(0.1f, 1f)
                                volFraction = restore
                                audioManager?.setStreamVolume(
                                    AudioManager.STREAM_MUSIC,
                                    (restore * maxVol).roundToInt(),
                                    0
                                )
                                playGameSpaceToggleSfx(context, true)
                            } else {
                                lastNonZeroVol = volFraction
                                volFraction = 0f
                                audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                                playGameSpaceToggleSfx(context, false)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BentoSliderCard(
                                icon = when {
                                    isMuted -> Icons.AutoMirrored.Rounded.VolumeOff
                                    volFraction < 0.5f -> Icons.AutoMirrored.Rounded.VolumeDown
                                    else -> Icons.AutoMirrored.Rounded.VolumeUp
                                },
                                title = stringResource(R.string.quick_settings_volume),
                                valuePercent = (volFraction * 100).roundToInt(),
                                accent = if (isMuted) scheme.onSurfaceVariant else scheme.primary,
                                onAccent = if (isMuted) scheme.surface else scheme.onPrimary,
                                value = volFraction,
                                onValueChange = { newFraction ->
                                    volFraction = newFraction
                                    if (newFraction > 0.01f) lastNonZeroVol = newFraction
                                    audioManager?.setStreamVolume(
                                        AudioManager.STREAM_MUSIC,
                                        (newFraction * maxVol).roundToInt(),
                                        0
                                    )
                                },
                                onActivate = toggleMute,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = CircleShape,
                                color = if (isMuted) scheme.errorContainer else scheme.surfaceContainerHighest,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = toggleMute)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                        contentDescription = if (isMuted) "Unmute" else "Mute",
                                        tint = if (isMuted) scheme.onErrorContainer else scheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        // Bento Row 5: Display Brightness Slider + Auto-Brightness Toggle
                        val setAutoBrightnessEnabled: (Boolean) -> Unit = { next ->
                            autoBrightness = next
                            playGameSpaceToggleSfx(context, next)
                            CoroutineScope(Dispatchers.IO).launch {
                                if (!AZenithIpcClient.setAutoBrightness(next)) {
                                    Shell.cmd("settings put system screen_brightness_mode ${if (next) 1 else 0}").submit()
                                }
                            }
                            activity?.window?.let { window ->
                                val attrs = window.attributes
                                attrs.screenBrightness = if (next) {
                                    WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                                } else {
                                    brightnessFraction.coerceIn(0.01f, 1f)
                                }
                                window.attributes = attrs
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BentoSliderCard(
                                icon = when {
                                    autoBrightness -> Icons.Rounded.BrightnessAuto
                                    brightnessFraction < 0.33f -> Icons.Rounded.BrightnessLow
                                    brightnessFraction < 0.66f -> Icons.Rounded.BrightnessMedium
                                    else -> Icons.Rounded.BrightnessHigh
                                },
                                title = if (autoBrightness) "Auto Brightness" else stringResource(R.string.quick_settings_brightness),
                                valuePercent = (brightnessFraction * 100).roundToInt(),
                                accent = scheme.tertiary,
                                onAccent = scheme.onTertiary,
                                value = brightnessFraction,
                                minFraction = 0.01f,
                                onValueChange = { newFraction ->
                                    if (autoBrightness) {
                                        autoBrightness = false
                                        CoroutineScope(Dispatchers.IO).launch {
                                            if (!AZenithIpcClient.setAutoBrightness(false)) {
                                                Shell.cmd("settings put system screen_brightness_mode 0").submit()
                                            }
                                        }
                                    }
                                    brightnessFraction = newFraction
                                    activity?.window?.let { window ->
                                        val attributes = window.attributes
                                        attributes.screenBrightness = newFraction.coerceIn(0.01f, 1f)
                                        window.attributes = attributes
                                    }
                                },
                                onActivate = { setAutoBrightnessEnabled(!autoBrightness) },
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = CircleShape,
                                color = if (autoBrightness) scheme.tertiaryContainer else scheme.surfaceContainerHighest,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { setAutoBrightnessEnabled(!autoBrightness) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.BrightnessAuto,
                                        contentDescription = stringResource(R.string.sidepanel_auto_brightness),
                                        tint = if (autoBrightness) scheme.onTertiaryContainer else scheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                        }

                        // Full-width Manager-style Top Bar with progressive blur / gradient fade
                        CompositionLocalProvider(LocalAppHazeState provides panelHazeState) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .appBarFade(scheme.surfaceContainerLow, topOverlap)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {}
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 18.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = scheme.primaryContainer,
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Tune,
                                                    contentDescription = null,
                                                    tint = scheme.onPrimaryContainer,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = stringResource(R.string.quick_settings_title),
                                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                            color = scheme.onSurface
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            AudioUtil.playCancel(context)
                                            onClose()
                                        },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .focusProperties { canFocus = false }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.dialog_cancel),
                                            tint = scheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Full-width Bottom Edge Fade (gradient only, fades out at bottom of scroll)
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(36.dp)
                                .graphicsLayer { alpha = bottomFadeAlpha }
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color.Transparent,
                                        0.55f to scheme.surfaceContainerLow.copy(alpha = 0.72f),
                                        1f to scheme.surfaceContainerLow
                                    )
                                )
                        )
                    }
                }
            }
        }

    QuickSettingsWifiDialog(
        visible = showWifiDialog,
        isWifiOn = isWifiOn,
        connectedSsid = if (isWifiOn && network.isWifi) (activeWifiSsid ?: network.label) else null,
        onToggleWifi = setWifiEnabled,
        onWifiConnected = { ssid ->
            wifiSsidOverride = ssid
            wifiSsidRefreshTick++
        },
        onDismiss = { showWifiDialog = false },
        sharedKey = wifiDialogSharedKey
    )

    QuickSettingsBluetoothDialog(
        visible = showBluetoothDialog,
        isBtOn = isBtOn,
        audioEndpoints = bluetoothEndpoints,
        inputDevices = inputDevices,
        bluetoothManager = bluetoothManager,
        onToggleBluetooth = setBluetoothEnabled,
        onDismiss = { showBluetoothDialog = false },
        sharedKey = btDialogSharedKey
    )

    QuickSettingsRefreshRateDialog(
        visible = showRefreshRateDialog,
        rates = supportedHz,
        currentHz = currentHz,
        onSelect = applyRefreshRate,
        onDismiss = { showRefreshRateDialog = false },
        sharedKey = refreshRateDialogSharedKey
    )
    }
}

/**
 * Pure Material 3 Bento Stat Card.
 * Compact, borderless filled surface with prominent icon container, category label, and headline status.
 */
@Composable
internal fun BentoStatCard(
    icon: ImageVector,
    iconContainerColor: Color,
    iconTint: Color,
    category: String,
    headline: String,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    active: Boolean = false,
    activeContainerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
    horizontalNav: HorizontalNav = HorizontalNav.BLOCK_BOTH,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val cardShape = RoundedCornerShape(20.dp)
    var isFocused by remember { mutableStateOf(false) }
    val isGamepadHolding = isFocused && onLongClick != null && GamepadShortcuts.isConfirmHolding
    val holdPress by animateFloatAsState(
        targetValue = if (isGamepadHolding) 1f else 0f,
        animationSpec = motion.fastSpatialSpec(),
        label = "BentoStatHoldPress"
    )
    val animatedCardColor by animateColorAsState(
        targetValue = if (active) activeContainerColor else scheme.surfaceContainerHighest,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "BentoStatCardBg"
    )
    val animatedIconBg by animateColorAsState(
        targetValue = iconContainerColor,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "BentoStatIconBg"
    )
    val animatedIconTint by animateColorAsState(
        targetValue = iconTint,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "BentoStatIconTint"
    )
    val interactiveModifier = if (onClick != null || onLongClick != null) {
        modifier
            .graphicsLayer {
                val s = 1f - 0.045f * holdPress
                scaleX = s
                scaleY = s
            }
            .springPressBounce(pressedScale = 0.96f)
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
            .then(
                if (onLongClick != null) {
                    Modifier.onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown &&
                            event.nativeKeyEvent.repeatCount == 0 &&
                            event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BUTTON_X
                        ) {
                            onLongClick()
                            true
                        } else {
                            false
                        }
                    }
                } else Modifier
            )
            .gamepadFocusOutline(
                shape = cardShape,
                register = true,
                horizontalNav = horizontalNav,
                onActivate = onClick ?: onLongClick,
                onHoldActivate = onLongClick
            )
            .clip(cardShape)
            .focusProperties { canFocus = false }
            .combinedClickable(
                onClick = { onClick?.invoke() },
                onLongClick = onLongClick
            )
    } else {
        modifier
    }

    Surface(
        shape = cardShape,
        color = animatedCardColor,
        modifier = interactiveModifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = animatedIconBg,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = animatedIconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = category,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(2.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BlurCrossfadeText(
                    text = headline,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    blurRadius = 4.dp,
                    durationMillis = 350
                )
                androidx.compose.animation.AnimatedVisibility(
                    visible = isLoading,
                    enter = fadeIn(animationSpec = tween(150)),
                    exit = fadeOut(animationSpec = tween(150))
                ) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(13.dp),
                        strokeWidth = 2.dp,
                        color = scheme.primary
                    )
                }
            }
        }
    }
}

/**
 * Pure Material 3 Input Mode Hero Bento Card.
 * Expressively morphs between Touch Screen and Gamepad modes upon user input or controller detection.
 */
@Composable
internal fun BentoInputHeroCard(
    isGamepad: Boolean,
    controllerName: String?,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = scheme.surfaceContainerHighest,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (isGamepad) scheme.secondaryContainer else scheme.surfaceContainerHigh,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    AnimatedContent(
                        targetState = isGamepad,
                        transitionSpec = {
                            (fadeIn(animationSpec = motion.defaultEffectsSpec()) +
                                scaleIn(animationSpec = motion.defaultSpatialSpec(), initialScale = 0.8f))
                                .togetherWith(
                                    fadeOut(animationSpec = motion.defaultEffectsSpec()) +
                                        scaleOut(animationSpec = motion.defaultSpatialSpec(), targetScale = 0.8f)
                                )
                        },
                        label = "InputHeroIcon"
                    ) { gamepadActive ->
                        Icon(
                            imageVector = if (gamepadActive) Icons.Rounded.SportsEsports else Icons.Rounded.TouchApp,
                            contentDescription = null,
                            tint = if (gamepadActive) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.quick_settings_input_devices),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = scheme.onSurfaceVariant
                )
                Spacer(Modifier.height(2.dp))
                val inputTitle = if (isGamepad) {
                    controllerName ?: stringResource(R.string.quick_settings_gamepad)
                } else {
                    stringResource(R.string.quick_settings_input_touchscreen)
                }
                BlurCrossfadeText(
                    text = inputTitle,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    blurRadius = 4.dp,
                    durationMillis = 350
                )
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isGamepad) scheme.secondaryContainer else scheme.surfaceContainerHigh
            ) {
                BlurCrossfadeText(
                    text = if (isGamepad) "GAMEPAD" else "TOUCH",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 0.8.sp
                    ),
                    color = if (isGamepad) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    maxLines = 1,
                    blurRadius = 3.dp,
                    durationMillis = 300
                )
            }
        }
    }
}

/**
 * Connected filled pill slider card with real-time value percentage, haptics, and D-pad support.
 */
@Composable
internal fun BentoSliderCard(
    icon: ImageVector,
    title: String,
    valuePercent: Int,
    accent: Color,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onAccent: Color = MaterialTheme.colorScheme.onPrimary,
    minFraction: Float = 0f,
    onValueChangeFinished: () -> Unit = {},
    onActivate: (() -> Unit)? = null,
    onHeaderClick: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    var lastHapticBucket by remember { mutableIntStateOf(-1) }
    val clamped = value.coerceIn(0f, 1f)
    val clipPillPath = remember { Path() }

    fun emitFromX(x: Float, widthPx: Float) {
        if (widthPx <= 0f) return
        val next = (x / widthPx).coerceIn(minFraction, 1f)
        val bucket = (next * 20f).roundToInt()
        if (bucket != lastHapticBucket) {
            lastHapticBucket = bucket
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        onValueChange(next)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        val next = (clamped - 0.05f).coerceIn(minFraction, 1f)
                        if (next != clamped) {
                            onValueChange(next)
                            onValueChangeFinished()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        val next = (clamped + 0.05f).coerceIn(minFraction, 1f)
                        if (next != clamped) {
                            onValueChange(next)
                            onValueChangeFinished()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        true
                    }
                    else -> false
                }
            }
            .gamepadFocusOutline(
                shape = CircleShape,
                register = true,
                slider = true,
                onActivate = onActivate
            )
            .clip(CircleShape)
            .background(scheme.surfaceContainerHighest)
            .pointerInput(minFraction) {
                detectTapGestures { offset ->
                    emitFromX(offset.x, size.width.toFloat())
                    onValueChangeFinished()
                }
            }
            .pointerInput(minFraction) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        emitFromX(offset.x, size.width.toFloat())
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        emitFromX(change.position.x, size.width.toFloat())
                    },
                    onDragEnd = { onValueChangeFinished() },
                    onDragCancel = { onValueChangeFinished() }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val fillWidth = maxWidth * clamped
        if (fillWidth > 0.dp) {
            Box(
                modifier = Modifier
                    .width(fillWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(accent)
            )
        }

        val labelStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
        val valueStyle = MaterialTheme.typography.labelLarge.copy(
            fontWeight = FontWeight.Bold,
            fontFeatureSettings = "tnum"
        )

        // Base pass: high-contrast colors on the unfilled track
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f, fill = false)
                    .then(
                        if (onHeaderClick != null) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onHeaderClick
                            )
                        } else Modifier
                    )
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = title,
                    style = labelStyle,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "$valuePercent%",
                style = valueStyle,
                color = scheme.onSurfaceVariant,
                maxLines = 1
            )
        }

        // Split-contrast pass: onAccent clipped strictly to the active fill pill
        if (clamped > 0f) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val fillPx = size.width * clamped
                        if (fillPx > 0f) {
                            val r = minOf(fillPx, size.height) / 2f
                            clipPillPath.reset()
                            clipPillPath.addRoundRect(
                                RoundRect(
                                    left = 0f,
                                    top = 0f,
                                    right = fillPx,
                                    bottom = size.height,
                                    cornerRadius = CornerRadius(r, r)
                                )
                            )
                            clipPath(clipPillPath) {
                                this@drawWithContent.drawContent()
                            }
                        }
                    }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = onAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = title,
                        style = labelStyle,
                        color = onAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "$valuePercent%",
                    style = valueStyle,
                    color = onAccent,
                    maxLines = 1
                )
            }
        }
    }
}
