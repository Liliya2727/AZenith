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
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlin.math.roundToInt
import zx.azenith.R
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.gamepadFocusOutline
import zx.azenith.ui.sidepanel.PerAppColorSchemeConfig
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore
import zx.azenith.ui.subscreens.ColorPreset
import zx.azenith.ui.subscreens.ColorSliderItem
import zx.azenith.ui.subscreens.colorPresetToFilterId
import zx.azenith.ui.subscreens.filterIdToColorPreset

@Composable
internal fun GameSpaceSidepanelColorDetail(
    prefs: SharedPreferences,
    packageName: String,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val appLabel = remember(packageName) { ZXSidePanelConfigStore.resolveAppLabel(context, packageName) }
    var cfg by remember(packageName) {
        mutableStateOf(ZXSidePanelConfigStore.loadPerAppColorSchemeConfig(prefs, packageName))
    }
    var selectedPreset by remember(packageName) {
        mutableStateOf(filterIdToColorPreset(cfg.visualFilter))
    }

    fun persistConfig(next: PerAppColorSchemeConfig) {
        cfg = next
        // Persist only; do not apply live SurfaceFlinger colors from GameSpace.
        ZXSidePanelConfigStore.savePerAppColorSchemeConfig(prefs, packageName, next)
    }

    val detailScroll = rememberScrollState()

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
            subtitle = stringResource(R.string.colorscheme_per_app_title),
            onBackClick = onBackClick
        )

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = scheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = R.drawable.schemeillust,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.5f to Color.Transparent,
                                1.0f to scheme.surfaceContainerLowest.copy(alpha = 0.88f)
                            )
                        )
                )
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
                        color = scheme.primaryContainer.copy(alpha = 0.94f),
                        modifier = Modifier.animateContentSize()
                    ) {
                        AnimatedContent(
                            targetState = selectedPreset,
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                            label = "GameSpaceColorPresetBadge"
                        ) { preset ->
                            Text(
                                text = stringResource(preset.labelRes),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = scheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = scheme.surfaceContainerHigh.copy(alpha = 0.88f)
                    ) {
                        Text(
                            text = "R ${cfg.rgbRed * 10} · G ${cfg.rgbGreen * 10} · B ${cfg.rgbBlue * 10} · S ${cfg.saturation * 10}",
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

        SidepanelSectionLabel(stringResource(R.string.presets))

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = scheme.surfaceContainerHigh.copy(alpha = 0.85f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ColorPreset.entries.forEach { preset ->
                    val isSelected = selectedPreset == preset
                    val presetShape = RoundedCornerShape(14.dp)
                    val bgColor by animateColorAsState(
                        targetValue = if (isSelected) scheme.primaryContainer else Color.Transparent,
                        animationSpec = tween(200),
                        label = "GameSpacePresetBg"
                    )
                    val fgColor by animateColorAsState(
                        targetValue = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                        animationSpec = tween(200),
                        label = "GameSpacePresetFg"
                    )
                    val dots = when (preset) {
                        ColorPreset.DEFAULT -> listOf(Color(0xFFEF5350), Color(0xFF66BB6A), Color(0xFF42A5F5))
                        ColorPreset.VIVID -> listOf(Color(0xFFFF5252), Color(0xFF4CAF50), Color(0xFF29B6F6))
                        ColorPreset.WARM -> listOf(Color(0xFFFF8A65), Color(0xFFFFCA28), Color(0xFF90CAF9))
                        ColorPreset.COOL -> listOf(Color(0xFFE57373), Color(0xFF4DD0E1), Color(0xFF42A5F5))
                        ColorPreset.AMOLED -> listOf(Color(0xFFEC407A), Color(0xFF66BB6A), Color(0xFF5C6BC0))
                        ColorPreset.CUSTOM -> listOf(scheme.primary, scheme.secondary, scheme.tertiary)
                    }
                    val selectPreset = {
                        selectedPreset = preset
                        if (preset == ColorPreset.CUSTOM) {
                            persistConfig(cfg.copy(visualFilter = "custom"))
                        } else {
                            persistConfig(cfg.withPreset(colorPresetToFilterId(preset)))
                        }
                    }
                    Surface(
                        shape = presetShape,
                        color = bgColor,
                        contentColor = fgColor,
                        modifier = Modifier
                            .weight(1f)
                            .gamepadFocusOutline(
                                shape = presetShape,
                                register = true,
                                onActivate = selectPreset
                            )
                            .clip(presetShape)
                            .focusProperties { canFocus = false }
                            .clickable(onClick = selectPreset)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                dots.forEach { dot ->
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(dot)
                                    )
                                }
                            }
                            Text(
                                text = stringResource(preset.labelRes),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                ),
                                maxLines = 1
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
            SidepanelSectionLabel(stringResource(R.string.color_scheme))
            AnimatedVisibility(
                visible = cfg.isModified,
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
                            selectedPreset = ColorPreset.DEFAULT
                            persistConfig(PerAppColorSchemeConfig())
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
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

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = scheme.surfaceContainerHigh.copy(alpha = 0.85f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                ColorSliderItem(
                    label = stringResource(R.string.color_red),
                    summary = stringResource(R.string.color_red_desc),
                    value = (cfg.rgbRed * 10f).coerceIn(0f, 2000f),
                    accentColor = Color(0xFFEF5350),
                    enabled = true,
                    onValueChange = { v ->
                        selectedPreset = ColorPreset.CUSTOM
                        cfg = cfg.copy(
                            visualFilter = "custom",
                            rgbRed = (v / 10f).roundToInt().coerceIn(0, 200)
                        )
                    },
                    onFinish = { persistConfig(cfg.copy(visualFilter = "custom")) }
                )
                HorizontalDivider(
                    color = scheme.outlineVariant.copy(alpha = 0.35f),
                    thickness = 1.dp
                )
                ColorSliderItem(
                    label = stringResource(R.string.color_green),
                    summary = stringResource(R.string.color_green_desc),
                    value = (cfg.rgbGreen * 10f).coerceIn(0f, 2000f),
                    accentColor = Color(0xFF66BB6A),
                    enabled = true,
                    onValueChange = { v ->
                        selectedPreset = ColorPreset.CUSTOM
                        cfg = cfg.copy(
                            visualFilter = "custom",
                            rgbGreen = (v / 10f).roundToInt().coerceIn(0, 200)
                        )
                    },
                    onFinish = { persistConfig(cfg.copy(visualFilter = "custom")) }
                )
                HorizontalDivider(
                    color = scheme.outlineVariant.copy(alpha = 0.35f),
                    thickness = 1.dp
                )
                ColorSliderItem(
                    label = stringResource(R.string.color_blue),
                    summary = stringResource(R.string.color_blue_desc),
                    value = (cfg.rgbBlue * 10f).coerceIn(0f, 2000f),
                    accentColor = Color(0xFF42A5F5),
                    enabled = true,
                    onValueChange = { v ->
                        selectedPreset = ColorPreset.CUSTOM
                        cfg = cfg.copy(
                            visualFilter = "custom",
                            rgbBlue = (v / 10f).roundToInt().coerceIn(0, 200)
                        )
                    },
                    onFinish = { persistConfig(cfg.copy(visualFilter = "custom")) }
                )
                HorizontalDivider(
                    color = scheme.outlineVariant.copy(alpha = 0.35f),
                    thickness = 1.dp
                )
                ColorSliderItem(
                    label = stringResource(R.string.color_saturation),
                    summary = stringResource(R.string.color_saturation_desc),
                    value = (cfg.saturation * 10f).coerceIn(0f, 2000f),
                    accentColor = scheme.primary,
                    enabled = true,
                    onValueChange = { v ->
                        selectedPreset = ColorPreset.CUSTOM
                        cfg = cfg.copy(
                            visualFilter = "custom",
                            saturation = (v / 10f).roundToInt().coerceIn(0, 200)
                        )
                    },
                    onFinish = { persistConfig(cfg.copy(visualFilter = "custom")) }
                )
            }
        }
    }
}

@Composable
internal fun SidepanelSectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp
        ),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )
}
