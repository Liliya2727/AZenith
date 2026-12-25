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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import zx.azenith.R
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.gamepadFocusOutline
import zx.azenith.ui.sidepanel.PerAppColorSchemeConfig
import zx.azenith.ui.sidepanel.PerAppColorSchemeHeroIllustration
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

    val isCustomMode = selectedPreset == ColorPreset.CUSTOM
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
            subtitle = "Per-App Color Scheme",
            onBackClick = onBackClick
        )

        PerAppColorSchemeHeroIllustration(activeCount = if (cfg.isModified) 1 else 0)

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
                    Surface(
                        shape = presetShape,
                        color = if (isSelected) scheme.primaryContainer else Color.Transparent,
                        contentColor = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .gamepadFocusOutline(
                                shape = presetShape,
                                register = true,
                                onActivate = {
                                    selectedPreset = preset
                                    if (preset == ColorPreset.CUSTOM) {
                                        persistConfig(cfg.copy(visualFilter = "custom"))
                                    } else {
                                        persistConfig(cfg.withPreset(colorPresetToFilterId(preset)))
                                    }
                                }
                            )
                            .clip(presetShape)
                            .focusProperties { canFocus = false }
                            .clickable {
                                selectedPreset = preset
                                if (preset == ColorPreset.CUSTOM) {
                                    persistConfig(cfg.copy(visualFilter = "custom"))
                                } else {
                                    persistConfig(cfg.withPreset(colorPresetToFilterId(preset)))
                                }
                            }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(vertical = 12.dp)
                        ) {
                            Text(
                                text = stringResource(preset.labelRes),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            )
                        }
                    }
                }
            }
        }

        SidepanelSectionLabel(stringResource(R.string.color_scheme))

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
                    enabled = isCustomMode,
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
                    enabled = isCustomMode,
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
                    enabled = isCustomMode,
                    onValueChange = { v ->
                        selectedPreset = ColorPreset.CUSTOM
                        cfg = cfg.copy(
                            visualFilter = "custom",
                            rgbBlue = (v / 10f).roundToInt().coerceIn(0, 200)
                        )
                    },
                    onFinish = { persistConfig(cfg.copy(visualFilter = "custom")) }
                )
            }
        }

        SidepanelSectionLabel(stringResource(R.string.color_saturation))

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = scheme.surfaceContainerHigh.copy(alpha = 0.85f),
            modifier = Modifier.fillMaxWidth()
        ) {
            ColorSliderItem(
                label = stringResource(R.string.color_saturation),
                summary = stringResource(R.string.color_saturation_desc),
                value = (cfg.saturation * 10f).coerceIn(0f, 2000f),
                accentColor = scheme.primary,
                enabled = isCustomMode,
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
