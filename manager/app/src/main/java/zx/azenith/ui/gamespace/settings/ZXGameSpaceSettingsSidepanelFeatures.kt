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
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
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
            title = "Live Monitor",
            subtitle = if (lm.enabled) "Enabled globally for all apps" else "Disabled",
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
                title = "Enable Live Monitor",
                summary = "Global floating telemetry overlay across all games",
                checked = lm.enabled,
                onCheckedChange = { checked -> updateLm { it.copy(enabled = checked) } }
            )
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (lm.enabled) 1f else 0.45f)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Layout Style",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RecPresetPill(
                            label = "Default",
                            selected = lm.layoutStyle == "default",
                            onClick = { updateLm { it.copy(layoutStyle = "default") } },
                            modifier = Modifier.weight(1f),
                            enabled = lm.enabled
                        )
                        RecPresetPill(
                            label = "Minimal",
                            selected = lm.layoutStyle == "minimal",
                            onClick = { updateLm { it.copy(layoutStyle = "minimal") } },
                            modifier = Modifier.weight(1f),
                            enabled = lm.enabled
                        )
                        RecPresetPill(
                            label = "Stacked",
                            selected = lm.layoutStyle == "stacked",
                            onClick = { updateLm { it.copy(layoutStyle = "stacked") } },
                            modifier = Modifier.weight(1f),
                            enabled = lm.enabled
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Temperature Source",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        tempOptions.forEach { (id, label) ->
                            val selected = if (id == "off") !lm.showTemp else lm.showTemp && lm.tempSource == id
                            RecPresetPill(
                                label = label,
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

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Opacity", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                        Text("${lm.opacity}%", style = MaterialTheme.typography.labelLarge, color = scheme.primary)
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
                        Text("Scale", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                        Text("${lm.scalePercent}%", style = MaterialTheme.typography.labelLarge, color = scheme.primary)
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

        SettingsSwitchCard(
            icon = Icons.Rounded.Memory,
            title = "CPU Load",
            summary = "Show CPU usage percentage",
            checked = lm.showCpu,
            onCheckedChange = { v -> updateLm { it.copy(showCpu = v) } },
            enabled = lm.enabled
        )
        SettingsSwitchCard(
            icon = Icons.Rounded.Memory,
            title = "GPU Load",
            summary = "Show GPU usage percentage",
            checked = lm.showGpu,
            onCheckedChange = { v -> updateLm { it.copy(showGpu = v) } },
            enabled = lm.enabled
        )
        SettingsSwitchCard(
            icon = Icons.Rounded.NetworkPing,
            title = "Network Ping",
            summary = "Show latency in ms",
            checked = lm.showPing,
            onCheckedChange = { v -> updateLm { it.copy(showPing = v) } },
            enabled = lm.enabled
        )
        SettingsSwitchCard(
            icon = Icons.Rounded.BatteryChargingFull,
            title = "Battery Level",
            summary = "Show battery percentage",
            checked = lm.showBattery,
            onCheckedChange = { v -> updateLm { it.copy(showBattery = v) } },
            enabled = lm.enabled
        )
        SettingsSwitchCard(
            icon = Icons.Rounded.Speed,
            title = "Active Profile",
            summary = "Show active performance profile",
            checked = lm.showProfile,
            onCheckedChange = { v -> updateLm { it.copy(showProfile = v) } },
            enabled = lm.enabled
        )

        SettingsActionCard(
            icon = Icons.Rounded.RestartAlt,
            title = "Reset Configuration",
            summary = "Restore Live Monitor metrics and layout to default",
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
            text = "Reset Live Monitor?",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = scheme.onSurface
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Restore all Live Monitor metrics, layout style, opacity, and scale to default values?",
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
                Text("Cancel")
            }
            Button(
                onClick = {
                    lm = ZXSidePanelConfigStore.resetGlobalLiveMonitorConfig(prefs)
                    showResetDialog = false
                    Toast.makeText(context, "Live Monitor reset to default", Toast.LENGTH_SHORT).show()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.error,
                    contentColor = scheme.onError
                ),
                modifier = Modifier.weight(1f)
            ) {
                Text("Reset")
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
                    title = "Per-App Color Scheme",
                    subtitle = if (activeCount > 0) "$activeCount active • ${items.size} enabled apps" else "${items.size} enabled apps",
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
                                "No enabled apps in App List",
                                style = MaterialTheme.typography.titleMedium,
                                color = scheme.onSurface
                            )
                            Text(
                                "Enable apps in App List first to configure Per-App Color Scheme here.",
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
                            title = "Enabled Apps",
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
                                            LabelText(
                                                text = stringResource(
                                                    if (entry.isActive) R.string.status_active else R.string.status_inactive
                                                ),
                                                color = if (entry.isActive) scheme.primary else scheme.onSurfaceVariant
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
                    title = "Crosshair",
                    subtitle = if (activeCount > 0) "$activeCount active • ${items.size} enabled apps" else "${items.size} enabled apps",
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
                                "No enabled apps in App List",
                                style = MaterialTheme.typography.titleMedium,
                                color = scheme.onSurface
                            )
                            Text(
                                "Enable apps in App List first to configure Crosshair here.",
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
                            title = "Enabled Apps",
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
                                            LabelText(
                                                text = stringResource(
                                                    if (entry.isActive) R.string.status_active else R.string.status_inactive
                                                ),
                                                color = if (entry.isActive) scheme.primary else scheme.onSurfaceVariant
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
                    Toast.makeText(context, "Imported ${item.name}", Toast.LENGTH_SHORT).show()
                }
                .onFailure { err ->
                    Toast.makeText(context, err.message ?: "Import failed", Toast.LENGTH_SHORT).show()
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
                    title = "Touch Macros",
                    subtitle = if (macros.isNotEmpty()) "${macros.size} saved macros" else "Import or manage recorded macros",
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
                        title = "Import Touch Macro Config",
                        summary = "Load a shared .aztouch.json file",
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
                                "No touch macros saved",
                                style = MaterialTheme.typography.titleMedium,
                                color = scheme.onSurface
                            )
                            Text(
                                "Record a touch macro from the game sidepanel or import a shared JSON file.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    ExpressiveList(
                        title = "Saved Macros (${macros.size})",
                        containerColor = scheme.surfaceContainerHigh,
                        content = macros.map { item ->
                            {
                                val sec = item.durationMs / 1000.0
                                val mode = if (item.loopMode) "Loop" else "Once"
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
