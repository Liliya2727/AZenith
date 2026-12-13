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

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import zx.azenith.ui.sidepanel.M3ExpressiveLinearSlider
import zx.azenith.ui.sidepanel.M3ExpressiveSwitch
import zx.azenith.ui.sidepanel.M3ToggleTile
import zx.azenith.ui.sidepanel.M3WidgetCard
import zx.azenith.ui.sidepanel.ZXSidePanelIcons
import zx.azenith.ui.sidepanel.ZXSidePanelStateHolder
import kotlin.math.roundToInt

@Composable
fun LiveMonitorWidget(
    state: ZXSidePanelStateHolder,
    span: Int = 3,
    overrideTier: Int? = null
) {
    val scheme = MaterialTheme.colorScheme
    if (span == 1) {
        M3WidgetCard(
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { state.toggleFloatingHud() },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = ZXSidePanelIcons.get("monitoring"),
                    contentDescription = null,
                    tint = if (state.liveMonitor.enabled) scheme.primary else scheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (state.liveMonitor.enabled) "ON" else "OFF",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (state.liveMonitor.enabled) scheme.primary else scheme.onSurfaceVariant
                )
                Text(
                    text = "Monitor",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }
        return
    }

    val styles = remember {
        listOf(
            "line" to "One line",
            "stacked" to "Stacked",
            "minimal" to "Compact"
        )
    }

    M3WidgetCard(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { state.openSubscreen("liveMonitor") }
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = scheme.tertiaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("monitoring"),
                            contentDescription = null,
                            tint = scheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Text(
                    text = "Live Monitor",
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                M3ExpressiveSwitch(
                    checked = state.liveMonitor.enabled,
                    onCheckedChange = { state.toggleFloatingHud() }
                )

                Surface(
                    shape = CircleShape,
                    color = scheme.surfaceContainerHigh,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable { state.openSubscreen("liveMonitor") }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("chevron_right"),
                            contentDescription = "Open live monitor settings",
                            tint = scheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            styles.forEach { (id, label) ->
                val isSelected = state.liveMonitor.layoutStyle == id
                val scale by animateFloatAsState(
                    targetValue = if (isSelected) 1.05f else 1f,
                    animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
                    label = "LiveMonitorStyleScale"
                )
                val containerColor by animateColorAsState(
                    targetValue = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHigh,
                    animationSpec = tween(durationMillis = 250),
                    label = "LiveMonitorStyleContainer"
                )
                val contentColor by animateColorAsState(
                    targetValue = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                    animationSpec = tween(durationMillis = 250),
                    label = "LiveMonitorStyleContent"
                )
                val shape = RoundedCornerShape(16.dp)

                Surface(
                    shape = shape,
                    color = containerColor,
                    contentColor = contentColor,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .clip(shape)
                        .clickable { state.setLiveMonitorLayoutStyle(id) }
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = contentColor,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun LiveMonitorSubscreen(
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
    val lm = state.liveMonitor
    val styles = remember {
        listOf(
            "line" to "One line bar",
            "stacked" to "Stacked box",
            "minimal" to "Compact pill"
        )
    }
    val metricItems = remember {
        listOf(
            "fps" to "Frame rate (FPS)",
            "cpu" to "CPU load",
            "gpu" to "GPU load",
            "temp" to "Temperature",
            "ping" to "Network ping",
            "battery" to "Battery level",
            "profile" to "Active profile"
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Live Monitor Preview & Main Toggle
        M3WidgetCard(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Floating overlay monitor",
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface
                    )
                    Text(
                        text = "Drag anywhere on screen while in game",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }

                M3ExpressiveSwitch(
                    checked = lm.enabled,
                    onCheckedChange = { state.toggleFloatingHud() }
                )
            }

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = scheme.surfaceContainerHighest,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 20.dp, horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    FloatingMonitorPill(state = state, applyAlpha = true)
                }
            }
        }

        // 2. Layout Style Selection
        M3WidgetCard(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Monitor layout",
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                styles.forEach { (styleId, label) ->
                    val isActive = lm.layoutStyle == styleId
                    M3ToggleTile(
                        active = isActive,
                        onClick = { state.setLiveMonitorLayoutStyle(styleId) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge
                            )
                            if (isActive) {
                                Icon(
                                    imageVector = ZXSidePanelIcons.get("check_circle"),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Telemetry Metrics to Display
        M3WidgetCard(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Telemetry to show",
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                metricItems.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { (metricKey, label) ->
                            val isActive = when (metricKey) {
                                "fps" -> lm.showFps
                                "cpu" -> lm.showCpu
                                "gpu" -> lm.showGpu
                                "temp" -> lm.showTemp
                                "ping" -> lm.showPing
                                "battery" -> lm.showBattery
                                "profile" -> lm.showProfile
                                else -> false
                            }

                            M3ToggleTile(
                                active = isActive,
                                onClick = { state.toggleLiveMonitorMetric(metricKey) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get(
                                            if (isActive) "check_circle" else "add_circle"
                                        ),
                                        contentDescription = null,
                                        modifier = Modifier
                                            .padding(start = 4.dp)
                                            .size(16.dp)
                                    )
                                }
                            }
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // 4. Opacity Slider
        M3WidgetCard(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Overlay opacity",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant
                )
                Text(
                    text = "${lm.opacity}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.primary
                )
            }
            var sliderDirty by remember { mutableStateOf(false) }
            LaunchedEffect(lm.opacity, lm.scalePercent, sliderDirty) {
                if (!sliderDirty) return@LaunchedEffect
                delay(250L)
                state.persistLiveMonitorPreferences()
                sliderDirty = false
            }
            M3ExpressiveLinearSlider(
                value = lm.opacity.toFloat(),
                min = 40f,
                max = 100f,
                step = 1f,
                onValueChange = {
                    sliderDirty = true
                    state.updateLiveMonitorOpacity(it.roundToInt(), persist = false)
                }
            )
        }

        // 5. Size Scale Slider
        M3WidgetCard(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Monitor size",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant
                )
                Text(
                    text = "${lm.scalePercent}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.primary
                )
            }
            var scaleDirty by remember { mutableStateOf(false) }
            LaunchedEffect(lm.scalePercent, scaleDirty) {
                if (!scaleDirty) return@LaunchedEffect
                delay(250L)
                state.persistLiveMonitorPreferences()
                scaleDirty = false
            }
            M3ExpressiveLinearSlider(
                value = lm.scalePercent.toFloat(),
                min = 75f,
                max = 140f,
                step = 1f,
                onValueChange = {
                    scaleDirty = true
                    state.updateLiveMonitorScale(it.roundToInt(), persist = false)
                }
            )
        }

        // 6. Temperature Sensor Selection
        val tempSources = remember {
            listOf(
                "soc" to "SOC / System",
                "battery" to "Battery",
                "cpu" to "CPU",
                "gpu" to "GPU",
                "skin" to "Skin / Screen"
            )
        }
        M3WidgetCard(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Temperature sensor",
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tempSources.forEach { (sourceId, label) ->
                    val isActive = lm.tempSource == sourceId
                    M3ToggleTile(
                        active = isActive,
                        onClick = { state.updateLiveMonitorTempSource(sourceId) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge
                            )
                            if (isActive) {
                                Icon(
                                    imageVector = ZXSidePanelIcons.get("check_circle"),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
