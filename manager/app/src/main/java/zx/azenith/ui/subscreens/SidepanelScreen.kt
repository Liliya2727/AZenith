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

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package zx.azenith.ui.subscreens

import androidx.compose.ui.res.pluralStringResource
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import zx.azenith.R
import zx.azenith.ui.component.BlurCrossfadeText
import zx.azenith.ui.component.ConnectedToggleRow
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.ExpressiveListItem
import zx.azenith.ui.component.ExpressiveSwitchItem
import zx.azenith.ui.component.HorizontalNav
import zx.azenith.ui.component.LeadingIcon
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.theme.azShape
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.livemonitor.loadGlobalLiveMonitorState
import zx.azenith.ui.mainscreens.ExpressiveTile
import zx.azenith.ui.navigation.safePopBackStack
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore
import zx.azenith.ui.sidepanel.ZXSidePanelService
import zx.azenith.ui.sidepanel.snapSidePanelLength
import zx.azenith.ui.util.KEY_SIDEPANEL_BANNER_IMAGE
import zx.azenith.ui.util.getSidepanelBannerImage

@Composable
fun SidepanelScreen(navController: NavController) {
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val prefs = remember(context) {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)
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
    val screenRecSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    var recResolution by remember { mutableStateOf(prefs.getString("gs_rec_resolution", "720p") ?: "720p") }
    var recFps by remember { mutableIntStateOf(prefs.getInt("gs_rec_fps", 60).coerceIn(30, 120)) }
    var recBitrate by remember { mutableIntStateOf(prefs.getInt("gs_rec_bitrate_mbps", 6).coerceIn(4, 24)) }
    var lmState by remember { mutableStateOf(loadGlobalLiveMonitorState(prefs)) }
    var enabledColorCount by remember { mutableIntStateOf(ZXSidePanelConfigStore.loadEnabledPerAppColorSchemes(context, prefs).size) }
    var enabledCrosshairCount by remember { mutableIntStateOf(ZXSidePanelConfigStore.loadEnabledPerAppCrosshairs(context, prefs).size) }
    var touchMacroCount by remember { mutableIntStateOf(ZXSidePanelConfigStore.loadTouchMacros(context).size) }
    var activeWidgetCount by remember { mutableIntStateOf(ZXSidePanelConfigStore.loadWidgetLayout(prefs).first.size) }
    var hasCustomSidepanelBanner by remember { mutableStateOf(context.getSidepanelBannerImage() != null) }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                "gamespace_sidepanel_enabled" -> sidepanelOn = sp.getBoolean("gamespace_sidepanel_enabled", false)
                "gamespace_sidepanel_side" -> sidePanelSide = sp.getString("gamespace_sidepanel_side", "left") ?: "left"
                "gamespace_sidepanel_length" -> sidePanelLength = snapSidePanelLength(sp.getInt("gamespace_sidepanel_length", 50))
                "gs_rec_resolution" -> recResolution = sp.getString("gs_rec_resolution", "720p") ?: "720p"
                "gs_rec_fps" -> recFps = sp.getInt("gs_rec_fps", 60).coerceIn(30, 120)
                "gs_rec_bitrate_mbps" -> recBitrate = sp.getInt("gs_rec_bitrate_mbps", 6).coerceIn(4, 24)
                ZXSidePanelConfigStore.PREF_ACTIVE_WIDGETS,
                ZXSidePanelConfigStore.PREF_LIBRARY_WIDGETS -> {
                    activeWidgetCount = ZXSidePanelConfigStore.loadWidgetLayout(sp).first.size
                }
                KEY_SIDEPANEL_BANNER_IMAGE -> {
                    hasCustomSidepanelBanner = context.getSidepanelBannerImage() != null
                }
                ZXSidePanelConfigStore.PREF_TOUCH_RECORDS_REV -> touchMacroCount = ZXSidePanelConfigStore.loadTouchMacros(context).size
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

    val config = LocalConfiguration.current
    val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE && config.screenWidthDp >= 600

    RegisterGamepadActions(
        enabled = true,
        onBack = {
            navController.safePopBackStack()
            true
        },
        scrollState = if (isLandscape) null else listState,
    )

    val unavailableLabel = stringResource(R.string.str_unavailable)
    val resLabel = when (recResolution) {
        "1080p" -> "1080"
        "native" -> "Native"
        else -> "720"
    }
    val featureTiles = buildList {
        if (screenRecSupported) {
            add(
                SidepanelFeatureTile(
                    label = stringResource(R.string.sidepanel_screen_record_title),
                    value = "$resLabel@$recFps ${recBitrate}Mbps",
                    highlight = false,
                    icon = Icons.Rounded.Videocam,
                    focusKey = "sidepanel.screenrecord",
                    onClick = { navController.navigate("screenrecordscreen") }
                )
            )
        }
        add(
            SidepanelFeatureTile(
                label = stringResource(R.string.livemonitor_title),
                value = stringResource(if (lmState.enabled) R.string.sidepanel_enabled_globally_short else R.string.disabled),
                highlight = lmState.enabled,
                icon = Icons.Rounded.MonitorHeart,
                focusKey = "sidepanel.livemonitor",
                onClick = { navController.navigate("sidepanellivemonitor") }
            )
        )
        add(
            SidepanelFeatureTile(
                label = stringResource(R.string.color_scheme),
                value = if (enabledColorCount > 0) stringResource(R.string.sidepanel_enabled_count, enabledColorCount) else stringResource(R.string.colorscheme_no_active_overrides),
                highlight = enabledColorCount > 0,
                icon = Icons.Rounded.Palette,
                focusKey = "sidepanel.colorapps",
                onClick = { navController.navigate("sidepanelcolorapps") }
            )
        )
        add(
            SidepanelFeatureTile(
                label = stringResource(R.string.crosshair_title),
                value = if (enabledCrosshairCount > 0) stringResource(R.string.sidepanel_enabled_count, enabledCrosshairCount) else stringResource(R.string.crosshair_no_active),
                highlight = enabledCrosshairCount > 0,
                icon = Icons.Rounded.MyLocation,
                focusKey = "sidepanel.crosshairapps",
                onClick = { navController.navigate("sidepanelcrosshairapps") }
            )
        )
        add(
            SidepanelFeatureTile(
                label = stringResource(R.string.touchmacro_plural_title),
                value = if (touchMacroCount > 0) pluralStringResource(R.plurals.touchmacro_saved_count, touchMacroCount, touchMacroCount) else stringResource(R.string.sidepanel_import_or_manage),
                highlight = touchMacroCount > 0,
                icon = Icons.Rounded.TouchApp,
                focusKey = "sidepanel.touchmacros",
                onClick = { navController.navigate("sidepaneltouchmacros") }
            )
        )
        if (screenRecSupported) {
            add(
                SidepanelFeatureTile(
                    label = stringResource(R.string.sidepanel_voice_changer),
                    value = unavailableLabel,
                    highlight = false,
                    icon = Icons.Rounded.GraphicEq,
                    focusKey = "sidepanel.voicechanger",
                    enabled = false,
                    showArrow = false,
                    onClick = {}
                )
            )
        }
    }

    val onToggleSidepanel: (Boolean) -> Unit = { checked ->
        if (checked && !Settings.canDrawOverlays(context)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
        } else {
            sidepanelOn = checked
            prefs.edit().putBoolean("gamespace_sidepanel_enabled", checked).apply()
            if (!checked) {
                ZXSidePanelService.hide(context)
            }
        }
    }

    val onSelectSide: (String) -> Unit = { chosen ->
        if (sidepanelOn) {
            sidePanelSide = chosen
            prefs.edit().putString("gamespace_sidepanel_side", chosen).apply()
        }
    }

    val onSelectLength: (Int) -> Unit = { value ->
        if (sidepanelOn) {
            sidePanelLength = value
            prefs.edit().putInt("gamespace_sidepanel_length", value).apply()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                AboutTopAppBar(
                    title = stringResource(R.string.sidepanels_title),
                    onBack = { navController.safePopBackStack() },
                    scrollBehavior = scrollBehavior
                )
            },
            contentColor = ScaffoldContentColor(),
            containerColor = ScaffoldContainerColor(MaterialTheme.colorScheme.surface)
        ) { innerPadding ->
            val bottomInset = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            if (isLandscape) {
                val topInset = innerPadding.calculateTopPadding() + 8.dp
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazePageSource()
                        .gamepadScreenEntry(scopeKey = "subscreen:sidepanel")
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(0.95f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(top = topInset, bottom = bottomInset),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        SidepanelMasterSwitchCard(
                            checked = sidepanelOn,
                            onCheckedChange = onToggleSidepanel
                        )
                        SidepanelCustomizeSection(
                            sidepanelOn = sidepanelOn,
                            sidePanelSide = sidePanelSide,
                            sidePanelLength = sidePanelLength,
                            activeWidgetCount = activeWidgetCount,
                            hasCustomSidepanelBanner = hasCustomSidepanelBanner,
                            onSelectSide = onSelectSide,
                            onSelectLength = onSelectLength,
                            onOpenWidgets = { navController.navigate("sidepanelwidgets") }
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1.05f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(top = topInset, bottom = bottomInset)
                    ) {
                        SidepanelFeaturesSection(
                            featureTiles = featureTiles,
                            sidepanelOn = sidepanelOn
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .hazePageSource()
                        .gamepadScreenEntry(scopeKey = "subscreen:sidepanel"),
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding() + 8.dp,
                        start = 16.dp,
                        end = 16.dp,
                        bottom = bottomInset
                    )
                ) {
                    item {
                        SidepanelMasterSwitchCard(
                            checked = sidepanelOn,
                            onCheckedChange = onToggleSidepanel
                        )
                    }

                    item {
                        Spacer(modifier = Modifier.height(14.dp))
                        SidepanelCustomizeSection(
                            sidepanelOn = sidepanelOn,
                            sidePanelSide = sidePanelSide,
                            sidePanelLength = sidePanelLength,
                            activeWidgetCount = activeWidgetCount,
                            hasCustomSidepanelBanner = hasCustomSidepanelBanner,
                            onSelectSide = onSelectSide,
                            onSelectLength = onSelectLength,
                            onOpenWidgets = { navController.navigate("sidepanelwidgets") }
                        )
                    }

                    item {
                        Spacer(modifier = Modifier.height(14.dp))
                        SidepanelFeaturesSection(
                            featureTiles = featureTiles,
                            sidepanelOn = sidepanelOn
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SidepanelMasterSwitchCard(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    ExpressiveList(
        content = listOf(
            {
                ExpressiveSwitchItem(
                    icon = Icons.AutoMirrored.Rounded.ViewSidebar,
                    title = stringResource(R.string.sidepanel_enable_title),
                    summary = stringResource(R.string.sidepanel_enable_desc),
                    checked = checked,
                    focusKey = "sidepanel.enable",
                    onCheckedChange = onCheckedChange
                )
            }
        )
    )
}

@Composable
private fun SidepanelCustomizeSection(
    sidepanelOn: Boolean,
    sidePanelSide: String,
    sidePanelLength: Int,
    activeWidgetCount: Int,
    hasCustomSidepanelBanner: Boolean,
    onSelectSide: (String) -> Unit,
    onSelectLength: (Int) -> Unit,
    onOpenWidgets: () -> Unit
) {
    val customizeHeaderAlpha by animateFloatAsState(
        targetValue = if (sidepanelOn) 1f else 0.5f,
        animationSpec = tween(durationMillis = 300),
        label = "sidepanelCustomizeHeaderAlpha"
    )
    val leftLabel = stringResource(R.string.sidepanel_side_left)
    val rightLabel = stringResource(R.string.sidepanel_side_right)
    val lengthLabel = stringResource(
        when (sidePanelLength) {
            30 -> R.string.sidepanel_length_compact
            80 -> R.string.sidepanel_length_long
            else -> R.string.sidepanel_length_balanced
        }
    )

    ExpressiveList(
        title = stringResource(R.string.sidepanel_customize_title),
        content = listOf(
            {
                SidepanelEdgePreview(
                    enabled = sidepanelOn,
                    isRightSide = sidePanelSide == "right",
                    barLength = sidePanelLength,
                    sideLabel = if (sidePanelSide == "right") rightLabel else leftLabel,
                    lengthLabel = lengthLabel
                )
            },
            {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.graphicsLayer { alpha = customizeHeaderAlpha }
                    ) {
                        LeadingIcon(
                            icon = Icons.Rounded.SwapHoriz,
                            contentDescription = stringResource(R.string.sidepanel_edge_position)
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Text(
                            text = stringResource(R.string.sidepanel_edge_position),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    ConnectedToggleRow(
                        options = listOf("left", "right"),
                        selected = if (sidePanelSide == "right") "right" else "left",
                        label = { value ->
                            if (value == "right") rightLabel else leftLabel
                        },
                        onSelect = onSelectSide,
                        focusKeyPrefix = "sidepanel.edge_position",
                        enabled = sidepanelOn
                    )
                }
            },
            {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.graphicsLayer { alpha = customizeHeaderAlpha }
                    ) {
                        LeadingIcon(
                            icon = Icons.Rounded.Height,
                            contentDescription = stringResource(R.string.sidepanel_edge_length)
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Text(
                            text = stringResource(R.string.sidepanel_edge_length),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    ConnectedToggleRow(
                        options = listOf(30, 50, 80),
                        selected = sidePanelLength,
                        label = { value ->
                            stringResource(
                                when (value) {
                                    30 -> R.string.sidepanel_length_compact
                                    80 -> R.string.sidepanel_length_long
                                    else -> R.string.sidepanel_length_balanced
                                }
                            )
                        },
                        onSelect = onSelectLength,
                        focusKeyPrefix = "sidepanel.edge_length",
                        enabled = sidepanelOn
                    )
                }
            },
            {
                ExpressiveListItem(
                    onClick = onOpenWidgets,
                    enabled = sidepanelOn,
                    focusKey = "sidepanel.widgets",
                    leadingContent = {
                        LeadingIcon(
                            icon = Icons.Rounded.Widgets,
                            contentDescription = stringResource(R.string.sidepanel_widgets_banner_title)
                        )
                    },
                    headlineContent = { Text(stringResource(R.string.sidepanel_widgets_banner_title)) },
                    supportingContent = {
                        BlurCrossfadeText(
                            text = if (hasCustomSidepanelBanner) {
                                "$activeWidgetCount active • Custom banner"
                            } else {
                                "$activeWidgetCount active • Default banner"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null
                        )
                    }
                )
            }
        )
    )
}

private data class EdgePreviewState(
    val enabled: Boolean,
    val isRightSide: Boolean,
    val barLength: Int
)

@Composable
private fun SidepanelEdgePreview(
    enabled: Boolean,
    isRightSide: Boolean,
    barLength: Int,
    sideLabel: String,
    lengthLabel: String
) {
    val colorScheme = MaterialTheme.colorScheme
    val motionScheme = MaterialTheme.motionScheme
    val transition = updateTransition(
        targetState = EdgePreviewState(enabled = enabled, isRightSide = isRightSide, barLength = barLength),
        label = "sidepanelEdgePreview"
    )

    val horizontalBias by transition.animateFloat(
        transitionSpec = { motionScheme.defaultSpatialSpec() },
        label = "edgeBarHorizontalBias"
    ) { state ->
        if (state.isRightSide) 1f else -1f
    }

    val barHeight by transition.animateDp(
        transitionSpec = { motionScheme.defaultSpatialSpec() },
        label = "edgeBarHeight"
    ) { state ->
        when (state.barLength) {
            30 -> 24.dp
            80 -> 58.dp
            else -> 40.dp
        }
    }

    val barWidth by transition.animateDp(
        transitionSpec = { motionScheme.defaultSpatialSpec() },
        label = "edgeBarWidth"
    ) { state ->
        if (state.enabled) 5.dp else 3.dp
    }

    val barColor by transition.animateColor(
        transitionSpec = { motionScheme.defaultEffectsSpec() },
        label = "edgeBarColor"
    ) { state ->
        if (state.enabled) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    }

    val frameAlpha by transition.animateFloat(
        transitionSpec = { motionScheme.defaultEffectsSpec() },
        label = "edgePreviewAlpha"
    ) { state ->
        if (state.enabled) 1f else 0.55f
    }

    val statusText = if (enabled) "$sideLabel • $lengthLabel" else stringResource(R.string.disabled)
    val edgePreviewCd = stringResource(R.string.cd_sidepanel_edge_preview, statusText)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = edgePreviewCd
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp)
                .graphicsLayer { alpha = frameAlpha }
                .clip(azShape(18.dp))
                .background(colorScheme.surfaceContainerHighest)
                .border(
                    width = 1.dp,
                    color = colorScheme.outlineVariant.copy(alpha = 0.55f),
                    shape = azShape(18.dp)
                )
                .padding(horizontal = 6.dp, vertical = 8.dp)
        ) {
            // Subtle in-game HUD silhouette so the edge handle has spatial context
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .width(44.dp)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(colorScheme.onSurfaceVariant.copy(alpha = 0.14f))
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp, bottom = 2.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(colorScheme.onSurfaceVariant.copy(alpha = 0.10f))
            )
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 10.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(colorScheme.onSurfaceVariant.copy(alpha = 0.10f))
                )
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(colorScheme.onSurfaceVariant.copy(alpha = 0.10f))
                )
            }

            // Center live state pill
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(CircleShape)
                    .background(colorScheme.surfaceContainer.copy(alpha = 0.85f))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                BlurCrossfadeText(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (enabled) colorScheme.onSurface else colorScheme.onSurfaceVariant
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
}

@Composable
private fun SidepanelFeaturesSection(
    featureTiles: List<SidepanelFeatureTile>,
    sidepanelOn: Boolean
) {
    Column {
        Text(
            text = stringResource(R.string.sidepanel_features_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 12.dp, bottom = 8.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            featureTiles.chunked(2).forEach { rowTiles ->
                if (rowTiles.size == 1) {
                    val tile = rowTiles.first()
                    ExpressiveTile(
                        modifier = Modifier.fillMaxWidth(),
                        icon = tile.icon,
                        label = tile.label,
                        value = tile.value,
                        highlight = tile.highlight,
                        showArrow = tile.showArrow,
                        enabled = sidepanelOn && tile.enabled,
                        wide = true,
                        focusKey = tile.focusKey,
                        horizontalNav = HorizontalNav.BLOCK_BOTH,
                        onClick = tile.onClick
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowTiles.forEachIndexed { index, tile ->
                            ExpressiveTile(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                icon = tile.icon,
                                label = tile.label,
                                value = tile.value,
                                highlight = tile.highlight,
                                showArrow = tile.showArrow,
                                enabled = sidepanelOn && tile.enabled,
                                focusKey = tile.focusKey,
                                horizontalNav = if (index == 0) {
                                    HorizontalNav.BLOCK_LEFT
                                } else {
                                    HorizontalNav.BLOCK_RIGHT
                                },
                                onClick = tile.onClick
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class SidepanelFeatureTile(
    val label: String,
    val value: String,
    val highlight: Boolean,
    val icon: ImageVector,
    val focusKey: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val showArrow: Boolean = true
)
