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

import android.content.Context
import android.os.Build
import android.view.KeyEvent
import zx.azenith.ui.theme.ColorMode
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import zx.azenith.R
import zx.azenith.ui.component.DialogSpec
import zx.azenith.ui.component.gamepadFocusOutline
import zx.azenith.ui.util.RebootManager
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.material3.Material3
import dev.chrisbanes.haze.hazeSource
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import zx.azenith.ui.component.GamepadFocusRoot
import zx.azenith.ui.component.GamepadShortcuts
import zx.azenith.ui.component.LocalGamepadFocusEnabled
import zx.azenith.ui.component.ZXDropDownNav
import zx.azenith.ui.util.TapHapticState
import zx.azenith.ui.util.AudioUtil
import zx.azenith.ui.util.getChipsetName
import zx.azenith.ui.util.getRealDeviceName
import zx.azenith.ui.util.getSupportedRefreshRatesPicker
import zx.azenith.ui.viewmodel.ApplistViewmodel

/**
 * ZXGameSpace Material 3 Expressive home screen with full touch and controller support.
 * Coordinates the Ribbon, Hero/Hub/Library Stages, Overlays, and Settings panels.
 */
@Composable
fun ZXGameSpaceHub(
    introActive: Boolean = false,
    profile: String,
    profileValue: String = "",
    games: List<ApplistViewmodel.AppInfo>,
    allApps: List<ApplistViewmodel.AppInfo> = games,
    onApplyProfile: (String) -> Unit = {},
    onLaunch: (ApplistViewmodel.AppInfo) -> Unit,
    onExit: () -> Unit,
    onExitApp: () -> Unit = {},
    loading: Boolean = false
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val effectsSpec = motion.defaultEffectsSpec<Float>()
    val spatialSpec = motion.defaultSpatialSpec<androidx.compose.ui.unit.IntSize>()

    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var appScalePercent by remember {
        mutableIntStateOf(prefs.getInt("gamespace_app_scale", 75).coerceIn(60, 100))
    }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "gamespace_app_scale") {
                appScalePercent = prefs.getInt("gamespace_app_scale", 75).coerceIn(60, 100)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val scope = rememberCoroutineScope()
    val ribbonFocusRequester = remember { FocusRequester() }
    val libraryFilterFocusRequester = remember { FocusRequester() }
    var category by rememberSaveable { mutableStateOf(TopCategory.Games) }
    var selectedSettingsTab by rememberSaveable { mutableStateOf(SettingsSidebarTab.General) }

    LaunchedEffect(category) {
        if (category != TopCategory.Settings) {
            selectedSettingsTab = SettingsSidebarTab.General
        }
    }
    var selectedRibbonIndex by remember { mutableIntStateOf(0) }
    var exitPrompt by remember { mutableStateOf(false) }

    var prevExitPrompt by remember { mutableStateOf(false) }
    LaunchedEffect(exitPrompt) {
        if (exitPrompt && !prevExitPrompt) {
            zx.azenith.ui.util.AudioUtil.playNotice(context)
        } else if (!exitPrompt && prevExitPrompt) {
            zx.azenith.ui.util.AudioUtil.playNoticeBack(context)
        }
        prevExitPrompt = exitPrompt
    }

    var tuningPkg by remember { mutableStateOf<String?>(null) }
    var wallpaperPkg by remember { mutableStateOf<String?>(null) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var quickSettingsOpen by remember { mutableStateOf(false) }
    var nowPlayingOpen by remember { mutableStateOf(false) }
    var nowPlayingAnchor by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var pendingLaunchApp by remember { mutableStateOf<ApplistViewmodel.AppInfo?>(null) }
    var pendingLaunchPkg by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var sidePanelPromptOpen by remember { mutableStateOf(false) }
    var pendingRebootDialogOpen by remember { mutableStateOf(false) }
    val pendingReboot by RebootManager.pendingReboot.collectAsState()
    val dirtyRebootKeys by RebootManager.dirtyKeys.collectAsState()
    LaunchedEffect(Unit) {
        RebootManager.attachContext(context)
        RebootManager.refreshModuleFlag()
    }
    val launchController = remember { GameLaunchController() }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, launchController) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> launchController.onActivityPaused()
                androidx.lifecycle.Lifecycle.Event.ON_START,
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> launchController.onActivityResumed(scope)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            launchController.onDispose()
        }
    }
    val requestPackageLaunch: (String, String?) -> Unit = { pkg, label ->
        if (!launchController.isRunning) {
            val setupDone = prefs.getBoolean("gamespace_sidepanel_setup_done", false)
            if (!setupDone) {
                pendingLaunchApp = allApps.firstOrNull { it.packageName == pkg }
                    ?: games.firstOrNull { it.packageName == pkg }
                pendingLaunchPkg = pkg to label
                sidePanelPromptOpen = true
            } else {
                launchController.requestLaunch(scope, context, pkg, label)
            }
        }
    }
    val requestAppLaunch: (ApplistViewmodel.AppInfo) -> Unit = { app ->
        requestPackageLaunch(app.packageName, app.label)
    }
    val welcomeScroll = rememberScrollState()
    var homeExpanded by remember { mutableStateOf(false) }
    var libraryExpanded by remember { mutableStateOf(false) }

    val enabledApps = remember(games, allApps) {
        (games + allApps)
            .distinctBy { it.packageName }
            .filter { it.isEnabledInConfig }
            .sortedBy { it.label.lowercase() }
    }

    val ribbonEntries = remember(enabledApps) {
        buildList {
            add(RibbonEntry.Welcome)
            enabledApps.forEach { add(RibbonEntry.Game(it)) }
            add(RibbonEntry.Library)
            add(RibbonEntry.WrapToFirst)
        }
    }

    // Keep selectedRibbonIndex anchored to the same logical entry (especially Library
    // and the current Game) when enabling/disabling a game shifts ribbonEntries indices.
    var trackedEntryKey by remember { mutableStateOf<Any>(RibbonEntry.Welcome) }
    var lastRibbonEntries by remember { mutableStateOf(ribbonEntries) }
    if (lastRibbonEntries !== ribbonEntries) {
        val remapped = when (val key = trackedEntryKey) {
            RibbonEntry.Welcome -> 0
            RibbonEntry.Library -> ribbonEntries.indexOf(RibbonEntry.Library)
            RibbonEntry.WrapToFirst -> ribbonEntries.indexOf(RibbonEntry.WrapToFirst)
            is String -> ribbonEntries.indexOfFirst { it is RibbonEntry.Game && it.app.packageName == key }
            else -> -1
        }
        if (remapped >= 0) {
            selectedRibbonIndex = remapped
        }
        lastRibbonEntries = ribbonEntries
    }

    var previousRibbonIndex by remember { mutableIntStateOf(0) }
    val safeIndex = selectedRibbonIndex.coerceIn(0, ribbonEntries.lastIndex)
    val isNavigatingForward = (safeIndex >= previousRibbonIndex && !(previousRibbonIndex == 0 && safeIndex == ribbonEntries.lastIndex)) ||
        (previousRibbonIndex == ribbonEntries.lastIndex && safeIndex == 0)
    LaunchedEffect(safeIndex) {
        if (safeIndex != previousRibbonIndex) {
            android.util.Log.d("PAD", "gs ribbon index=$previousRibbonIndex -> $safeIndex entry=${ribbonEntries[safeIndex]}")
        }
    }
    SideEffect {
        previousRibbonIndex = safeIndex
    }
    val activeEntry = ribbonEntries[safeIndex]
    trackedEntryKey = when (activeEntry) {
        is RibbonEntry.Game -> activeEntry.app.packageName
        else -> activeEntry
    }
    val activeStageType = activeEntry.stageType
    var lastGameApp by remember { mutableStateOf(enabledApps.firstOrNull()) }
    if (activeEntry is RibbonEntry.Game) {
        lastGameApp = activeEntry.app
    }

    LaunchedEffect(activeEntry) {
        if (activeEntry != RibbonEntry.Welcome) {
            homeExpanded = false
            welcomeScroll.scrollTo(0)
        }
        if (activeEntry != RibbonEntry.Library) libraryExpanded = false
    }

    // Keep an invisible focus anchor on the collapsed Games ribbon so Compose always
    // delivers key events to GamepadFocusRoot's onPreviewKeyEvent (especially on
    // GameHeroStage where action buttons are touch-only).
    val shouldFocusRibbon = category == TopCategory.Games &&
        !homeExpanded &&
        !libraryExpanded &&
        !searchOpen &&
        !exitPrompt &&
        !sidePanelPromptOpen &&
        tuningPkg == null &&
        wallpaperPkg == null &&
        !nowPlayingOpen &&
        !quickSettingsOpen &&
        !GameSpaceOverlayState.isAnyOpen &&
        !ZXDropDownNav.isActive
    LaunchedEffect(shouldFocusRibbon, activeStageType) {
        if (shouldFocusRibbon) {
            withFrameNanos { }
            runCatching { ribbonFocusRequester.requestFocus() }
        }
    }

    val hintOwner = remember { Any() }
    val hintScreen = when {
        category == TopCategory.Settings -> GameSpaceScreenId.Settings
        activeEntry == RibbonEntry.Welcome && homeExpanded -> GameSpaceScreenId.WelcomeExpanded
        activeEntry == RibbonEntry.Welcome -> GameSpaceScreenId.Welcome
        activeEntry is RibbonEntry.Game -> GameSpaceScreenId.Game
        activeEntry == RibbonEntry.Library && libraryExpanded -> GameSpaceScreenId.LibraryExpanded
        activeEntry == RibbonEntry.Library -> GameSpaceScreenId.Library
        else -> GameSpaceScreenId.WrapToFirst
    }
    val hintOverlayOpen = introActive

    val isTopLevelPopupOpen = exitPrompt ||
        sidePanelPromptOpen ||
        pendingRebootDialogOpen ||
        tuningPkg != null ||
        wallpaperPkg != null ||
        nowPlayingOpen ||
        quickSettingsOpen ||
        searchOpen

    val isPopupConfinementActive = GameSpaceOverlayState.isAnyOpen ||
        ZXDropDownNav.isActive ||
        isTopLevelPopupOpen

    // Clear stale Manager main-pager flag while GameSpace owns the foreground so
    // GamepadFocusRoot's gamepadKeyWatch never blocks horizontal D-pad in popups/settings.
    DisposableEffect(Unit) {
        val prevOnMainPager = GamepadShortcuts.isOnMainPager
        GamepadShortcuts.isOnMainPager = false
        onDispose {
            GamepadShortcuts.isOnMainPager = prevOnMainPager
        }
    }

    LaunchedEffect(hintScreen) {
        GameSpaceHintState.setScreen(hintOwner, hintScreen)
    }
    LaunchedEffect(hintOverlayOpen) {
        GameSpaceHintState.setOverlayOpen(hintOwner, hintOverlayOpen)
    }
    DisposableEffect(hintOwner) {
        onDispose {
            GameSpaceHintState.clearScreen(hintOwner)
            GameSpaceHintState.clearOverlay(hintOwner)
        }
    }

    val clock = rememberClock()
    val battery = rememberBatteryState()
    val ramState = rememberRamState()
    val refreshHz = remember(context) {
        getSupportedRefreshRatesPicker(context).firstOrNull()?.toIntOrNull() ?: 60
    }
    val deviceName = remember(context) { getRealDeviceName(context) }
    val chipsetName = remember(context) { getChipsetName(context) }
    val overlayHazeState = remember { HazeState() }
    val backdropHazeState = remember { HazeState() }
    val baseDensity = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val scaleFactor = appScalePercent.coerceIn(60, 150) / 100f

    // The WrapToFirst stage is the ribbon's end stop: every face button, like
    // Circle, returns to the first entry instead of running its normal action.
    val backToStart: () -> Unit = { selectedRibbonIndex = 0 }

    val handleBack: () -> Unit = {
        // Circle is a plain BackHandler: dismiss an open dropdown first, then
        // walk the shell's own back stack. This used to live in a manual
        // onPreviewKeyEvent branch that the Activity consumed before it fired.
        if (ZXDropDownNav.isActive) {
            ZXDropDownNav.dismissTop()
        } else if (exitPrompt) {
            exitPrompt = false
        } else if (sidePanelPromptOpen) {
            sidePanelPromptOpen = false
            pendingLaunchApp = null
        } else if (pendingRebootDialogOpen) {
            pendingRebootDialogOpen = false
        } else if (tuningPkg != null) {
            tuningPkg = null
        } else if (wallpaperPkg != null) {
            wallpaperPkg = null
        } else if (nowPlayingOpen) {
            nowPlayingOpen = false
        } else if (quickSettingsOpen) {
            quickSettingsOpen = false
        } else if (category == TopCategory.Settings) {
            selectedSettingsTab = SettingsSidebarTab.General
            category = TopCategory.Games
        } else if (searchOpen) {
            searchOpen = false
            searchQuery = ""
        } else if (activeEntry == RibbonEntry.Welcome && homeExpanded) {
            homeExpanded = false
            // Clear the focused tile right now, not when the collapse animation
            // crosses 0.5. A lower card (library/support/learn more) still holding
            // focus makes the scroll container keep it in view, which the stage
            // gate reads as an upward scroll/fling and expands the wall again.
            focusManager.clearFocus()
        } else if (activeEntry == RibbonEntry.Library && libraryExpanded) {
            libraryExpanded = false
        } else if (selectedRibbonIndex != 0) {
            selectedRibbonIndex = 0
        } else {
            exitPrompt = true
        }
    }

    CompositionLocalProvider(
        LocalDensity provides Density(
            density = baseDensity.density * scaleFactor,
            fontScale = baseDensity.fontScale
        ),
        // GameSpace is being reworked: opt the whole subtree out of gamepad
        // focus (no ring, no activation, no focus seeding) while keeping the
        // Activity's back/search and the hub's own L1/R1 keys working.
        LocalGamepadFocusEnabled provides false
    ) {
    GamepadFocusRoot(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.surfaceContainerLowest)
            .onPreviewKeyEvent { event ->
                if (introActive) return@onPreviewKeyEvent true
                if (event.type == KeyEventType.KeyDown) {
                    when (event.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_BUTTON_L1 -> {
                            if (!isPopupConfinementActive) {
                                category = TopCategory.Games
                            }
                            true
                        }
                        KeyEvent.KEYCODE_BUTTON_R1 -> {
                            if (!isPopupConfinementActive) {
                                category = TopCategory.Settings
                            }
                            true
                        }
                        // Triggers + Select drive the shell overlays. Consume them
                        // here so the global watcher can't read Select as Back.
                        KeyEvent.KEYCODE_BUTTON_SELECT -> {
                            if (isPopupConfinementActive && !searchOpen) {
                                false
                            } else {
                                if (event.nativeKeyEvent.repeatCount == 0) {
                                    quickSettingsOpen = false
                                    nowPlayingOpen = false
                                    category = TopCategory.Games
                                    searchOpen = !searchOpen
                                    if (!searchOpen) searchQuery = ""
                                }
                                true
                            }
                        }
                        // R2 toggles quick settings, L2 toggles now playing (and also closes
                        // quick settings when quick settings is the active overlay).
                        KeyEvent.KEYCODE_BUTTON_R2 -> {
                            if (event.nativeKeyEvent.repeatCount == 0) {
                                if (!isPopupConfinementActive || quickSettingsOpen || nowPlayingOpen || searchOpen) {
                                    searchOpen = false
                                    searchQuery = ""
                                    nowPlayingOpen = false
                                    quickSettingsOpen = !quickSettingsOpen
                                }
                            }
                            true
                        }
                        KeyEvent.KEYCODE_BUTTON_L2 -> {
                            if (event.nativeKeyEvent.repeatCount == 0) {
                                if (quickSettingsOpen) {
                                    quickSettingsOpen = false
                                } else if (!isPopupConfinementActive || nowPlayingOpen || searchOpen) {
                                    searchOpen = false
                                    searchQuery = ""
                                    nowPlayingOpen = !nowPlayingOpen
                                }
                            }
                            true
                        }
                        // Face buttons: Cross (A) opens Welcome/Library/WrapToFirst,
                        // Triangle (Y) opens game Tuning, Square (X) opens Wallpaper,
                        // Start launches the game. Suppressed while any popup/overlay is open.
                        KeyEvent.KEYCODE_BUTTON_Y -> {
                            if (isPopupConfinementActive) {
                                true
                            } else if (category != TopCategory.Games) {
                                false
                            } else if (activeEntry is RibbonEntry.Game) {
                                android.util.Log.d("PAD", "gs key Y idx=$safeIndex entry=$activeEntry")
                                tuningPkg = lastGameApp?.packageName
                                true
                            } else if (activeEntry == RibbonEntry.WrapToFirst) {
                                backToStart()
                                true
                            } else {
                                false
                            }
                        }
                        KeyEvent.KEYCODE_BUTTON_THUMBR -> {
                            if (isPopupConfinementActive || !pendingReboot) {
                                false
                            } else {
                                if (event.nativeKeyEvent.repeatCount == 0) {
                                    pendingRebootDialogOpen = true
                                }
                                true
                            }
                        }
                        KeyEvent.KEYCODE_BUTTON_X -> {
                            if (isPopupConfinementActive) {
                                true
                            } else if (category != TopCategory.Games) {
                                false
                            } else if (activeEntry == RibbonEntry.WrapToFirst) {
                                backToStart()
                                true
                            } else {
                                android.util.Log.d("PAD", "gs key X idx=$safeIndex entry=$activeEntry")
                                wallpaperPkg = if (activeEntry is RibbonEntry.Game) {
                                    lastGameApp?.packageName
                                } else {
                                    "home"
                                }
                                true
                            }
                        }
                        KeyEvent.KEYCODE_BUTTON_A -> {
                            // While a popup or expanded stage is open, pass Cross through to
                            // the focused control. On the base ribbon, Cross opens Welcome/Library
                            // or wraps back to the first entry.
                            if (isPopupConfinementActive || category != TopCategory.Games) {
                                false
                            } else {
                                when (activeEntry) {
                                    RibbonEntry.Welcome -> if (!homeExpanded) {
                                        homeExpanded = true
                                        scope.launch {
                                            withFrameNanos { }
                                            focusManager.moveFocus(FocusDirection.Down)
                                        }
                                        true
                                    } else {
                                        false
                                    }
                                    RibbonEntry.Library -> if (!libraryExpanded) {
                                        libraryExpanded = true
                                        scope.launch {
                                            withFrameNanos { }
                                            runCatching { libraryFilterFocusRequester.requestFocus() }
                                        }
                                        true
                                    } else {
                                        false
                                    }
                                    RibbonEntry.WrapToFirst -> {
                                        backToStart()
                                        true
                                    }
                                    is RibbonEntry.Game -> false
                                }
                            }
                        }
                        KeyEvent.KEYCODE_BUTTON_START -> {
                            if (isPopupConfinementActive) {
                                false
                            } else if (category == TopCategory.Games && activeEntry is RibbonEntry.Game) {
                                if (event.nativeKeyEvent.repeatCount == 0) {
                                    android.util.Log.d("PAD", "gs key START idx=$safeIndex pkg=${lastGameApp?.packageName}")
                                    lastGameApp?.let { requestAppLaunch(it) }
                                }
                                true
                            } else {
                                false
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_UP,
                        KeyEvent.KEYCODE_DPAD_DOWN,
                        KeyEvent.KEYCODE_DPAD_LEFT,
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            // While any popup/overlay is open, never let the base stage or
                            // ribbon intercept D-pad keys; pass straight through to the
                            // confined popup and its focused sliders/controls.
                            if (isPopupConfinementActive) {
                                false
                            } else {
                                val keyCode = event.nativeKeyEvent.keyCode
                                // With the Bento wall open, every direction belongs to
                                // focus navigation between the cards: no outline ring is
                                // drawn, the lift is the cue, and Cross activates. Move
                                // focus ourselves and consume the key — letting it fall
                                // through would hit gamepadKeyWatch's pager block rule.
                                if (category == TopCategory.Games &&
                                    !searchOpen && activeEntry == RibbonEntry.Welcome && homeExpanded
                                ) {
                                    val direction = when (keyCode) {
                                        KeyEvent.KEYCODE_DPAD_UP -> FocusDirection.Up
                                        KeyEvent.KEYCODE_DPAD_DOWN -> FocusDirection.Down
                                        KeyEvent.KEYCODE_DPAD_LEFT -> FocusDirection.Left
                                        else -> FocusDirection.Right
                                    }
                                    focusManager.moveFocus(direction)
                                    true
                                } else if (activeEntry == RibbonEntry.Library && libraryExpanded) {
                                    // The library is open: every direction walks focus between
                                    // the filter bar and app tiles. Up that reaches the filter
                                    // simply stops there — the filter row consumes it — instead
                                    // of reopening the ribbon.
                                    val direction = when (keyCode) {
                                        KeyEvent.KEYCODE_DPAD_UP -> FocusDirection.Up
                                        KeyEvent.KEYCODE_DPAD_DOWN -> FocusDirection.Down
                                        KeyEvent.KEYCODE_DPAD_LEFT -> FocusDirection.Left
                                        else -> FocusDirection.Right
                                    }
                                    focusManager.moveFocus(direction)
                                    true
                                } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP ||
                                    keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                                ) {
                                    // On the collapsed ribbon, vertical keys must do nothing:
                                    // focus search would otherwise land on the top-bar tabs or
                                    // the collapsed Bento tiles and paint their highlight.
                                    if (category == TopCategory.Games && !searchOpen) {
                                        true
                                    } else {
                                        false
                                    }
                                } else if (category != TopCategory.Games || searchOpen) {
                                    false
                                } else {
                                    // Horizontal pad walks the ribbon to locate a game.
                                    // Repeats arrive from GamepadDirectionRepeat accelerating.
                                    val forward = keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                                    val next = (safeIndex + if (forward) 1 else -1)
                                        .coerceIn(0, ribbonEntries.lastIndex)
                                    if (next != safeIndex) {
                                        selectedRibbonIndex = next
                                        if (ribbonEntries.getOrNull(next) != RibbonEntry.Welcome) {
                                            homeExpanded = false
                                        }
                                        // Scroll sound/haptic come from the ribbon's own
                                        // index-crossing effect; playing it here too doubled it.
                                    }
                                    true
                                }
                            }
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
    ) {
        val introReveal = LocalIntroRevealState.current
        val hubPrefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
        var dynamicWavesOnly by remember {
            mutableStateOf(hubPrefs.getBoolean(DYNAMIC_WAVES_ONLY_PREF, false))
        }
        DisposableEffect(hubPrefs) {
            val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == DYNAMIC_WAVES_ONLY_PREF) {
                    dynamicWavesOnly = hubPrefs.getBoolean(DYNAMIC_WAVES_ONLY_PREF, false)
                }
            }
            hubPrefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { hubPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }

        // Dynamic full-bleed atmospheric backdrop driven by the selected ribbon entry.
        // Both the intro zoom-from-blur (1.03x -> 1.00x) and the game-launch blur are
        // applied inside this single graphicsLayer so the ramp never recomposes.
        // In Dynamic Waves Only mode, the wave performs its own subtle pull-back without intro blur.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val introBackdrop = introReveal?.backdropProgress?.value ?: 1f
                    val introScale = if (dynamicWavesOnly) 1f else 1.03f - 0.03f * introBackdrop
                    scaleX = introScale
                    scaleY = introScale
                    val introBlurDp = if (dynamicWavesOnly) 0f else (1f - introBackdrop) * 14f
                    val radiusDp = maxOf(launchController.blurDpAnim.value, introBlurDp)
                    renderEffect = if (radiusDp > 0.01f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        // Chain up to 4 passes of 25dp each: Skia/HWUI single-pass blur caps out
                        // around ~25-30dp, so chaining multiple passes makes high-dp blur truly
                        // smooth and uniform ("rata") all the way up to 100dp.
                        val maxPassPx = 25f * density
                        var remainingPx = radiusDp * density
                        var effect: android.graphics.RenderEffect? = null
                        var passes = 0
                        while (remainingPx > 0.5f && passes < 4) {
                            val stepPx = remainingPx.coerceAtMost(maxPassPx)
                            val blur = android.graphics.RenderEffect.createBlurEffect(
                                stepPx,
                                stepPx,
                                android.graphics.Shader.TileMode.CLAMP
                            )
                            effect = if (effect == null) {
                                blur
                            } else {
                                android.graphics.RenderEffect.createChainEffect(blur, effect)
                            }
                            remainingPx -= stepPx
                            passes++
                        }
                        effect?.asComposeRenderEffect()
                    } else {
                        null
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(backdropHazeState)
                    .hazeSource(overlayHazeState, zIndex = 0f)
            ) {
                val backdropCoveredByBlur = category == TopCategory.Settings ||
                    (category == TopCategory.Games && activeEntry == RibbonEntry.Library) ||
                    searchOpen ||
                    homeExpanded
                ZXGameSpaceStageBackdrop(
                    entry = activeEntry,
                    launchShapesElapsedMs = { launchController.shapesElapsedMsAnim.value },
                    wavesRunning = !backdropCoveredByBlur
                )
            }
        }

        // Hub UI + popups layer: fades and scales down as one layer during game launch
        // while leaving the wallpaper backdrop underneath untouched (darkened by the scrim).
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = launchController.contentFadeAnim.value
                    alpha = (1f - p).coerceIn(0f, 1f)
                    val s = 1f + (UI_OUT_END_SCALE - 1f) * p
                    scaleX = s
                    scaleY = s
                }
        ) {

        val isAmoled = remember { prefs.getInt("color_mode", ColorMode.SYSTEM.value) == ColorMode.DARKAMOLED.value }
        val isHomescreenScrolled = category == TopCategory.Games && activeEntry == RibbonEntry.Welcome && (homeExpanded || welcomeScroll.value > 10)
        val isLibrary = category == TopCategory.Games && activeEntry == RibbonEntry.Library
        val isSettings = category == TopCategory.Settings

        val targetBlurAlpha = when {
            isSettings -> 1f
            isLibrary -> 1f
            searchOpen -> 1f
            isHomescreenScrolled -> {
                if (homeExpanded) 1f else (welcomeScroll.value.toFloat() / 180f).coerceIn(0f, 1f)
            }
            else -> 0f
        }

        // Focused background atmospheric blur over the wallpaper when scrolling into widgets, on Library, or in Settings
        val backdropBlurAlpha by animateFloatAsState(
            targetValue = targetBlurAlpha,
            animationSpec = motion.defaultEffectsSpec(),
            label = "BackdropBlurAlpha"
        )
        if (backdropBlurAlpha > 0.001f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = backdropBlurAlpha }
                    .hazeBlur(
                        input = HazeInput.Sources(backdropHazeState),
                        style = HazeBlurStyle.Material3(
                            containerColor = scheme.surfaceContainerLowest.copy(alpha = if (isAmoled) 0.60f else 0.52f)
                        ) {
                            blurRadius(28.dp)
                        }
                    )
            )
        }

        val isScrolled = category == TopCategory.Games && activeEntry == RibbonEntry.Welcome && (homeExpanded || welcomeScroll.value > 15)
        val isHomeLogoGone = (category != TopCategory.Games) ||
            (activeEntry != RibbonEntry.Welcome) ||
            (activeEntry == RibbonEntry.Welcome && (homeExpanded || welcomeScroll.value > 15))
        val topBarScrimAlpha by animateFloatAsState(
            targetValue = if (isScrolled) 1f else 0f,
            animationSpec = motion.defaultEffectsSpec<Float>(),
            label = "TopBarScrimAlpha"
        )

        // Continuous edge-to-edge top bar gradient scrim merging with the status bar
        if (topBarScrimAlpha > 0.01f && category == TopCategory.Games) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(115.dp)
                    .graphicsLayer { alpha = topBarScrimAlpha }
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                scheme.surface.copy(alpha = 0.96f),
                                scheme.surface.copy(alpha = 0.85f),
                                scheme.surface.copy(alpha = 0.35f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }

        val cutoutInsets = WindowInsets.displayCutout.asPaddingValues()
        val layoutDirection = LocalLayoutDirection.current
        val startSafePad = maxOf(32.dp, cutoutInsets.calculateStartPadding(layoutDirection))
        val endSafePad = maxOf(32.dp, cutoutInsets.calculateEndPadding(layoutDirection))
        val topSafePad = maxOf(14.dp, cutoutInsets.calculateTopPadding())

        val screenDensity = LocalDensity.current
        val screenHeightPx = with(screenDensity) {
            LocalConfiguration.current.screenHeightDp.dp.toPx()
        }
        var hintBarHeightPx by remember { mutableIntStateOf(0) }
        val hintBarBottomInset = if (GameSpaceHintState.isVisible && hintBarHeightPx > 0) {
            with(screenDensity) { hintBarHeightPx.toDp() }
        } else {
            0.dp
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(overlayHazeState, zIndex = 1f)
                .padding(top = topSafePad)
        ) {
            Box(
                modifier = Modifier
                    .padding(start = startSafePad, end = endSafePad)
                    .graphicsLayer {
                        val p = introReveal?.chromeProgress?.value ?: 1f
                        alpha = p
                        val s = 0.9f + 0.1f * p
                        scaleX = s
                        scaleY = s
                    }
            ) {
                ZXGameSpaceTopBar(
                selectedCategory = category,
                clock = clock,
                battery = battery,
                isHomeLogoGone = isHomeLogoGone,
                onSelectCategory = {
                    searchOpen = false
                    searchQuery = ""
                    if (it != TopCategory.Settings) {
                        selectedSettingsTab = SettingsSidebarTab.General
                    }
                    category = it
                },
                searchOpen = searchOpen,
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                onSearchClose = {
                    searchOpen = false
                    searchQuery = ""
                },
                onSearchClick = {
                    category = TopCategory.Games
                    searchOpen = true
                },
                onSettingsClick = {
                    searchOpen = false
                    searchQuery = ""
                    if (category == TopCategory.Settings) {
                        selectedSettingsTab = SettingsSidebarTab.General
                        category = TopCategory.Games
                    } else {
                        selectedSettingsTab = SettingsSidebarTab.General
                        category = TopCategory.Settings
                    }
                },
                onAvatarClick = {
                    searchOpen = false
                    searchQuery = ""
                    val nextProfile = when (profileValue) {
                        "1" -> "2"
                        "2" -> "3"
                        else -> "1"
                    }
                    onApplyProfile(nextProfile)
                },
                onStatusClick = {
                    searchOpen = false
                    searchQuery = ""
                    quickSettingsOpen = !quickSettingsOpen
                },
                isNowPlayingOpen = nowPlayingOpen,
                onNowPlayingClick = {
                    searchOpen = false
                    searchQuery = ""
                    nowPlayingOpen = !nowPlayingOpen
                },
                onNowPlayingAnchor = { nowPlayingAnchor = it },
                onLogoClick = {
                    searchOpen = false
                    searchQuery = ""
                    category = TopCategory.Games
                    selectedRibbonIndex = 0
                    homeExpanded = false
                    scope.launch {
                        welcomeScroll.animateScrollTo(0)
                    }
                },
                onExit = {
                    searchOpen = false
                    searchQuery = ""
                    exitPrompt = true
                }
            )
            }

            Spacer(Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = startSafePad, end = endSafePad)
            ) {
                AnimatedContent(
                    targetState = category,
                    transitionSpec = {
                        (fadeIn(animationSpec = motion.defaultEffectsSpec()) +
                            scaleIn(animationSpec = motion.defaultSpatialSpec(), initialScale = 0.98f))
                            .togetherWith(
                                fadeOut(animationSpec = motion.defaultEffectsSpec()) +
                                    scaleOut(animationSpec = motion.defaultSpatialSpec(), targetScale = 1.01f)
                            )
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .focusProperties {
                            if (isTopLevelPopupOpen) {
                                canFocus = false
                            }
                        },
                    label = "CategoryStageTransition"
                ) { currentCategory ->
                    when (currentCategory) {
                        TopCategory.Games -> {
                            // Games Stage
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                            ) {
                                val isRibbonVisible = !searchOpen &&
                                    !(activeEntry == RibbonEntry.Welcome && homeExpanded) &&
                                    !(activeEntry == RibbonEntry.Library && libraryExpanded)
                                AnimatedVisibility(
                                    visible = isRibbonVisible,
                                    enter = fadeIn(effectsSpec) + expandVertically(spatialSpec),
                                    exit = fadeOut(effectsSpec) + shrinkVertically(spatialSpec)
                                ) {
                                    Column {
                                        Box(
                                            modifier = Modifier.graphicsLayer {
                                                val p = introReveal?.ribbonProgress?.value ?: 1f
                                                alpha = p.coerceIn(0f, 1f)
                                                val s = 0.55f + 0.45f * p
                                                scaleX = s
                                                scaleY = s
                                                translationY = (1f - p) * (screenHeightPx * 0.30f)
                                            }
                                        ) {
                                            ZXGameSpaceTileRibbon(
                                                entries = ribbonEntries,
                                                selectedIndex = safeIndex,
                                                onSelect = {
                                                    selectedRibbonIndex = it
                                                    if (ribbonEntries.getOrNull(it) != RibbonEntry.Welcome) {
                                                        homeExpanded = false
                                                    }
                                                },
                                                onActivate = { entry ->
                                                    when (entry) {
                                                        is RibbonEntry.Game -> requestAppLaunch(entry.app)
                                                        RibbonEntry.Welcome -> {
                                                            enabledApps.firstOrNull()?.let { selectedRibbonIndex = 1 }
                                                        }
                                                        RibbonEntry.Library -> {
                                                            selectedRibbonIndex = ribbonEntries.indexOf(RibbonEntry.Library)
                                                        }
                                                        RibbonEntry.WrapToFirst -> {
                                                            selectedRibbonIndex = ribbonEntries.indexOf(RibbonEntry.WrapToFirst)
                                                        }
                                                    }
                                                },
                                                focusRequester = ribbonFocusRequester
                                            )
                                        }

                                        Spacer(Modifier.height(10.dp))
                                    }
                                }

                                val canSwipeStage = !searchOpen &&
                                    !(activeEntry == RibbonEntry.Welcome && homeExpanded) &&
                                    !(activeEntry == RibbonEntry.Library && libraryExpanded)
                                var accumulatedDragX by remember { mutableFloatStateOf(0f) }
                                var hasSwipedInCurrentGesture by remember { mutableStateOf(false) }
                                val haptic = LocalHapticFeedback.current
                                val density = LocalDensity.current

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .then(
                                            if (canSwipeStage) {
                                                Modifier.pointerInput(safeIndex, ribbonEntries.size) {
                                                    detectHorizontalDragGestures(
                                                        onDragStart = {
                                                            accumulatedDragX = 0f
                                                            hasSwipedInCurrentGesture = false
                                                        },
                                                        onDragEnd = {
                                                            accumulatedDragX = 0f
                                                            hasSwipedInCurrentGesture = false
                                                        },
                                                        onDragCancel = {
                                                            accumulatedDragX = 0f
                                                            hasSwipedInCurrentGesture = false
                                                        },
                                                        onHorizontalDrag = { change, dragAmount ->
                                                            if (!hasSwipedInCurrentGesture) {
                                                                 accumulatedDragX += dragAmount
                                                                val thresholdPx = with(density) { 32.dp.toPx() }
                                                                if (accumulatedDragX <= -thresholdPx) {
                                                                    change.consume()
                                                                    hasSwipedInCurrentGesture = true
                                                                    if (TapHapticState.enabled.value) {
                                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                    }
                                                                    if (safeIndex < ribbonEntries.lastIndex) {
                                                                        val next = safeIndex + 1
                                                                        selectedRibbonIndex = next
                                                                        if (ribbonEntries.getOrNull(next) != RibbonEntry.Welcome) {
                                                                            homeExpanded = false
                                                                        }
                                                                    }
                                                                } else if (accumulatedDragX >= thresholdPx) {
                                                                    change.consume()
                                                                    hasSwipedInCurrentGesture = true
                                                                    if (TapHapticState.enabled.value) {
                                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                    }
                                                                    if (safeIndex > 0) {
                                                                        val prev = safeIndex - 1
                                                                        selectedRibbonIndex = prev
                                                                        if (ribbonEntries.getOrNull(prev) != RibbonEntry.Welcome) {
                                                                            homeExpanded = false
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    )
                                                }
                                            } else Modifier
                                        )
                                ) {
                                    AnimatedContent(
                                        targetState = activeStageType,
                                        transitionSpec = {
                                            val movingForward = isNavigatingForward
                                            val springSpatial = spring<IntOffset>(
                                                dampingRatio = 0.65f,
                                                stiffness = 320f
                                            )
                                            val springScale = spring<Float>(
                                                dampingRatio = 0.65f,
                                                stiffness = 320f
                                            )
                                            val effectsSpec = motion.defaultEffectsSpec<Float>()

                                            val slideInOffset = { size: Int ->
                                                if (movingForward) (size * 0.18f).roundToInt()
                                                else (-size * 0.18f).roundToInt()
                                            }
                                            val slideOutOffset = { size: Int ->
                                                if (movingForward) (-size * 0.18f).roundToInt()
                                                else (size * 0.18f).roundToInt()
                                            }

                                            (slideInHorizontally(
                                                animationSpec = springSpatial,
                                                initialOffsetX = slideInOffset
                                            ) + scaleIn(
                                                animationSpec = springScale,
                                                initialScale = 0.94f
                                            ) + fadeIn(
                                                animationSpec = effectsSpec
                                            )).togetherWith(
                                                slideOutHorizontally(
                                                    animationSpec = springSpatial,
                                                    targetOffsetX = slideOutOffset
                                                ) + scaleOut(
                                                    animationSpec = springScale,
                                                    targetScale = 1.03f
                                                ) + fadeOut(
                                                    animationSpec = effectsSpec
                                                )
                                            )
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                        label = "ZXGameSpaceMainStage"
                                    ) { stageType ->
                                        when (stageType) {
                                            RibbonStageType.Welcome -> WelcomeHubStage(
                                                scroll = welcomeScroll,
                                                expanded = homeExpanded,
                                                onExpandedChange = { if (activeEntry == RibbonEntry.Welcome) homeExpanded = it },
                                                appScalePercent = appScalePercent,
                                                profile = profile,
                                                profileValue = profileValue,
                                                games = enabledApps,
                                                allAppsCount = allApps.size.coerceAtLeast(enabledApps.size),
                                                refreshHz = refreshHz,
                                                deviceName = deviceName,
                                                chipsetName = chipsetName,
                                                onApplyProfile = onApplyProfile,
                                                onOpenSettings = {
                                                    selectedSettingsTab = SettingsSidebarTab.General
                                                    category = TopCategory.Settings
                                                },
                                                onSelectGame = { game ->
                                                    val idx = ribbonEntries.indexOfFirst {
                                                        it is RibbonEntry.Game && it.app.packageName == game.packageName
                                                    }
                                                    homeExpanded = false
                                                    if (idx >= 0) selectedRibbonIndex = idx else requestAppLaunch(game)
                                                },
                                                onLaunchGame = requestAppLaunch,
                                                onOpenLibrary = {
                                                    homeExpanded = false
                                                    selectedRibbonIndex = ribbonEntries.indexOf(RibbonEntry.Library)
                                                },
                                                onOpenHomeWallpaper = { wallpaperPkg = "home" },
                                                onOpenPendingRebootDialog = { pendingRebootDialogOpen = true },
                                                bottomInset = hintBarBottomInset
                                            )

                                            RibbonStageType.Game -> {
                                                val currentGame = (activeEntry as? RibbonEntry.Game)?.app ?: lastGameApp
                                                if (currentGame != null) {
                                                    GameHeroStage(
                                                        app = currentGame,
                                                        movingForward = isNavigatingForward,
                                                        onLaunch = { requestAppLaunch(currentGame) },
                                                        onOpenAppSettings = { tuningPkg = currentGame.packageName },
                                                        onOpenWallpaperSettings = { wallpaperPkg = currentGame.packageName },
                                                        bottomInset = hintBarBottomInset
                                                    )
                                                }
                                            }

                                            RibbonStageType.Library -> LibraryGridStage(
                                                games = games,
                                                allApps = allApps,
                                                expanded = libraryExpanded,
                                                onOpenSettings = { tuningPkg = it.packageName },
                                                onExpandedChange = { if (activeEntry == RibbonEntry.Library) libraryExpanded = it },
                                                onClose = { selectedRibbonIndex = 0 },
                                                // Up at the filter row stops there; it must not
                                                // reopen the ribbon. Closing the library is Circle.
                                                onNavigateUp = {},
                                                loading = loading,
                                                filterFocusRequester = libraryFilterFocusRequester
                                            )

                                            RibbonStageType.WrapToFirst -> WrapToFirstStage(
                                                onReturnToFirst = backToStart
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        TopCategory.Settings -> {
                            ZXGameSpaceSettingsStage(
                                selectedTab = selectedSettingsTab,
                                onSelectTab = { selectedSettingsTab = it },
                                profile = profile,
                                profileValue = profileValue,
                                refreshHz = refreshHz,
                                deviceName = deviceName,
                                chipsetName = chipsetName,
                                onApplyProfile = onApplyProfile,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(bottom = hintBarBottomInset)
                            )
                        }
                    }
                }

                // Search Overlay
                ZXGameSpaceSearchOverlay(
                    visible = searchOpen,
                    onClose = {
                        searchOpen = false
                        searchQuery = ""
                    },
                    modifier = Modifier.fillMaxSize()
                ) {
                    ZXGameSpaceSearchPane(
                        query = searchQuery,
                        apps = allApps,
                        onLaunch = { app ->
                            searchOpen = false
                            searchQuery = ""
                            requestAppLaunch(app)
                        },
                        onOpenSettings = { app ->
                            searchOpen = false
                            searchQuery = ""
                            tuningPkg = app.packageName
                        },
                        onNavigateToSettingsTab = { tab ->
                            selectedSettingsTab = tab
                            category = TopCategory.Settings
                            searchOpen = false
                            searchQuery = ""
                        },
                        onClose = {
                            searchOpen = false
                            searchQuery = ""
                        }
                    )
                }
            }

            BackHandler(enabled = !introActive) {
                handleBack()
            }
        }

        // Floating Quick Settings Panel (overlay on right side, does not distort background)
        ZXGameSpaceQuickSettingsOverlay(
            visible = quickSettingsOpen,
            onClose = { quickSettingsOpen = false },
            bottomInset = hintBarBottomInset
        )

        // Floating Now Playing Media Panel (morphing popover anchored to dot)
        NowPlayingPanelOverlay(
            visible = nowPlayingOpen,
            anchor = nowPlayingAnchor,
            endSafePad = endSafePad,
            hazeState = overlayHazeState,
            onClose = { nowPlayingOpen = false },
            onNavigateToAudioSettings = {
                nowPlayingOpen = false
                selectedSettingsTab = SettingsSidebarTab.Audio
                category = TopCategory.Settings
            }
        )

        ZXGameSpaceExitDialog(
            visible = exitPrompt,
            onDismiss = { exitPrompt = false },
            onExitShell = {
                exitPrompt = false
                onExit()
            },
            onExitApp = {
                exitPrompt = false
                onExitApp()
            }
        )

        ZXGameSpaceAppSettingsOverlay(
            visible = tuningPkg != null,
            packageName = tuningPkg,
            allApps = allApps,
            hazeState = overlayHazeState,
            onLaunch = requestAppLaunch,
            onLaunchPackage = { pkg -> requestPackageLaunch(pkg, null) },
            onClose = { tuningPkg = null },
            bottomInset = hintBarBottomInset
        )

        ZXGameSpaceWallpaperOverlay(
            visible = wallpaperPkg != null,
            packageName = wallpaperPkg,
            allApps = allApps,
            hazeState = overlayHazeState,
            onLaunch = requestAppLaunch,
            onLaunchPackage = { pkg -> requestPackageLaunch(pkg, null) },
            onClose = { wallpaperPkg = null },
            bottomInset = hintBarBottomInset
        )

        ZXGameSpaceSidePanelOnboardingOverlay(
            visible = sidePanelPromptOpen,
            pendingApp = pendingLaunchApp,
            hazeState = overlayHazeState,
            onDismiss = {
                sidePanelPromptOpen = false
                pendingLaunchApp = null
                pendingLaunchPkg = null
            },
            onConfirm = {
                val appToLaunch = pendingLaunchApp
                val pkgFallback = pendingLaunchPkg
                sidePanelPromptOpen = false
                pendingLaunchApp = null
                pendingLaunchPkg = null
                val targetPkg = appToLaunch?.packageName ?: pkgFallback?.first
                val targetLabel = appToLaunch?.label ?: pkgFallback?.second
                if (targetPkg != null) {
                    scope.launch {
                        delay(240)
                        launchController.requestLaunch(scope, context, targetPkg, targetLabel)
                    }
                }
            }
        )

        val rebootCancelRequester = remember { FocusRequester() }
        val rebootLaterRequester = remember { FocusRequester() }
        val rebootNowRequester = remember { FocusRequester() }
        val dismissRebootDialog = { pendingRebootDialogOpen = false }
        val triggerCancelChanges: () -> Unit = {
            pendingRebootDialogOpen = false
            scope.launch { RebootManager.cancelAllChanges() }
        }
        val triggerRebootNow = {
            pendingRebootDialogOpen = false
            RebootManager.rebootNow()
        }
        val hubScheme = MaterialTheme.colorScheme
        GameSpaceDialog(
            visible = pendingRebootDialogOpen,
            overlayTag = "GameSpacePendingRebootDialog",
            onDismiss = dismissRebootDialog,
            spec = DialogSpec(
                minWidth = 360.dp,
                maxWidth = 480.dp,
                cornerRadius = 24.dp,
                contentPadding = 20.dp
            )
        ) {
            LaunchedEffect(pendingRebootDialogOpen) {
                if (pendingRebootDialogOpen) {
                    for (attempt in 1..12) {
                        withFrameNanos { }
                        if (runCatching { rebootLaterRequester.requestFocus() }.getOrDefault(false)) break
                    }
                }
            }
            var displayedRebootKeys by remember { mutableStateOf(dirtyRebootKeys) }
            if (dirtyRebootKeys.isNotEmpty()) displayedRebootKeys = dirtyRebootKeys
            val count = displayedRebootKeys.size
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        tint = hubScheme.error,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = stringResource(R.string.dialog_reboot_required_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = hubScheme.onSurface
                    )
                }
                Text(
                    text = if (count > 0) {
                        if (count == 1) "1 pending change requires a device reboot:"
                        else "$count pending changes require a device reboot:"
                    } else {
                        stringResource(R.string.dialog_reboot_required_content)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = hubScheme.onSurfaceVariant
                )
                if (displayedRebootKeys.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = hubScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            displayedRebootKeys.forEach { key ->
                                Text(
                                    text = "• ${RebootManager.labelFor(key)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = hubScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (displayedRebootKeys.isNotEmpty()) {
                        TextButton(
                            onClick = triggerCancelChanges,
                            modifier = Modifier
                                .focusRequester(rebootCancelRequester)
                                .focusProperties { right = rebootLaterRequester }
                                .gamepadFocusOutline(
                                    shape = CircleShape,
                                    onActivate = triggerCancelChanges
                                )
                        ) {
                            Text("Cancel changes", color = hubScheme.error)
                        }
                    }
                    TextButton(
                        onClick = dismissRebootDialog,
                        modifier = Modifier
                            .focusRequester(rebootLaterRequester)
                            .focusProperties {
                                if (displayedRebootKeys.isNotEmpty()) left = rebootCancelRequester
                                right = rebootNowRequester
                            }
                            .gamepadFocusOutline(
                                shape = CircleShape,
                                onActivate = dismissRebootDialog
                            )
                    ) {
                        Text("Later")
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Button(
                        onClick = triggerRebootNow,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = hubScheme.error,
                            contentColor = hubScheme.onError
                        ),
                        modifier = Modifier
                            .focusRequester(rebootNowRequester)
                            .focusProperties { left = rebootLaterRequester }
                            .gamepadFocusOutline(
                                shape = CircleShape,
                                onActivate = triggerRebootNow
                            )
                    ) {
                        Text("Reboot now")
                    }
                }
            }
        }

        // Persistent SteamOS-style bottom legend overlaid above popups/dialogs/overlays
        // so it never shrinks the Home Bento cards and stays visible everywhere.
        GameSpaceHintBar(
            modifier = Modifier.align(Alignment.BottomCenter),
            startPadding = startSafePad,
            endPadding = endSafePad,
            inPopup = isPopupConfinementActive,
            onHeightMeasured = { hintBarHeightPx = it }
        )
        } // end Hub UI + popups layer

        // Scrim, centered AZenith wordmark, and pointer lock overlay during game launch.
        GameLaunchTransitionOverlay(controller = launchController)

        BackHandler(enabled = launchController.isRunning) { }
    }
    }
}
