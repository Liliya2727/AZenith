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
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NetworkPing
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.navigation.NavController
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import zx.azenith.R
import zx.azenith.ui.component.AZenithDialog
import zx.azenith.ui.component.ConnectedToggleRow
import zx.azenith.ui.component.DialogSpec
import zx.azenith.ui.component.ExpressiveDropdownItem
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.ExpressiveListItem
import zx.azenith.ui.component.ExpressiveSwitchItem
import zx.azenith.ui.component.LeadingIcon
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.RootAppDialog
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.ZenithSlider
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.livemonitor.SidePanelLiveMonitorState
import zx.azenith.ui.livemonitor.loadGlobalLiveMonitorState
import zx.azenith.ui.livemonitor.saveGlobalLiveMonitorState
import zx.azenith.ui.mainscreens.LabelText
import zx.azenith.ui.navigation.safePopBackStack
import zx.azenith.ui.sidepanel.EnabledPerAppColorScheme
import zx.azenith.ui.sidepanel.EnabledPerAppCrosshair
import zx.azenith.ui.sidepanel.LiveMonitorHeroIllustration
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore

@Composable
internal fun SidepanelPackageIcon(
    packageName: String,
    fallbackIcon: ImageVector,
    contentDescription: String
) {
    val context = LocalContext.current
    val bitmap = remember(packageName) {
        runCatching {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            drawable.toBitmap(width = 96, height = 96).asImageBitmap()
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
        )
    } else {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = fallbackIcon,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(25.dp)
                )
            }
        }
    }
}

@Composable
fun SidepanelLiveMonitorScreen(navController: NavController) {
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var lm by remember { mutableStateOf(loadGlobalLiveMonitorState(prefs)) }
    var showResetDialog by remember { mutableStateOf(false) }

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
        val next = transform(lm).copy(showFps = true)
        lm = next
        saveGlobalLiveMonitorState(prefs, next)
    }

    RegisterGamepadActions(
        enabled = !showResetDialog,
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
                bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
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
                val tempLabels = remember { listOf("Off", "Battery", "SoC", "CPU", "GPU", "Skin") }
                val selectedTempIndex = if (!lm.showTemp) {
                    0
                } else {
                    val idx = tempKeys.indexOf(lm.tempSource)
                    if (idx >= 0) idx + 1 else 1
                }
                ExpressiveList(
                    title = "Metrics",
                    content = listOf(
                        {
                            ExpressiveDropdownItem(
                                icon = Icons.Rounded.Thermostat,
                                title = "Temperature",
                                summary = "Thermal sensor reading in °C, or Off",
                                items = tempLabels,
                                enabled = lm.enabled,
                                selectedIndex = selectedTempIndex,
                                onItemSelected = { idx ->
                                    updateLm {
                                        if (idx <= 0) {
                                            it.copy(showTemp = false)
                                        } else {
                                            it.copy(
                                                showTemp = true,
                                                tempSource = tempKeys.getOrElse(idx - 1) { "battery" }
                                            )
                                        }
                                    }
                                }
                            )
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.Memory,
                                title = "CPU Load",
                                summary = "Aggregate CPU utilization",
                                checked = lm.showCpu,
                                enabled = lm.enabled,
                                onCheckedChange = { v -> updateLm { it.copy(showCpu = v) } }
                            )
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.Memory,
                                title = "GPU Load",
                                summary = "GPU busy percentage",
                                checked = lm.showGpu,
                                enabled = lm.enabled,
                                onCheckedChange = { v -> updateLm { it.copy(showGpu = v) } }
                            )
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.NetworkPing,
                                title = "Network Ping",
                                summary = "Latency in milliseconds",
                                checked = lm.showPing,
                                enabled = lm.enabled,
                                onCheckedChange = { v -> updateLm { it.copy(showPing = v) } }
                            )
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.BatteryChargingFull,
                                title = "Battery Level",
                                summary = "Battery percentage indicator",
                                checked = lm.showBattery,
                                enabled = lm.enabled,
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
                                    .alpha(if (lm.enabled) 1f else 0.45f)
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
                                    onSelect = { style -> updateLm { it.copy(layoutStyle = style) } },
                                    enabled = lm.enabled
                                )
                            }
                        },
                        {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (lm.enabled) 1f else 0.45f)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Opacity", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${lm.opacity}%",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                ZenithSlider(
                                    value = lm.opacity.toFloat(),
                                    onValueChange = { v -> updateLm { it.copy(opacity = v.roundToInt().coerceIn(40, 100)) } },
                                    onValueChangeFinished = {},
                                    valueRange = 40f..100f,
                                    enabled = lm.enabled
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Scale", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${lm.scalePercent}%",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                ZenithSlider(
                                    value = lm.scalePercent.toFloat(),
                                    onValueChange = { v -> updateLm { it.copy(scalePercent = v.roundToInt().coerceIn(75, 140)) } },
                                    onValueChangeFinished = {},
                                    valueRange = 75f..140f,
                                    enabled = lm.enabled
                                )
                            }
                        }
                    )
                )
            }

            item {
                Spacer(Modifier.height(14.dp))
                ExpressiveList(
                    title = "Configuration",
                    content = listOf(
                        {
                            ExpressiveListItem(
                                onClick = { showResetDialog = true },
                                enabled = lm.enabled,
                                leadingContent = {
                                    LeadingIcon(
                                        icon = Icons.Rounded.RestartAlt,
                                        contentDescription = "Reset Configuration",
                                        contentColor = if (lm.enabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                headlineContent = {
                                    Text(
                                        text = "Reset Configuration",
                                        color = if (lm.enabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                supportingContent = {
                                    Text("Restore Live Monitor metrics and layout to default")
                                }
                            )
                        }
                    )
                )
            }
        }
    }

    RootAppDialog {
        AZenithDialog(
            visible = showResetDialog,
            onDismiss = { showResetDialog = false },
            spec = DialogSpec.Confirm
        ) {
            Text(
                text = "Reset Live Monitor?",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Restore all Live Monitor metrics, layout style, opacity, and scale to default values?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = { showResetDialog = false },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        lm = ZXSidePanelConfigStore.resetGlobalLiveMonitorConfig(prefs)
                        showResetDialog = false
                        Toast.makeText(context, "Live Monitor reset to default", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Reset")
                }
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
    var items by remember { mutableStateOf<List<EnabledPerAppColorScheme>>(emptyList()) }
    var refreshTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshTick) {
        items = withContext(Dispatchers.IO) {
            ZXSidePanelConfigStore.loadApplistPerAppColorSchemes(context, prefs)
        }
    }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == ZXSidePanelConfigStore.PREF_PERAPP_REV || (key != null && key.contains("_disp_"))) {
                refreshTick++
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
                bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            )
        ) {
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
                                text = "No enabled apps in App List",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Enable apps in App List first to configure Per-App Color Scheme here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                item {
                    ExpressiveList(
                        title = "Enabled Apps",
                        content = items.map { entry ->
                            {
                                ExpressiveListItem(
                                    onClick = {
                                        navController.navigate("sidepanelcolorapp/${Uri.encode(entry.packageName)}")
                                    },
                                    leadingContent = {
                                        SidepanelPackageIcon(
                                            packageName = entry.packageName,
                                            fallbackIcon = Icons.Rounded.Palette,
                                            contentDescription = entry.appLabel
                                        )
                                    },
                                    headlineContent = {
                                        Text(
                                            text = entry.appLabel,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    supportingContent = {
                                        Column {
                                            Text(
                                                text = entry.summary,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Row(modifier = Modifier.padding(top = 4.dp)) {
                                                LabelText(
                                                    text = stringResource(
                                                        if (entry.isActive) R.string.status_active else R.string.status_inactive
                                                    ),
                                                    color = if (entry.isActive) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    }
                                                )
                                            }
                                        }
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
    var items by remember { mutableStateOf<List<EnabledPerAppCrosshair>>(emptyList()) }
    var refreshTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshTick) {
        items = withContext(Dispatchers.IO) {
            ZXSidePanelConfigStore.loadApplistPerAppCrosshairs(context, prefs)
        }
    }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == ZXSidePanelConfigStore.PREF_PERAPP_REV || (key != null && key.contains("_ch_"))) {
                refreshTick++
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
                title = "Crosshair",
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
                bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            )
        ) {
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
                                text = "No enabled apps in App List",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Enable apps in App List first to configure Crosshair here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                item {
                    ExpressiveList(
                        title = "Enabled Apps",
                        content = items.map { entry ->
                            {
                                ExpressiveListItem(
                                    onClick = {
                                        navController.navigate("sidepanelcrosshairapp/${Uri.encode(entry.packageName)}")
                                    },
                                    leadingContent = {
                                        SidepanelPackageIcon(
                                            packageName = entry.packageName,
                                            fallbackIcon = Icons.Rounded.MyLocation,
                                            contentDescription = entry.appLabel
                                        )
                                    },
                                    headlineContent = {
                                        Text(
                                            text = entry.appLabel,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    supportingContent = {
                                        Column {
                                            Text(
                                                text = entry.summary,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Row(modifier = Modifier.padding(top = 4.dp)) {
                                                LabelText(
                                                    text = stringResource(
                                                        if (entry.isActive) R.string.status_active else R.string.status_inactive
                                                    ),
                                                    color = if (entry.isActive) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    }
                                                )
                                            }
                                        }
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
                bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                ExpressiveList(
                    content = listOf(
                        {
                            ExpressiveListItem(
                                onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                                leadingContent = {
                                    LeadingIcon(
                                        icon = Icons.Rounded.FileUpload,
                                        contentDescription = "Import Touch Macro",
                                        contentColor = MaterialTheme.colorScheme.primary
                                    )
                                },
                                headlineContent = { Text("Import Touch Macro Config") },
                                supportingContent = { Text("Load a shared .aztouch.json file") },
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
                                val sec = item.durationMs / 1000.0
                                val mode = if (item.loopMode) "Loop" else "Once"
                                ExpressiveListItem(
                                    onClick = {
                                        navController.navigate("sidepaneltouchmacro/${Uri.encode(item.id)}")
                                    },
                                    leadingContent = {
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
                                    },
                                    headlineContent = {
                                        Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },
                                    supportingContent = {
                                        Text(
                                            text = String.format(
                                                Locale.US,
                                                "%.1fs • %.2gx • %s • %ddp",
                                                sec,
                                                item.speed,
                                                mode,
                                                item.sizeDp
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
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
                        }
                    )
                }
            }
        }
    }
}
