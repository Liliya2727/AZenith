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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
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
                title = stringResource(R.string.livemonitor_title),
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
                val scheme = MaterialTheme.colorScheme
                val heroBg by animateColorAsState(
                    targetValue = if (lm.enabled) scheme.primaryContainer else scheme.surfaceContainerLow,
                    animationSpec = tween(220),
                    label = "LmHeroBg"
                )
                val heroTitleColor by animateColorAsState(
                    targetValue = if (lm.enabled) scheme.onPrimaryContainer else scheme.onSurface,
                    animationSpec = tween(220),
                    label = "LmHeroTitle"
                )
                val heroSubColor by animateColorAsState(
                    targetValue = if (lm.enabled) scheme.onPrimaryContainer.copy(alpha = 0.78f) else scheme.onSurfaceVariant,
                    animationSpec = tween(220),
                    label = "LmHeroSub"
                )
                val iconBg by animateColorAsState(
                    targetValue = if (lm.enabled) scheme.primary.copy(alpha = 0.16f) else scheme.surfaceContainerHigh,
                    animationSpec = tween(220),
                    label = "LmHeroIconBg"
                )
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = heroBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { updateLm { it.copy(enabled = !it.enabled) } }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = iconBg,
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.MonitorHeart,
                                    contentDescription = null,
                                    tint = heroTitleColor,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.livemonitor_enable_title),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = heroTitleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.livemonitor_enable_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = heroSubColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = lm.enabled,
                            onCheckedChange = { checked -> updateLm { it.copy(enabled = checked) } },
                            thumbContent = {
                                Icon(
                                    imageVector = if (lm.enabled) Icons.Rounded.Check else Icons.Rounded.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(14.dp))
                val tempKeys = remember { listOf("battery", "soc", "cpu", "gpu", "skin") }
                val tempLabels = listOf(
                    stringResource(R.string.common_off),
                    stringResource(R.string.livemonitor_temp_battery),
                    stringResource(R.string.livemonitor_temp_soc),
                    stringResource(R.string.livemonitor_temp_cpu),
                    stringResource(R.string.livemonitor_temp_gpu),
                    stringResource(R.string.livemonitor_temp_skin)
                )
                val selectedTempIndex = if (!lm.showTemp) {
                    0
                } else {
                    val idx = tempKeys.indexOf(lm.tempSource)
                    if (idx >= 0) idx + 1 else 1
                }
                ExpressiveList(
                    title = stringResource(R.string.livemonitor_metrics_title),
                    content = listOf(
                        {
                            ExpressiveDropdownItem(
                                icon = Icons.Rounded.Thermostat,
                                title = stringResource(R.string.livemonitor_temp_title),
                                summary = stringResource(R.string.livemonitor_temp_desc),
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
                                title = stringResource(R.string.livemonitor_cpu_load_title),
                                summary = stringResource(R.string.livemonitor_cpu_load_desc),
                                checked = lm.showCpu,
                                enabled = lm.enabled,
                                onCheckedChange = { v -> updateLm { it.copy(showCpu = v) } }
                            )
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.Memory,
                                title = stringResource(R.string.livemonitor_gpu_load_title),
                                summary = stringResource(R.string.livemonitor_gpu_load_desc),
                                checked = lm.showGpu,
                                enabled = lm.enabled,
                                onCheckedChange = { v -> updateLm { it.copy(showGpu = v) } }
                            )
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.NetworkPing,
                                title = stringResource(R.string.livemonitor_ping_title),
                                summary = stringResource(R.string.livemonitor_ping_desc),
                                checked = lm.showPing,
                                enabled = lm.enabled,
                                onCheckedChange = { v -> updateLm { it.copy(showPing = v) } }
                            )
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.BatteryChargingFull,
                                title = stringResource(R.string.livemonitor_battery_title),
                                summary = stringResource(R.string.livemonitor_battery_desc),
                                checked = lm.showBattery,
                                enabled = lm.enabled,
                                onCheckedChange = { v -> updateLm { it.copy(showBattery = v) } }
                            )
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.Speed,
                                title = stringResource(R.string.livemonitor_profile_title),
                                summary = stringResource(R.string.livemonitor_profile_desc),
                                checked = lm.showProfile,
                                enabled = lm.enabled,
                                onCheckedChange = { v -> updateLm { it.copy(showProfile = v) } }
                            )
                        }
                    )
                )
            }

            item {
                Spacer(Modifier.height(14.dp))
                val lmAlpha by animateFloatAsState(
                    targetValue = if (lm.enabled) 1f else 0.45f,
                    animationSpec = tween(240),
                    label = "MgrLiveMonitorAlpha"
                )
                val scheme = MaterialTheme.colorScheme
                val layoutDefault = stringResource(R.string.livemonitor_layout_default)
                val layoutMinimal = stringResource(R.string.livemonitor_layout_minimal)
                val layoutStacked = stringResource(R.string.livemonitor_layout_stacked)
                ExpressiveList(
                    title = stringResource(R.string.livemonitor_appearance_title),
                    content = listOf(
                        {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(lmAlpha)
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.livemonitor_layout_style),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = scheme.onSurface
                                )
                                Spacer(Modifier.height(10.dp))
                                ConnectedToggleRow(
                                    options = listOf("default", "minimal", "stacked"),
                                    selected = lm.layoutStyle,
                                    label = {
                                        when (it) {
                                            "minimal" -> layoutMinimal
                                            "stacked" -> layoutStacked
                                            else -> layoutDefault
                                        }
                                    },
                                    onSelect = { style -> updateLm { it.copy(layoutStyle = style) } },
                                    enabled = lm.enabled
                                )
                            }
                        },
                        {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(lmAlpha)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.livemonitor_opacity),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.onSurface
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = scheme.surfaceContainerHigh
                                    ) {
                                        Text(
                                            text = "${lm.opacity}%",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontFeatureSettings = "tnum"
                                            ),
                                            color = scheme.primary,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                ZenithSlider(
                                    value = lm.opacity.toFloat(),
                                    onValueChange = { v -> updateLm { it.copy(opacity = v.roundToInt().coerceIn(40, 100)) } },
                                    onValueChangeFinished = {},
                                    valueRange = 40f..100f,
                                    enabled = lm.enabled
                                )
                            }
                        },
                        {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(lmAlpha)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.livemonitor_scale),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.onSurface
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = scheme.surfaceContainerHigh
                                    ) {
                                        Text(
                                            text = "${lm.scalePercent}%",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontFeatureSettings = "tnum"
                                            ),
                                            color = scheme.primary,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                        )
                                    }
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
                    title = stringResource(R.string.livemonitor_configuration_title),
                    content = listOf(
                        {
                            ExpressiveListItem(
                                onClick = { showResetDialog = true },
                                enabled = lm.enabled,
                                leadingContent = {
                                    LeadingIcon(
                                        icon = Icons.Rounded.RestartAlt,
                                        contentDescription = stringResource(R.string.livemonitor_reset_title),
                                        contentColor = if (lm.enabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                headlineContent = {
                                    Text(
                                        text = stringResource(R.string.livemonitor_reset_title),
                                        color = if (lm.enabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                supportingContent = {
                                    Text(stringResource(R.string.livemonitor_reset_desc))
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
                text = stringResource(R.string.livemonitor_reset_dialog_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.livemonitor_reset_dialog_desc),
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
                    Text(stringResource(R.string.common_cancel))
                }
                Button(
                    onClick = {
                        lm = ZXSidePanelConfigStore.resetGlobalLiveMonitorConfig(prefs)
                        showResetDialog = false
                        Toast.makeText(context, context.getString(R.string.livemonitor_reset_toast), Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.common_reset))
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
                title = stringResource(R.string.colorscheme_per_app_title),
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
                                text = stringResource(R.string.sidepanel_no_enabled_apps_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.colorscheme_empty_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                item {
                    ExpressiveList(
                        title = stringResource(R.string.sidepanel_enabled_apps),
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
                                        if (entry.isActive) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.padding(top = 2.dp)
                                            ) {
                                                LabelText(
                                                    text = entry.filterLabel,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                ColorPresetMiniDots(entry.filterLabel)
                                            }
                                        } else {
                                            LabelText(
                                                text = stringResource(R.string.status_inactive),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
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
private fun ColorPresetMiniDots(filterLabel: String) {
    val dots = when (filterLabel.lowercase(Locale.US)) {
        "vivid" -> listOf(Color(0xFFFF5252), Color(0xFF4CAF50), Color(0xFF29B6F6))
        "warm" -> listOf(Color(0xFFFF8A65), Color(0xFFFFCA28), Color(0xFF90CAF9))
        "cool" -> listOf(Color(0xFFE57373), Color(0xFF4DD0E1), Color(0xFF42A5F5))
        "amoled" -> listOf(Color(0xFFEC407A), Color(0xFF66BB6A), Color(0xFF5C6BC0))
        "custom" -> listOf(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.secondary,
            MaterialTheme.colorScheme.tertiary
        )
        else -> listOf(Color(0xFFEF5350), Color(0xFF66BB6A), Color(0xFF42A5F5))
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        dots.forEach { dot ->
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dot)
            )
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
                title = stringResource(R.string.crosshair_title),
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
                                text = stringResource(R.string.sidepanel_no_enabled_apps_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.crosshair_empty_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                item {
                    ExpressiveList(
                        title = stringResource(R.string.sidepanel_enabled_apps),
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
                                        if (entry.isActive) {
                                            val parts = entry.summary.split("•").map { it.trim() }
                                            val sizeLabel = parts.getOrNull(1)
                                            val hex = parts.getOrNull(2)
                                            val dotColor = remember(hex) {
                                                runCatching {
                                                    if (!hex.isNullOrBlank()) Color(android.graphics.Color.parseColor(hex))
                                                    else null
                                                }.getOrNull()
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.padding(top = 2.dp)
                                            ) {
                                                if (dotColor != null) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(8.dp)
                                                            .clip(CircleShape)
                                                            .background(dotColor)
                                                    )
                                                }
                                                LabelText(
                                                    text = if (!sizeLabel.isNullOrBlank()) {
                                                        "${stringResource(R.string.status_active)} · $sizeLabel"
                                                    } else {
                                                        stringResource(R.string.status_active)
                                                    },
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        } else {
                                            LabelText(
                                                text = stringResource(R.string.status_inactive),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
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
                    Toast.makeText(context, context.getString(R.string.touchmacro_imported_toast, item.name), Toast.LENGTH_SHORT).show()
                }
                .onFailure { err ->
                    Toast.makeText(context, err.message ?: context.getString(R.string.touchmacro_import_failed_toast), Toast.LENGTH_SHORT).show()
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
                title = stringResource(R.string.touchmacro_plural_title),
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
                                        contentDescription = stringResource(R.string.cd_import_touch_macro),
                                        contentColor = MaterialTheme.colorScheme.primary
                                    )
                                },
                                headlineContent = { Text(stringResource(R.string.touchmacro_import_title)) },
                                supportingContent = { Text(stringResource(R.string.touchmacro_import_desc)) },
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
                                text = stringResource(R.string.touchmacro_empty_saved_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.touchmacro_empty_saved_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                item {
                    ExpressiveList(
                        title = stringResource(R.string.touchmacro_saved_macros_header, macros.size),
                        content = macros.map { item ->
                            {
                                val sec = item.durationMs / 1000.0
                                val mode = stringResource(
                                    if (item.loopMode) R.string.touchmacro_mode_loop else R.string.touchmacro_mode_once
                                )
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
