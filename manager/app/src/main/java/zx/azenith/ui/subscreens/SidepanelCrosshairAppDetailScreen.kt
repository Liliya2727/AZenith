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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlin.math.roundToInt
import zx.azenith.R
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.ZenithSlider
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.navigation.safePopBackStack
import zx.azenith.ui.sidepanel.CrosshairReticleCanvas
import zx.azenith.ui.sidepanel.SidePanelCrosshairState
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore
import zx.azenith.ui.theme.azShape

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
        targetValue = if (ch.enabled) 1f else 0.48f,
        animationSpec = tween(durationMillis = 260),
        label = "CrosshairDetailContentAlpha"
    )
    val isDefaultGeometry = ch.size.roundToInt() == 28 &&
        ((ch.thickness * 2f).roundToInt() == 6) &&
        ch.gap.roundToInt() == 6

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
            val statusBg by animateColorAsState(
                targetValue = if (ch.enabled) scheme.primaryContainer else scheme.surfaceContainerHigh,
                animationSpec = tween(220),
                label = "CrosshairStatusBg"
            )
            val statusFg by animateColorAsState(
                targetValue = if (ch.enabled) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                animationSpec = tween(220),
                label = "CrosshairStatusFg"
            )
            Surface(
                shape = azShape(26.dp),
                color = scheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(164.dp)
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
                                label = "CrosshairStatusLabel"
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
        }

        val detailItems: LazyListScope.() -> Unit = {
            item {
                val heroBg by animateColorAsState(
                    targetValue = if (ch.enabled) scheme.primaryContainer else scheme.surfaceContainerLow,
                    animationSpec = tween(220),
                    label = "EnableCrosshairBg"
                )
                val heroTitleColor by animateColorAsState(
                    targetValue = if (ch.enabled) scheme.onPrimaryContainer else scheme.onSurface,
                    animationSpec = tween(220),
                    label = "EnableCrosshairTitle"
                )
                val heroSubColor by animateColorAsState(
                    targetValue = if (ch.enabled) scheme.onPrimaryContainer.copy(alpha = 0.78f) else scheme.onSurfaceVariant,
                    animationSpec = tween(220),
                    label = "EnableCrosshairSub"
                )
                val iconBg by animateColorAsState(
                    targetValue = if (ch.enabled) scheme.primary.copy(alpha = 0.16f) else scheme.surfaceContainerHigh,
                    animationSpec = tween(220),
                    label = "EnableCrosshairIconBg"
                )
                Surface(
                    shape = azShape(22.dp),
                    color = heroBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(azShape(22.dp))
                        .clickable { updateCh { it.copy(enabled = !it.enabled) } }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            shape = azShape(14.dp),
                            color = iconBg,
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.MyLocation,
                                    contentDescription = null,
                                    tint = heroTitleColor,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.crosshair_enable_title),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = heroTitleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.crosshair_enable_desc, appLabel),
                                style = MaterialTheme.typography.bodySmall,
                                color = heroSubColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = ch.enabled,
                            onCheckedChange = { v -> updateCh { it.copy(enabled = v) } },
                            thumbContent = {
                                Icon(
                                    imageVector = if (ch.enabled) Icons.Rounded.Check else Icons.Rounded.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    }
                }
            }

            item {
                CrosshairSectionLabel(stringResource(R.string.crosshair_reticle_color))
                Surface(
                    shape = azShape(22.dp),
                    color = scheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(animatedContentAlpha)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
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
                                label = "ColorSwatchScale"
                            )
                            val checkTint = if (swatch.luminance() > 0.45f) Color(0xFF141218) else Color.White
                            Surface(
                                shape = CircleShape,
                                color = swatch,
                                modifier = Modifier
                                    .size(36.dp)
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
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                CrosshairSectionLabel(stringResource(R.string.crosshair_layers_style))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(animatedContentAlpha),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CrosshairLayerCard(
                            icon = Icons.Rounded.FiberManualRecord,
                            title = stringResource(R.string.crosshair_layer_dot),
                            checked = ch.showDot,
                            enabled = ch.enabled,
                            onClick = { toggleLayer("showDot") },
                            modifier = Modifier.weight(1f)
                        )
                        CrosshairLayerCard(
                            icon = Icons.Rounded.Add,
                            title = stringResource(R.string.crosshair_layer_cross),
                            checked = ch.showCross,
                            enabled = ch.enabled,
                            onClick = { toggleLayer("showCross") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CrosshairLayerCard(
                            icon = Icons.Rounded.RadioButtonUnchecked,
                            title = stringResource(R.string.crosshair_layer_circle),
                            checked = ch.showCircle,
                            enabled = ch.enabled,
                            onClick = { toggleLayer("showCircle") },
                            modifier = Modifier.weight(1f)
                        )
                        CrosshairLayerCard(
                            icon = Icons.Rounded.KeyboardArrowUp,
                            title = stringResource(R.string.crosshair_layer_angle),
                            checked = ch.showAngle,
                            enabled = ch.enabled,
                            onClick = { toggleLayer("showAngle") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    CrosshairLayerCard(
                        icon = Icons.Rounded.CropSquare,
                        title = stringResource(R.string.crosshair_layer_outline),
                        subtitle = stringResource(R.string.crosshair_layer_outline_desc),
                        checked = ch.outline,
                        enabled = ch.enabled,
                        onClick = { updateCh { it.copy(outline = !it.outline) } },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 34.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CrosshairSectionLabel(stringResource(R.string.crosshair_geometry))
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
                Spacer(Modifier.height(2.dp))
                ExpressiveList(
                    content = listOf(
                        {
                            CrosshairGeometrySliderItem(
                                label = stringResource(R.string.crosshair_size),
                                valueText = "${ch.size.roundToInt()}dp",
                                value = ch.size,
                                valueRange = 8f..56f,
                                enabled = ch.enabled,
                                alpha = animatedContentAlpha,
                                onValueChange = { v -> updateCh { it.copy(size = v.coerceIn(8f, 56f)) } }
                            )
                        },
                        {
                            CrosshairGeometrySliderItem(
                                label = stringResource(R.string.crosshair_thickness),
                                valueText = if (ch.thickness % 1f == 0f) "${ch.thickness.roundToInt()}dp" else "${ch.thickness}dp",
                                value = ch.thickness,
                                valueRange = 1f..8f,
                                enabled = ch.enabled,
                                alpha = animatedContentAlpha,
                                onValueChange = { v ->
                                    updateCh {
                                        it.copy(thickness = ((v * 2f).roundToInt() / 2f).coerceIn(1f, 8f))
                                    }
                                }
                            )
                        },
                        {
                            CrosshairGeometrySliderItem(
                                label = stringResource(R.string.crosshair_center_gap),
                                valueText = "${ch.gap.roundToInt()}dp",
                                value = ch.gap,
                                valueRange = 0f..28f,
                                enabled = ch.enabled,
                                alpha = animatedContentAlpha,
                                onValueChange = { v -> updateCh { it.copy(gap = v.coerceIn(0f, 28f)) } }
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
                    .gamepadScreenEntry(scopeKey = "subscreen:sidepanel_crosshair_app_detail"),
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    start = 16.dp,
                    end = 16.dp,
                    bottom = bottomPad
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item { preview() }
                detailItems()
            }
        }
    }
}

@Composable
private fun CrosshairSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 10.dp, bottom = 6.dp, top = 4.dp)
    )
}

@Composable
private fun CrosshairLayerCard(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    val scheme = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = if (checked) scheme.secondaryContainer else scheme.surfaceContainerLow,
        animationSpec = tween(200),
        label = "LayerCardBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (checked) scheme.onSecondaryContainer else scheme.onSurface,
        animationSpec = tween(200),
        label = "LayerCardFg"
    )
    val iconBg by animateColorAsState(
        targetValue = if (checked) scheme.primary.copy(alpha = 0.16f) else scheme.surfaceContainerHigh,
        animationSpec = tween(200),
        label = "LayerCardIconBg"
    )

    Surface(
        shape = azShape(18.dp),
        color = containerColor,
        modifier = modifier
            .clip(azShape(18.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = iconBg,
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (checked) scheme.primary else scheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (checked) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun CrosshairGeometrySliderItem(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    alpha: Float,
    onValueChange: (Float) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(alpha)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = scheme.surfaceContainerHigh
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
