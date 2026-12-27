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

import androidx.compose.ui.res.stringResource
import zx.azenith.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import zx.azenith.ui.sidepanel.M3ExpressiveSwitch
import zx.azenith.ui.sidepanel.M3ToggleTile
import zx.azenith.ui.sidepanel.M3WidgetCard
import zx.azenith.ui.sidepanel.SidePanelExpressiveShapes
import zx.azenith.ui.sidepanel.SidePanelFilledSlider
import zx.azenith.ui.sidepanel.SidePanelMorphBadge
import zx.azenith.ui.sidepanel.ZXSidePanelIcons
import zx.azenith.ui.sidepanel.ZXSidePanelStateHolder
import kotlin.math.roundToInt

@Composable
fun LiveMonitorWidget(
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
    val styles = remember {
        listOf(
            "default" to R.string.livemonitor_layout_default,
            "minimal" to R.string.livemonitor_layout_minimal,
            "stacked" to R.string.livemonitor_layout_stacked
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
                SidePanelMorphBadge(
                    active = state.liveMonitor.enabled,
                    inactiveShape = SidePanelExpressiveShapes.Circle,
                    activeShape = SidePanelExpressiveShapes.Cookie9,
                    containerColor = if (state.liveMonitor.enabled) scheme.tertiaryContainer else scheme.surfaceContainerHighest,
                    size = 38.dp
                ) {
                    Icon(
                        imageVector = ZXSidePanelIcons.get("monitoring"),
                        contentDescription = null,
                        tint = if (state.liveMonitor.enabled) scheme.onTertiaryContainer else scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.livemonitor_title),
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
                    color = scheme.surfaceContainerHighest,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable { state.openSubscreen("liveMonitor") }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("chevron_right"),
                            contentDescription = stringResource(R.string.cd_open_live_monitor_settings),
                            tint = scheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (state.liveMonitor.enabled) 1f else 0.45f),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val layoutEnabled = state.liveMonitor.enabled
            styles.forEach { (id, labelRes) ->
                val isSelected = state.liveMonitor.layoutStyle == id
                val scale by animateFloatAsState(
                    targetValue = if (isSelected) 1.05f else 1f,
                    animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
                    label = "LiveMonitorStyleScale"
                )
                val containerColor by animateColorAsState(
                    targetValue = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHighest,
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
                        .clickable(enabled = layoutEnabled) { state.setLiveMonitorLayoutStyle(id) }
                ) {
                    Text(
                        text = stringResource(labelRes),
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
            "default" to R.string.livemonitor_layout_default,
            "minimal" to R.string.livemonitor_layout_minimal,
            "stacked" to R.string.livemonitor_layout_stacked
        )
    }
    val metricItems = remember {
        listOf(
            "cpu" to R.string.livemonitor_cpu_load_title,
            "gpu" to R.string.livemonitor_gpu_load_title,
            "ping" to R.string.livemonitor_metric_ping,
            "battery" to R.string.livemonitor_battery_title,
            "profile" to R.string.gamespace_profile
        )
    }

    val controlsAlpha by animateFloatAsState(
        targetValue = if (lm.enabled) 1f else 0.45f,
        animationSpec = tween(220),
        label = "LiveMonitorControlsAlpha"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Live Monitor Preview & Main Toggle
        M3WidgetCard(
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SidePanelMorphBadge(
                        active = lm.enabled,
                        inactiveShape = SidePanelExpressiveShapes.Circle,
                        activeShape = SidePanelExpressiveShapes.Cookie9,
                        containerColor = if (lm.enabled) scheme.tertiaryContainer else scheme.surfaceContainerHighest,
                        size = 38.dp
                    ) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("monitoring"),
                            contentDescription = null,
                            tint = if (lm.enabled) scheme.onTertiaryContainer else scheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.livemonitor_floating_overlay_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.livemonitor_floating_overlay_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                M3ExpressiveSwitch(
                    checked = lm.enabled,
                    onCheckedChange = { state.toggleFloatingHud() }
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = scheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp)
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    val dotColor = scheme.onSurface.copy(alpha = 0.16f)
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val stepPx = 14.dp.toPx()
                        val dotR = 1.dp.toPx()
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
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 22.dp, horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        FloatingMonitorPill(state = state, applyAlpha = true)
                    }
                }
            }
        }

        // 2. Layout Style Selection
        M3WidgetCard(
            modifier = Modifier.graphicsLayer { alpha = controlsAlpha },
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.livemonitor_monitor_layout),
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                styles.forEach { (styleId, labelRes) ->
                    val isActive = lm.layoutStyle == styleId
                    M3ToggleTile(
                        active = isActive,
                        onClick = { state.setLiveMonitorLayoutStyle(styleId) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = lm.enabled
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelLarge
                            )
                            AnimatedVisibility(
                                visible = isActive,
                                enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.7f, animationSpec = tween(160)),
                                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.7f, animationSpec = tween(120)),
                                label = "LiveMonitorLayoutCheck"
                            ) {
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
            modifier = Modifier.graphicsLayer { alpha = controlsAlpha },
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.livemonitor_telemetry_to_show),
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
                        rowItems.forEach { (metricKey, labelRes) ->
                            val isActive = when (metricKey) {
                                "cpu" -> lm.showCpu
                                "gpu" -> lm.showGpu
                                "ping" -> lm.showPing
                                "battery" -> lm.showBattery
                                "profile" -> lm.showProfile
                                else -> false
                            }

                            M3ToggleTile(
                                active = isActive,
                                onClick = { state.toggleLiveMonitorMetric(metricKey) },
                                modifier = Modifier.weight(1f),
                                enabled = lm.enabled
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = stringResource(labelRes),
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

        // 4. Appearance Sliders (Opacity & Size Scale)
        M3WidgetCard(
            modifier = Modifier.graphicsLayer { alpha = controlsAlpha },
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.livemonitor_appearance_title),
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant
            )
            var sliderDirty by remember { mutableStateOf(false) }
            LaunchedEffect(lm.opacity, lm.scalePercent, sliderDirty) {
                if (!sliderDirty) return@LaunchedEffect
                delay(250L)
                state.persistLiveMonitorPreferences()
                sliderDirty = false
            }
            SidePanelFilledSlider(
                label = stringResource(R.string.livemonitor_overlay_opacity),
                valueText = "${lm.opacity}%",
                value = lm.opacity.toFloat(),
                min = 40f,
                max = 100f,
                step = 1f,
                onValueChange = {
                    sliderDirty = true
                    state.updateLiveMonitorOpacity(it.roundToInt(), persist = false)
                },
                enabled = lm.enabled
            )
            SidePanelFilledSlider(
                label = stringResource(R.string.livemonitor_monitor_size),
                valueText = "${lm.scalePercent}%",
                value = lm.scalePercent.toFloat(),
                min = 75f,
                max = 140f,
                step = 1f,
                onValueChange = {
                    sliderDirty = true
                    state.updateLiveMonitorScale(it.roundToInt(), persist = false)
                },
                enabled = lm.enabled
            )
        }

        // 6. Temperature Sensor Selection
        val tempSources = remember {
            listOf(
                "off" to R.string.common_off,
                "battery" to R.string.livemonitor_temp_battery,
                "soc" to R.string.livemonitor_temp_soc,
                "cpu" to R.string.livemonitor_temp_cpu,
                "gpu" to R.string.livemonitor_temp_gpu,
                "skin" to R.string.livemonitor_temp_skin
            )
        }
        M3WidgetCard(
            modifier = Modifier.alpha(if (lm.enabled) 1f else 0.45f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.livemonitor_temp_sensor),
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tempSources.forEach { (sourceId, labelRes) ->
                    val isActive = if (sourceId == "off") {
                        !lm.showTemp
                    } else {
                        lm.showTemp && lm.tempSource == sourceId
                    }
                    M3ToggleTile(
                        active = isActive,
                        onClick = { state.updateLiveMonitorTempSource(sourceId) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = lm.enabled
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(labelRes),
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
