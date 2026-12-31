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

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package zx.azenith.ui.subscreens

import zx.azenith.ipc.AZenithIpcClient
import zx.azenith.ui.theme.azShape

import zx.azenith.ui.navigation.safePopBackStack
import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.WindowManager
import android.widget.Toast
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.topjohnwu.superuser.Shell
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import zx.azenith.R
import zx.azenith.ui.component.*
import zx.azenith.ui.util.ConfigUtils
import zx.azenith.ui.component.ZenithSlider

enum class ColorPreset(
    val labelRes: Int,
    val r: Float,
    val g: Float,
    val b: Float,
    val s: Float
) {
    DEFAULT(R.string.default_label, 1000f, 1000f, 1000f, 1000f),
    VIVID(R.string.color_preset_vivid, 1000f, 1000f, 1000f, 1250f),
    WARM(R.string.color_preset_warm, 1050f, 1000f, 950f, 1100f),
    COOL(R.string.color_preset_cool, 950f, 950f, 1050f, 1000f),
    AMOLED(R.string.color_preset_amoled, 1020f, 1020f, 1020f, 1150f),
    CUSTOM(R.string.custom, -1f, -1f, -1f, -1f)
}

/**
 * Which LazyColumn item holds each searchable row, so a search result can scroll
 * to it. Positional: the lists are built inline and the rows carry no keys.
 *
 * Portrait is one list: illustration(0) presets title(1) presets(2)
 * scheme title(3) channels(4) info(5).
 */
private val COLORS_ROW_ITEMS: Map<String, Int> = mapOf(
    "colors.presets" to 1,
    "colors.red" to 4,
    "colors.green" to 4,
    "colors.blue" to 4,
    "colors.saturation" to 4
)

/**
 * Landscape splits the screen in two lists, so each has its own index space.
 * Left: illustration(0) — no searchable rows.
 * Right: presets title(0) presets(1) scheme title(2) channels(3) info(4).
 */
private val COLORS_LEFT_ITEMS: Map<String, Int> = emptyMap()
private val COLORS_RIGHT_ITEMS: Map<String, Int> = mapOf(
    "colors.presets" to 0,
    "colors.red" to 3,
    "colors.green" to 3,
    "colors.blue" to 3,
    "colors.saturation" to 3
)

@Composable
fun ColorSchemeSettings(navController: NavController) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

    val listState = rememberLazyListState()
    val rightListState = rememberLazyListState()

    // Search results land here: entry id -> the LazyColumn item holding that row.
    val jumpPulse = listState.searchJumpTarget(
        owns = { id -> if (isLandscape) id in COLORS_LEFT_ITEMS else id.startsWith("colors.") },
        indexOf = { id -> if (isLandscape) COLORS_LEFT_ITEMS[id] else COLORS_ROW_ITEMS[id] }
    )
    val rightJumpPulse = rightListState.searchJumpTarget(
        owns = { id -> isLandscape && id in COLORS_RIGHT_ITEMS },
        indexOf = { id -> COLORS_RIGHT_ITEMS[id] }
    )

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val snackbarHostState = remember { SnackbarHostState() }

    RegisterGamepadActions(
        enabled = true,
        onBack = {
            navController.safePopBackStack()
            true
        },
        scrollState = if (isLandscape) rightListState else listState,
    )

    var redVal by remember { mutableFloatStateOf(1000f) }
    var greenVal by remember { mutableFloatStateOf(1000f) }
    var blueVal by remember { mutableFloatStateOf(1000f) }
    var satVal by remember { mutableFloatStateOf(1000f) }
    var isLoading by remember { mutableStateOf(true) }
    var selectedPreset by remember { mutableStateOf<ColorPreset?>(null) }

    val coroutineScope = rememberCoroutineScope()
    val resetToastMsg = stringResource(R.string.toast_settings_reset)

    // Check if current values match a preset
    val matchingPreset = remember(redVal, greenVal, blueVal, satVal) {
        ColorPreset.values().firstOrNull { preset ->
            preset != ColorPreset.CUSTOM &&
            preset.r == redVal && preset.g == greenVal && preset.b == blueVal && preset.s == satVal
        }
    }

    // Skipped while loading: the values are still the defaults until the saved
    // prop is read, and applying them would flash the screen back to neutral.
    LaunchedEffect(isLoading, redVal, greenVal, blueVal) {
        if (isLoading) return@LaunchedEffect
        kotlinx.coroutines.delay(50)
        val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            AZenithIpcClient.setColorScheme(true, redVal / 1000f, greenVal / 1000f, blueVal / 1000f, satVal / 1000f)
        }
        if (!ok) {
            Shell.cmd("service call SurfaceFlinger 1015 i32 1 f ${redVal / 1000f} f 0 f 0 f 0 f 0 f ${greenVal / 1000f} f 0 f 0 f 0 f 0 f ${blueVal / 1000f} f 0 f 0 f 0 f 0 f 1").submit()
        }
    }

    LaunchedEffect(isLoading, satVal) {
        if (isLoading) return@LaunchedEffect
        kotlinx.coroutines.delay(50)
        val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            AZenithIpcClient.setColorScheme(true, redVal / 1000f, greenVal / 1000f, blueVal / 1000f, satVal / 1000f)
        }
        if (!ok) {
            Shell.cmd("service call SurfaceFlinger 1022 f ${satVal / 1000f}").submit()
        }
    }

    val saveToProp = {
        val config = "${redVal.toInt()} ${greenVal.toInt()} ${blueVal.toInt()} ${satVal.toInt()}"
        ConfigUtils.set("scheme_config", config)
    }

    LaunchedEffect(Unit) {
        val rawProp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            ConfigUtils.load().schemeConfig
        }
        if (rawProp.isNotEmpty()) {
            val parts = rawProp.split(" ").mapNotNull { it.toFloatOrNull() }
            if (parts.size >= 4) {
                redVal = parts[0]
                greenVal = parts[1]
                blueVal = parts[2]
                satVal = parts[3]
            }
        }

        isLoading = false

        // Auto-detect preset on load
        selectedPreset = ColorPreset.values().firstOrNull { preset ->
            preset != ColorPreset.CUSTOM &&
            preset.r == redVal && preset.g == greenVal && preset.b == blueVal && preset.s == satVal
        }
    }

    // Auto-switch to CUSTOM if values don't match selected preset
    LaunchedEffect(matchingPreset) {
        if (matchingPreset == null && selectedPreset != ColorPreset.CUSTOM) {
            selectedPreset = ColorPreset.CUSTOM
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            ColorSchemeTopAppBar(
                onBack = { navController.safePopBackStack() },
                scrollBehavior = scrollBehavior
            )
        },
        snackbarHost = { ZenithSnackbarHost(snackbarHostState) },
        contentColor = ScaffoldContentColor(),
        containerColor = ScaffoldContainerColor(colorScheme.surface)
    ) { innerPadding ->
        if (isLoading) {
            SkeletonPreviewTile(modifier = Modifier.padding(innerPadding))
        } else {
            val activePreset = selectedPreset ?: matchingPreset ?: ColorPreset.CUSTOM
            val isDefaultValues = redVal == 1000f && greenVal == 1000f && blueVal == 1000f && satVal == 1000f
            val onPreset: (ColorPreset) -> Unit = { preset ->
                if (preset == ColorPreset.CUSTOM) {
                    selectedPreset = ColorPreset.CUSTOM
                } else {
                    redVal = preset.r
                    greenVal = preset.g
                    blueVal = preset.b
                    satVal = preset.s
                    saveToProp()
                    selectedPreset = preset
                }
            }
            val onResetAll: () -> Unit = {
                redVal = 1000f
                greenVal = 1000f
                blueVal = 1000f
                satVal = 1000f
                selectedPreset = ColorPreset.DEFAULT
                saveToProp()
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(resetToastMsg)
                }
            }
            val bottomPad = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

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
                        illustrationItem(
                            colorScheme = colorScheme,
                            activePreset = activePreset,
                            red = redVal,
                            green = greenVal,
                            blue = blueVal,
                            sat = satVal,
                            illustrationHeight = null
                        )
                    }

                    LazyColumn(
                        state = rightListState,
                        modifier = Modifier
                            .weight(0.58f)
                            .fillMaxHeight()
                            .hazePageSource()
                            .gamepadScreenEntry(scopeKey = "subscreen:colorscheme"),
                        contentPadding = PaddingValues(
                            top = innerPadding.calculateTopPadding(),
                            bottom = bottomPad
                        )
                    ) {
                        presetItems(rightJumpPulse, activePreset, onPreset)
                        schemeItems(
                            jumpPulse = rightJumpPulse,
                            isDefaultValues = isDefaultValues,
                            red = redVal, green = greenVal, blue = blueVal, sat = satVal,
                            onRed = {
                                redVal = it
                                selectedPreset = ColorPreset.CUSTOM
                            },
                            onGreen = {
                                greenVal = it
                                selectedPreset = ColorPreset.CUSTOM
                            },
                            onBlue = {
                                blueVal = it
                                selectedPreset = ColorPreset.CUSTOM
                            },
                            onSat = {
                                satVal = it
                                selectedPreset = ColorPreset.CUSTOM
                            },
                            onResetAll = onResetAll,
                            onFinish = { saveToProp() }
                        )
                        infoCardItem(colorScheme)
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .hazePageSource()
                        .gamepadScreenEntry(scopeKey = "subscreen:colorscheme"),
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        start = 16.dp,
                        end = 16.dp,
                        bottom = bottomPad
                    )
                ) {
                    illustrationItem(
                        colorScheme = colorScheme,
                        activePreset = activePreset,
                        red = redVal,
                        green = greenVal,
                        blue = blueVal,
                        sat = satVal,
                        illustrationHeight = 196.dp
                    )
                    presetItems(jumpPulse, activePreset, onPreset)
                    schemeItems(
                        jumpPulse = jumpPulse,
                        isDefaultValues = isDefaultValues,
                        red = redVal, green = greenVal, blue = blueVal, sat = satVal,
                        onRed = {
                            redVal = it
                            selectedPreset = ColorPreset.CUSTOM
                        },
                        onGreen = {
                            greenVal = it
                            selectedPreset = ColorPreset.CUSTOM
                        },
                        onBlue = {
                            blueVal = it
                            selectedPreset = ColorPreset.CUSTOM
                        },
                        onSat = {
                            satVal = it
                            selectedPreset = ColorPreset.CUSTOM
                        },
                        onResetAll = onResetAll,
                        onFinish = { saveToProp() }
                    )
                    infoCardItem(colorScheme)
                }
            }
        }
    }
}

private fun LazyListScope.infoCardItem(colorScheme: ColorScheme) {
    item {
        Spacer(modifier = Modifier.height(14.dp))
        ExpressiveList(
            content = listOf(
                {
                    ExpressiveInfoCard(
                        supportingContent = {
                            Text(text = stringResource(R.string.str_adjust_and_calibrate_your_scre))
                        },
                        leadingContent = { LeadingIcon(icon = Icons.Filled.Info) },
                        containerColor = colorScheme.surfaceContainerLow,
                        onClick = {},
                        modifier = Modifier.gamepadNotFocusable()
                    )
                }
            )
        )
    }
}

/**
 * Hero color preview card with live preset + RGB/Sat summary badge.
 */
private fun LazyListScope.illustrationItem(
    colorScheme: ColorScheme,
    activePreset: ColorPreset,
    red: Float,
    green: Float,
    blue: Float,
    sat: Float,
    illustrationHeight: Dp? = null,
) {
    item {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (illustrationHeight != null) Modifier.height(illustrationHeight)
                    else Modifier.fillParentMaxHeight(0.82f)
                ),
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
                            label = "ColorPresetBadge"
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
                            text = "R ${red.toInt()} · G ${green.toInt()} · B ${blue.toInt()} · S ${sat.toInt()}",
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
}

/** Items 1 and 2 of the portrait list: the presets title and 2-column swatch grid. */
private fun LazyListScope.presetItems(
    jumpPulse: String?,
    currentPreset: ColorPreset?,
    onPresetSelected: (ColorPreset) -> Unit
) {
    item {
        JumpRow(
            activeId = jumpPulse,
            entryId = "colors.presets",
            highlightShape = azShape(14.dp)
        ) { PrefSectionTitle(stringResource(R.string.presets)) }
    }

    item {
        PresetSelectorItem(
            currentPreset = currentPreset,
            onPresetSelected = onPresetSelected
        )
    }
}

/** Title with Reset All action, followed by clean unified RGB + Saturation slider list. */
private fun LazyListScope.schemeItems(
    jumpPulse: String?,
    isDefaultValues: Boolean,
    red: Float,
    green: Float,
    blue: Float,
    sat: Float,
    onRed: (Float) -> Unit,
    onGreen: (Float) -> Unit,
    onBlue: (Float) -> Unit,
    onSat: (Float) -> Unit,
    onResetAll: () -> Unit,
    onFinish: () -> Unit
) {
    item {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            PrefSectionTitle(stringResource(R.string.color_scheme))
            AnimatedVisibility(
                visible = !isDefaultValues,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(140))
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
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
                    JumpRow(activeId = jumpPulse, entryId = "colors.red") {
                        ColorSliderItem(
                            label = stringResource(R.string.color_red),
                            summary = stringResource(R.string.color_red_desc),
                            value = red,
                            accentColor = Color(0xFFEF5350),
                            enabled = true,
                            onValueChange = onRed,
                            onReset = {
                                onRed(1000f)
                                onFinish()
                            },
                            onFinish = onFinish
                        )
                    }
                },
                {
                    JumpRow(activeId = jumpPulse, entryId = "colors.green") {
                        ColorSliderItem(
                            label = stringResource(R.string.color_green),
                            summary = stringResource(R.string.color_green_desc),
                            value = green,
                            accentColor = Color(0xFF66BB6A),
                            enabled = true,
                            onValueChange = onGreen,
                            onReset = {
                                onGreen(1000f)
                                onFinish()
                            },
                            onFinish = onFinish
                        )
                    }
                },
                {
                    JumpRow(activeId = jumpPulse, entryId = "colors.blue") {
                        ColorSliderItem(
                            label = stringResource(R.string.color_blue),
                            summary = stringResource(R.string.color_blue_desc),
                            value = blue,
                            accentColor = Color(0xFF42A5F5),
                            enabled = true,
                            onValueChange = onBlue,
                            onReset = {
                                onBlue(1000f)
                                onFinish()
                            },
                            onFinish = onFinish
                        )
                    }
                },
                {
                    JumpRow(activeId = jumpPulse, entryId = "colors.saturation") {
                        ColorSliderItem(
                            label = stringResource(R.string.color_saturation),
                            summary = stringResource(R.string.color_saturation_desc),
                            value = sat,
                            accentColor = MaterialTheme.colorScheme.primary,
                            enabled = true,
                            onValueChange = onSat,
                            onReset = {
                                onSat(1000f)
                                onFinish()
                            },
                            onFinish = onFinish
                        )
                    }
                }
            )
        )
    }
}

private fun presetSwatches(preset: ColorPreset, primary: Color): List<Color> = when (preset) {
    ColorPreset.DEFAULT -> listOf(Color(0xFFEF5350), Color(0xFF66BB6A), Color(0xFF42A5F5))
    ColorPreset.VIVID -> listOf(Color(0xFFFF3D57), Color(0xFF00E676), Color(0xFF2979FF))
    ColorPreset.WARM -> listOf(Color(0xFFFF7043), Color(0xFFFFCA28), Color(0xFFD84315))
    ColorPreset.COOL -> listOf(Color(0xFF26C6DA), Color(0xFF42A5F5), Color(0xFF5C6BC0))
    ColorPreset.AMOLED -> listOf(Color(0xFF1A1C22), Color(0xFFAB47BC), Color(0xFF26A69A))
    ColorPreset.CUSTOM -> listOf(primary, primary.copy(alpha = 0.7f), primary.copy(alpha = 0.42f))
}

@Composable
fun PresetSelectorItem(
    currentPreset: ColorPreset?,
    onPresetSelected: (ColorPreset) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val presets = remember { ColorPreset.values().toList() }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        presets.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { preset ->
                    val selected = currentPreset == preset
                    val cardShape = azShape(18.dp)
                    val bg by animateColorAsState(
                        targetValue = if (selected) scheme.primaryContainer else scheme.surfaceContainerLow,
                        animationSpec = tween(200),
                        label = "ColorPresetBg"
                    )
                    val fg by animateColorAsState(
                        targetValue = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                        animationSpec = tween(200),
                        label = "ColorPresetFg"
                    )
                    val swatches = presetSwatches(preset, scheme.primary)
                    Surface(
                        shape = cardShape,
                        color = bg,
                        contentColor = fg,
                        modifier = Modifier
                            .weight(1f)
                            .clip(cardShape)
                            .clickable { onPresetSelected(preset) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy((-3).dp)) {
                                    swatches.forEach { dotColor ->
                                        Box(
                                            modifier = Modifier
                                                .size(11.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                        )
                                    }
                                }
                                Text(
                                    text = stringResource(preset.labelRes),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = fg,
                                    maxLines = 1
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = fg,
                                    modifier = Modifier.size(16.dp)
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
fun ColorSliderItem(
    label: String,
    summary: String,
    value: Float,
    accentColor: Color,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit,
    onFinish: () -> Unit,
    onReset: (() -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDefault = value == 1000f
    val pillBg by animateColorAsState(
        targetValue = if (isDefault) colorScheme.surfaceContainerHighest else colorScheme.primaryContainer,
        animationSpec = tween(180),
        label = "ColorSliderPillBg"
    )
    val pillFg by animateColorAsState(
        targetValue = if (isDefault) colorScheme.onSurfaceVariant else colorScheme.onPrimaryContainer,
        animationSpec = tween(180),
        label = "ColorSliderPillFg"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = pillBg,
                    shape = CircleShape
                ) {
                    Text(
                        text = value.toInt().toString(),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = pillFg
                    )
                }
                if (onReset != null) {
                    val resetAlpha by animateFloatAsState(
                        targetValue = if (isDefault) 0.28f else 1f,
                        animationSpec = tween(160),
                        label = "ColorSliderResetAlpha"
                    )
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .size(28.dp)
                            .alpha(resetAlpha)
                            .clip(CircleShape)
                            .clickable(enabled = !isDefault, onClick = onReset)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = stringResource(R.string.cd_reset_item, label),
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        ZenithSlider(
            value = value,
            onValueChange = { newValue ->
                if (enabled) {
                    val stickyValue = when {
                        newValue < 60f -> 0f
                        newValue in 960f..1040f -> 1000f
                        newValue > 1940f -> 2000f
                        else -> newValue
                    }
                    onValueChange(stickyValue)
                }
            },
            onValueChangeFinished = onFinish,
            valueRange = 0f..2000f,
            enabled = enabled,
            accent = accentColor,
            modifier = Modifier.fillMaxWidth().height(36.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(stringResource(R.string.min_val, 0), style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.default_val, 1000), style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.max_val, 2000), style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun SchemeSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(
            start = 12.dp,
            end = 12.dp,
            top = 16.dp,
            bottom = 8.dp
        )
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ColorSchemeTopAppBar(
    onBack: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior
) {
    val colorScheme = MaterialTheme.colorScheme

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .gamepadNotFocusable()
            .appBarFade(colorScheme.surface, scrollBehavior.state.overlappedFraction)
            .statusBarsPadding()
    ) {
        TopAppBar(
            title = {
                Text(
                    text = stringResource(R.string.color_scheme),
                    fontWeight = FontWeight.Bold
                )
            },
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.focusProperties { canFocus = false }
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent
            ),
            scrollBehavior = scrollBehavior,
            windowInsets = WindowInsets(0, 0, 0, 0)
        )
    }
}
