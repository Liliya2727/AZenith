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

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.35f)),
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
    val tempLabel = when (lm.tempSource) {
        "battery" -> if (lm.showBattery) "BAT°" else "BAT"
        "cpu" -> if (lm.showCpu) "CPU°" else "CPU"
        "gpu" -> if (lm.showGpu) "GPU°" else "GPU"
        "skin" -> "SKIN"
        else -> "TEMP"
    }
    val metrics = buildList {
        if (lm.showFps) add(Triple("FPS", "60", scheme.primary))
        if (lm.showTemp) add(Triple(tempLabel, "38°C", scheme.secondary))
        if (lm.showCpu) add(Triple("CPU", "42%", scheme.primary))
        if (lm.showGpu) add(Triple("GPU", "58%", scheme.tertiary))
        if (lm.showPing) add(Triple("PING", "24ms", scheme.primary))
        if (lm.showBattery) add(Triple("BAT", "84%", scheme.onSurface))
        if (lm.showProfile) add(Triple("MODE", "Perf", scheme.tertiary))
    }.ifEmpty {
        listOf(Triple("FPS", "60", scheme.primary))
    }

    val pillScale = (lm.scalePercent / 100f).coerceIn(0.75f, 1.25f)
    val pillAlpha = (lm.opacity / 100f).coerceIn(0.4f, 1f) * (if (lm.enabled) 1f else 0.58f)

    DottedIllustrationFrame(height = 148.dp, modifier = modifier) {
        val horizontalMargin = 12.dp
        val verticalMargin = 10.dp
        Surface(
            shape = if (zx.azenith.ui.livemonitor.normalizeLiveMonitorLayoutStyle(lm.layoutStyle) == "stacked") {
                RoundedCornerShape(16.dp)
            } else {
                CircleShape
            },
            color = scheme.surfaceContainerHighest.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.4f)),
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
        ) {
            when (zx.azenith.ui.livemonitor.normalizeLiveMonitorLayoutStyle(lm.layoutStyle)) {
                "stacked" -> {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        metrics.chunked(4).forEach { colMetrics ->
                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                colMetrics.forEach { (label, value, accent) ->
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = scheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = value,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                            color = accent
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                "minimal" -> {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (lm.showFps) {
                            Text(
                                text = "60 FPS",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = scheme.primary
                            )
                        }
                        if (lm.showTemp) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = ZXSidePanelIcons.get("thermostat"),
                                    contentDescription = null,
                                    tint = scheme.secondary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "38°",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.secondary
                                )
                            }
                        }
                        if (lm.showCpu) {
                            Text(
                                text = "C 42%",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = scheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (lm.showGpu) {
                            Text(
                                text = "G 58%",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = scheme.tertiary,
                                maxLines = 1,
                                softWrap = false
                            )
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
                                Text(
                                    text = "24ms",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false
                                )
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
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "84%",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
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
                                    color = scheme.tertiary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
                else -> { // "default" - bullet separator with text labels
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        metrics.forEachIndexed { idx, (label, value, accent) ->
                            if (idx > 0) {
                                Text(
                                    text = "•",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant.copy(alpha = 0.5f)
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.onSurfaceVariant
                                )
                                Text(
                                    text = value,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                    color = accent
                                )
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

    DottedIllustrationFrame(height = 140.dp, modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val start = Offset(w * 0.24f, h * 0.62f)
            val ctrl = Offset(w * 0.48f, h * 0.22f)
            val end = Offset(w * 0.68f, h * 0.56f)

            val path = Path().apply {
                moveTo(start.x, start.y)
                quadraticTo(ctrl.x, ctrl.y, end.x, end.y)
            }
            drawPath(
                path = path,
                color = primary.copy(alpha = 0.7f),
                style = Stroke(
                    width = 2.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
                )
            )

            // Tap ripple rings at start
            drawCircle(color = tertiary.copy(alpha = 0.16f), radius = 22.dp.toPx(), center = start)
            drawCircle(color = tertiary.copy(alpha = 0.45f), radius = 14.dp.toPx(), center = start, style = Stroke(1.6.dp.toPx()))
            drawCircle(color = tertiary, radius = 5.dp.toPx(), center = start)

            // Target ripple at end
            drawCircle(color = primary.copy(alpha = 0.18f), radius = 28.dp.toPx(), center = end)
            drawCircle(color = primary.copy(alpha = 0.65f), radius = 22.dp.toPx(), center = end, style = Stroke(2.dp.toPx()))
        }

        // Floating circular macro trigger badge on right
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(end = 58.dp, top = 12.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            Surface(
                shape = CircleShape,
                color = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
                shadowElevation = 6.dp,
                border = BorderStroke(1.5.dp, scheme.primary.copy(alpha = 0.7f)),
                modifier = Modifier.size(40.dp)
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
                color = scheme.secondaryContainer,
                contentColor = scheme.onSecondaryContainer,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
            ) {
                Text(
                    text = "$macroCount saved",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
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

    DottedIllustrationFrame(height = 148.dp, modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val start = Offset(w * 0.22f, h * 0.62f)
            val ctrl = Offset(w * 0.46f, h * 0.22f)
            val end = Offset(w * 0.68f, h * 0.54f)

            val path = Path().apply {
                moveTo(start.x, start.y)
                quadraticTo(ctrl.x, ctrl.y, end.x, end.y)
            }
            drawPath(
                path = path,
                color = primary.copy(alpha = 0.7f),
                style = Stroke(
                    width = 2.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
                )
            )

            // Tap ripple rings at start
            drawCircle(color = tertiary.copy(alpha = 0.16f), radius = 22.dp.toPx(), center = start)
            drawCircle(color = tertiary.copy(alpha = 0.45f), radius = 14.dp.toPx(), center = start, style = Stroke(1.6.dp.toPx()))
            drawCircle(color = tertiary, radius = 5.dp.toPx(), center = start)

            // Target ripple scaled with overlay size
            val badgeRadius = (animatedBadgeSize / 2).toPx()
            drawCircle(color = primary.copy(alpha = 0.16f * animatedAlpha), radius = badgeRadius + 10.dp.toPx(), center = end)
            drawCircle(color = primary.copy(alpha = 0.55f * animatedAlpha), radius = badgeRadius + 4.dp.toPx(), center = end, style = Stroke(2.dp.toPx()))
        }

        // Dynamic floating macro trigger badge
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(end = 56.dp, top = 8.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            val badgeFontSp = (animatedBadgeSize.value * 0.31f).coerceIn(11f, 19f).sp
            Surface(
                shape = CircleShape,
                color = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
                shadowElevation = 6.dp,
                border = BorderStroke(1.5.dp, scheme.primary.copy(alpha = 0.7f)),
                modifier = Modifier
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

        Surface(
            shape = CircleShape,
            color = scheme.secondaryContainer,
            contentColor = scheme.onSecondaryContainer,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
        ) {
            val mode = if (item.loopMode) "Loop" else "Once"
            Text(
                text = "${item.sizeDp}dp • $mode",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}
