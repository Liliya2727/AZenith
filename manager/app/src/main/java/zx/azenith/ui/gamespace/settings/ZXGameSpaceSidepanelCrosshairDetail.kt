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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.ZenithSlider
import zx.azenith.ui.gamespace.GameSpaceSwitch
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
    val animatedCardColor by animateColorAsState(
        targetValue = if (ch.enabled) scheme.surfaceContainerHigh else scheme.surfaceContainerHighest,
        animationSpec = tween(durationMillis = 300),
        label = "GameSpaceCrosshairCardColor"
    )
    val animatedContentAlpha by animateFloatAsState(
        targetValue = if (ch.enabled) 1f else 0.5f,
        animationSpec = tween(durationMillis = 300),
        label = "GameSpaceCrosshairContentAlpha"
    )
    val outlineIconShape = if (ch.outline) {
        RoundedCornerShape(12.dp)
    } else {
        RoundedCornerShape(topStart = 16.dp, topEnd = 8.dp, bottomEnd = 16.dp, bottomStart = 8.dp)
    }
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
            subtitle = "Crosshair",
            onBackClick = onBackClick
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

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = animatedCardColor,
            contentColor = if (ch.enabled) scheme.onSurface else scheme.onSurface.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (ch.enabled) {
                            Modifier.clickable {
                                val newVal = !ch.outline
                                playGameSpaceToggleSfx(context, newVal)
                                updateCh { it.copy(outline = newVal) }
                            }
                        } else Modifier
                    )
                    .alpha(animatedContentAlpha)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = outlineIconShape,
                    color = if (ch.outline) scheme.primaryContainer else scheme.surfaceContainerHighest,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = if (ch.outline) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Outline",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                        maxLines = 2
                    )
                    Text(
                        text = "Dark border around reticle",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.82f),
                        maxLines = 3
                    )
                }
                GameSpaceSwitch(
                    checked = ch.outline,
                    onCheckedChange = if (ch.enabled) {
                        { newVal -> updateCh { it.copy(outline = newVal) } }
                    } else null,
                    enabled = ch.enabled
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = animatedCardColor,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Reticle Layers", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "showDot" to "Dot",
                        "showCross" to "Cross",
                        "showCircle" to "Circle",
                        "showAngle" to "Angle"
                    ).forEach { (key, label) ->
                        val selected = when (key) {
                            "showDot" -> ch.showDot
                            "showCross" -> ch.showCross
                            "showCircle" -> ch.showCircle
                            "showAngle" -> ch.showAngle
                            else -> false
                        }
                        RecPresetPill(
                            label = label,
                            selected = selected,
                            onClick = { toggleLayer(key) },
                            enabled = ch.enabled,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Text("Reticle Color", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(animatedContentAlpha),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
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
                                .size(30.dp)
                                .clip(CircleShape)
                                .clickable(enabled = ch.enabled) { updateCh { it.copy(colorHex = hex, enabled = true) } }
                        ) {}
                    }
                }
                Column(
                    modifier = Modifier.alpha(animatedContentAlpha),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Size", style = MaterialTheme.typography.labelLarge)
                        Text("${ch.size.roundToInt()}dp", color = scheme.primary, fontWeight = FontWeight.Bold)
                    }
                    ZenithSlider(
                        value = ch.size,
                        onValueChange = { v -> updateCh { it.copy(size = v.coerceIn(8f, 56f)) } },
                        onValueChangeFinished = {},
                        valueRange = 8f..56f,
                        enabled = ch.enabled
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Thickness", style = MaterialTheme.typography.labelLarge)
                        Text(
                            if (ch.thickness % 1f == 0f) "${ch.thickness.roundToInt()}dp" else "${ch.thickness}dp",
                            color = scheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    ZenithSlider(
                        value = ch.thickness,
                        onValueChange = { v ->
                            updateCh {
                                it.copy(thickness = ((v * 2f).roundToInt() / 2f).coerceIn(1f, 8f))
                            }
                        },
                        onValueChangeFinished = {},
                        valueRange = 1f..8f,
                        enabled = ch.enabled
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Center Gap", style = MaterialTheme.typography.labelLarge)
                        Text("${ch.gap.roundToInt()}dp", color = scheme.primary, fontWeight = FontWeight.Bold)
                    }
                    ZenithSlider(
                        value = ch.gap,
                        onValueChange = { v -> updateCh { it.copy(gap = v.coerceIn(0f, 28f)) } },
                        onValueChangeFinished = {},
                        valueRange = 0f..28f,
                        enabled = ch.enabled
                    )
                }
            }
        }
    }
}
