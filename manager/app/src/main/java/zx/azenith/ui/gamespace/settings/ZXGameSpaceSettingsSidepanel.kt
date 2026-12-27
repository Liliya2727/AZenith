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

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package zx.azenith.ui.gamespace.settings

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateInt
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import zx.azenith.R
import zx.azenith.ui.component.GamepadInput
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.ZenithSlider
import zx.azenith.ui.component.gamepadFocusOutline
import zx.azenith.ui.gamespace.GameSpaceInputSource
import zx.azenith.ui.gamespace.GameSpaceOverlayState
import zx.azenith.ui.gamespace.SettingsActionCard
import zx.azenith.ui.gamespace.SettingsSwitchCard
import zx.azenith.ui.livemonitor.loadGlobalLiveMonitorState
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore
import zx.azenith.ui.sidepanel.ZXSidePanelService
import zx.azenith.ui.sidepanel.loadScreenRecAudioMode
import zx.azenith.ui.sidepanel.snapSidePanelLength
import zx.azenith.ui.util.AudioUtil
import zx.azenith.ui.util.KEY_SIDEPANEL_BANNER_IMAGE
import zx.azenith.ui.util.getSidepanelBannerImage

private enum class SidepanelSubTab {
    Main,
    WidgetsAndBanner,
    ScreenRecorder,
    LiveMonitor,
    ColorSchemeApps,
    CrosshairApps,
    TouchMacros
}

@Composable
internal fun SettingsSidepanelPane(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    val screenRecSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    var currentSubTab by remember { mutableStateOf(SidepanelSubTab.Main) }
    var previousSubTab by remember { mutableStateOf(SidepanelSubTab.Main) }
    val screenRecCardRequester = remember { FocusRequester() }
    val subTabPaneRequesters = remember { SidepanelSubTab.entries.associateWith { FocusRequester() } }
    val subTabFirstRequesters = remember { SidepanelSubTab.entries.associateWith { FocusRequester() } }
    val subTabFirstAttached = remember { mutableStateMapOf<SidepanelSubTab, Boolean>() }
    var screenRecCardAttached by remember { mutableStateOf(false) }
    val subTabOverlayToken = remember { Any() }

    DisposableEffect(currentSubTab) {
        if (currentSubTab != SidepanelSubTab.Main) {
            GameSpaceOverlayState.acquire(subTabOverlayToken, "Sidepanel:$currentSubTab")
        }
        onDispose {
            GameSpaceOverlayState.release(subTabOverlayToken)
        }
    }

    LaunchedEffect(currentSubTab) {
        val useGamepad = GameSpaceInputSource.isGamepadLast ||
            GamepadInput.dpadMode ||
            GamepadInput.controllerConnected
        if (currentSubTab != SidepanelSubTab.Main) {
            if (useGamepad) {
                GamepadInput.onDpadKey()
                val targetSubTab = currentSubTab
                val firstRequester = subTabFirstRequesters.getValue(targetSubTab)
                val paneRequester = subTabPaneRequesters.getValue(targetSubTab)
                val attached = withTimeoutOrNull(600L) {
                    snapshotFlow { subTabFirstAttached[targetSubTab] == true }.first { it }
                } == true
                var seeded = false
                if (attached) {
                    seeded = runCatching { firstRequester.requestFocus() }.getOrDefault(false)
                    if (!seeded) {
                        withTimeoutOrNull(400L) {
                            while (!seeded) {
                                withFrameNanos { }
                                seeded = runCatching { firstRequester.requestFocus() }.getOrDefault(false) ||
                                    runCatching { paneRequester.requestFocus() }.getOrDefault(false)
                            }
                        }
                    }
                } else {
                    runCatching { paneRequester.requestFocus() }
                }
            }
        } else if (previousSubTab != SidepanelSubTab.Main) {
            if (useGamepad) {
                GamepadInput.onDpadKey()
                val attached = withTimeoutOrNull(600L) {
                    snapshotFlow { screenRecCardAttached }.first { it }
                } == true
                if (attached) {
                    var seeded = runCatching { screenRecCardRequester.requestFocus() }.getOrDefault(false)
                    if (!seeded) {
                        withTimeoutOrNull(400L) {
                            while (!seeded) {
                                withFrameNanos { }
                                seeded = runCatching { screenRecCardRequester.requestFocus() }.getOrDefault(false)
                            }
                        }
                    }
                }
            }
        }
        previousSubTab = currentSubTab
    }

    BackHandler(enabled = currentSubTab != SidepanelSubTab.Main) {
        AudioUtil.playCancel(context)
        currentSubTab = SidepanelSubTab.Main
    }

    var sidepanelOn by remember {
        mutableStateOf(prefs.getBoolean("gamespace_sidepanel_enabled", false))
    }
    var sidePanelSide by remember {
        mutableStateOf(prefs.getString("gamespace_sidepanel_side", "left") ?: "left")
    }
    var sidePanelLength by remember {
        mutableIntStateOf(snapSidePanelLength(prefs.getInt("gamespace_sidepanel_length", 50)))
    }
    var recResolution by remember {
        mutableStateOf(prefs.getString("gs_rec_resolution", "720p") ?: "720p")
    }
    var recFps by remember {
        mutableIntStateOf(prefs.getInt("gs_rec_fps", 60).coerceIn(30, 120))
    }
    var recBitrate by remember {
        mutableIntStateOf(prefs.getInt("gs_rec_bitrate_mbps", 6).coerceIn(4, 24))
    }
    var recAudioMode by remember {
        mutableStateOf(loadScreenRecAudioMode(prefs))
    }
    var recFloatingIndicator by remember {
        mutableStateOf(prefs.getBoolean("gs_rec_floating_indicator", true))
    }
    var lmState by remember { mutableStateOf(loadGlobalLiveMonitorState(prefs)) }
    var enabledColorCount by remember { mutableIntStateOf(ZXSidePanelConfigStore.loadEnabledPerAppColorSchemes(context, prefs).size) }
    var enabledCrosshairCount by remember { mutableIntStateOf(ZXSidePanelConfigStore.loadEnabledPerAppCrosshairs(context, prefs).size) }
    var touchMacroCount by remember { mutableIntStateOf(ZXSidePanelConfigStore.loadTouchMacros(context).size) }
    var activeWidgetCount by remember { mutableIntStateOf(ZXSidePanelConfigStore.loadWidgetLayout(prefs).first.size) }
    var hasCustomSidepanelBanner by remember { mutableStateOf(context.getSidepanelBannerImage() != null) }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                "gamespace_sidepanel_enabled" -> {
                    sidepanelOn = sp.getBoolean("gamespace_sidepanel_enabled", false)
                }
                "gamespace_sidepanel_side" -> {
                    sidePanelSide = sp.getString("gamespace_sidepanel_side", "left") ?: "left"
                }
                "gamespace_sidepanel_length" -> {
                    sidePanelLength = snapSidePanelLength(sp.getInt("gamespace_sidepanel_length", 50))
                }
                "gs_rec_resolution" -> {
                    recResolution = sp.getString("gs_rec_resolution", "720p") ?: "720p"
                }
                "gs_rec_fps" -> {
                    recFps = sp.getInt("gs_rec_fps", 60).coerceIn(30, 120)
                }
                "gs_rec_bitrate_mbps" -> {
                    recBitrate = sp.getInt("gs_rec_bitrate_mbps", 6).coerceIn(4, 24)
                }
                "gs_rec_audio", "gs_rec_audio_mode" -> {
                    recAudioMode = loadScreenRecAudioMode(sp)
                }
                "gs_rec_floating_indicator" -> {
                    recFloatingIndicator = sp.getBoolean("gs_rec_floating_indicator", true)
                }
                ZXSidePanelConfigStore.PREF_ACTIVE_WIDGETS,
                ZXSidePanelConfigStore.PREF_LIBRARY_WIDGETS -> {
                    activeWidgetCount = ZXSidePanelConfigStore.loadWidgetLayout(sp).first.size
                }
                KEY_SIDEPANEL_BANNER_IMAGE -> {
                    hasCustomSidepanelBanner = context.getSidepanelBannerImage() != null
                }
                ZXSidePanelConfigStore.PREF_TOUCH_RECORDS_REV -> {
                    touchMacroCount = ZXSidePanelConfigStore.loadTouchMacros(context).size
                }
                ZXSidePanelConfigStore.PREF_PERAPP_REV -> {
                    enabledColorCount = ZXSidePanelConfigStore.loadEnabledPerAppColorSchemes(context, sp).size
                    enabledCrosshairCount = ZXSidePanelConfigStore.loadEnabledPerAppCrosshairs(context, sp).size
                }
                else -> {
                    if (key != null && key.startsWith("gs_global_lm_")) {
                        lmState = loadGlobalLiveMonitorState(sp)
                    } else if (key != null && key.contains("_disp_")) {
                        enabledColorCount = ZXSidePanelConfigStore.loadEnabledPerAppColorSchemes(context, sp).size
                    } else if (key != null && key.endsWith("_ch_enabled")) {
                        enabledCrosshairCount = ZXSidePanelConfigStore.loadEnabledPerAppCrosshairs(context, sp).size
                    }
                }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val mainScrollState = rememberScrollState()
    AnimatedContent(
        targetState = currentSubTab,
        transitionSpec = {
            if (targetState != SidepanelSubTab.Main) {
                (slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn())
                    .togetherWith(slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -it / 3 } + fadeOut())
            } else {
                (slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -it / 3 } + fadeIn())
                    .togetherWith(slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it } + fadeOut())
            }
        },
        modifier = modifier.fillMaxSize(),
        label = "SidepanelSubTabTransition"
    ) { subTab ->
        DisposableEffect(subTab) {
            onDispose {
                subTabFirstAttached.remove(subTab)
                if (subTab == SidepanelSubTab.Main) {
                    screenRecCardAttached = false
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(subTabPaneRequesters.getValue(subTab))
                .focusProperties {
                    canFocus = false
                    if (subTab != currentSubTab) {
                        onEnter = { cancelFocusChange() }
                    } else if (subTab != SidepanelSubTab.Main) {
                        onExit = {
                            if (currentSubTab == subTab) {
                                cancelFocusChange()
                            }
                        }
                    }
                }
                .focusGroup()
        ) {
            when (subTab) {
                SidepanelSubTab.Main -> {
                    SidepanelMainSubPane(
                        scrollState = mainScrollState,
                        sidepanelOn = sidepanelOn,
                        onSidepanelToggle = { checked ->
                            if (checked && !Settings.canDrawOverlays(context)) {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                runCatching { context.startActivity(intent) }
                                return@SidepanelMainSubPane
                            }
                            sidepanelOn = checked
                            prefs.edit().putBoolean("gamespace_sidepanel_enabled", checked).apply()
                            if (!checked) {
                                ZXSidePanelService.hide(context)
                            }
                        },
                        sidePanelSide = sidePanelSide,
                        sidePanelLength = sidePanelLength,
                        onSideChanged = {
                            sidePanelSide = it
                            prefs.edit().putString("gamespace_sidepanel_side", it).apply()
                        },
                        onLengthCommitted = {
                            sidePanelLength = it
                            prefs.edit().putInt("gamespace_sidepanel_length", it).apply()
                        },
                        screenRecSupported = screenRecSupported,
                        recResolution = recResolution,
                        recFps = recFps,
                        recBitrate = recBitrate,
                        screenRecCardRequester = screenRecCardRequester,
                        onScreenRecCardPositioned = { screenRecCardAttached = true },
                        onOpenScreenRecorder = {
                            currentSubTab = SidepanelSubTab.ScreenRecorder
                        },
                        lmEnabled = lmState.enabled,
                        enabledColorCount = enabledColorCount,
                        enabledCrosshairCount = enabledCrosshairCount,
                        touchMacroCount = touchMacroCount,
                        activeWidgetCount = activeWidgetCount,
                        hasCustomSidepanelBanner = hasCustomSidepanelBanner,
                        onOpenWidgetsAndBanner = { currentSubTab = SidepanelSubTab.WidgetsAndBanner },
                        onOpenLiveMonitor = { currentSubTab = SidepanelSubTab.LiveMonitor },
                        onOpenColorSchemeApps = { currentSubTab = SidepanelSubTab.ColorSchemeApps },
                        onOpenCrosshairApps = { currentSubTab = SidepanelSubTab.CrosshairApps },
                        onOpenTouchMacros = { currentSubTab = SidepanelSubTab.TouchMacros }
                    )
                }

                SidepanelSubTab.WidgetsAndBanner -> {
                    SidepanelWidgetsSubPane(
                        prefs = prefs,
                        firstFocusRequester = subTabFirstRequesters.getValue(SidepanelSubTab.WidgetsAndBanner),
                        onFirstPositioned = { subTabFirstAttached[SidepanelSubTab.WidgetsAndBanner] = true },
                        onBackClick = {
                            AudioUtil.playCancel(context)
                            currentSubTab = SidepanelSubTab.Main
                        }
                    )
                }

                SidepanelSubTab.ScreenRecorder -> {
                    ScreenRecorderSubPane(
                        recResolution = recResolution,
                        recFps = recFps,
                        recBitrate = recBitrate,
                        recAudioMode = recAudioMode,
                        recFloatingIndicator = recFloatingIndicator,
                        onResolutionSelected = {
                            recResolution = it
                            prefs.edit().putString("gs_rec_resolution", it).apply()
                        },
                        onFpsSelected = {
                            recFps = it
                            prefs.edit().putInt("gs_rec_fps", it).apply()
                        },
                        onBitrateSelected = {
                            recBitrate = it
                            prefs.edit().putInt("gs_rec_bitrate_mbps", it).apply()
                        },
                        onAudioModeSelected = { mode ->
                            recAudioMode = mode
                            prefs.edit()
                                .putString("gs_rec_audio_mode", mode)
                                .putBoolean("gs_rec_audio", mode != "none")
                                .apply()
                        },
                        onFloatingIndicatorToggle = {
                            recFloatingIndicator = it
                            prefs.edit().putBoolean("gs_rec_floating_indicator", it).apply()
                        },
                        firstFocusRequester = subTabFirstRequesters.getValue(SidepanelSubTab.ScreenRecorder),
                        onFirstPositioned = { subTabFirstAttached[SidepanelSubTab.ScreenRecorder] = true },
                        onBackClick = {
                            AudioUtil.playCancel(context)
                            currentSubTab = SidepanelSubTab.Main
                        }
                    )
                }

                SidepanelSubTab.LiveMonitor -> {
                    LiveMonitorSubPane(
                        prefs = prefs,
                        firstFocusRequester = subTabFirstRequesters.getValue(SidepanelSubTab.LiveMonitor),
                        onFirstPositioned = { subTabFirstAttached[SidepanelSubTab.LiveMonitor] = true },
                        onBackClick = {
                            AudioUtil.playCancel(context)
                            currentSubTab = SidepanelSubTab.Main
                        }
                    )
                }

                SidepanelSubTab.ColorSchemeApps -> {
                    PerAppColorSchemeSubPane(
                        prefs = prefs,
                        firstFocusRequester = subTabFirstRequesters.getValue(SidepanelSubTab.ColorSchemeApps),
                        onFirstPositioned = { subTabFirstAttached[SidepanelSubTab.ColorSchemeApps] = true },
                        onBackClick = {
                            AudioUtil.playCancel(context)
                            currentSubTab = SidepanelSubTab.Main
                        }
                    )
                }

                SidepanelSubTab.CrosshairApps -> {
                    PerAppCrosshairSubPane(
                        prefs = prefs,
                        firstFocusRequester = subTabFirstRequesters.getValue(SidepanelSubTab.CrosshairApps),
                        onFirstPositioned = { subTabFirstAttached[SidepanelSubTab.CrosshairApps] = true },
                        onBackClick = {
                            AudioUtil.playCancel(context)
                            currentSubTab = SidepanelSubTab.Main
                        }
                    )
                }

                SidepanelSubTab.TouchMacros -> {
                    TouchMacrosSubPane(
                        prefs = prefs,
                        firstFocusRequester = subTabFirstRequesters.getValue(SidepanelSubTab.TouchMacros),
                        onFirstPositioned = { subTabFirstAttached[SidepanelSubTab.TouchMacros] = true },
                        onBackClick = {
                            AudioUtil.playCancel(context)
                            currentSubTab = SidepanelSubTab.Main
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SidepanelMainSubPane(
    sidepanelOn: Boolean,
    onSidepanelToggle: (Boolean) -> Unit,
    sidePanelSide: String,
    sidePanelLength: Int,
    onSideChanged: (String) -> Unit,
    onLengthCommitted: (Int) -> Unit,
    screenRecSupported: Boolean,
    recResolution: String,
    recFps: Int,
    recBitrate: Int,
    screenRecCardRequester: FocusRequester,
    onScreenRecCardPositioned: () -> Unit,
    onOpenScreenRecorder: () -> Unit,
    lmEnabled: Boolean,
    enabledColorCount: Int,
    enabledCrosshairCount: Int,
    touchMacroCount: Int,
    activeWidgetCount: Int,
    hasCustomSidepanelBanner: Boolean,
    onOpenWidgetsAndBanner: () -> Unit,
    onOpenLiveMonitor: () -> Unit,
    onOpenColorSchemeApps: () -> Unit,
    onOpenCrosshairApps: () -> Unit,
    onOpenTouchMacros: () -> Unit,
    scrollState: ScrollState = rememberScrollState()
) {
    val scheme = MaterialTheme.colorScheme
    RegisterGamepadActions(columnScrollState = scrollState)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column {
            Text(
                text = stringResource(R.string.sidepanels_title),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface
            )
            Text(
                text = stringResource(R.string.sidepanel_settings_desc),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }

        SettingsSwitchCard(
            icon = Icons.AutoMirrored.Rounded.ViewSidebar,
            title = stringResource(R.string.sidepanel_enable_title),
            summary = stringResource(R.string.sidepanel_enable_desc),
            checked = sidepanelOn,
            onCheckedChange = onSidepanelToggle
        )

        CustomizeSidePanelSection(
            sidePanelSide = sidePanelSide,
            initialLength = sidePanelLength,
            onSideChanged = onSideChanged,
            onLengthCommitted = onLengthCommitted,
            activeWidgetCount = activeWidgetCount,
            hasCustomSidepanelBanner = hasCustomSidepanelBanner,
            onOpenWidgetsAndBanner = onOpenWidgetsAndBanner,
            enabled = sidepanelOn
        )

        if (screenRecSupported) {
            val resLabel = when (recResolution) {
                "1080p" -> "1080p"
                "native" -> "Native"
                else -> "720p"
            }
            SettingsActionCard(
                icon = Icons.Rounded.Videocam,
                title = stringResource(R.string.sidepanel_screenrecord_title),
                summary = "$resLabel • $recFps FPS • $recBitrate Mbps",
                focusRequester = screenRecCardRequester,
                onPositioned = onScreenRecCardPositioned,
                enabled = sidepanelOn,
                onClick = onOpenScreenRecorder
            )
        }

        SettingsActionCard(
            icon = Icons.Rounded.MonitorHeart,
            title = stringResource(R.string.livemonitor_title),
            summary = stringResource(if (lmEnabled) R.string.livemonitor_enabled_globally else R.string.disabled),
            enabled = sidepanelOn,
            onClick = onOpenLiveMonitor
        )

        SettingsActionCard(
            icon = Icons.Rounded.Palette,
            title = stringResource(R.string.colorscheme_per_app_title),
            summary = if (enabledColorCount > 0) stringResource(R.string.sidepanel_enabled_count, enabledColorCount) else stringResource(R.string.colorscheme_no_active_overrides),
            enabled = sidepanelOn,
            onClick = onOpenColorSchemeApps
        )

        SettingsActionCard(
            icon = Icons.Rounded.MyLocation,
            title = stringResource(R.string.crosshair_title),
            summary = if (enabledCrosshairCount > 0) stringResource(R.string.sidepanel_enabled_count, enabledCrosshairCount) else stringResource(R.string.crosshair_no_active),
            enabled = sidepanelOn,
            onClick = onOpenCrosshairApps
        )

        SettingsActionCard(
            icon = Icons.Rounded.TouchApp,
            title = stringResource(R.string.touchmacro_plural_title),
            summary = if (touchMacroCount > 0) stringResource(R.string.sidepanel_macros_saved_summary, touchMacroCount) else stringResource(R.string.sidepanel_import_or_manage_macros),
            enabled = sidepanelOn,
            onClick = onOpenTouchMacros
        )
    }
}

@Composable
private fun ScreenRecorderSubPane(
    recResolution: String,
    recFps: Int,
    recBitrate: Int,
    recAudioMode: String,
    recFloatingIndicator: Boolean,
    onResolutionSelected: (String) -> Unit,
    onFpsSelected: (Int) -> Unit,
    onBitrateSelected: (Int) -> Unit,
    onAudioModeSelected: (String) -> Unit,
    onFloatingIndicatorToggle: (Boolean) -> Unit,
    firstFocusRequester: FocusRequester,
    onFirstPositioned: () -> Unit,
    onBackClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
    RegisterGamepadActions(
        columnScrollState = scrollState,
        onBack = {
            onBackClick()
            true
        }
    )

    val resOptions = listOf(
        "720p" to stringResource(R.string.screenrec_res_720p_light),
        "1080p" to stringResource(R.string.screenrec_res_1080p_hd),
        "native" to stringResource(R.string.screenrec_res_native)
    )
    val fpsOptions = remember { listOf(30, 60, 90, 120) }
    val bitrateOptions = remember { listOf(4, 6, 8, 12, 16, 20) }
    val resLabel = when (recResolution) {
        "1080p" -> "1080p"
        "native" -> stringResource(R.string.screenrec_res_native)
        else -> "720p"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SidepanelSubTabHeader(
            title = stringResource(R.string.sidepanel_screenrecord_title),
            subtitle = "$resLabel • $recFps FPS • $recBitrate Mbps",
            onBackClick = onBackClick
        )

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Resolution
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.screenrec_resolution),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        resOptions.forEachIndexed { idx, (key, label) ->
                            RecPresetPill(
                                label = label,
                                selected = recResolution == key,
                                onClick = { onResolutionSelected(key) },
                                modifier = Modifier
                                    .weight(1f)
                                    .then(
                                        if (idx == 0) {
                                            Modifier
                                                .onGloballyPositioned { onFirstPositioned() }
                                                .focusRequester(firstFocusRequester)
                                        } else {
                                            Modifier
                                        }
                                    )
                            )
                        }
                    }
                }

                // Frame rate
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.screenrec_frame_rate),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        fpsOptions.forEach { fps ->
                            RecPresetPill(
                                label = "$fps FPS",
                                selected = recFps == fps,
                                onClick = { onFpsSelected(fps) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Video bitrate
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.screenrec_video_bitrate),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        bitrateOptions.forEach { mbps ->
                            RecPresetPill(
                                label = "${mbps}M",
                                selected = recBitrate == mbps,
                                onClick = { onBitrateSelected(mbps) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        val audioOptions = listOf(
            "none" to stringResource(R.string.common_off),
            "internal" to stringResource(R.string.screenrec_audio_internal),
            "mic" to stringResource(R.string.screenrec_audio_mic),
            "both" to stringResource(R.string.screenrec_audio_both)
        )
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.screenrec_audio_source),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    audioOptions.forEach { (key, label) ->
                        RecPresetPill(
                            label = label,
                            selected = recAudioMode == key,
                            onClick = { onAudioModeSelected(key) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        SettingsSwitchCard(
            icon = Icons.Rounded.PictureInPictureAlt,
            title = stringResource(R.string.screenrec_floating_indicator),
            summary = stringResource(R.string.screenrec_floating_indicator_desc),
            checked = recFloatingIndicator,
            onCheckedChange = onFloatingIndicatorToggle
        )
    }
}

@Composable
internal fun RecPresetPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val scheme = MaterialTheme.colorScheme
    val pillRadius by animateIntAsState(
        targetValue = if (selected) 50 else 26,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "RecPresetRadius"
    )
    val pillShape = RoundedCornerShape(percent = pillRadius)
    Surface(
        shape = pillShape,
        color = when {
            !enabled -> scheme.surfaceContainerHighest
            selected -> scheme.primary
            else -> scheme.surfaceContainerHighest
        },
        contentColor = when {
            !enabled -> scheme.onSurfaceVariant
            selected -> scheme.onPrimary
            else -> scheme.onSurface
        },
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .then(
                if (enabled) {
                    Modifier.gamepadFocusOutline(
                        shape = pillShape,
                        register = true,
                        onActivate = onClick
                    )
                } else Modifier
            )
            .clip(pillShape)
            .focusProperties { canFocus = false }
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun SidepanelSubTabHeader(
    title: String,
    subtitle: String,
    onBackClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val backShape = CircleShape

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = backShape,
            color = scheme.surfaceContainerHigh.copy(alpha = 0.85f),
            contentColor = scheme.onSurface,
            modifier = Modifier
                .size(42.dp)
                .clip(backShape)
                .focusProperties { canFocus = false }
                .clickable(onClick = onBackClick)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun CustomizeSidePanelSection(
    sidePanelSide: String,
    initialLength: Int,
    onSideChanged: (String) -> Unit,
    onLengthCommitted: (Int) -> Unit,
    activeWidgetCount: Int = 0,
    hasCustomSidepanelBanner: Boolean = false,
    onOpenWidgetsAndBanner: (() -> Unit)? = null,
    enabled: Boolean = true
) {
    val scheme = MaterialTheme.colorScheme
    var sliderLength by remember(initialLength) { mutableIntStateOf(initialLength) }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = scheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.GridView,
                                contentDescription = null,
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.sidepanel_customize_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.sidepanel_customize_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Live edge-bar illustration preview (synced with Left/Right, Compact/Balanced/Long, and enabled state)
            GameSpaceSidepanelEdgePreview(
                enabled = enabled,
                isRightSide = sidePanelSide == "right",
                barLength = sliderLength,
                sideLabel = stringResource(
                    if (sidePanelSide == "right") R.string.sidepanel_side_right
                    else R.string.sidepanel_side_left
                ),
                lengthLabel = stringResource(
                    when (sliderLength) {
                        30 -> R.string.sidepanel_length_compact
                        80 -> R.string.sidepanel_length_long
                        else -> R.string.sidepanel_length_balanced
                    }
                )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Left Column: Pinned Edge Position
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.sidepanel_edge_position),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val sideOptions = listOf(
                            "left" to stringResource(R.string.sidepanel_side_left),
                            "right" to stringResource(R.string.sidepanel_side_right)
                        )
                        val barPreviewHeightTransition = updateTransition(
                            targetState = sliderLength,
                            label = "SidePanelEdgeLengthPreview"
                        )
                        val previewHandleHeight by barPreviewHeightTransition.animateDp(
                            transitionSpec = { MaterialTheme.motionScheme.defaultSpatialSpec() },
                            label = "SidePanelEdgeHandleHeight"
                        ) { len ->
                            (11f + (len / 100f) * 16f).dp
                        }
                        sideOptions.forEach { (sideKey, title) ->
                            val selected = sidePanelSide == sideKey
                            val cardTransition = updateTransition(
                                targetState = selected,
                                label = "SidePanelEdgeCard_$sideKey"
                            )
                            val cornerPercent by cardTransition.animateInt(
                                transitionSpec = { MaterialTheme.motionScheme.defaultSpatialSpec() },
                                label = "SidePanelEdgeCorner"
                            ) { isSel ->
                                if (isSel) 26 else 18
                            }
                            val cardBg by cardTransition.animateColor(
                                transitionSpec = { MaterialTheme.motionScheme.defaultEffectsSpec() },
                                label = "SidePanelEdgeBg"
                            ) { isSel ->
                                if (isSel) scheme.primaryContainer else scheme.surfaceContainerHighest
                            }
                            val cardFg by cardTransition.animateColor(
                                transitionSpec = { MaterialTheme.motionScheme.defaultEffectsSpec() },
                                label = "SidePanelEdgeFg"
                            ) { isSel ->
                                if (isSel) scheme.onPrimaryContainer else scheme.onSurface
                            }
                            val handleColor by cardTransition.animateColor(
                                transitionSpec = { MaterialTheme.motionScheme.defaultEffectsSpec() },
                                label = "SidePanelEdgeHandleColor"
                            ) { isSel ->
                                if (isSel) scheme.primary else scheme.onSurfaceVariant
                            }
                            val cardShape = RoundedCornerShape(percent = cornerPercent)
                            val selectSide: () -> Unit = { if (enabled) onSideChanged(sideKey) }
                            Surface(
                                shape = cardShape,
                                color = cardBg,
                                contentColor = cardFg,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .then(
                                        if (enabled) {
                                            Modifier.gamepadFocusOutline(
                                                shape = cardShape,
                                                register = true,
                                                onActivate = selectSide
                                            )
                                        } else Modifier
                                    )
                                    .clip(cardShape)
                                    .focusProperties { canFocus = false }
                                    .clickable(enabled = enabled, onClick = selectSide)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = scheme.surfaceContainerLow,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(40.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .align(
                                                        if (sideKey == "left") Alignment.CenterStart
                                                        else Alignment.CenterEnd
                                                    )
                                                    .width(5.dp)
                                                    .height(previewHandleHeight)
                                                    .clip(CircleShape)
                                                    .background(handleColor)
                                            )
                                            Icon(
                                                imageVector = if (sideKey == "left") {
                                                    Icons.Rounded.ChevronRight
                                                } else {
                                                    Icons.Rounded.ChevronLeft
                                                },
                                                contentDescription = null,
                                                tint = handleColor,
                                                modifier = Modifier
                                                    .align(
                                                        if (sideKey == "left") Alignment.CenterStart
                                                        else Alignment.CenterEnd
                                                    )
                                                    .padding(
                                                        start = if (sideKey == "left") 8.dp else 0.dp,
                                                        end = if (sideKey == "right") 8.dp else 0.dp
                                                    )
                                                    .size(16.dp)
                                            )
                                        }
                                    }

                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

            }

            // Bottom Row: Edge Bar Length (Dynamically scaled to screen size)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.sidepanel_edge_length),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = scheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val lengthPresets = listOf(
                                stringResource(R.string.sidepanel_length_compact) to 30,
                                stringResource(R.string.sidepanel_length_balanced) to 50,
                                stringResource(R.string.sidepanel_length_long) to 80
                            )
                            lengthPresets.forEach { (label, targetVal) ->
                                val selected = sliderLength == targetVal
                                val presetTransition = updateTransition(
                                    targetState = selected,
                                    label = "LengthPreset_$targetVal"
                                )
                                val pillRadius by presetTransition.animateInt(
                                    transitionSpec = { MaterialTheme.motionScheme.defaultSpatialSpec() },
                                    label = "LengthPresetRadius"
                                ) { isSel ->
                                    if (isSel) 50 else 26
                                }
                                val pillBg by presetTransition.animateColor(
                                    transitionSpec = { MaterialTheme.motionScheme.defaultEffectsSpec() },
                                    label = "LengthPresetBg"
                                ) { isSel ->
                                    if (isSel) scheme.primary else scheme.surfaceContainerLow
                                }
                                val pillFg by presetTransition.animateColor(
                                    transitionSpec = { MaterialTheme.motionScheme.defaultEffectsSpec() },
                                    label = "LengthPresetFg"
                                ) { isSel ->
                                    if (isSel) scheme.onPrimary else scheme.onSurface
                                }
                                val pillShape = RoundedCornerShape(percent = pillRadius)
                                val selectLengthPreset: () -> Unit = {
                                    if (enabled) {
                                        sliderLength = targetVal
                                        onLengthCommitted(targetVal)
                                    }
                                }
                                Surface(
                                    shape = pillShape,
                                    color = pillBg,
                                    contentColor = pillFg,
                                    modifier = Modifier
                                        .weight(1f)
                                        .then(
                                            if (enabled) {
                                                Modifier.gamepadFocusOutline(
                                                    shape = pillShape,
                                                    register = true,
                                                    onActivate = selectLengthPreset
                                                )
                                            } else Modifier
                                        )
                                        .clip(pillShape)
                                        .focusProperties { canFocus = false }
                                        .clickable(enabled = enabled, onClick = selectLengthPreset)
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                    }
                }
            }

            if (onOpenWidgetsAndBanner != null) {
                val widgetsShape = RoundedCornerShape(18.dp)
                val openWidgetsAction: () -> Unit = { if (enabled) onOpenWidgetsAndBanner() }
                Surface(
                    shape = widgetsShape,
                    color = scheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (enabled) {
                                Modifier.gamepadFocusOutline(
                                    shape = widgetsShape,
                                    register = true,
                                    onActivate = openWidgetsAction
                                )
                            } else Modifier
                        )
                        .clip(widgetsShape)
                        .focusProperties { canFocus = false }
                        .clickable(enabled = enabled, onClick = openWidgetsAction)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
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
                                    imageVector = Icons.Rounded.Widgets,
                                    contentDescription = stringResource(R.string.sidepanel_widgets_banner_title),
                                    tint = scheme.onPrimaryContainer,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.sidepanel_widgets_banner_title),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (hasCustomSidepanelBanner) {
                                    "$activeWidgetCount active • Custom banner"
                                } else {
                                    "$activeWidgetCount active • Default banner"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

private data class GameSpaceEdgePreviewState(
    val enabled: Boolean,
    val isRightSide: Boolean,
    val barLength: Int
)

@Composable
private fun GameSpaceSidepanelEdgePreview(
    enabled: Boolean,
    isRightSide: Boolean,
    barLength: Int,
    sideLabel: String,
    lengthLabel: String
) {
    val scheme = MaterialTheme.colorScheme
    val motionScheme = MaterialTheme.motionScheme
    val transition = updateTransition(
        targetState = GameSpaceEdgePreviewState(
            enabled = enabled,
            isRightSide = isRightSide,
            barLength = barLength
        ),
        label = "GameSpaceSidepanelEdgePreview"
    )

    val horizontalBias by transition.animateFloat(
        transitionSpec = { motionScheme.defaultSpatialSpec() },
        label = "gsEdgeBarHorizontalBias"
    ) { state ->
        if (state.isRightSide) 1f else -1f
    }

    val barHeight by transition.animateDp(
        transitionSpec = { motionScheme.defaultSpatialSpec() },
        label = "gsEdgeBarHeight"
    ) { state ->
        when (state.barLength) {
            30 -> 24.dp
            80 -> 58.dp
            else -> 40.dp
        }
    }

    val barWidth by transition.animateDp(
        transitionSpec = { motionScheme.defaultSpatialSpec() },
        label = "gsEdgeBarWidth"
    ) { state ->
        if (state.enabled) 5.dp else 3.dp
    }

    val barColor by transition.animateColor(
        transitionSpec = { motionScheme.defaultEffectsSpec() },
        label = "gsEdgeBarColor"
    ) { state ->
        if (state.enabled) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.35f)
    }

    val frameAlpha by transition.animateFloat(
        transitionSpec = { motionScheme.defaultEffectsSpec() },
        label = "gsEdgePreviewAlpha"
    ) { state ->
        if (state.enabled) 1f else 0.55f
    }

    val statusText = if (enabled) "$sideLabel • $lengthLabel" else "Disabled"

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(86.dp)
            .graphicsLayer { alpha = frameAlpha }
            .clip(RoundedCornerShape(18.dp))
            .background(scheme.surfaceContainerHighest)
            .border(
                width = 1.dp,
                color = scheme.outlineVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(18.dp)
            )
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .let { mod ->
                val edgePreviewCd = stringResource(R.string.cd_sidepanel_edge_preview, statusText)
                mod.semantics(mergeDescendants = true) {
                    contentDescription = edgePreviewCd
                }
            }
    ) {
        // Subtle in-game HUD silhouette for spatial context
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .width(56.dp)
                .height(6.dp)
                .clip(CircleShape)
                .background(scheme.onSurfaceVariant.copy(alpha = 0.16f))
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 14.dp, bottom = 2.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(scheme.onSurfaceVariant.copy(alpha = 0.10f))
        )
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 14.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(scheme.onSurfaceVariant.copy(alpha = 0.10f))
            )
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(scheme.onSurfaceVariant.copy(alpha = 0.10f))
            )
        }

        // Center live state pill
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .clip(CircleShape)
                .background(scheme.surfaceContainerLow.copy(alpha = 0.9f))
                .padding(horizontal = 12.dp, vertical = 5.dp)
        ) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium,
                color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Animated edge trigger handle
        Box(
            modifier = Modifier
                .align(BiasAlignment(horizontalBias = horizontalBias, verticalBias = 0f))
                .width(barWidth)
                .height(barHeight)
                .clip(CircleShape)
                .background(barColor)
        )
    }
}
