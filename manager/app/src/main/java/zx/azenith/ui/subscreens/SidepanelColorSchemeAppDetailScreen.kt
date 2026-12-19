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

@file:OptIn(ExperimentalMaterial3Api::class)

package zx.azenith.ui.subscreens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlin.math.roundToInt
import zx.azenith.R
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.sidepanel.PerAppColorSchemeConfig
import zx.azenith.ui.sidepanel.PerAppColorSchemeHeroIllustration
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore
import zx.azenith.ui.sidepanel.normalizeColorFilterId
import zx.azenith.ui.navigation.safePopBackStack

internal fun colorPresetToFilterId(preset: ColorPreset): String = when (preset) {
    ColorPreset.DEFAULT -> "default"
    ColorPreset.VIVID -> "vivid"
    ColorPreset.WARM -> "warm"
    ColorPreset.COOL -> "cool"
    ColorPreset.AMOLED -> "amoled"
    ColorPreset.CUSTOM -> "custom"
}

internal fun filterIdToColorPreset(filterId: String?): ColorPreset = when (normalizeColorFilterId(filterId)) {
    "default" -> ColorPreset.DEFAULT
    "vivid" -> ColorPreset.VIVID
    "warm" -> ColorPreset.WARM
    "cool" -> ColorPreset.COOL
    "amoled" -> ColorPreset.AMOLED
    else -> ColorPreset.CUSTOM
}

@Composable
fun SidepanelColorSchemeAppDetailScreen(
    navController: NavController,
    packageName: String
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val rightListState = rememberLazyListState()
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    val appLabel = remember(packageName) { ZXSidePanelConfigStore.resolveAppLabel(context, packageName) }
    var cfg by remember(packageName) {
        mutableStateOf(ZXSidePanelConfigStore.loadPerAppColorSchemeConfig(prefs, packageName))
    }
    var selectedPreset by remember(packageName) {
        mutableStateOf(filterIdToColorPreset(cfg.visualFilter))
    }

    fun persistConfig(next: PerAppColorSchemeConfig) {
        cfg = next
        // Persist only; do not apply live SurfaceFlinger colors from Manager.
        ZXSidePanelConfigStore.savePerAppColorSchemeConfig(prefs, packageName, next)
    }

    val isCustomMode = selectedPreset == ColorPreset.CUSTOM

    RegisterGamepadActions(
        enabled = true,
        onBack = { navController.safePopBackStack(); true },
        scrollState = if (isLandscape) rightListState else listState
    )

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AboutTopAppBar(
                title = appLabel,
                onBack = { navController.safePopBackStack() },
                scrollBehavior = scrollBehavior
            )
        },
        contentColor = ScaffoldContentColor(),
        containerColor = ScaffoldContainerColor(MaterialTheme.colorScheme.surface)
    ) { innerPadding ->
        val bottomPad = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val detailItems: LazyListScope.() -> Unit = {
            item { SidepanelColorSectionLabel(stringResource(R.string.presets)) }

            item {
                PresetSelectorItem(
                    currentPreset = selectedPreset,
                    onPresetSelected = { preset ->
                        selectedPreset = preset
                        if (preset == ColorPreset.CUSTOM) {
                            persistConfig(cfg.copy(visualFilter = "custom"))
                        } else {
                            persistConfig(cfg.withPreset(colorPresetToFilterId(preset)))
                        }
                    }
                )
            }

            item { SidepanelColorSectionLabel(stringResource(R.string.color_scheme)) }

            item {
                ExpressiveList(
                    content = listOf(
                        {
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
                        },
                        {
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
                        },
                        {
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
                    )
                )
            }

            item { SidepanelColorSectionLabel(stringResource(R.string.color_saturation)) }

            item {
                ExpressiveList(
                    content = listOf(
                        {
                            ColorSliderItem(
                                label = stringResource(R.string.color_saturation),
                                summary = stringResource(R.string.color_saturation_desc),
                                value = (cfg.saturation * 10f).coerceIn(0f, 2000f),
                                accentColor = MaterialTheme.colorScheme.primary,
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
                    )
                )
            }
        }

        if (isLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight()
                        .hazePageSource(),
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        bottom = bottomPad
                    ),
                    verticalArrangement = Arrangement.Center
                ) {
                    item {
                        PerAppColorSchemeHeroIllustration(activeCount = if (cfg.isModified) 1 else 0)
                    }
                }

                LazyColumn(
                    state = rightListState,
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight()
                        .hazePageSource()
                        .gamepadScreenEntry(scopeKey = "subscreen:sidepanel_color_app_detail"),
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        bottom = bottomPad
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    detailItems()
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .hazePageSource()
                    .gamepadScreenEntry(scopeKey = "subscreen:sidepanel_color_app_detail"),
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    start = 16.dp,
                    end = 16.dp,
                    bottom = bottomPad
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    PerAppColorSchemeHeroIllustration(activeCount = if (cfg.isModified) 1 else 0)
                }
                detailItems()
            }
        }
    }
}

@Composable
private fun SidepanelColorSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
    )
}
