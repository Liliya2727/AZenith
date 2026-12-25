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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlin.math.roundToInt
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.ExpressiveSwitchItem
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.ZenithSlider
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.sidepanel.CrosshairReticleCanvas
import zx.azenith.ui.sidepanel.SidePanelCrosshairState
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore
import zx.azenith.ui.navigation.safePopBackStack

@Composable
fun SidepanelCrosshairAppDetailScreen(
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

    val scheme = MaterialTheme.colorScheme
    val animatedContentAlpha by animateFloatAsState(
        targetValue = if (ch.enabled) 1f else 0.5f,
        animationSpec = tween(durationMillis = 300),
        label = "CrosshairDetailContentAlpha"
    )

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
        val preview: @Composable () -> Unit = {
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
        }
        val detailItems: LazyListScope.() -> Unit = {
            item {
                ExpressiveList(
                    content = listOf(
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.MyLocation,
                                title = "Enable Crosshair",
                                summary = "Show reticle overlay in $appLabel",
                                checked = ch.enabled,
                                onCheckedChange = { v -> updateCh { it.copy(enabled = v) } }
                            )
                        }
                    )
                )
            }

            item {
                ExpressiveList(
                    content = listOf(
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.Tune,
                                title = "Outline",
                                summary = "Dark border around reticle for visibility",
                                checked = ch.outline,
                                enabled = ch.enabled,
                                onCheckedChange = { v -> updateCh { it.copy(outline = v) } }
                            )
                        }
                    )
                )
            }

            item {
                ExpressiveList(
                    title = "Reticle Color & Layers",
                    content = listOf(
                        {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(animatedContentAlpha)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    colorPresets.forEach { hex ->
                                        val selected = ch.colorHex.equals(hex, ignoreCase = true)
                                        val swatch = Color(android.graphics.Color.parseColor(hex))
                                        Surface(
                                            shape = CircleShape,
                                            color = swatch,
                                            border = BorderStroke(
                                                width = if (selected) 3.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .clickable(enabled = ch.enabled) {
                                                    updateCh { it.copy(colorHex = hex, enabled = true) }
                                                }
                                        ) {}
                                    }
                                }
                            }
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.Tune,
                                title = "Center dot",
                                summary = "Draw the center dot layer",
                                checked = ch.showDot,
                                enabled = ch.enabled,
                                onCheckedChange = { toggleLayer("showDot") }
                            )
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.Tune,
                                title = "Cross lines",
                                summary = "Draw the crosshair lines",
                                checked = ch.showCross,
                                enabled = ch.enabled,
                                onCheckedChange = { toggleLayer("showCross") }
                            )
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.Tune,
                                title = "Circle ring",
                                summary = "Draw the circle ring layer",
                                checked = ch.showCircle,
                                enabled = ch.enabled,
                                onCheckedChange = { toggleLayer("showCircle") }
                            )
                        },
                        {
                            ExpressiveSwitchItem(
                                icon = Icons.Rounded.Tune,
                                title = "Angle chevron",
                                summary = "Draw the angle chevron layer",
                                checked = ch.showAngle,
                                enabled = ch.enabled,
                                onCheckedChange = { toggleLayer("showAngle") }
                            )
                        }
                    )
                )
            }

            item {
                ExpressiveList(
                    title = "Geometry",
                    content = listOf(
                        {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(animatedContentAlpha)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Size", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${ch.size.roundToInt()}dp",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                ZenithSlider(
                                    value = ch.size,
                                    onValueChange = { v -> updateCh { it.copy(size = v.coerceIn(8f, 56f)) } },
                                    onValueChangeFinished = {},
                                    valueRange = 8f..56f,
                                    enabled = ch.enabled
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Thickness", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        if (ch.thickness % 1f == 0f) "${ch.thickness.roundToInt()}dp" else "${ch.thickness}dp",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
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
                                    Text("Center Gap", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${ch.gap.roundToInt()}dp",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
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
                    item { preview() }
                }

                LazyColumn(
                    state = rightListState,
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight()
                        .hazePageSource()
                        .gamepadScreenEntry(scopeKey = "subscreen:sidepanel_crosshair_app_detail"),
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        bottom = bottomPad
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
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
                    .gamepadScreenEntry(scopeKey = "subscreen:sidepanel_crosshair_app_detail"),
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    start = 16.dp,
                    end = 16.dp,
                    bottom = bottomPad
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item { preview() }
                detailItems()
            }
        }
    }
}
