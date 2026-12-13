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

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package zx.azenith.ui.sidepanel

import zx.azenith.ui.gamespace.BentoSliderCard
import zx.azenith.ui.livemonitor.LiveMonitorWidget

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import zx.azenith.R
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import zx.azenith.ui.component.ZenithSlider


@Composable
fun CrosshairSubscreen(
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
    val ch = state.crosshair
    val colors = remember {
        listOf(
            "#d0bcff" to Color(0xFFD0BCFF),
            "#82d5c8" to Color(0xFF82D5C8),
            "#ffb1c8" to Color(0xFFFFB1C8),
            "#e9c349" to Color(0xFFE9C349),
            "#51cf66" to Color(0xFF51CF66),
            "#ff6b6b" to Color(0xFFFF6B6B),
            "#ffffff" to Color(0xFFFFFFFF)
        )
    }

    val layers = remember {
        listOf(
            "showDot" to "Center dot",
            "showCross" to "Cross lines",
            "showCircle" to "Circle ring",
            "showAngle" to "Angle chevron"
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Active Reticle Preview Card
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
                        text = "Active reticle preview",
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface
                    )
                    Text(
                        text = "Updates live in-game",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }

                M3ExpressiveSwitch(
                    checked = ch.enabled,
                    onCheckedChange = { state.toggleCrosshairQuick() }
                )
            }

            // Preview Box (h-32 = 128.dp, rounded-[24px], md-surface-high)
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = scheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(128.dp)
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    val dotColor = scheme.onSurface.copy(alpha = 0.2f)
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stepPx = 16.dp.toPx()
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

                    CrosshairReticleCanvas(crosshair = ch)
                }
            }

            // Reticle Color Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Reticle color",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    colors.forEach { (hex, swatchColor) ->
                        val isSelected = ch.colorHex.equals(hex, ignoreCase = true)
                        val swatchScale by animateFloatAsState(
                            targetValue = if (isSelected) 1.25f else 1f,
                            animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
                            label = "ColorSwatchScale"
                        )

                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .graphicsLayer {
                                    scaleX = swatchScale
                                    scaleY = swatchScale
                                    alpha = if (isSelected) 1f else 0.65f
                                }
                                .clip(CircleShape)
                                .background(swatchColor)
                                .clickable { state.setCrosshairColor(hex) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    drawCircle(
                                        color = Color.White.copy(alpha = 0.6f),
                                        radius = size.minDimension / 2f - 1.dp.toPx(),
                                        style = Stroke(width = 2.dp.toPx())
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Reticle Layers Card
        M3WidgetCard(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Reticle layers",
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp)
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                layers.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { (layerKey, label) ->
                            val isActive = when (layerKey) {
                                "showDot" -> ch.showDot
                                "showCross" -> ch.showCross
                                "showCircle" -> ch.showCircle
                                "showAngle" -> ch.showAngle
                                else -> false
                            }

                            M3ToggleTile(
                                active = isActive,
                                onClick = { state.toggleCrosshairLayer(layerKey) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get(
                                            if (isActive) "check_circle" else "add_circle"
                                        ),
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

        // 3. Geometry & Thickness Card
        M3WidgetCard(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Geometry & thickness",
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant
            )

            // Stroke thickness
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Stroke thickness",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant
                    )
                    val thickText = if (ch.thickness % 1f == 0f) {
                        "${ch.thickness.toInt()} px"
                    } else {
                        "${ch.thickness} px"
                    }
                    Text(
                        text = thickText,
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.primary
                    )
                }
                M3ExpressiveLinearSlider(
                    value = ch.thickness,
                    min = 1f,
                    max = 8f,
                    step = 0.5f,
                    onValueChange = { state.updateCrosshairThickness(it) }
                )
            }

            // Line length
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Line length",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant
                    )
                    Text(
                        text = "${ch.size.roundToInt()} dp",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.primary
                    )
                }
                M3ExpressiveLinearSlider(
                    value = ch.size,
                    min = 8f,
                    max = 56f,
                    step = 1f,
                    onValueChange = { state.updateCrosshairSize(it) }
                )
            }

            // Center gap
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Center gap",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant
                    )
                    Text(
                        text = "${ch.gap.roundToInt()} dp",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.primary
                    )
                }
                M3ExpressiveLinearSlider(
                    value = ch.gap,
                    min = 0f,
                    max = 28f,
                    step = 1f,
                    onValueChange = { state.updateCrosshairGap(it) }
                )
            }
        }
    }
}

@Composable
fun DisplaySubscreen(
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
    val filters = remember {
        listOf(
            "standard" to "Standard",
            "hdr" to "Vivid",
            "night" to "Night vision",
            "warm" to "Eye comfort"
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Visual Presets Card
        M3WidgetCard(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Visual presets",
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filters.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { (id, label) ->
                            val isActive = state.visualFilter == id
                            M3ToggleTile(
                                active = isActive,
                                onClick = { state.selectVisualFilter(id) },
                                modifier = Modifier.weight(1f)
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
                                            imageVector = ZXSidePanelIcons.get("check"),
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. RGB Channel Balance Card
        M3WidgetCard(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "RGB balance",
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant
            )

            // Red channel
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Red channel",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant
                    )
                    Text(
                        text = "${state.rgbRed}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFFF6B6B)
                    )
                }
                M3ExpressiveLinearSlider(
                    value = state.rgbRed.toFloat(),
                    min = 50f,
                    max = 150f,
                    step = 1f,
                    variant = M3SliderVariant.Red,
                    onValueChange = { state.updateRgbRedChannel(it.roundToInt()) }
                )
            }

            // Green channel
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Green channel",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant
                    )
                    Text(
                        text = "${state.rgbGreen}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF51CF66)
                    )
                }
                M3ExpressiveLinearSlider(
                    value = state.rgbGreen.toFloat(),
                    min = 50f,
                    max = 150f,
                    step = 1f,
                    variant = M3SliderVariant.Green,
                    onValueChange = { state.updateRgbGreenChannel(it.roundToInt()) }
                )
            }

            // Blue channel
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Blue channel",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant
                    )
                    Text(
                        text = "${state.rgbBlue}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF4DABF7)
                    )
                }
                M3ExpressiveLinearSlider(
                    value = state.rgbBlue.toFloat(),
                    min = 50f,
                    max = 150f,
                    step = 1f,
                    variant = M3SliderVariant.Blue,
                    onValueChange = { state.updateRgbBlueChannel(it.roundToInt()) }
                )
            }
        }

        // 3. Saturation & Contrast Card
        M3WidgetCard(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Display tuning",
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant
            )

            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Saturation",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant
                    )
                    Text(
                        text = "${state.saturation}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.primary
                    )
                }
                M3ExpressiveLinearSlider(
                    value = state.saturation.toFloat(),
                    min = 0f,
                    max = 200f,
                    step = 1f,
                    variant = M3SliderVariant.Primary,
                    onValueChange = { state.updateDisplaySaturation(it.roundToInt()) }
                )
            }

            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Contrast",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant
                    )
                    Text(
                        text = "${state.contrast}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.secondary
                    )
                }
                M3ExpressiveLinearSlider(
                    value = state.contrast.toFloat(),
                    min = 50f,
                    max = 150f,
                    step = 1f,
                    variant = M3SliderVariant.Secondary,
                    onValueChange = { state.updateDisplayContrast(it.roundToInt()) }
                )
            }
        }
    }
}

@Composable
fun AppsManagerSubscreen(
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
    var showSystemApps by remember { mutableStateOf(false) }

    val userApps = remember(state.installedApps) { state.installedApps.filter { !it.isSystemApp } }
    val displayedApps = if (showSystemApps) state.installedApps else userApps

    Box(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            M3WidgetCard(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header row with title, description, and singular System Apps toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (state.appsPickMode) "Edit Sidepanel Shortcuts" else "More Apps",
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (state.appsPickMode) {
                                "Tap an app to add or remove it from the sidebar"
                            } else {
                                "Tap an app to launch it in a floating window"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                    }

                    // Singular System Apps toggle (Material 3 container pill)
                    val toggleContainer by animateColorAsState(
                        targetValue = if (showSystemApps) scheme.primaryContainer else scheme.surfaceContainerHighest,
                        animationSpec = tween(180),
                        label = "systemToggleContainer"
                    )
                    val toggleContent by animateColorAsState(
                        targetValue = if (showSystemApps) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                        animationSpec = tween(180),
                        label = "systemToggleContent"
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = toggleContainer,
                        contentColor = toggleContent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                val next = !showSystemApps
                                showSystemApps = next
                                if (next) {
                                    state.showToast(
                                        "Showing all apps. System apps may not be optimized for floating windows.",
                                        "warning"
                                    )
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = ZXSidePanelIcons.get(if (showSystemApps) "check" else "tune"),
                                contentDescription = null,
                                tint = toggleContent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "System Apps",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = toggleContent
                            )
                        }
                    }
                }

                if (state.installedApps.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Loading installed apps...",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                } else if (displayedApps.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (!showSystemApps) "No user installed apps found" else "No apps found",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        displayedApps.chunked(3).forEach { rowApps ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowApps.forEach { app ->
                                    val isAdded = state.quickApps.contains(app.packageName)
                                    val isActiveGame = app.packageName == state.activeGamePackage
                                    val containerColor by animateColorAsState(
                                        targetValue = when {
                                            isActiveGame -> scheme.surfaceContainerHighest.copy(alpha = 0.5f)
                                            state.appsPickMode && isAdded -> scheme.primaryContainer
                                            else -> scheme.surfaceContainerHigh
                                        },
                                        animationSpec = tween(durationMillis = 200),
                                        label = "AppCellContainer"
                                    )
                                    val contentColor by animateColorAsState(
                                        targetValue = when {
                                            isActiveGame -> scheme.onSurfaceVariant.copy(alpha = 0.6f)
                                            state.appsPickMode && isAdded -> scheme.onPrimaryContainer
                                            else -> scheme.onSurface
                                        },
                                        animationSpec = tween(durationMillis = 200),
                                        label = "AppCellContent"
                                    )
                                    val shape = RoundedCornerShape(18.dp)

                                    Surface(
                                        shape = shape,
                                        color = containerColor,
                                        contentColor = contentColor,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(96.dp)
                                            .clip(shape)
                                            .clickable {
                                                if (isActiveGame) {
                                                    state.showToast("Cannot open current game in floating window", "block")
                                                } else if (state.appsPickMode) {
                                                    state.toggleQuickApp(app.packageName)
                                                } else {
                                                    state.launchQuickApp(app.packageName)
                                                }
                                            }
                                    ) {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(horizontal = 6.dp, vertical = 8.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                if (app.iconBitmap != null) {
                                                    Image(
                                                        bitmap = app.iconBitmap,
                                                        contentDescription = app.name,
                                                        contentScale = ContentScale.Fit,
                                                        modifier = Modifier
                                                            .size(36.dp)
                                                            .graphicsLayer { if (isActiveGame) alpha = 0.45f }
                                                            .clip(RoundedCornerShape(10.dp))
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = ZXSidePanelIcons.get("grid_view"),
                                                        contentDescription = app.name,
                                                        tint = contentColor,
                                                        modifier = Modifier.size(30.dp)
                                                    )
                                                }
                                                Spacer(Modifier.height(4.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(28.dp),
                                                    contentAlignment = Alignment.TopCenter
                                                ) {
                                                    Text(
                                                        text = if (isActiveGame) "${app.name}\n(Active Game)" else app.name,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = contentColor,
                                                        textAlign = TextAlign.Center,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }

                                            // Top-Right Badge: Only shown in edit mode
                                            if (state.appsPickMode && !isActiveGame) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(top = 6.dp, end = 6.dp)
                                                        .size(20.dp)
                                                        .clip(CircleShape)
                                                        .background(
                                                            if (isAdded) scheme.primary
                                                            else scheme.surfaceContainerHighest
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = ZXSidePanelIcons.get(if (isAdded) "check" else "add"),
                                                        contentDescription = null,
                                                        tint = if (isAdded) scheme.onPrimary else scheme.onSurface,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                repeat(3 - rowApps.size) {
                                    Spacer(modifier = Modifier.weight(1f).height(96.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
