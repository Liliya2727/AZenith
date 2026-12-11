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

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import zx.azenith.R
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.ZenithSlider
import zx.azenith.ui.component.gamepadFocusOutline

@Composable
internal fun SettingsSidepanelPane(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    val scrollState = rememberScrollState()
    RegisterGamepadActions(columnScrollState = scrollState)

    var sidePanelSide by remember {
        mutableStateOf(prefs.getString("gamespace_sidepanel_side", "left") ?: "left")
    }
    var sidePanelSensitivity by remember {
        mutableIntStateOf(prefs.getInt("gamespace_sidepanel_sensitivity", 65).coerceIn(20, 100))
    }
    var sidePanelLength by remember {
        mutableIntStateOf(prefs.getInt("gamespace_sidepanel_length", 50).coerceIn(20, 100))
    }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                "gamespace_sidepanel_side" -> {
                    sidePanelSide = prefs.getString("gamespace_sidepanel_side", "left") ?: "left"
                }
                "gamespace_sidepanel_sensitivity" -> {
                    sidePanelSensitivity = prefs.getInt("gamespace_sidepanel_sensitivity", 65).coerceIn(20, 100)
                }
                "gamespace_sidepanel_length" -> {
                    sidePanelLength = prefs.getInt("gamespace_sidepanel_length", 50).coerceIn(20, 100)
                }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column {
            Text(
                text = stringResource(R.string.sidepanels_title),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface
            )
            Text(
                text = stringResource(R.string.sidepanel_settings_desc),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }

        CustomizeSidePanelSection(
            sidePanelSide = sidePanelSide,
            initialSensitivity = sidePanelSensitivity,
            initialLength = sidePanelLength,
            onSideChanged = {
                sidePanelSide = it
                prefs.edit().putString("gamespace_sidepanel_side", it).apply()
            },
            onSensitivityCommitted = {
                sidePanelSensitivity = it
                prefs.edit().putInt("gamespace_sidepanel_sensitivity", it).apply()
            },
            onLengthCommitted = {
                sidePanelLength = it
                prefs.edit().putInt("gamespace_sidepanel_length", it).apply()
            }
        )
    }
}

@Composable
internal fun CustomizeSidePanelSection(
    sidePanelSide: String,
    initialSensitivity: Int,
    initialLength: Int,
    onSideChanged: (String) -> Unit,
    onSensitivityCommitted: (Int) -> Unit,
    onLengthCommitted: (Int) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var sliderSensitivity by remember(initialSensitivity) { mutableIntStateOf(initialSensitivity) }
    var sliderLength by remember(initialLength) { mutableIntStateOf(initialLength) }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = scheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.GridView,
                                contentDescription = null,
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.sidepanel_customize_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.sidepanel_customize_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Left Column: Pinned Edge Position
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.sidepanel_edge_position),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val sideOptions = listOf(
                            "left" to stringResource(R.string.sidepanel_side_left),
                            "right" to stringResource(R.string.sidepanel_side_right)
                        )
                        sideOptions.forEach { (sideKey, title) ->
                            val selected = sidePanelSide == sideKey
                            val cornerPercent by animateIntAsState(
                                targetValue = if (selected) 28 else 18,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioLowBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                ),
                                label = "SidePanelEdgeCorner"
                            )
                            val cardShape = RoundedCornerShape(percent = cornerPercent)
                            Surface(
                                shape = cardShape,
                                color = if (selected) scheme.primaryContainer else scheme.surfaceContainerHighest,
                                contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .gamepadFocusOutline(
                                        shape = cardShape,
                                        register = true,
                                        onActivate = { onSideChanged(sideKey) }
                                    )
                                    .clip(cardShape)
                                    .focusProperties { canFocus = false }
                                    .clickable { onSideChanged(sideKey) }
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = scheme.surfaceContainerLow,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(40.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .align(
                                                        if (sideKey == "left") Alignment.CenterStart
                                                        else Alignment.CenterEnd
                                                    )
                                                    .width(5.dp)
                                                    .height((11f + (sliderLength / 100f) * 16f).dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (selected) scheme.primary else scheme.onSurfaceVariant
                                                    )
                                            )
                                            Icon(
                                                imageVector = if (sideKey == "left") {
                                                    Icons.Rounded.ChevronRight
                                                } else {
                                                    Icons.AutoMirrored.Rounded.ArrowBack
                                                },
                                                contentDescription = null,
                                                tint = if (selected) scheme.primary else scheme.onSurfaceVariant,
                                                modifier = Modifier
                                                    .align(
                                                        if (sideKey == "left") Alignment.CenterStart
                                                        else Alignment.CenterEnd
                                                    )
                                                    .padding(
                                                        start = if (sideKey == "left") 8.dp else 0.dp,
                                                        end = if (sideKey == "right") 8.dp else 0.dp
                                                    )
                                                    .size(16.dp)
                                            )
                                        }
                                    }

                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                // Right Column: Swipe-In Sensitivity
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.sidepanel_sensitivity),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface
                        )
                        Text(
                            text = "${sliderSensitivity}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.primary
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = scheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val presets = listOf(
                                    stringResource(R.string.sidepanel_sens_less) to 35,
                                    stringResource(R.string.sidepanel_sens_balanced) to 65,
                                    stringResource(R.string.sidepanel_sens_more) to 90
                                )
                                presets.forEach { (label, targetVal) ->
                                    val selected = when (targetVal) {
                                        35 -> sliderSensitivity <= 45
                                        90 -> sliderSensitivity >= 80
                                        else -> sliderSensitivity in 46..79
                                    }
                                    val pillRadius by animateIntAsState(
                                        targetValue = if (selected) 50 else 26,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioLowBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        ),
                                        label = "SensPresetRadius"
                                    )
                                    val pillShape = RoundedCornerShape(percent = pillRadius)
                                    val selectSensPreset = {
                                        sliderSensitivity = targetVal
                                        onSensitivityCommitted(targetVal)
                                    }
                                    Surface(
                                        shape = pillShape,
                                        color = if (selected) scheme.primary else scheme.surfaceContainerLow,
                                        contentColor = if (selected) scheme.onPrimary else scheme.onSurface,
                                        modifier = Modifier
                                            .weight(1f)
                                            .gamepadFocusOutline(
                                                shape = pillShape,
                                                register = true,
                                                onActivate = selectSensPreset
                                            )
                                            .clip(pillShape)
                                            .focusProperties { canFocus = false }
                                            .clickable(onClick = selectSensPreset)
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            ZenithSlider(
                                value = sliderSensitivity.toFloat(),
                                onValueChange = { raw ->
                                    val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(20, 100)
                                    if (snapped != sliderSensitivity) {
                                        sliderSensitivity = snapped
                                    }
                                },
                                onValueChangeFinished = {
                                    onSensitivityCommitted(sliderSensitivity)
                                },
                                valueRange = 20f..100f,
                                steps = 15,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(28.dp)
                            )
                        }
                    }
                }
            }

            // Bottom Row: Edge Bar Length (Dynamically scaled to screen size)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.sidepanel_edge_length),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    Text(
                        text = "${sliderLength}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = scheme.primary
                    )
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = scheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val lengthPresets = listOf(
                                stringResource(R.string.sidepanel_length_compact) to 30,
                                stringResource(R.string.sidepanel_length_balanced) to 50,
                                stringResource(R.string.sidepanel_length_long) to 80
                            )
                            lengthPresets.forEach { (label, targetVal) ->
                                val selected = when (targetVal) {
                                    30 -> sliderLength <= 38
                                    80 -> sliderLength >= 68
                                    else -> sliderLength in 39..67
                                }
                                val pillRadius by animateIntAsState(
                                    targetValue = if (selected) 50 else 26,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioLowBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    ),
                                    label = "LengthPresetRadius"
                                )
                                val pillShape = RoundedCornerShape(percent = pillRadius)
                                val selectLengthPreset = {
                                    sliderLength = targetVal
                                    onLengthCommitted(targetVal)
                                }
                                Surface(
                                    shape = pillShape,
                                    color = if (selected) scheme.primary else scheme.surfaceContainerLow,
                                    contentColor = if (selected) scheme.onPrimary else scheme.onSurface,
                                    modifier = Modifier
                                        .weight(1f)
                                        .gamepadFocusOutline(
                                            shape = pillShape,
                                            register = true,
                                            onActivate = selectLengthPreset
                                        )
                                        .clip(pillShape)
                                        .focusProperties { canFocus = false }
                                        .clickable(onClick = selectLengthPreset)
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        ZenithSlider(
                            value = sliderLength.toFloat(),
                            onValueChange = { raw ->
                                val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(20, 100)
                                if (snapped != sliderLength) {
                                    sliderLength = snapped
                                }
                            },
                            onValueChangeFinished = {
                                onLengthCommitted(sliderLength)
                            },
                            valueRange = 20f..100f,
                            steps = 15,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp)
                        )
                    }
                }
            }
        }
    }
}
