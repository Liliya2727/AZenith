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

package zx.azenith.ui.livemonitor

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import zx.azenith.ui.sidepanel.ZXSidePanelIcons
import zx.azenith.ui.sidepanel.ZXSidePanelStateHolder
import zx.azenith.ui.sidepanel.heldFpsText

@Composable
fun FloatingMonitorPill(
    state: ZXSidePanelStateHolder,
    modifier: Modifier = Modifier,
    applyAlpha: Boolean = false,
    onDragDelta: ((Float, Float) -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val cfg = state.liveMonitor
    val alphaVal = (cfg.opacity / 100f).coerceIn(0.4f, 1f)
    val scaleFactor = (cfg.scalePercent / 100f).coerceIn(0.75f, 1.4f)

    val fpsText = heldFpsText(state)

    val currentDensity = LocalDensity.current
    val scaledDensity = remember(currentDensity, scaleFactor) {
        Density(
            density = currentDensity.density * scaleFactor,
            fontScale = currentDensity.fontScale
        )
    }

    val dragMod = if (onDragDelta != null) {
        Modifier.pointerInput(Unit) {
            detectDragGestures { change, dragAmount ->
                change.consume()
                onDragDelta(dragAmount.x, dragAmount.y)
            }
        }
    } else {
        Modifier
    }

    val alphaMod = if (applyAlpha) {
        Modifier.graphicsLayer { alpha = alphaVal }
    } else {
        Modifier
    }

    val baseModifier = modifier
        .then(dragMod)
        .then(alphaMod)

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        when (normalizeLiveMonitorLayoutStyle(cfg.layoutStyle)) {
            "stacked" -> {
                val metrics = buildList<Triple<String, String, Color>> {
                    if (cfg.showFps) add(Triple("FPS", fpsText, scheme.primary))
                    if (cfg.showCpu) add(Triple("CPU", "${state.cpuLoad}%", scheme.primary))
                    if (cfg.showGpu) add(Triple("GPU", "${state.gpuLoad}%", scheme.tertiary))
                    val tempLabel = when (cfg.tempSource) {
                        "battery" -> if (cfg.showBattery) "BAT°" else "BAT"
                        "cpu" -> if (cfg.showCpu) "CPU°" else "CPU"
                        "gpu" -> if (cfg.showGpu) "GPU°" else "GPU"
                        "skin" -> "SKIN"
                        else -> "TEMP"
                    }
                    if (cfg.showTemp) add(Triple(tempLabel, "${state.tempCelsius}°C", scheme.secondary))
                    if (cfg.showPing) add(Triple("PING", "${state.pingMs}ms", scheme.primary))
                    if (cfg.showBattery) add(Triple("BAT", "${state.batteryLevel}%", scheme.onSurface))
                    if (cfg.showProfile) add(Triple("MODE", state.currentProfileDisplayName, scheme.tertiary))
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = scheme.surfaceContainerHigh,
                    shadowElevation = 0.dp,
                    tonalElevation = 0.dp,
                    modifier = baseModifier
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        metrics.chunked(2).forEach { rowMetrics ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                rowMetrics.forEach { (label, value, accentColor) ->
                                    val cellMod = Modifier
                                        .widthIn(min = 68.dp)
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                    Row(
                                        modifier = cellMod,
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = scheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(end = 4.dp)
                                        )
                                        Text(
                                            text = value,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = accentColor,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            "default" -> {
                val segments = buildList<Pair<String, Color>> {
                    if (cfg.showFps) add("$fpsText FPS" to scheme.primary)
                    if (cfg.showCpu) add("CPU ${state.cpuLoad}%" to scheme.onSurface)
                    if (cfg.showGpu) add("GPU ${state.gpuLoad}%" to scheme.tertiary)
                    val tempLabel = when (cfg.tempSource) {
                        "battery" -> "Bat "
                        "cpu" -> "CPU "
                        "gpu" -> "GPU "
                        "skin" -> "Skin "
                        else -> ""
                    }
                    if (cfg.showTemp) add("$tempLabel${state.tempCelsius}°C" to scheme.secondary)
                    if (cfg.showPing) add("${state.pingMs}ms" to scheme.onSurface)
                    if (cfg.showBattery) add("BAT ${state.batteryLevel}%" to scheme.onSurfaceVariant)
                    if (cfg.showProfile) {
                        val modeShort = when (state.currentProfileCode) {
                            "1" -> if (state.isLiteMode) "Lite" else "Perf"
                            "2" -> "Bal"
                            "3" -> "Eco"
                            else -> state.currentProfileDisplayName
                        }
                        add(modeShort to scheme.primary)
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = scheme.surfaceContainerHigh,
                    shadowElevation = 0.dp,
                    tonalElevation = 0.dp,
                    modifier = baseModifier
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        segments.forEachIndexed { idx, (text, color) ->
                            if (idx > 0) {
                                Text(
                                    text = "•",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            Text(
                                text = text,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = color,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
            else -> { // "minimal" - compact icons without bullet separators
                Surface(
                    shape = CircleShape,
                    color = scheme.surfaceContainerHigh,
                    shadowElevation = 0.dp,
                    tonalElevation = 0.dp,
                    modifier = baseModifier
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (cfg.showFps) {
                            Text(
                                text = "$fpsText FPS",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = scheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        if (cfg.showCpu) {
                            val animatedCpu by animateFloatAsState(
                                targetValue = (state.cpuLoad / 100f).coerceIn(0f, 1f),
                                animationSpec = tween(durationMillis = 120),
                                label = "HudCpuBar"
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "C",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Box(
                                    modifier = Modifier
                                        .width(14.dp)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(scheme.surfaceContainerHighest)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(animatedCpu)
                                            .clip(CircleShape)
                                            .background(scheme.primary)
                                    )
                                }
                                Text(
                                    text = "${state.cpuLoad}%",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        if (cfg.showGpu) {
                            val animatedGpu by animateFloatAsState(
                                targetValue = (state.gpuLoad / 100f).coerceIn(0f, 1f),
                                animationSpec = tween(durationMillis = 120),
                                label = "HudGpuBar"
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "G",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Box(
                                    modifier = Modifier
                                        .width(14.dp)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(scheme.surfaceContainerHighest)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(animatedGpu)
                                            .clip(CircleShape)
                                            .background(scheme.tertiary)
                                    )
                                }
                                Text(
                                    text = "${state.gpuLoad}%",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        if (cfg.showTemp) {
                            val tempColor = when {
                                state.tempCelsius >= 52 -> scheme.error
                                state.tempCelsius >= 44 -> scheme.secondary
                                else -> scheme.primary
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = ZXSidePanelIcons.get("thermostat"),
                                    contentDescription = null,
                                    tint = tempColor,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "${state.tempCelsius}°",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = tempColor,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        if (cfg.showPing) {
                            val pingColor = if (state.pingMs > 120) scheme.error else scheme.onSurface
                            val netIcon = if (state.isCellularNetwork) "signal_cellular" else "wifi"
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = ZXSidePanelIcons.get(netIcon),
                                    contentDescription = null,
                                    tint = if (state.pingMs > 120) scheme.error else scheme.primary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "${state.pingMs}ms",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = pingColor,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        if (cfg.showBattery) {
                            val batColor = if (state.batteryLevel <= 20) scheme.error else scheme.onSurfaceVariant
                            val batIcon = if (state.isBatteryCharging) "battery_charging" else "battery_std"
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = ZXSidePanelIcons.get(batIcon),
                                    contentDescription = null,
                                    tint = if (state.isBatteryCharging) scheme.primary else batColor,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "${state.batteryLevel}%",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = batColor,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        if (cfg.showProfile) {
                            val profIcon = when (state.currentProfileCode) {
                                "1" -> "rocket_launch"
                                "2" -> "balance"
                                "3" -> "eco"
                                else -> "rocket_launch"
                            }
                            val profShort = when (state.currentProfileCode) {
                                "1" -> if (state.isLiteMode) "Lite" else "Perf"
                                "2" -> "Bal"
                                "3" -> "Eco"
                                else -> state.currentProfileDisplayName
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = ZXSidePanelIcons.get(profIcon),
                                    contentDescription = null,
                                    tint = scheme.tertiary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = profShort,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.tertiary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
