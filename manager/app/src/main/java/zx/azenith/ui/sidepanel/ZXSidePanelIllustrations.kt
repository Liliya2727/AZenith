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

package zx.azenith.ui.sidepanel

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import zx.azenith.R
import zx.azenith.ui.livemonitor.SidePanelLiveMonitorState

@Composable
private fun DottedIllustrationFrame(
    height: Dp = 144.dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = scheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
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
            content()
        }
    }
}

@Composable
fun LiveMonitorHeroIllustration(
    lm: SidePanelLiveMonitorState,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val layoutStyle = zx.azenith.ui.livemonitor.normalizeLiveMonitorLayoutStyle(lm.layoutStyle)
    val tempLabel = when (lm.tempSource) {
        "battery" -> "TEMP"
        "cpu" -> "CPU°"
        "gpu" -> "GPU°"
        "skin" -> "SKIN"
        else -> "TEMP"
    }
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

    val pillScale = (lm.scalePercent / 100f).coerceIn(0.75f, 1.25f)
    val pillAlpha = (lm.opacity / 100f).coerceIn(0.4f, 1f) * (if (lm.enabled) 1f else 0.58f)

    DottedIllustrationFrame(height = 148.dp, modifier = modifier) {
        val horizontalMargin = 12.dp
        val verticalMargin = 10.dp
        AnimatedContent(
            targetState = layoutStyle,
            transitionSpec = {
                (fadeIn(tween(180)) + scaleIn(initialScale = 0.95f, animationSpec = tween(180))) togetherWith
                    (fadeOut(tween(140)) + scaleOut(targetScale = 0.95f, animationSpec = tween(140)))
            },
            label = "LiveMonitorHeroStyle",
            modifier = Modifier
                .layout { measurable, constraints ->
                    val padX = horizontalMargin.roundToPx()
                    val padY = verticalMargin.roundToPx()
                    val placeable = measurable.measure(Constraints())
                    val availW = (constraints.maxWidth - padX * 2).coerceAtLeast(1)
                    val availH = (constraints.maxHeight - padY * 2).coerceAtLeast(1)
                    val fitW = availW.toFloat() / placeable.width.coerceAtLeast(1)
                    val fitH = availH.toFloat() / placeable.height.coerceAtLeast(1)
                    val effectiveScale = minOf(pillScale, fitW, fitH)
                    val x = (constraints.maxWidth - placeable.width) / 2
                    val y = (constraints.maxHeight - placeable.height) / 2
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.placeRelativeWithLayer(x, y) {
                            scaleX = effectiveScale
                            scaleY = effectiveScale
                        }
                    }
                }
                .alpha(pillAlpha)
        ) { style ->
            when (style) {
                "stacked" -> {
                    val hasHeroRow = lm.showFps || lm.showProfile || lm.showTemp
                    val gridMetrics = buildList {
                        if (lm.showCpu) add(Triple("CPU", "42%", scheme.primary))
                        if (lm.showGpu) add(Triple("GPU", "58%", scheme.tertiary))
                        if (lm.showPing) add(Triple("PING", "24ms", scheme.onSurface))
                        if (lm.showBattery) add(Triple("BAT", "84%", scheme.onSurface))
                        if (lm.showTemp && !lm.showFps && !lm.showProfile) {
                            add(Triple(tempLabel, "38°C", scheme.primary))
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = scheme.surfaceContainerHigh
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
                                    if (lm.showFps) {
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
                                                    text = "60",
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
                                    if (lm.showProfile || (lm.showTemp && (lm.showFps || lm.showProfile))) {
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
                                                if (lm.showProfile) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = ZXSidePanelIcons.get("rocket_launch"),
                                                            contentDescription = null,
                                                            tint = scheme.tertiary,
                                                            modifier = Modifier.size(11.dp)
                                                        )
                                                        Text(
                                                            text = "Perf",
                                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                            color = scheme.onSurface,
                                                            maxLines = 1,
                                                            softWrap = false
                                                        )
                                                    }
                                                }
                                                if (lm.showTemp) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = ZXSidePanelIcons.get("thermostat"),
                                                            contentDescription = null,
                                                            tint = scheme.primary,
                                                            modifier = Modifier.size(11.dp)
                                                        )
                                                        Text(
                                                            text = "38°C",
                                                            style = tnumSmall,
                                                            color = scheme.primary,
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
                "minimal" -> {
                    Surface(
                        shape = CircleShape,
                        color = scheme.surfaceContainerHigh
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (lm.showFps) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(text = "60", style = tnumSmall, color = scheme.primary)
                                    Text(
                                        text = "FPS",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 9.sp
                                        ),
                                        color = scheme.primary.copy(alpha = 0.78f)
                                    )
                                }
                            }
                            if (lm.showCpu) {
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
                                            color = scheme.onPrimaryContainer
                                        )
                                    }
                                    Text(text = "42%", style = tnumSmall, color = scheme.onSurface)
                                }
                            }
                            if (lm.showGpu) {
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
                                            color = scheme.onTertiaryContainer
                                        )
                                    }
                                    Text(text = "58%", style = tnumSmall, color = scheme.onSurface)
                                }
                            }
                            if (lm.showTemp) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get("thermostat"),
                                        contentDescription = null,
                                        tint = scheme.primary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(text = "38°", style = tnumSmall, color = scheme.primary)
                                }
                            }
                            if (lm.showPing) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get("wifi"),
                                        contentDescription = null,
                                        tint = scheme.primary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(text = "24ms", style = tnumSmall, color = scheme.onSurface)
                                }
                            }
                            if (lm.showBattery) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get("battery_std"),
                                        contentDescription = null,
                                        tint = scheme.onSurface,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(text = "84%", style = tnumSmall, color = scheme.onSurface)
                                }
                            }
                            if (lm.showProfile) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get("rocket_launch"),
                                        contentDescription = null,
                                        tint = scheme.tertiary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "Perf",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = scheme.tertiary
                                    )
                                }
                            }
                        }
                    }
                }
                else -> { // "default" - tonal pill strip
                    val middleSegments = buildList {
                        if (lm.showCpu) add(Triple("CPU", "42%", scheme.onSurface))
                        if (lm.showGpu) add(Triple("GPU", "58%", scheme.tertiary))
                        if (lm.showTemp) add(Triple(tempLabel, "38°C", scheme.primary))
                        if (lm.showPing) add(Triple("PING", "24ms", scheme.onSurface))
                        if (lm.showBattery) add(Triple("BAT", "84%", scheme.onSurface))
                    }
                    Surface(
                        shape = CircleShape,
                        color = scheme.surfaceContainerHigh
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (lm.showFps) {
                                Surface(
                                    shape = CircleShape,
                                    color = scheme.primaryContainer
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(text = "60", style = tnumSmall, color = scheme.onPrimaryContainer)
                                        Text(
                                            text = "FPS",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 9.sp
                                            ),
                                            color = scheme.onPrimaryContainer.copy(alpha = 0.8f)
                                        )
                                    }
                                }
                            }
                            if (middleSegments.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.padding(
                                        start = if (lm.showFps) 0.dp else 4.dp,
                                        end = if (lm.showProfile) 0.dp else 4.dp
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    middleSegments.forEachIndexed { idx, (label, value, color) ->
                                        if (idx > 0) {
                                            Text(
                                                text = "•",
                                                style = mutedLabel,
                                                color = scheme.onSurfaceVariant.copy(alpha = 0.4f)
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(text = label, style = mutedLabel, color = scheme.onSurfaceVariant)
                                            Text(text = value, style = tnumSmall, color = color)
                                        }
                                    }
                                }
                            }
                            if (lm.showProfile) {
                                Surface(
                                    shape = CircleShape,
                                    color = scheme.tertiaryContainer
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = ZXSidePanelIcons.get("rocket_launch"),
                                            contentDescription = null,
                                            tint = scheme.onTertiaryContainer,
                                            modifier = Modifier.size(10.dp)
                                        )
                                        Text(
                                            text = "Perf",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = scheme.onTertiaryContainer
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

@Composable
fun PerAppColorSchemeHeroIllustration(
    activeCount: Int,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    DottedIllustrationFrame(height = 140.dp, modifier = modifier) {
        Canvas(modifier = Modifier.size(132.dp)) {
            val r = size.minDimension * 0.25f
            val cx = size.width / 2f
            val cy = size.height / 2f
            val spread = r * 0.62f

            val red = Color(0xFFEF5350)
            val green = Color(0xFF66BB6A)
            val blue = Color(0xFF42A5F5)

            drawCircle(color = red.copy(alpha = 0.55f), radius = r, center = Offset(cx, cy - spread * 0.85f))
            drawCircle(color = green.copy(alpha = 0.55f), radius = r, center = Offset(cx - spread * 0.85f, cy + spread * 0.6f))
            drawCircle(color = blue.copy(alpha = 0.55f), radius = r, center = Offset(cx + spread * 0.85f, cy + spread * 0.6f))

            val strokeW = 1.6.dp.toPx()
            drawCircle(color = red.copy(alpha = 0.85f), radius = r, center = Offset(cx, cy - spread * 0.85f), style = Stroke(strokeW))
            drawCircle(color = green.copy(alpha = 0.85f), radius = r, center = Offset(cx - spread * 0.85f, cy + spread * 0.6f), style = Stroke(strokeW))
            drawCircle(color = blue.copy(alpha = 0.85f), radius = r, center = Offset(cx + spread * 0.85f, cy + spread * 0.6f), style = Stroke(strokeW))
        }

    }
}

@Composable
fun PerAppCrosshairHeroIllustration(
    activeCount: Int,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val accent = scheme.primary
    val secondary = scheme.secondary

    DottedIllustrationFrame(height = 140.dp, modifier = modifier) {
        Canvas(modifier = Modifier.size(112.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val outerR = size.minDimension * 0.36f
            val innerR = size.minDimension * 0.17f
            val gap = size.minDimension * 0.11f
            val arm = size.minDimension * 0.44f

            drawCircle(
                color = accent.copy(alpha = 0.14f),
                radius = outerR,
                center = c
            )
            drawCircle(
                color = accent.copy(alpha = 0.72f),
                radius = outerR,
                center = c,
                style = Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                color = secondary.copy(alpha = 0.65f),
                radius = innerR,
                center = c,
                style = Stroke(
                    width = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                )
            )

            val stroke = 2.5.dp.toPx()
            drawLine(accent, Offset(c.x - arm, c.y), Offset(c.x - gap, c.y), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(accent, Offset(c.x + gap, c.y), Offset(c.x + arm, c.y), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(accent, Offset(c.x, c.y - arm), Offset(c.x, c.y - gap), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(accent, Offset(c.x, c.y + gap), Offset(c.x, c.y + arm), strokeWidth = stroke, cap = StrokeCap.Round)
            drawCircle(color = accent, radius = 3.dp.toPx(), center = c)
        }

    }
}

@Composable
fun TouchMacrosHeroIllustration(
    macroCount: Int,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val primary = scheme.primary
    val tertiary = scheme.tertiary

    DottedIllustrationFrame(height = 148.dp, modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val start = Offset(w * 0.24f, h * 0.50f)
            val ctrl = Offset(w * 0.48f, h * 0.16f)
            val end = Offset(w * 0.68f, h * 0.44f)

            val path = Path().apply {
                moveTo(start.x, start.y)
                quadraticTo(ctrl.x, ctrl.y, end.x, end.y)
            }
            drawPath(
                path = path,
                color = primary.copy(alpha = 0.65f),
                style = Stroke(
                    width = 2.4.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f))
                )
            )

            // Soft tonal tap ripple at start
            drawCircle(color = tertiary.copy(alpha = 0.14f), radius = 20.dp.toPx(), center = start)
            drawCircle(color = tertiary.copy(alpha = 0.28f), radius = 11.dp.toPx(), center = start)
            drawCircle(color = tertiary, radius = 4.5.dp.toPx(), center = start)

            // Soft tonal halo at target (borderless)
            drawCircle(color = primary.copy(alpha = 0.14f), radius = 30.dp.toPx(), center = end)
            drawCircle(color = primary.copy(alpha = 0.22f), radius = 24.dp.toPx(), center = end)
        }

        // Floating borderless macro trigger badge aligned with target halo
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val badgeSize = 40.dp
            Surface(
                shape = CircleShape,
                color = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
                modifier = Modifier
                    .offset(
                        x = maxWidth * 0.68f - badgeSize / 2,
                        y = maxHeight * 0.44f - badgeSize / 2
                    )
                    .size(badgeSize)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "R1",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                    )
                }
            }
        }

        if (macroCount > 0) {
            Surface(
                shape = CircleShape,
                color = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Text(
                    text = pluralStringResource(R.plurals.touchmacro_saved_count, macroCount, macroCount),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
fun TouchMacroDetailHeroIllustration(
    item: SidePanelTouchRecordItem,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val primary = scheme.primary
    val tertiary = scheme.tertiary
    val animatedBadgeSize by animateDpAsState(
        targetValue = item.sizeDp.coerceIn(34, 64).dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "macroBadgeSize"
    )
    val animatedAlpha by animateFloatAsState(
        targetValue = (item.opacity.coerceIn(35, 100) / 100f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "macroBadgeAlpha"
    )
    val enabledCount = item.enabledPackages.size
    val statusBg by animateColorAsState(
        targetValue = if (enabledCount > 0) scheme.primaryContainer else scheme.surfaceContainerHigh,
        animationSpec = tween(200),
        label = "MacroStatusBg"
    )
    val statusFg by animateColorAsState(
        targetValue = if (enabledCount > 0) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        animationSpec = tween(200),
        label = "MacroStatusFg"
    )

    DottedIllustrationFrame(height = 160.dp, modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val start = Offset(w * 0.22f, h * 0.48f)
            val ctrl = Offset(w * 0.46f, h * 0.14f)
            val end = Offset(w * 0.68f, h * 0.42f)

            val path = Path().apply {
                moveTo(start.x, start.y)
                quadraticTo(ctrl.x, ctrl.y, end.x, end.y)
            }
            drawPath(
                path = path,
                color = primary.copy(alpha = 0.65f),
                style = Stroke(
                    width = 2.4.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f))
                )
            )

            // Soft tonal tap ripple at start
            drawCircle(color = tertiary.copy(alpha = 0.14f), radius = 20.dp.toPx(), center = start)
            drawCircle(color = tertiary.copy(alpha = 0.28f), radius = 11.dp.toPx(), center = start)
            drawCircle(color = tertiary, radius = 4.5.dp.toPx(), center = start)

            // Soft borderless halo scaled with overlay size
            val badgeRadius = (animatedBadgeSize / 2).toPx()
            drawCircle(color = primary.copy(alpha = 0.14f * animatedAlpha), radius = badgeRadius + 11.dp.toPx(), center = end)
            drawCircle(color = primary.copy(alpha = 0.22f * animatedAlpha), radius = badgeRadius + 5.dp.toPx(), center = end)
        }

        // Dynamic borderless floating macro trigger badge aligned with target halo
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val badgeFontSp = (animatedBadgeSize.value * 0.31f).coerceIn(11f, 19f).sp
            Surface(
                shape = CircleShape,
                color = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
                modifier = Modifier
                    .offset(
                        x = maxWidth * 0.68f - animatedBadgeSize / 2,
                        y = maxHeight * 0.42f - animatedBadgeSize / 2
                    )
                    .size(animatedBadgeSize)
                    .alpha(animatedAlpha)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = item.label.ifBlank { item.name }.take(3),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = badgeFontSp
                        )
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = statusBg,
                contentColor = statusFg
            ) {
                val appText = if (enabledCount == 0) {
                    stringResource(R.string.touchmacro_no_apps)
                } else {
                    pluralStringResource(R.plurals.touchmacro_app_count, enabledCount, enabledCount)
                }
                Text(
                    text = appText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
            Surface(
                shape = CircleShape,
                color = scheme.surfaceContainerHigh.copy(alpha = 0.92f),
                contentColor = scheme.onSurface
            ) {
                val mode = stringResource(if (item.loopMode) R.string.touchmacro_mode_loop else R.string.touchmacro_mode_once)
                val speedText = String.format(java.util.Locale.getDefault(), "%.2gx", item.speed)
                Text(
                    text = "${item.sizeDp}dp · $speedText · $mode",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum"
                    ),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}
