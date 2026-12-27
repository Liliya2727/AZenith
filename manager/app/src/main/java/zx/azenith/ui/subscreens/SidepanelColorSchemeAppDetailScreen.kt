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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import kotlin.math.roundToInt
import zx.azenith.R
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.navigation.safePopBackStack
import zx.azenith.ui.sidepanel.PerAppColorSchemeConfig
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore
import zx.azenith.ui.sidepanel.normalizeColorFilterId
import zx.azenith.ui.theme.azShape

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

    val onResetAll: () -> Unit = {
        selectedPreset = ColorPreset.DEFAULT
        persistConfig(PerAppColorSchemeConfig())
    }

    val colorScheme = MaterialTheme.colorScheme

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
        val bottomPad = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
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

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SidepanelColorSectionLabel(stringResource(R.string.color_scheme))
                    AnimatedVisibility(
                        visible = cfg.isModified,
                        enter = fadeIn(tween(180)),
                        exit = fadeOut(tween(140))
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.secondaryContainer,
                            contentColor = colorScheme.onSecondaryContainer,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onResetAll)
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
            }

            item {
                ExpressiveList(
                    content = listOf(
                        {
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
                        },
                        {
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
                        },
                        {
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
                        },
                        {
                            ColorSliderItem(
                                label = stringResource(R.string.color_saturation),
                                summary = stringResource(R.string.color_saturation_desc),
                                value = (cfg.saturation * 10f).coerceIn(0f, 2000f),
                                accentColor = colorScheme.primary,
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
                        PerAppColorHeroCard(
                            activePreset = selectedPreset,
                            cfg = cfg,
                            height = null,
                            modifier = Modifier.fillParentMaxHeight(0.82f)
                        )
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
                    )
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
                )
            ) {
                item {
                    PerAppColorHeroCard(
                        activePreset = selectedPreset,
                        cfg = cfg,
                        height = 196.dp
                    )
                }
                detailItems()
            }
        }
    }
}

@Composable
private fun PerAppColorHeroCard(
    activePreset: ColorPreset,
    cfg: PerAppColorSchemeConfig,
    height: Dp?,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (height != null) Modifier.height(height) else Modifier),
        shape = azShape(26.dp),
        color = colorScheme.surfaceContainerLow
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
                            0.55f to Color.Transparent,
                            1.0f to colorScheme.surfaceContainerLowest.copy(alpha = 0.88f)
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
                    color = colorScheme.primaryContainer.copy(alpha = 0.94f),
                    modifier = Modifier.animateContentSize()
                ) {
                    AnimatedContent(
                        targetState = activePreset,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                        label = "PerAppColorPresetBadge"
                    ) { preset ->
                        Text(
                            text = stringResource(preset.labelRes),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
                ) {
                    Text(
                        text = "R ${cfg.rgbRed * 10} · G ${cfg.rgbGreen * 10} · B ${cfg.rgbBlue * 10} · S ${cfg.saturation * 10}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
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
        modifier = Modifier.padding(
            start = 12.dp,
            end = 12.dp,
            top = 16.dp,
            bottom = 8.dp
        )
    )
}
