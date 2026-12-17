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

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Videocam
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlin.math.roundToInt
import zx.azenith.R
import zx.azenith.ui.component.ConnectedToggleRow
import zx.azenith.ui.component.ExpressiveDropdownItem
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.ExpressiveListItem
import zx.azenith.ui.component.ExpressiveSliderItem
import zx.azenith.ui.component.ExpressiveSwitchItem
import zx.azenith.ui.component.LeadingIcon
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.livemonitor.loadGlobalLiveMonitorState
import zx.azenith.ui.navigation.safePopBackStack
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore
import zx.azenith.ui.sidepanel.ZXSidePanelService
import zx.azenith.ui.sidepanel.snapSidePanelLength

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

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                "gamespace_sidepanel_enabled" -> sidepanelOn = sp.getBoolean("gamespace_sidepanel_enabled", false)
                "gamespace_sidepanel_side" -> sidePanelSide = sp.getString("gamespace_sidepanel_side", "left") ?: "left"
                "gamespace_sidepanel_length" -> sidePanelLength = snapSidePanelLength(sp.getInt("gamespace_sidepanel_length", 50))
                "gs_rec_resolution" -> recResolution = sp.getString("gs_rec_resolution", "720p") ?: "720p"
                "gs_rec_fps" -> recFps = sp.getInt("gs_rec_fps", 60).coerceIn(30, 120)
                "gs_rec_bitrate_mbps" -> recBitrate = sp.getInt("gs_rec_bitrate_mbps", 6).coerceIn(4, 24)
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

    RegisterGamepadActions(
        enabled = true,
        onBack = {
            navController.safePopBackStack()
            true
        },
        scrollState = listState,
    )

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
                    bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                )
            ) {
                item {
                    ExpressiveList(
                        content = listOf(
                            {
                                ExpressiveSwitchItem(
                                    icon = Icons.AutoMirrored.Rounded.ViewSidebar,
                                    title = stringResource(R.string.sidepanel_enable_title),
                                    summary = stringResource(R.string.sidepanel_enable_desc),
                                    checked = sidepanelOn,
                                    focusKey = "sidepanel.enable",
                                    onCheckedChange = { checked ->
                                        if (checked && !Settings.canDrawOverlays(context)) {
                                            val intent = Intent(
                                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                Uri.parse("package:${context.packageName}")
                                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            runCatching { context.startActivity(intent) }
                                            return@ExpressiveSwitchItem
                                        }
                                        sidepanelOn = checked
                                        prefs.edit().putBoolean("gamespace_sidepanel_enabled", checked).apply()
                                        if (!checked) {
                                            ZXSidePanelService.hide(context)
                                        }
                                    }
                                )
                            }
                        )
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(14.dp))
                    val sideKeys = remember { listOf("left", "right") }
                    val sideLabels = listOf(
                        stringResource(R.string.sidepanel_side_left),
                        stringResource(R.string.sidepanel_side_right)
                    )
                    ExpressiveList(
                        title = stringResource(R.string.sidepanel_customize_title),
                        content = listOf(
                            {
                                ExpressiveDropdownItem(
                                    icon = Icons.Rounded.SwapHoriz,
                                    title = stringResource(R.string.sidepanel_edge_position),
                                    items = sideLabels,
                                    selectedIndex = sideKeys.indexOf(sidePanelSide).coerceAtLeast(0),
                                    enabled = sidepanelOn,
                                    focusKey = "sidepanel.edge_position",
                                    onItemSelected = { idx ->
                                        val chosen = sideKeys.getOrElse(idx) { "left" }
                                        sidePanelSide = chosen
                                        prefs.edit().putString("gamespace_sidepanel_side", chosen).apply()
                                    }
                                )
                            },
                            {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .alpha(if (sidepanelOn) 1f else 0.5f)
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                                        onSelect = { value ->
                                            if (sidepanelOn) {
                                                sidePanelLength = value
                                                prefs.edit().putInt("gamespace_sidepanel_length", value).apply()
                                            }
                                        },
                                        focusKeyPrefix = "sidepanel.edge_length",
                                        enabled = sidepanelOn
                                    )
                                }
                            }
                        )
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(14.dp))
                    val featureItems = buildList<@Composable () -> Unit> {
                        if (screenRecSupported) {
                            val resLabel = when (recResolution) {
                                "1080p" -> "1080p"
                                "native" -> "Native"
                                else -> "720p"
                            }
                            add {
                                ExpressiveListItem(
                                    onClick = { navController.navigate("screenrecordscreen") },
                                    focusKey = "sidepanel.screenrecord",
                                    enabled = sidepanelOn,
                                    leadingContent = {
                                        LeadingIcon(
                                            icon = Icons.Rounded.Videocam,
                                            contentDescription = "Screen Recorder",
                                            contentColor = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    headlineContent = { Text(stringResource(R.string.sidepanel_screenrecord_title)) },
                                    supportingContent = {
                                        Text("$resLabel • $recFps FPS • $recBitrate Mbps")
                                    },
                                    trailingContent = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = null
                                        )
                                    }
                                )
                            }
                        }
                        add {
                            val lmSummary = if (lmState.enabled) "Enabled globally" else "Disabled"
                            ExpressiveListItem(
                                onClick = { navController.navigate("sidepanellivemonitor") },
                                focusKey = "sidepanel.livemonitor",
                                    enabled = sidepanelOn,
                                leadingContent = {
                                    LeadingIcon(
                                        icon = Icons.Rounded.MonitorHeart,
                                        contentDescription = "Live Monitor",
                                        contentColor = MaterialTheme.colorScheme.primary
                                    )
                                },
                                headlineContent = { Text("Live Monitor") },
                                supportingContent = { Text(lmSummary) },
                                trailingContent = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null
                                    )
                                }
                            )
                        }
                        add {
                            ExpressiveListItem(
                                onClick = { navController.navigate("sidepanelcolorapps") },
                                focusKey = "sidepanel.colorapps",
                                    enabled = sidepanelOn,
                                leadingContent = {
                                    LeadingIcon(
                                        icon = Icons.Rounded.Palette,
                                        contentDescription = "Per-App Color Scheme",
                                        contentColor = MaterialTheme.colorScheme.primary
                                    )
                                },
                                headlineContent = { Text("Per-App Color Scheme") },
                                supportingContent = {
                                    Text(if (enabledColorCount > 0) "$enabledColorCount enabled" else "No active overrides")
                                },
                                trailingContent = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null
                                    )
                                }
                            )
                        }
                        add {
                            ExpressiveListItem(
                                onClick = { navController.navigate("sidepanelcrosshairapps") },
                                focusKey = "sidepanel.crosshairapps",
                                    enabled = sidepanelOn,
                                leadingContent = {
                                    LeadingIcon(
                                        icon = Icons.Rounded.MyLocation,
                                        contentDescription = "Crosshair",
                                        contentColor = MaterialTheme.colorScheme.primary
                                    )
                                },
                                headlineContent = { Text("Crosshair") },
                                supportingContent = {
                                    Text(if (enabledCrosshairCount > 0) "$enabledCrosshairCount enabled" else "No active crosshairs")
                                },
                                trailingContent = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null
                                    )
                                }
                            )
                        }
                        add {
                            ExpressiveListItem(
                                onClick = { navController.navigate("sidepaneltouchmacros") },
                                focusKey = "sidepanel.touchmacros",
                                    enabled = sidepanelOn,
                                leadingContent = {
                                    LeadingIcon(
                                        icon = Icons.Rounded.TouchApp,
                                        contentDescription = "Touch Macros",
                                        contentColor = MaterialTheme.colorScheme.primary
                                    )
                                },
                                headlineContent = { Text("Touch Macros") },
                                supportingContent = {
                                    Text(if (touchMacroCount > 0) "$touchMacroCount saved • Rename, size, share & import" else "Import or manage recorded macros")
                                },
                                trailingContent = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null
                                    )
                                }
                            )
                        }
                    }
                    ExpressiveList(
                        title = "Sidepanel Features",
                        content = featureItems
                    )
                }
            }
        }
    }
}
