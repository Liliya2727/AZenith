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

package zx.azenith.ui.subscreens

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NetworkPing
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import java.util.Locale
import kotlin.math.roundToInt
import zx.azenith.ui.component.ConnectedToggleRow
import zx.azenith.ui.component.ExpressiveDropdownItem
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.ExpressiveListItem
import zx.azenith.ui.component.ExpressiveSwitchItem
import zx.azenith.ui.component.LeadingIcon
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.livemonitor.SidePanelLiveMonitorState
import zx.azenith.ui.livemonitor.loadGlobalLiveMonitorState
import zx.azenith.ui.livemonitor.saveGlobalLiveMonitorState
import zx.azenith.ui.navigation.safePopBackStack
import zx.azenith.ui.sidepanel.CrosshairReticleCanvas
import zx.azenith.ui.sidepanel.LiveMonitorHeroIllustration
import zx.azenith.ui.sidepanel.PerAppColorSchemeConfig
import zx.azenith.ui.sidepanel.PerAppColorSchemeHeroIllustration
import zx.azenith.ui.sidepanel.PerAppCrosshairHeroIllustration
import zx.azenith.ui.sidepanel.SidePanelCrosshairState
import zx.azenith.ui.sidepanel.SidePanelTouchRecordItem
import zx.azenith.ui.sidepanel.TouchMacrosHeroIllustration
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore

@Composable
fun SidepanelLiveMonitorScreen(navController: NavController) {
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var lm by remember { mutableStateOf(loadGlobalLiveMonitorState(prefs)) }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (key != null && key.startsWith("gs_global_lm_")) {
                lm = loadGlobalLiveMonitorState(sp)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun updateLm(transform: (SidePanelLiveMonitorState) -> SidePanelLiveMonitorState) {
        val next = transform(lm)
        lm = next
        saveGlobalLiveMonitorState(prefs, next)
    }

    RegisterGamepadActions(
        enabled = true,
        onBack = { navController.safePopBackStack(); true },
        scrollState = listState
    )

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AboutTopAppBar(
                title = "Live Monitor",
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
                .gamepadScreenEntry(scopeKey = "subscreen:sidepanel_livemonitor"),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                start = 16.dp,
                end = 16.dp,
                bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            )
        ) {
            item {
                LiveMonitorHeroIllustration(lm = lm)
                Spacer(Modifier.height(14.dp))
            }

            item {
                ExpressiveList(
                    content = listOf(
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.MonitorHeart,
                                title = "Enable Live Monitor",
                                summary = "Global floating telemetry overlay for all apps",
                                checked = lm.enabled,
                                onCheckedChange = { checked -> updateLm { it.copy(enabled = checked) } }
                            )
                        }
                    )
                )
            }

            item {
                Spacer(Modifier.height(14.dp))
                val tempKeys = remember { listOf("battery", "soc", "cpu", "gpu", "skin") }
                val tempLabels = remember { listOf("Battery", "SoC", "CPU", "GPU", "Skin") }
                ExpressiveList(
                    title = "Metrics",
                    content = listOf(
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.Speed,
                                title = "FPS",
                                summary = "Real-time frame rate counter",
                                checked = lm.showFps,
                                onCheckedChange = { v -> updateLm { it.copy(showFps = v) } }
                            )
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.Thermostat,
                                title = "Temperature",
                                summary = "Thermal sensor reading in °C",
                                checked = lm.showTemp,
                                onCheckedChange = { v -> updateLm { it.copy(showTemp = v) } }
                            )
                        },
                        {
                            ExpressiveDropdownItem(
                                icon = Icons.Rounded.Tune,
                                title = "Temperature Source",
                                items = tempLabels,
                                selectedIndex = tempKeys.indexOf(lm.tempSource).coerceAtLeast(0),
                                onItemSelected = { idx ->
                                    updateLm { it.copy(tempSource = tempKeys.getOrElse(idx) { "battery" }) }
                                }
                            )
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.Memory,
                                title = "CPU Load",
                                summary = "Aggregate CPU utilization",
                                checked = lm.showCpu,
                                onCheckedChange = { v -> updateLm { it.copy(showCpu = v) } }
                            )
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.Memory,
                                title = "GPU Load",
                                summary = "GPU busy percentage",
                                checked = lm.showGpu,
                                onCheckedChange = { v -> updateLm { it.copy(showGpu = v) } }
                            )
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.NetworkPing,
                                title = "Network Ping",
                                summary = "Latency in milliseconds",
                                checked = lm.showPing,
                                onCheckedChange = { v -> updateLm { it.copy(showPing = v) } }
                            )
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.BatteryChargingFull,
                                title = "Battery Level",
                                summary = "Battery percentage indicator",
                                checked = lm.showBattery,
                                onCheckedChange = { v -> updateLm { it.copy(showBattery = v) } }
                            )
                        }
                    )
                )
            }

            item {
                Spacer(Modifier.height(14.dp))
                ExpressiveList(
                    title = "Appearance",
                    content = listOf(
                        {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = "Layout Style",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(10.dp))
                                ConnectedToggleRow(
                                    options = listOf("line", "stacked"),
                                    selected = lm.layoutStyle,
                                    label = { if (it == "stacked") "Stacked" else "Compact Line" },
                                    onSelect = { style -> updateLm { it.copy(layoutStyle = style) } }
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
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Opacity", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${lm.opacity}%",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Slider(
                                    value = lm.opacity.toFloat(),
                                    onValueChange = { v -> updateLm { it.copy(opacity = v.roundToInt().coerceIn(40, 100)) } },
                                    valueRange = 40f..100f
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Scale", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${lm.scalePercent}%",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Slider(
                                    value = lm.scalePercent.toFloat(),
                                    onValueChange = { v -> updateLm { it.copy(scalePercent = v.roundToInt().coerceIn(75, 140)) } },
                                    valueRange = 75f..140f
                                )
                            }
                        }
                    )
                )
            }
        }
    }
}

@Composable
fun SidepanelColorSchemeAppsScreen(navController: NavController) {
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var items by remember { mutableStateOf(ZXSidePanelConfigStore.loadEnabledPerAppColorSchemes(context, prefs)) }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (key == ZXSidePanelConfigStore.PREF_PERAPP_REV || (key != null && key.contains("_disp_"))) {
                items = ZXSidePanelConfigStore.loadEnabledPerAppColorSchemes(context, sp)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    RegisterGamepadActions(
        enabled = true,
        onBack = { navController.safePopBackStack(); true },
        scrollState = listState
    )

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AboutTopAppBar(
                title = "Per-App Color Scheme",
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
                .gamepadScreenEntry(scopeKey = "subscreen:sidepanel_color_apps"),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                start = 16.dp,
                end = 16.dp,
                bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            )
        ) {
            item {
                PerAppColorSchemeHeroIllustration(activeCount = items.size)
                Spacer(Modifier.height(14.dp))
            }

            if (items.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Palette,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = "No enabled per-app color schemes",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Configure Color Scheme inside any game's sidepanel and it will appear here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                item {
                    ExpressiveList(
                        title = "Active Overrides (${items.size})",
                        content = items.map { entry ->
                            {
                                ExpressiveListItem(
                                    onClick = {
                                        navController.navigate("sidepanelcolorapp/${Uri.encode(entry.packageName)}")
                                    },
                                    leadingContent = {
                                        LeadingIcon(
                                            icon = Icons.Rounded.Palette,
                                            contentDescription = entry.appLabel,
                                            contentColor = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    headlineContent = {
                                        Text(entry.appLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },
                                    supportingContent = {
                                        Text(entry.summary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    },
                                    trailingContent = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            TextButton(
                                                onClick = {
                                                    ZXSidePanelConfigStore.disablePerAppColorScheme(prefs, entry.packageName)
                                                    items = ZXSidePanelConfigStore.loadEnabledPerAppColorSchemes(context, prefs)
                                                }
                                            ) {
                                                Text("Reset")
                                            }
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                contentDescription = null
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun SidepanelCrosshairAppsScreen(navController: NavController) {
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var items by remember { mutableStateOf(ZXSidePanelConfigStore.loadEnabledPerAppCrosshairs(context, prefs)) }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (key == ZXSidePanelConfigStore.PREF_PERAPP_REV || (key != null && key.endsWith("_ch_enabled"))) {
                items = ZXSidePanelConfigStore.loadEnabledPerAppCrosshairs(context, sp)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    RegisterGamepadActions(
        enabled = true,
        onBack = { navController.safePopBackStack(); true },
        scrollState = listState
    )

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AboutTopAppBar(
                title = "Per-App Crosshair",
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
                .gamepadScreenEntry(scopeKey = "subscreen:sidepanel_crosshair_apps"),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                start = 16.dp,
                end = 16.dp,
                bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            )
        ) {
            item {
                PerAppCrosshairHeroIllustration(activeCount = items.size)
                Spacer(Modifier.height(14.dp))
            }

            if (items.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MyLocation,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = "No enabled per-app crosshairs",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Enable Crosshair inside any game's sidepanel and it will appear here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                item {
                    ExpressiveList(
                        title = "Active Crosshairs (${items.size})",
                        content = items.map { entry ->
                            {
                                ExpressiveListItem(
                                    onClick = {
                                        navController.navigate("sidepanelcrosshairapp/${Uri.encode(entry.packageName)}")
                                    },
                                    leadingContent = {
                                        LeadingIcon(
                                            icon = Icons.Rounded.MyLocation,
                                            contentDescription = entry.appLabel,
                                            contentColor = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    headlineContent = {
                                        Text(entry.appLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },
                                    supportingContent = {
                                        Text(entry.summary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },
                                    trailingContent = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            TextButton(
                                                onClick = {
                                                    ZXSidePanelConfigStore.disablePerAppCrosshair(prefs, entry.packageName)
                                                    items = ZXSidePanelConfigStore.loadEnabledPerAppCrosshairs(context, prefs)
                                                }
                                            ) {
                                                Text("Disable")
                                            }
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                contentDescription = null
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun SidepanelTouchMacrosScreen(navController: NavController) {
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var macros by remember { mutableStateOf(ZXSidePanelConfigStore.loadTouchMacros(context)) }
    var renamingTarget by remember { mutableStateOf<SidePanelTouchRecordItem?>(null) }
    var renameDraft by remember { mutableStateOf("") }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == ZXSidePanelConfigStore.PREF_TOUCH_RECORDS_REV) {
                macros = ZXSidePanelConfigStore.loadTouchMacros(context)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            ZXSidePanelConfigStore.importTouchMacroFromUri(context, uri)
                .onSuccess { item ->
                    macros = ZXSidePanelConfigStore.loadTouchMacros(context)
                    Toast.makeText(context, "Imported ${item.name}", Toast.LENGTH_SHORT).show()
                }
                .onFailure { err ->
                    Toast.makeText(context, err.message ?: "Import failed", Toast.LENGTH_SHORT).show()
                }
        }
    }

    RegisterGamepadActions(
        enabled = true,
        onBack = { navController.safePopBackStack(); true },
        scrollState = listState
    )

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AboutTopAppBar(
                title = "Touch Macros",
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
                .gamepadScreenEntry(scopeKey = "subscreen:sidepanel_touch_macros"),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                start = 16.dp,
                end = 16.dp,
                bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                TouchMacrosHeroIllustration(macroCount = macros.size)
            }

            item {
                FilledTonalButton(
                    onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Import Touch Macro Config")
                }
            }

            if (macros.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TouchApp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = "No touch macros saved",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Record a macro in the game sidepanel or import a shared config file.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                item {
                    ExpressiveList(
                        title = "Saved Macros (${macros.size})",
                        content = macros.map { item ->
                            {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = item.label.take(3),
                                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                                    )
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.name,
                                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val sec = item.durationMs / 1000.0
                                                val mode = if (item.loopMode) "Loop" else "Once"
                                                Text(
                                                    text = String.format(Locale.US, "%.1fs • %.2gx • %s", sec, item.speed, mode),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Row {
                                            IconButton(
                                                onClick = {
                                                    renamingTarget = item
                                                    renameDraft = item.name
                                                }
                                            ) {
                                                Icon(Icons.Rounded.Edit, contentDescription = "Rename")
                                            }
                                            IconButton(
                                                onClick = {
                                                    ZXSidePanelConfigStore.shareTouchMacro(context, item)
                                                        .onFailure { err ->
                                                            Toast.makeText(context, err.message ?: "Share failed", Toast.LENGTH_SHORT).show()
                                                        }
                                                }
                                            ) {
                                                Icon(Icons.Rounded.Share, contentDescription = "Share")
                                            }
                                            IconButton(
                                                onClick = {
                                                    macros = ZXSidePanelConfigStore.deleteTouchMacro(context, item.id)
                                                }
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Delete,
                                                    contentDescription = "Delete",
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Overlay Size",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${item.sizeDp}dp",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Slider(
                                        value = item.sizeDp.toFloat(),
                                        onValueChange = { v ->
                                            val snapped = v.roundToInt().coerceIn(34, 64)
                                            macros = macros.map { if (it.id == item.id) it.copy(sizeDp = snapped) else it }
                                        },
                                        onValueChangeFinished = {
                                            val latest = macros.firstOrNull { it.id == item.id } ?: return@Slider
                                            macros = ZXSidePanelConfigStore.updateTouchMacroSize(context, item.id, latest.sizeDp)
                                        },
                                        valueRange = 34f..64f
                                    )
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    renamingTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renamingTarget = null },
            title = { Text("Rename Macro") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it.replace("\n", "").take(24) },
                    singleLine = true,
                    label = { Text("Macro Name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        macros = ZXSidePanelConfigStore.renameTouchMacro(context, target.id, renameDraft)
                        renamingTarget = null
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun SidepanelColorSchemeAppDetailScreen(
    navController: NavController,
    packageName: String
) {
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    val appLabel = remember(packageName) { ZXSidePanelConfigStore.resolveAppLabel(context, packageName) }
    var cfg by remember(packageName) { mutableStateOf(ZXSidePanelConfigStore.loadPerAppColorSchemeConfig(prefs, packageName)) }

    fun updateCfg(next: PerAppColorSchemeConfig) {
        cfg = next
        ZXSidePanelConfigStore.savePerAppColorSchemeConfig(prefs, packageName, next)
    }

    RegisterGamepadActions(
        enabled = true,
        onBack = { navController.safePopBackStack(); true },
        scrollState = listState
    )

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AboutTopAppBar(
                title = appLabel,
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
                .gamepadScreenEntry(scopeKey = "subscreen:sidepanel_color_app_detail"),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                start = 16.dp,
                end = 16.dp,
                bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                PerAppColorSchemeHeroIllustration(activeCount = if (cfg.isModified) 1 else 0)
            }

            item {
                val presetKeys = remember { listOf("standard", "hdr", "night", "warm") }
                ExpressiveList(
                    title = if (cfg.visualFilter == "custom") "Visual Presets • Custom" else "Visual Presets",
                    content = listOf(
                        {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                ConnectedToggleRow(
                                    options = presetKeys,
                                    selected = cfg.visualFilter,
                                    label = { id ->
                                        when (id) {
                                            "hdr" -> "Vivid"
                                            "night" -> "Night"
                                            "warm" -> "Warm"
                                            else -> "Standard"
                                        }
                                    },
                                    onSelect = { id -> updateCfg(cfg.withPreset(id)) }
                                )
                            }
                        }
                    )
                )
            }

            item {
                ExpressiveList(
                    title = "RGB Balance",
                    content = listOf(
                        {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Red", style = MaterialTheme.typography.titleSmall)
                                    Text("${cfg.rgbRed}%", color = MaterialTheme.colorScheme.primary)
                                }
                                Slider(
                                    value = cfg.rgbRed.toFloat(),
                                    onValueChange = { v -> updateCfg(cfg.copy(rgbRed = v.roundToInt().coerceIn(50, 150)).syncedFilter()) },
                                    valueRange = 50f..150f
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Green", style = MaterialTheme.typography.titleSmall)
                                    Text("${cfg.rgbGreen}%", color = MaterialTheme.colorScheme.primary)
                                }
                                Slider(
                                    value = cfg.rgbGreen.toFloat(),
                                    onValueChange = { v -> updateCfg(cfg.copy(rgbGreen = v.roundToInt().coerceIn(50, 150)).syncedFilter()) },
                                    valueRange = 50f..150f
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Blue", style = MaterialTheme.typography.titleSmall)
                                    Text("${cfg.rgbBlue}%", color = MaterialTheme.colorScheme.primary)
                                }
                                Slider(
                                    value = cfg.rgbBlue.toFloat(),
                                    onValueChange = { v -> updateCfg(cfg.copy(rgbBlue = v.roundToInt().coerceIn(50, 150)).syncedFilter()) },
                                    valueRange = 50f..150f
                                )
                            }
                        }
                    )
                )
            }

            item {
                ExpressiveList(
                    title = "Display Tuning",
                    content = listOf(
                        {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Saturation", style = MaterialTheme.typography.titleSmall)
                                    Text("${cfg.saturation}%", color = MaterialTheme.colorScheme.primary)
                                }
                                Slider(
                                    value = cfg.saturation.toFloat(),
                                    onValueChange = { v -> updateCfg(cfg.copy(saturation = v.roundToInt().coerceIn(0, 200)).syncedFilter()) },
                                    valueRange = 0f..200f
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Contrast", style = MaterialTheme.typography.titleSmall)
                                    Text("${cfg.contrast}%", color = MaterialTheme.colorScheme.primary)
                                }
                                Slider(
                                    value = cfg.contrast.toFloat(),
                                    onValueChange = { v -> updateCfg(cfg.copy(contrast = v.roundToInt().coerceIn(50, 150)).syncedFilter()) },
                                    valueRange = 50f..150f
                                )
                            }
                        }
                    )
                )
            }

            if (cfg.isModified) {
                item {
                    FilledTonalButton(
                        onClick = { updateCfg(cfg.withPreset("standard")) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text("Reset to Standard")
                    }
                }
            }
        }
    }
}

@Composable
fun SidepanelCrosshairAppDetailScreen(
    navController: NavController,
    packageName: String
) {
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    val appLabel = remember(packageName) { ZXSidePanelConfigStore.resolveAppLabel(context, packageName) }
    var ch by remember(packageName) { mutableStateOf(ZXSidePanelConfigStore.loadPerAppCrosshairConfig(prefs, packageName)) }

    fun updateCh(transform: (SidePanelCrosshairState) -> SidePanelCrosshairState) {
        val next = transform(ch)
        ch = next
        ZXSidePanelConfigStore.savePerAppCrosshairConfig(prefs, packageName, next)
    }

    val colorPresets = remember {
        listOf("#d0bcff", "#66ff66", "#ff5252", "#40c4ff", "#ffd740", "#ffffff")
    }

    RegisterGamepadActions(
        enabled = true,
        onBack = { navController.safePopBackStack(); true },
        scrollState = listState
    )

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AboutTopAppBar(
                title = appLabel,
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
                .gamepadScreenEntry(scopeKey = "subscreen:sidepanel_crosshair_app_detail"),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                start = 16.dp,
                end = 16.dp,
                bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                val scheme = MaterialTheme.colorScheme
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = scheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(144.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        val dotColor = scheme.onSurface.copy(alpha = 0.16f)
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stepPx = 16.dp.toPx()
                            val dotR = 1.15.dp.toPx()
                            var y = stepPx / 2f
                            while (y < size.height) {
                                var x = stepPx / 2f
                                while (x < size.width) {
                                    drawCircle(color = dotColor, radius = dotR, center = Offset(x, y))
                                    x += stepPx
                                }
                                y += stepPx
                            }
                        }
                        CrosshairReticleCanvas(crosshair = ch)
                    }
                }
            }

            item {
                ExpressiveList(
                    content = listOf(
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.MyLocation,
                                title = "Enable Crosshair",
                                summary = "Show reticle overlay in $appLabel",
                                checked = ch.enabled,
                                onCheckedChange = { v -> updateCh { it.copy(enabled = v) } }
                            )
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.Tune,
                                title = "Outline",
                                summary = "Dark border around reticle for visibility",
                                checked = ch.outline,
                                onCheckedChange = { v -> updateCh { it.copy(outline = v) } }
                            )
                        }
                    )
                )
            }

            item {
                ExpressiveList(
                    title = "Reticle Style & Color",
                    content = listOf(
                        {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                ConnectedToggleRow(
                                    options = listOf("cross", "dot", "circle", "angle"),
                                    selected = ch.style,
                                    label = { it.replaceFirstChar { c -> c.uppercase() } },
                                    onSelect = { style ->
                                        updateCh {
                                            it.copy(
                                                style = style,
                                                showCross = style == "cross",
                                                showDot = style == "dot" || style == "cross",
                                                showCircle = style == "circle",
                                                showAngle = style == "angle"
                                            )
                                        }
                                    }
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    colorPresets.forEach { hex ->
                                        val selected = ch.colorHex.equals(hex, ignoreCase = true)
                                        val swatch = Color(android.graphics.Color.parseColor(hex))
                                        Surface(
                                            shape = CircleShape,
                                            color = swatch,
                                            border = BorderStroke(
                                                width = if (selected) 3.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .clickable { updateCh { it.copy(colorHex = hex) } }
                                        ) {}
                                    }
                                }
                            }
                        }
                    )
                )
            }

            item {
                ExpressiveList(
                    title = "Geometry",
                    content = listOf(
                        {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Size", style = MaterialTheme.typography.titleSmall)
                                    Text("${ch.size.roundToInt()}dp", color = MaterialTheme.colorScheme.primary)
                                }
                                Slider(
                                    value = ch.size,
                                    onValueChange = { v -> updateCh { it.copy(size = v.coerceIn(8f, 56f)) } },
                                    valueRange = 8f..56f
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Thickness", style = MaterialTheme.typography.titleSmall)
                                    Text("${ch.thickness.roundToInt()}dp", color = MaterialTheme.colorScheme.primary)
                                }
                                Slider(
                                    value = ch.thickness,
                                    onValueChange = { v -> updateCh { it.copy(thickness = v.coerceIn(1f, 8f)) } },
                                    valueRange = 1f..8f
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Center Gap", style = MaterialTheme.typography.titleSmall)
                                    Text("${ch.gap.roundToInt()}dp", color = MaterialTheme.colorScheme.primary)
                                }
                                Slider(
                                    value = ch.gap,
                                    onValueChange = { v -> updateCh { it.copy(gap = v.coerceIn(0f, 28f)) } },
                                    valueRange = 0f..28f
                                )
                            }
                        }
                    )
                )
            }
        }
    }
}
