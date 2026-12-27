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

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.unit.sp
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
    val layoutStyle = normalizeLiveMonitorLayoutStyle(cfg.layoutStyle)

    var isDragging by remember { mutableStateOf(false) }
    val dragScale by animateFloatAsState(
        targetValue = if (isDragging) 1.03f else 1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
        label = "FloatingHudDragScale"
    )

    val tempColor by animateColorAsState(
        targetValue = when {
            state.tempCelsius >= 48 -> scheme.error
            state.tempCelsius >= 42 -> scheme.tertiary
            else -> scheme.primary
        },
        animationSpec = tween(240),
        label = "FloatingHudTempColor"
    )
    val pingColor by animateColorAsState(
        targetValue = when {
            state.pingMs >= 100 -> scheme.error
            state.pingMs >= 65 -> scheme.tertiary
            else -> scheme.onSurface
        },
        animationSpec = tween(240),
        label = "FloatingHudPingColor"
    )
    val batColor by animateColorAsState(
        targetValue = when {
            state.batteryLevel <= 15 -> scheme.error
            state.isBatteryCharging -> scheme.primary
            else -> scheme.onSurface
        },
        animationSpec = tween(240),
        label = "FloatingHudBatColor"
    )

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
    val (profChipBg, profChipFg) = when (state.currentProfileCode) {
        "1" -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        "3" -> scheme.secondaryContainer to scheme.onSecondaryContainer
        else -> scheme.secondaryContainer to scheme.onSecondaryContainer
    }

    val currentDensity = LocalDensity.current
    val scaledDensity = remember(currentDensity, scaleFactor) {
        Density(
            density = currentDensity.density * scaleFactor,
            fontScale = currentDensity.fontScale
        )
    }

    val dragMod = if (onDragDelta != null) {
        Modifier.pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { isDragging = true },
                onDragEnd = { isDragging = false },
                onDragCancel = { isDragging = false }
            ) { change, dragAmount ->
                change.consume()
                onDragDelta(dragAmount.x, dragAmount.y)
            }
        }
    } else {
        Modifier
    }

    val visualMod = Modifier.graphicsLayer {
        scaleX = dragScale
        scaleY = dragScale
        if (applyAlpha) alpha = alphaVal
    }

    val baseModifier = modifier
        .then(dragMod)
        .then(visualMod)
        .animateContentSize(animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f))

    val tnumSmall = MaterialTheme.typography.labelSmall.copy(
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum"
    )
    val tnumMedium = MaterialTheme.typography.labelMedium.copy(
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum"
    )
    val mutedLabel = MaterialTheme.typography.labelSmall.copy(
        fontWeight = FontWeight.Medium
    )

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        AnimatedContent(
            targetState = layoutStyle,
            transitionSpec = {
                (fadeIn(tween(180)) + scaleIn(initialScale = 0.95f, animationSpec = tween(180))) togetherWith
                    (fadeOut(tween(140)) + scaleOut(targetScale = 0.95f, animationSpec = tween(140)))
            },
            label = "FloatingHudLayoutTransition"
        ) { style ->
            when (style) {
                "stacked" -> {
                    val tempLabel = when (cfg.tempSource) {
                        "battery" -> "TEMP"
                        "cpu" -> "CPU°"
                        "gpu" -> "GPU°"
                        "skin" -> "SKIN"
                        else -> "TEMP"
                    }
                    val hasHeroRow = cfg.showFps || cfg.showProfile || cfg.showTemp
                    val gridMetrics = buildList<Triple<String, String, Color>> {
                        if (cfg.showCpu) add(Triple("CPU", "${state.cpuLoad}%", scheme.primary))
                        if (cfg.showGpu) add(Triple("GPU", "${state.gpuLoad}%", scheme.tertiary))
                        if (cfg.showPing) add(Triple("PING", "${state.pingMs}ms", pingColor))
                        if (cfg.showBattery) add(Triple("BAT", "${state.batteryLevel}%", batColor))
                        if (cfg.showTemp && !cfg.showFps && !cfg.showProfile) {
                            add(Triple(tempLabel, "${state.tempCelsius}°C", tempColor))
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = scheme.surfaceContainerHigh,
                        shadowElevation = 0.dp,
                        tonalElevation = 0.dp,
                        modifier = baseModifier
                    ) {
                        Column(
                            modifier = Modifier
                                .width(IntrinsicSize.Max)
                                .padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (hasHeroRow) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Min),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (cfg.showFps) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = scheme.primaryContainer,
                                            modifier = Modifier.fillMaxHeight()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.Bottom,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Text(
                                                    text = fpsText,
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontWeight = FontWeight.ExtraBold,
                                                        fontFeatureSettings = "tnum"
                                                    ),
                                                    color = scheme.onPrimaryContainer,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                                Text(
                                                    text = "FPS",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 9.sp
                                                    ),
                                                    color = scheme.onPrimaryContainer.copy(alpha = 0.8f),
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.padding(bottom = 2.dp)
                                                )
                                            }
                                        }
                                    }

                                    if (cfg.showProfile || (cfg.showTemp && (cfg.showFps || cfg.showProfile))) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = scheme.surfaceContainerHighest,
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                                            ) {
                                                if (cfg.showProfile) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = ZXSidePanelIcons.get(profIcon),
                                                            contentDescription = null,
                                                            tint = scheme.tertiary,
                                                            modifier = Modifier.size(11.dp)
                                                        )
                                                        Text(
                                                            text = state.currentProfileDisplayName,
                                                            style = MaterialTheme.typography.labelSmall.copy(
                                                                fontWeight = FontWeight.Bold
                                                            ),
                                                            color = scheme.onSurface,
                                                            maxLines = 1,
                                                            softWrap = false
                                                        )
                                                    }
                                                }
                                                if (cfg.showTemp) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = ZXSidePanelIcons.get("thermostat"),
                                                            contentDescription = null,
                                                            tint = tempColor,
                                                            modifier = Modifier.size(11.dp)
                                                        )
                                                        Text(
                                                            text = "${state.tempCelsius}°C",
                                                            style = tnumSmall,
                                                            color = tempColor,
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

                            if (gridMetrics.isNotEmpty()) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    gridMetrics.chunked(2).forEach { rowMetrics ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            rowMetrics.forEach { (label, value, accent) ->
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = scheme.surfaceContainerHighest,
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .widthIn(min = 76.dp)
                                                            .padding(horizontal = 7.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                            modifier = Modifier.padding(end = 6.dp)
                                                        ) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(5.dp)
                                                                    .clip(CircleShape)
                                                                    .background(accent)
                                                            )
                                                            Text(
                                                                text = label,
                                                                style = mutedLabel,
                                                                color = scheme.onSurfaceVariant,
                                                                maxLines = 1,
                                                                softWrap = false
                                                            )
                                                        }
                                                        Text(
                                                            text = value,
                                                            style = tnumMedium,
                                                            color = scheme.onSurface,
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
                    }
                }

                "default" -> {
                    val tempPrefix = when (cfg.tempSource) {
                        "battery" -> "TEMP"
                        "cpu" -> "CPU°"
                        "gpu" -> "GPU°"
                        "skin" -> "SKIN"
                        else -> "TEMP"
                    }
                    val middleSegments = buildList<Triple<String, String, Color>> {
                        if (cfg.showCpu) add(Triple("CPU", "${state.cpuLoad}%", scheme.onSurface))
                        if (cfg.showGpu) add(Triple("GPU", "${state.gpuLoad}%", scheme.tertiary))
                        if (cfg.showTemp) add(Triple(tempPrefix, "${state.tempCelsius}°C", tempColor))
                        if (cfg.showPing) add(Triple("PING", "${state.pingMs}ms", pingColor))
                        if (cfg.showBattery) add(Triple("BAT", "${state.batteryLevel}%", batColor))
                    }

                    Surface(
                        shape = CircleShape,
                        color = scheme.surfaceContainerHigh,
                        shadowElevation = 0.dp,
                        tonalElevation = 0.dp,
                        modifier = baseModifier
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (cfg.showFps) {
                                Surface(
                                    shape = CircleShape,
                                    color = scheme.primaryContainer
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = fpsText,
                                            style = tnumSmall,
                                            color = scheme.onPrimaryContainer,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                        Text(
                                            text = "FPS",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 9.sp
                                            ),
                                            color = scheme.onPrimaryContainer.copy(alpha = 0.8f),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }

                            if (middleSegments.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.padding(
                                        start = if (cfg.showFps) 0.dp else 4.dp,
                                        end = if (cfg.showProfile) 0.dp else 4.dp
                                    ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    middleSegments.forEachIndexed { idx, (label, value, color) ->
                                        if (idx > 0) {
                                            Text(
                                                text = "•",
                                                style = mutedLabel,
                                                color = scheme.onSurfaceVariant.copy(alpha = 0.4f),
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                style = mutedLabel,
                                                color = scheme.onSurfaceVariant,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                            Text(
                                                text = value,
                                                style = tnumSmall,
                                                color = color,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }

                            if (cfg.showProfile) {
                                Surface(
                                    shape = CircleShape,
                                    color = profChipBg
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = ZXSidePanelIcons.get(profIcon),
                                            contentDescription = null,
                                            tint = profChipFg,
                                            modifier = Modifier.size(10.dp)
                                        )
                                        Text(
                                            text = profShort,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = profChipFg,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                else -> { // "minimal" - ultra-compact glance bar with crisp monogram badges
                    Surface(
                        shape = CircleShape,
                        color = scheme.surfaceContainerHigh,
                        shadowElevation = 0.dp,
                        tonalElevation = 0.dp,
                        modifier = baseModifier
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            if (cfg.showFps) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = fpsText,
                                        style = tnumSmall,
                                        color = scheme.primary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Text(
                                        text = "FPS",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 9.sp
                                        ),
                                        color = scheme.primary.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            if (cfg.showCpu) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(15.dp)
                                            .clip(CircleShape)
                                            .background(scheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "C",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 9.sp,
                                                lineHeight = 9.sp
                                            ),
                                            color = scheme.onPrimaryContainer,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    Text(
                                        text = "${state.cpuLoad}%",
                                        style = tnumSmall,
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            if (cfg.showGpu) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(15.dp)
                                            .clip(CircleShape)
                                            .background(scheme.tertiaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "G",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 9.sp,
                                                lineHeight = 9.sp
                                            ),
                                            color = scheme.onTertiaryContainer,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    Text(
                                        text = "${state.gpuLoad}%",
                                        style = tnumSmall,
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            if (cfg.showTemp) {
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
                                        style = tnumSmall,
                                        color = tempColor,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            if (cfg.showPing) {
                                val netIcon = if (state.isCellularNetwork) "signal_cellular" else "wifi"
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get(netIcon),
                                        contentDescription = null,
                                        tint = if (state.pingMs >= 100) scheme.error else scheme.primary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "${state.pingMs}ms",
                                        style = tnumSmall,
                                        color = pingColor,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            if (cfg.showBattery) {
                                val batIcon = if (state.isBatteryCharging) "battery_charging" else "battery_std"
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get(batIcon),
                                        contentDescription = null,
                                        tint = batColor,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "${state.batteryLevel}%",
                                        style = tnumSmall,
                                        color = batColor,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            if (cfg.showProfile) {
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
}
