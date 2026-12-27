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

package zx.azenith.ui.gamespace.settings

import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import zx.azenith.R
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.ZenithSlider
import zx.azenith.ui.gamespace.SettingsSwitchCard
import zx.azenith.ui.gamespace.playGameSpaceToggleSfx
import zx.azenith.ui.sidepanel.CrosshairReticleCanvas
import zx.azenith.ui.sidepanel.SidePanelCrosshairState
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore

@Composable
internal fun GameSpaceSidepanelCrosshairDetail(
    prefs: SharedPreferences,
    packageName: String,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val appLabel = remember(packageName) { ZXSidePanelConfigStore.resolveAppLabel(context, packageName) }
    var ch by remember(packageName) {
        mutableStateOf(ZXSidePanelConfigStore.loadPerAppCrosshairConfig(prefs, packageName))
    }

    fun updateCh(transform: (SidePanelCrosshairState) -> SidePanelCrosshairState) {
        val next = transform(ch)
        ch = next
        ZXSidePanelConfigStore.savePerAppCrosshairConfig(prefs, packageName, next)
    }

    val colorPresets = remember {
        listOf("#d0bcff", "#82d5c8", "#ffb1c8", "#e9c349", "#51cf66", "#ff6b6b", "#ffffff")
    }
    val animatedContentAlpha by animateFloatAsState(
        targetValue = if (ch.enabled) 1f else 0.48f,
        animationSpec = tween(durationMillis = 260),
        label = "GameSpaceCrosshairContentAlpha"
    )
    val isDefaultGeometry = ch.size.roundToInt() == 28 &&
        ((ch.thickness * 2f).roundToInt() == 6) &&
        ch.gap.roundToInt() == 6
    val detailScroll = rememberScrollState()

    fun toggleLayer(key: String) {
        updateCh { cur ->
            when (key) {
                "showDot" -> cur.copy(showDot = !cur.showDot, enabled = true)
                "showCross" -> cur.copy(showCross = !cur.showCross, enabled = true)
                "showCircle" -> cur.copy(showCircle = !cur.showCircle, enabled = true)
                "showAngle" -> cur.copy(showAngle = !cur.showAngle, enabled = true)
                else -> cur
            }
        }
    }

    BackHandler {
        onBackClick()
    }

    RegisterGamepadActions(
        columnScrollState = detailScroll,
        onBack = { onBackClick(); true }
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
            subtitle = stringResource(R.string.crosshair_title),
            onBackClick = onBackClick
        )

        val statusBg by animateColorAsState(
            targetValue = if (ch.enabled) scheme.primaryContainer else scheme.surfaceContainerHigh,
            animationSpec = tween(220),
            label = "GsCrosshairStatusBg"
        )
        val statusFg by animateColorAsState(
            targetValue = if (ch.enabled) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
            animationSpec = tween(220),
            label = "GsCrosshairStatusFg"
        )
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = scheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                val dotColor = scheme.onSurface.copy(alpha = 0.14f)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stepPx = 16.dp.toPx()
                    val dotR = 1.1.dp.toPx()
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
                        .align(Alignment.Center)
                        .alpha(if (ch.enabled) 1f else 0.45f)
                ) {
                    CrosshairReticleCanvas(crosshair = ch)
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
                        modifier = Modifier.animateContentSize()
                    ) {
                        AnimatedContent(
                            targetState = ch.enabled,
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                            label = "GsCrosshairStatusLabel"
                        ) { active ->
                            Text(
                                text = stringResource(if (active) R.string.common_active else R.string.common_off),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = statusFg,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                            )
                        }
                    }
                    val thickText = if (ch.thickness % 1f == 0f) "${ch.thickness.roundToInt()}dp" else "${ch.thickness}dp"
                    Surface(
                        shape = CircleShape,
                        color = scheme.surfaceContainerHigh.copy(alpha = 0.9f)
                    ) {
                        Text(
                            text = "${ch.size.roundToInt()}dp · $thickText · ${ch.gap.roundToInt()}dp",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = scheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        SettingsSwitchCard(
            icon = Icons.Rounded.MyLocation,
            title = stringResource(R.string.crosshair_enable_title),
            summary = stringResource(R.string.crosshair_enable_desc, appLabel),
            checked = ch.enabled,
            onCheckedChange = { v -> updateCh { it.copy(enabled = v) } }
        )

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .alpha(animatedContentAlpha)
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = stringResource(R.string.crosshair_layers_style),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GameSpaceCrosshairLayerTile(
                        icon = Icons.Rounded.FiberManualRecord,
                        contentDescription = stringResource(R.string.cd_crosshair_dot),
                        checked = ch.showDot,
                        enabled = ch.enabled,
                        onClick = { toggleLayer("showDot") },
                        modifier = Modifier.weight(1f)
                    )
                    GameSpaceCrosshairLayerTile(
                        icon = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.cd_crosshair_cross),
                        checked = ch.showCross,
                        enabled = ch.enabled,
                        onClick = { toggleLayer("showCross") },
                        modifier = Modifier.weight(1f)
                    )
                    GameSpaceCrosshairLayerTile(
                        icon = Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = stringResource(R.string.cd_crosshair_circle),
                        checked = ch.showCircle,
                        enabled = ch.enabled,
                        onClick = { toggleLayer("showCircle") },
                        modifier = Modifier.weight(1f)
                    )
                    GameSpaceCrosshairLayerTile(
                        icon = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = stringResource(R.string.cd_crosshair_angle),
                        checked = ch.showAngle,
                        enabled = ch.enabled,
                        onClick = { toggleLayer("showAngle") },
                        modifier = Modifier.weight(1f)
                    )
                    GameSpaceCrosshairLayerTile(
                        icon = Icons.Rounded.CropSquare,
                        contentDescription = stringResource(R.string.cd_crosshair_outline),
                        checked = ch.outline,
                        enabled = ch.enabled,
                        onClick = {
                            val newVal = !ch.outline
                            playGameSpaceToggleSfx(context, newVal)
                            updateCh { it.copy(outline = newVal) }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = stringResource(R.string.crosshair_reticle_color),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    colorPresets.forEach { hex ->
                        val selected = ch.colorHex.equals(hex, ignoreCase = true)
                        val swatch = remember(hex) { Color(android.graphics.Color.parseColor(hex)) }
                        val scale by animateFloatAsState(
                            targetValue = if (selected) 1.12f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            label = "GsCrosshairSwatchScale"
                        )
                        val checkTint = if (swatch.luminance() > 0.45f) Color(0xFF141218) else Color.White
                        Surface(
                            shape = CircleShape,
                            color = swatch,
                            modifier = Modifier
                                .size(34.dp)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                }
                                .clip(CircleShape)
                                .clickable(enabled = ch.enabled) {
                                    updateCh { it.copy(colorHex = hex, enabled = true) }
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = selected,
                                    enter = fadeIn(tween(150)),
                                    exit = fadeOut(tween(120))
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = checkTint,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 32.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.crosshair_geometry),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    AnimatedVisibility(
                        visible = ch.enabled && !isDefaultGeometry,
                        enter = fadeIn(tween(180)),
                        exit = fadeOut(tween(140))
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = scheme.secondaryContainer,
                            contentColor = scheme.onSecondaryContainer,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    updateCh { it.copy(size = 28f, thickness = 3f, gap = 6f) }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RestartAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(R.string.common_reset),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    GameSpaceCrosshairSliderRow(
                        label = stringResource(R.string.crosshair_size),
                        valueText = "${ch.size.roundToInt()}dp",
                        value = ch.size,
                        valueRange = 8f..56f,
                        enabled = ch.enabled,
                        onValueChange = { v -> updateCh { it.copy(size = v.coerceIn(8f, 56f)) } }
                    )
                    GameSpaceCrosshairSliderRow(
                        label = stringResource(R.string.crosshair_thickness),
                        valueText = if (ch.thickness % 1f == 0f) "${ch.thickness.roundToInt()}dp" else "${ch.thickness}dp",
                        value = ch.thickness,
                        valueRange = 1f..8f,
                        enabled = ch.enabled,
                        onValueChange = { v ->
                            updateCh {
                                it.copy(thickness = ((v * 2f).roundToInt() / 2f).coerceIn(1f, 8f))
                            }
                        }
                    )
                    GameSpaceCrosshairSliderRow(
                        label = stringResource(R.string.crosshair_center_gap),
                        valueText = "${ch.gap.roundToInt()}dp",
                        value = ch.gap,
                        valueRange = 0f..28f,
                        enabled = ch.enabled,
                        onValueChange = { v -> updateCh { it.copy(gap = v.coerceIn(0f, 28f)) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun GameSpaceCrosshairLayerTile(
    icon: ImageVector,
    contentDescription: String,
    checked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val bg by animateColorAsState(
        targetValue = if (checked) scheme.primaryContainer else scheme.surfaceContainerHighest.copy(alpha = 0.7f),
        animationSpec = tween(180),
        label = "GsLayerTileBg"
    )
    val fg by animateColorAsState(
        targetValue = if (checked) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        animationSpec = tween(180),
        label = "GsLayerTileFg"
    )
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        contentColor = fg,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(vertical = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun GameSpaceCrosshairSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onValueChange: (Float) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = scheme.surfaceContainerHighest
            ) {
                Text(
                    text = valueText,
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
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = {},
            valueRange = valueRange,
            enabled = enabled
        )
    }
}
