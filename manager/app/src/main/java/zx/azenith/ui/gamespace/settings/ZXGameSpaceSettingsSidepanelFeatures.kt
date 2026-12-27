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

package zx.azenith.ui.gamespace.settings

import android.content.SharedPreferences
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import zx.azenith.R
import zx.azenith.ui.component.DialogSpec
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.ExpressiveListItem
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.ZenithSlider
import zx.azenith.ui.gamespace.GameSpaceDialog
import zx.azenith.ui.gamespace.SettingsActionCard
import zx.azenith.ui.gamespace.SettingsSwitchCard
import zx.azenith.ui.livemonitor.SidePanelLiveMonitorState
import zx.azenith.ui.livemonitor.loadGlobalLiveMonitorState
import zx.azenith.ui.livemonitor.saveGlobalLiveMonitorState
import zx.azenith.ui.mainscreens.LabelText
import zx.azenith.ui.sidepanel.EnabledPerAppColorScheme
import zx.azenith.ui.sidepanel.EnabledPerAppCrosshair
import zx.azenith.ui.sidepanel.LiveMonitorHeroIllustration
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore
import zx.azenith.ui.subscreens.SidepanelPackageIcon

@Composable
internal fun LiveMonitorSubPane(
    prefs: SharedPreferences,
    firstFocusRequester: FocusRequester,
    onFirstPositioned: () -> Unit,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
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
        columnScrollState = scrollState,
        onBack = { onBackClick(); true }
    )

    val tempOptions = remember {
        listOf(
            "off" to "Off",
            "battery" to "Battery",
            "soc" to "SoC",
            "cpu" to "CPU",
            "gpu" to "GPU",
            "skin" to "Skin"
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SidepanelSubTabHeader(
            title = stringResource(R.string.livemonitor_title),
            subtitle = stringResource(
                if (lm.enabled) R.string.livemonitor_enabled_globally else R.string.disabled
            ),
            onBackClick = onBackClick
        )

        LiveMonitorHeroIllustration(lm = lm)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(firstFocusRequester)
                .onGloballyPositioned { onFirstPositioned() }
        ) {
            SettingsSwitchCard(
                icon = Icons.Rounded.MonitorHeart,
                title = stringResource(R.string.livemonitor_enable_title),
                summary = stringResource(R.string.livemonitor_enable_gamespace_desc),
                checked = lm.enabled,
                onCheckedChange = { checked -> updateLm { it.copy(enabled = checked) } }
            )
        }

        val lmAlpha by animateFloatAsState(
            targetValue = if (lm.enabled) 1f else 0.45f,
            animationSpec = tween(240),
            label = "GsLiveMonitorAlpha"
        )

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .alpha(lmAlpha)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.livemonitor_layout_style),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RecPresetPill(
                            label = stringResource(R.string.livemonitor_layout_default),
                            selected = lm.layoutStyle == "default",
                            onClick = { updateLm { it.copy(layoutStyle = "default") } },
                            modifier = Modifier.weight(1f),
                            enabled = lm.enabled
                        )
                        RecPresetPill(
                            label = stringResource(R.string.livemonitor_layout_minimal),
                            selected = lm.layoutStyle == "minimal",
                            onClick = { updateLm { it.copy(layoutStyle = "minimal") } },
                            modifier = Modifier.weight(1f),
                            enabled = lm.enabled
                        )
                        RecPresetPill(
                            label = stringResource(R.string.livemonitor_layout_stacked),
                            selected = lm.layoutStyle == "stacked",
                            onClick = { updateLm { it.copy(layoutStyle = "stacked") } },
                            modifier = Modifier.weight(1f),
                            enabled = lm.enabled
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.livemonitor_temp_source),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        tempOptions.forEach { (id, label) ->
                            val selected = if (id == "off") !lm.showTemp else lm.showTemp && lm.tempSource == id
                            val localizedLabel = when (id) {
                                "off" -> stringResource(R.string.common_off)
                                "battery" -> stringResource(R.string.livemonitor_temp_battery)
                                "soc" -> stringResource(R.string.livemonitor_temp_soc)
                                "cpu" -> stringResource(R.string.livemonitor_temp_cpu)
                                "gpu" -> stringResource(R.string.livemonitor_temp_gpu)
                                "skin" -> stringResource(R.string.livemonitor_temp_skin)
                                else -> label
                            }
                            RecPresetPill(
                                label = localizedLabel,
                                selected = selected,
                                onClick = {
                                    if (id == "off") {
                                        updateLm { it.copy(showTemp = false) }
                                    } else {
                                        updateLm { it.copy(showTemp = true, tempSource = id) }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                enabled = lm.enabled
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.livemonitor_opacity), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = scheme.surfaceContainerHighest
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.livemonitor_scale), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = scheme.surfaceContainerHighest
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
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    SettingsSwitchCard(
                        icon = Icons.Rounded.Memory,
                        title = stringResource(R.string.livemonitor_cpu_load_title),
                        summary = stringResource(R.string.livemonitor_cpu_load_desc),
                        checked = lm.showCpu,
                        onCheckedChange = { v -> updateLm { it.copy(showCpu = v) } },
                        enabled = lm.enabled
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    SettingsSwitchCard(
                        icon = Icons.Rounded.Memory,
                        title = stringResource(R.string.livemonitor_gpu_load_title),
                        summary = stringResource(R.string.livemonitor_gpu_load_desc),
                        checked = lm.showGpu,
                        onCheckedChange = { v -> updateLm { it.copy(showGpu = v) } },
                        enabled = lm.enabled
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    SettingsSwitchCard(
                        icon = Icons.Rounded.NetworkPing,
                        title = stringResource(R.string.livemonitor_ping_title),
                        summary = stringResource(R.string.livemonitor_ping_desc),
                        checked = lm.showPing,
                        onCheckedChange = { v -> updateLm { it.copy(showPing = v) } },
                        enabled = lm.enabled
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    SettingsSwitchCard(
                        icon = Icons.Rounded.BatteryChargingFull,
                        title = stringResource(R.string.livemonitor_battery_title),
                        summary = stringResource(R.string.livemonitor_battery_desc),
                        checked = lm.showBattery,
                        onCheckedChange = { v -> updateLm { it.copy(showBattery = v) } },
                        enabled = lm.enabled
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    SettingsSwitchCard(
                        icon = Icons.Rounded.Speed,
                        title = stringResource(R.string.livemonitor_profile_title),
                        summary = stringResource(R.string.livemonitor_profile_desc),
                        checked = lm.showProfile,
                        onCheckedChange = { v -> updateLm { it.copy(showProfile = v) } },
                        enabled = lm.enabled
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
            }
        }

        SettingsActionCard(
            icon = Icons.Rounded.RestartAlt,
            title = stringResource(R.string.livemonitor_reset_title),
            summary = stringResource(R.string.livemonitor_reset_desc),
            enabled = lm.enabled,
            onClick = { showResetDialog = true }
        )
    }

    GameSpaceDialog(
        visible = showResetDialog,
        overlayTag = "SidepanelLiveMonitorReset",
        onDismiss = { showResetDialog = false },
        spec = DialogSpec.Confirm
    ) {
        Text(
            text = stringResource(R.string.livemonitor_reset_dialog_title),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = scheme.onSurface
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.livemonitor_reset_dialog_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant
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
                    containerColor = scheme.error,
                    contentColor = scheme.onError
                ),
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.common_reset))
            }
        }
    }
}

@Composable
private fun SidepanelFeatureTransition(
    selectedKey: String?,
    label: String,
    content: @Composable (String?) -> Unit
) {
    AnimatedContent(
        targetState = selectedKey,
        transitionSpec = {
            val forward = targetState != null
            if (forward) {
                (
                    slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn()
                ).togetherWith(
                    slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -it / 3 } + fadeOut()
                )
            } else {
                (
                    slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -it / 3 } + fadeIn()
                ).togetherWith(
                    slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it } + fadeOut()
                )
            }
        },
        modifier = Modifier.fillMaxSize(),
        label = label
    ) { key ->
        content(key)
    }
}

@Composable
internal fun PerAppColorSchemeSubPane(
    prefs: SharedPreferences,
    firstFocusRequester: FocusRequester,
    onFirstPositioned: () -> Unit,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
    var items by remember { mutableStateOf<List<EnabledPerAppColorScheme>>(emptyList()) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var selectedPkg by remember { mutableStateOf<String?>(null) }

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

    val activePkg = selectedPkg
    val activeCount = remember(items) { items.count { it.isActive } }

    SidepanelFeatureTransition(
        selectedKey = activePkg,
        label = "PerAppColorSchemeListDetailTransition"
    ) { pkg ->
        if (pkg != null) {
            GameSpaceSidepanelColorDetail(
                prefs = prefs,
                packageName = pkg,
                onBackClick = { selectedPkg = null }
            )
        } else {
            RegisterGamepadActions(
                columnScrollState = scrollState,
                onBack = { onBackClick(); true }
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SidepanelSubTabHeader(
                    title = stringResource(R.string.colorscheme_per_app_title),
                    subtitle = if (activeCount > 0) {
                        stringResource(R.string.sidepanel_active_summary, activeCount, items.size)
                    } else {
                        pluralStringResource(R.plurals.gamespace_enabled_app_count, items.size, items.size)
                    },
                    onBackClick = onBackClick
                )

                if (items.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = scheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(firstFocusRequester)
                            .onGloballyPositioned { onFirstPositioned() }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Palette, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(30.dp))
                            Text(
                                stringResource(R.string.sidepanel_no_enabled_apps_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = scheme.onSurface
                            )
                            Text(
                                stringResource(R.string.colorscheme_empty_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(firstFocusRequester)
                            .onGloballyPositioned { onFirstPositioned() }
                    ) {
                        ExpressiveList(
                            title = stringResource(R.string.sidepanel_enabled_apps),
                            containerColor = scheme.surfaceContainerHigh,
                            content = items.map { entry ->
                                {
                                    ExpressiveListItem(
                                        onClick = { selectedPkg = entry.packageName },
                                        leadingContent = {
                                            SidepanelPackageIcon(
                                                packageName = entry.packageName,
                                                fallbackIcon = Icons.Rounded.Palette,
                                                contentDescription = entry.appLabel
                                            )
                                        },
                                        headlineContent = {
                                            Text(entry.appLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        },
                                        supportingContent = {
                                            if (entry.isActive) {
                                                val dots = when (entry.filterLabel.lowercase(Locale.US)) {
                                                    "vivid" -> listOf(Color(0xFFFF5252), Color(0xFF4CAF50), Color(0xFF29B6F6))
                                                    "warm" -> listOf(Color(0xFFFF8A65), Color(0xFFFFCA28), Color(0xFF90CAF9))
                                                    "cool" -> listOf(Color(0xFFE57373), Color(0xFF4DD0E1), Color(0xFF42A5F5))
                                                    "amoled" -> listOf(Color(0xFFEC407A), Color(0xFF66BB6A), Color(0xFF5C6BC0))
                                                    "custom" -> listOf(scheme.primary, scheme.secondary, scheme.tertiary)
                                                    else -> listOf(Color(0xFFEF5350), Color(0xFF66BB6A), Color(0xFF42A5F5))
                                                }
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    modifier = Modifier.padding(top = 2.dp)
                                                ) {
                                                    LabelText(text = entry.filterLabel, color = scheme.primary)
                                                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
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
                                            } else {
                                                LabelText(
                                                    text = stringResource(R.string.status_inactive),
                                                    color = scheme.onSurfaceVariant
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
}

@Composable
internal fun PerAppCrosshairSubPane(
    prefs: SharedPreferences,
    firstFocusRequester: FocusRequester,
    onFirstPositioned: () -> Unit,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
    var items by remember { mutableStateOf<List<EnabledPerAppCrosshair>>(emptyList()) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var selectedPkg by remember { mutableStateOf<String?>(null) }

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

    val activePkg = selectedPkg
    val activeCount = remember(items) { items.count { it.isActive } }

    SidepanelFeatureTransition(
        selectedKey = activePkg,
        label = "PerAppCrosshairListDetailTransition"
    ) { pkg ->
        if (pkg != null) {
            GameSpaceSidepanelCrosshairDetail(
                prefs = prefs,
                packageName = pkg,
                onBackClick = { selectedPkg = null }
            )
        } else {
            RegisterGamepadActions(
                columnScrollState = scrollState,
                onBack = { onBackClick(); true }
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SidepanelSubTabHeader(
                    title = stringResource(R.string.crosshair_title),
                    subtitle = if (activeCount > 0) {
                        stringResource(R.string.sidepanel_active_summary, activeCount, items.size)
                    } else {
                        pluralStringResource(R.plurals.gamespace_enabled_app_count, items.size, items.size)
                    },
                    onBackClick = onBackClick
                )

                if (items.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = scheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(firstFocusRequester)
                            .onGloballyPositioned { onFirstPositioned() }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(30.dp))
                            Text(
                                stringResource(R.string.sidepanel_no_enabled_apps_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = scheme.onSurface
                            )
                            Text(
                                stringResource(R.string.crosshair_empty_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(firstFocusRequester)
                            .onGloballyPositioned { onFirstPositioned() }
                    ) {
                        ExpressiveList(
                            title = stringResource(R.string.sidepanel_enabled_apps),
                            containerColor = scheme.surfaceContainerHigh,
                            content = items.map { entry ->
                                {
                                    ExpressiveListItem(
                                        onClick = { selectedPkg = entry.packageName },
                                        leadingContent = {
                                            SidepanelPackageIcon(
                                                packageName = entry.packageName,
                                                fallbackIcon = Icons.Rounded.MyLocation,
                                                contentDescription = entry.appLabel
                                            )
                                        },
                                        headlineContent = {
                                            Text(entry.appLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                                                        color = scheme.primary
                                                    )
                                                }
                                            } else {
                                                LabelText(
                                                    text = stringResource(R.string.status_inactive),
                                                    color = scheme.onSurfaceVariant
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
}

@Composable
internal fun TouchMacrosSubPane(
    prefs: SharedPreferences,
    firstFocusRequester: FocusRequester,
    onFirstPositioned: () -> Unit,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
    var macros by remember { mutableStateOf(ZXSidePanelConfigStore.loadTouchMacros(context)) }
    var selectedMacroId by remember { mutableStateOf<String?>(null) }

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

    val activeMacroId = selectedMacroId

    SidepanelFeatureTransition(
        selectedKey = activeMacroId,
        label = "TouchMacrosListDetailTransition"
    ) { id ->
        if (id != null) {
            GameSpaceSidepanelTouchMacroDetail(
                prefs = prefs,
                macroId = id,
                onBackClick = { selectedMacroId = null }
            )
        } else {
            RegisterGamepadActions(
                columnScrollState = scrollState,
                onBack = { onBackClick(); true }
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SidepanelSubTabHeader(
                    title = stringResource(R.string.touchmacro_plural_title),
                    subtitle = if (macros.isNotEmpty()) {
                        pluralStringResource(R.plurals.touchmacro_saved_count, macros.size, macros.size)
                    } else {
                        stringResource(R.string.touchmacro_import_or_manage)
                    },
                    onBackClick = onBackClick
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(firstFocusRequester)
                        .onGloballyPositioned { onFirstPositioned() }
                ) {
                    SettingsActionCard(
                        icon = Icons.Rounded.FileUpload,
                        title = stringResource(R.string.touchmacro_import_title),
                        summary = stringResource(R.string.touchmacro_import_desc),
                        onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) }
                    )
                }

                if (macros.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = scheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(30.dp))
                            Text(
                                stringResource(R.string.touchmacro_empty_saved_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = scheme.onSurface
                            )
                            Text(
                                stringResource(R.string.touchmacro_empty_saved_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    ExpressiveList(
                        title = stringResource(R.string.touchmacro_saved_macros_header, macros.size),
                        containerColor = scheme.surfaceContainerHigh,
                        content = macros.map { item ->
                            {
                                val sec = item.durationMs / 1000.0
                                val mode = stringResource(
                                    if (item.loopMode) R.string.touchmacro_mode_loop else R.string.touchmacro_mode_once
                                )
                                ExpressiveListItem(
                                    onClick = { selectedMacroId = item.id },
                                    leadingContent = {
                                        Surface(
                                            shape = CircleShape,
                                            color = scheme.primaryContainer,
                                            contentColor = scheme.onPrimaryContainer,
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
