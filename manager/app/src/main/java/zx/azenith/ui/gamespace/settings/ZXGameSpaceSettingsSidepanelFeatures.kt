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

import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ChevronRight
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.gamespace.SettingsSwitchCard
import zx.azenith.ui.livemonitor.SidePanelLiveMonitorState
import zx.azenith.ui.livemonitor.loadGlobalLiveMonitorState
import zx.azenith.ui.livemonitor.saveGlobalLiveMonitorState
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
internal fun LiveMonitorSubPane(
    prefs: SharedPreferences,
    firstFocusRequester: FocusRequester,
    onFirstPositioned: () -> Unit,
    onBackClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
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
        columnScrollState = scrollState,
        onBack = { onBackClick(); true }
    )

    val tempOptions = remember {
        listOf("battery" to "Battery", "soc" to "SoC", "cpu" to "CPU", "gpu" to "GPU", "skin" to "Skin")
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
            modifier = Modifier.fillMaxWidth()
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
                            label = "Compact Line",
                            selected = lm.layoutStyle != "stacked",
                            onClick = { updateLm { it.copy(layoutStyle = "line") } },
                            modifier = Modifier.weight(1f)
                        )
                        RecPresetPill(
                            label = "Stacked",
                            selected = lm.layoutStyle == "stacked",
                            onClick = { updateLm { it.copy(layoutStyle = "stacked") } },
                            modifier = Modifier.weight(1f)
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
                            RecPresetPill(
                                label = label,
                                selected = lm.tempSource == id,
                                onClick = { updateLm { it.copy(tempSource = id) } },
                                modifier = Modifier.weight(1f)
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
                    Slider(
                        value = lm.opacity.toFloat(),
                        onValueChange = { v -> updateLm { it.copy(opacity = v.roundToInt().coerceIn(40, 100)) } },
                        valueRange = 40f..100f
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Scale", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                        Text("${lm.scalePercent}%", style = MaterialTheme.typography.labelLarge, color = scheme.primary)
                    }
                    Slider(
                        value = lm.scalePercent.toFloat(),
                        onValueChange = { v -> updateLm { it.copy(scalePercent = v.roundToInt().coerceIn(75, 140)) } },
                        valueRange = 75f..140f
                    )
                }
            }
        }

        SettingsSwitchCard(
            icon = Icons.Rounded.Speed,
            title = "FPS",
            summary = "Show live frame rate",
            checked = lm.showFps,
            onCheckedChange = { v -> updateLm { it.copy(showFps = v) } }
        )
        SettingsSwitchCard(
            icon = Icons.Rounded.Thermostat,
            title = "Temperature",
            summary = "Show thermal reading in °C",
            checked = lm.showTemp,
            onCheckedChange = { v -> updateLm { it.copy(showTemp = v) } }
        )
        SettingsSwitchCard(
            icon = Icons.Rounded.Memory,
            title = "CPU Load",
            summary = "Show CPU usage percentage",
            checked = lm.showCpu,
            onCheckedChange = { v -> updateLm { it.copy(showCpu = v) } }
        )
        SettingsSwitchCard(
            icon = Icons.Rounded.Memory,
            title = "GPU Load",
            summary = "Show GPU usage percentage",
            checked = lm.showGpu,
            onCheckedChange = { v -> updateLm { it.copy(showGpu = v) } }
        )
        SettingsSwitchCard(
            icon = Icons.Rounded.NetworkPing,
            title = "Network Ping",
            summary = "Show latency in ms",
            checked = lm.showPing,
            onCheckedChange = { v -> updateLm { it.copy(showPing = v) } }
        )
        SettingsSwitchCard(
            icon = Icons.Rounded.BatteryChargingFull,
            title = "Battery Level",
            summary = "Show battery percentage",
            checked = lm.showBattery,
            onCheckedChange = { v -> updateLm { it.copy(showBattery = v) } }
        )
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
    var items by remember { mutableStateOf(ZXSidePanelConfigStore.loadEnabledPerAppColorSchemes(context, prefs)) }
    var selectedPkg by remember { mutableStateOf<String?>(null) }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (key == ZXSidePanelConfigStore.PREF_PERAPP_REV || (key != null && key.contains("_disp_"))) {
                items = ZXSidePanelConfigStore.loadEnabledPerAppColorSchemes(context, sp)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val activePkg = selectedPkg
    if (activePkg != null) {
        val appLabel = remember(activePkg) { ZXSidePanelConfigStore.resolveAppLabel(context, activePkg) }
        var cfg by remember(activePkg) { mutableStateOf(ZXSidePanelConfigStore.loadPerAppColorSchemeConfig(prefs, activePkg)) }
        fun updateCfg(next: PerAppColorSchemeConfig) {
            cfg = next
            ZXSidePanelConfigStore.savePerAppColorSchemeConfig(prefs, activePkg, next)
        }
        val detailScroll = rememberScrollState()
        RegisterGamepadActions(
            columnScrollState = detailScroll,
            onBack = { selectedPkg = null; true }
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(detailScroll)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SidepanelSubTabHeader(
                title = appLabel,
                subtitle = "Per-App Color Scheme",
                onBackClick = { selectedPkg = null }
            )
            PerAppColorSchemeHeroIllustration(activeCount = if (cfg.isModified) 1 else 0)
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = scheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = if (cfg.visualFilter == "custom") "Visual Presets • Custom" else "Visual Presets",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("standard" to "Standard", "hdr" to "Vivid", "night" to "Night", "warm" to "Warm").forEach { (id, label) ->
                            RecPresetPill(
                                label = label,
                                selected = cfg.visualFilter == id,
                                onClick = { updateCfg(cfg.withPreset(id)) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Red", style = MaterialTheme.typography.labelLarge)
                        Text("${cfg.rgbRed}%", color = scheme.primary)
                    }
                    Slider(
                        value = cfg.rgbRed.toFloat(),
                        onValueChange = { v -> updateCfg(cfg.copy(rgbRed = v.roundToInt().coerceIn(50, 150)).syncedFilter()) },
                        valueRange = 50f..150f
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Green", style = MaterialTheme.typography.labelLarge)
                        Text("${cfg.rgbGreen}%", color = scheme.primary)
                    }
                    Slider(
                        value = cfg.rgbGreen.toFloat(),
                        onValueChange = { v -> updateCfg(cfg.copy(rgbGreen = v.roundToInt().coerceIn(50, 150)).syncedFilter()) },
                        valueRange = 50f..150f
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Blue", style = MaterialTheme.typography.labelLarge)
                        Text("${cfg.rgbBlue}%", color = scheme.primary)
                    }
                    Slider(
                        value = cfg.rgbBlue.toFloat(),
                        onValueChange = { v -> updateCfg(cfg.copy(rgbBlue = v.roundToInt().coerceIn(50, 150)).syncedFilter()) },
                        valueRange = 50f..150f
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Saturation", style = MaterialTheme.typography.labelLarge)
                        Text("${cfg.saturation}%", color = scheme.primary)
                    }
                    Slider(
                        value = cfg.saturation.toFloat(),
                        onValueChange = { v -> updateCfg(cfg.copy(saturation = v.roundToInt().coerceIn(0, 200)).syncedFilter()) },
                        valueRange = 0f..200f
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Contrast", style = MaterialTheme.typography.labelLarge)
                        Text("${cfg.contrast}%", color = scheme.primary)
                    }
                    Slider(
                        value = cfg.contrast.toFloat(),
                        onValueChange = { v -> updateCfg(cfg.copy(contrast = v.roundToInt().coerceIn(50, 150)).syncedFilter()) },
                        valueRange = 50f..150f
                    )
                }
            }
            if (cfg.isModified) {
                FilledTonalButton(
                    onClick = { updateCfg(cfg.withPreset("standard")) },
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Reset to Standard")
                }
            }
        }
        return
    }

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
            subtitle = if (items.isNotEmpty()) "${items.size} apps with active overrides" else "Only enabled overrides are shown",
            onBackClick = onBackClick
        )

        PerAppColorSchemeHeroIllustration(activeCount = items.size)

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
                    Text("No enabled per-app color schemes", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Configure Color Scheme inside any game's sidepanel and it will appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items.forEachIndexed { idx, entry ->
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = scheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { selectedPkg = entry.packageName }
                        .then(
                            if (idx == 0) {
                                Modifier
                                    .focusRequester(firstFocusRequester)
                                    .onGloballyPositioned { onFirstPositioned() }
                            } else Modifier
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Palette, contentDescription = null, tint = scheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.appLabel,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = entry.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    ZXSidePanelConfigStore.disablePerAppColorScheme(prefs, entry.packageName)
                                    items = ZXSidePanelConfigStore.loadEnabledPerAppColorSchemes(context, prefs)
                                }
                            ) {
                                Text("Reset")
                            }
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = scheme.onSurfaceVariant)
                        }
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
    var items by remember { mutableStateOf(ZXSidePanelConfigStore.loadEnabledPerAppCrosshairs(context, prefs)) }
    var selectedPkg by remember { mutableStateOf<String?>(null) }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (key == ZXSidePanelConfigStore.PREF_PERAPP_REV || (key != null && key.endsWith("_ch_enabled"))) {
                items = ZXSidePanelConfigStore.loadEnabledPerAppCrosshairs(context, sp)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val activePkg = selectedPkg
    if (activePkg != null) {
        val appLabel = remember(activePkg) { ZXSidePanelConfigStore.resolveAppLabel(context, activePkg) }
        var ch by remember(activePkg) { mutableStateOf(ZXSidePanelConfigStore.loadPerAppCrosshairConfig(prefs, activePkg)) }
        fun updateCh(transform: (SidePanelCrosshairState) -> SidePanelCrosshairState) {
            val next = transform(ch)
            ch = next
            ZXSidePanelConfigStore.savePerAppCrosshairConfig(prefs, activePkg, next)
        }
        val colorPresets = remember {
            listOf("#d0bcff", "#66ff66", "#ff5252", "#40c4ff", "#ffd740", "#ffffff")
        }
        val detailScroll = rememberScrollState()
        RegisterGamepadActions(
            columnScrollState = detailScroll,
            onBack = { selectedPkg = null; true }
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(detailScroll)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SidepanelSubTabHeader(
                title = appLabel,
                subtitle = "Per-App Crosshair",
                onBackClick = { selectedPkg = null }
            )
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
            SettingsSwitchCard(
                icon = Icons.Rounded.MyLocation,
                title = "Enable Crosshair",
                summary = "Show reticle overlay in $appLabel",
                checked = ch.enabled,
                onCheckedChange = { v -> updateCh { it.copy(enabled = v) } }
            )
            SettingsSwitchCard(
                icon = Icons.Rounded.Tune,
                title = "Outline",
                summary = "Dark border around reticle",
                checked = ch.outline,
                onCheckedChange = { v -> updateCh { it.copy(outline = v) } }
            )
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = scheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Style & Color", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("cross" to "Cross", "dot" to "Dot", "circle" to "Circle", "angle" to "Angle").forEach { (style, label) ->
                            RecPresetPill(
                                label = label,
                                selected = ch.style == style,
                                onClick = {
                                    updateCh {
                                        it.copy(
                                            style = style,
                                            showCross = style == "cross",
                                            showDot = style == "dot" || style == "cross",
                                            showCircle = style == "circle",
                                            showAngle = style == "angle"
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        colorPresets.forEach { hex ->
                            val selected = ch.colorHex.equals(hex, ignoreCase = true)
                            val swatch = Color(android.graphics.Color.parseColor(hex))
                            Surface(
                                shape = CircleShape,
                                color = swatch,
                                border = BorderStroke(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) scheme.primary else scheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable { updateCh { it.copy(colorHex = hex) } }
                            ) {}
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Size", style = MaterialTheme.typography.labelLarge)
                        Text("${ch.size.roundToInt()}dp", color = scheme.primary)
                    }
                    Slider(
                        value = ch.size,
                        onValueChange = { v -> updateCh { it.copy(size = v.coerceIn(8f, 56f)) } },
                        valueRange = 8f..56f
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Thickness", style = MaterialTheme.typography.labelLarge)
                        Text("${ch.thickness.roundToInt()}dp", color = scheme.primary)
                    }
                    Slider(
                        value = ch.thickness,
                        onValueChange = { v -> updateCh { it.copy(thickness = v.coerceIn(1f, 8f)) } },
                        valueRange = 1f..8f
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Center Gap", style = MaterialTheme.typography.labelLarge)
                        Text("${ch.gap.roundToInt()}dp", color = scheme.primary)
                    }
                    Slider(
                        value = ch.gap,
                        onValueChange = { v -> updateCh { it.copy(gap = v.coerceIn(0f, 28f)) } },
                        valueRange = 0f..28f
                    )
                }
            }
        }
        return
    }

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
            title = "Per-App Crosshair",
            subtitle = if (items.isNotEmpty()) "${items.size} apps with active crosshair" else "Only enabled crosshairs are shown",
            onBackClick = onBackClick
        )

        PerAppCrosshairHeroIllustration(activeCount = items.size)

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
                    Text("No enabled per-app crosshairs", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Enable Crosshair inside any game's sidepanel and it will appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items.forEachIndexed { idx, entry ->
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = scheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { selectedPkg = entry.packageName }
                        .then(
                            if (idx == 0) {
                                Modifier
                                    .focusRequester(firstFocusRequester)
                                    .onGloballyPositioned { onFirstPositioned() }
                            } else Modifier
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = scheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.appLabel,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = entry.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    ZXSidePanelConfigStore.disablePerAppCrosshair(prefs, entry.packageName)
                                    items = ZXSidePanelConfigStore.loadEnabledPerAppCrosshairs(context, prefs)
                                }
                            ) {
                                Text("Disable")
                            }
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = scheme.onSurfaceVariant)
                        }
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
            subtitle = if (macros.isNotEmpty()) "${macros.size} saved macros" else "Rename, resize, share & import configs",
            onBackClick = onBackClick
        )

        TouchMacrosHeroIllustration(macroCount = macros.size)

        FilledTonalButton(
            onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(firstFocusRequester)
                .onGloballyPositioned { onFirstPositioned() }
        ) {
            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Import Touch Macro Config")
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
                    Text("No touch macros saved", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Record a touch macro from the game sidepanel or import a shared JSON file.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
        } else {
            macros.forEach { item ->
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = scheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                    color = scheme.primaryContainer,
                                    contentColor = scheme.onPrimaryContainer,
                                    modifier = Modifier.size(38.dp)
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
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sec = item.durationMs / 1000.0
                                    val mode = if (item.loopMode) "Loop" else "Once"
                                    Text(
                                        text = String.format(Locale.US, "%.1fs • %.2gx • %s", sec, item.speed, mode),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant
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
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = scheme.error)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Overlay Size",
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.onSurfaceVariant
                            )
                            Text(
                                text = "${item.sizeDp}dp",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = scheme.primary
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
