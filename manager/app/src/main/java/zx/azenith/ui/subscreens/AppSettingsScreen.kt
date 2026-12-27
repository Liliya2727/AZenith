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

import zx.azenith.ui.theme.azShape


import zx.azenith.ui.navigation.safePopBackStack
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Launch
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import zx.azenith.R
import zx.azenith.ui.component.*
import zx.azenith.ui.component.ExpressiveDropdownItem
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.ExpressiveListItem
import zx.azenith.ui.component.ExpressiveSwitchItem
import zx.azenith.ui.util.getSupportedRefreshRates
import zx.azenith.ui.util.isMultiRefreshRateSupported
import zx.azenith.ui.util.getSupportedDownscaleFactors
import zx.azenith.ui.util.getSupportedFpsTargets
import zx.azenith.ui.util.DebugUtils
import zx.azenith.ui.util.ConfigUtils
import zx.azenith.ui.component.ExpressiveSliderItem
import zx.azenith.ui.viewmodel.AppSettingsViewModel
import zx.azenith.ui.viewmodel.ApplistViewmodel


import zx.azenith.ui.navigation.rememberScopedStoreOwner

@Composable
fun AppSettingsScreen(
    navController: NavController, 
    packageName: String?,
    viewModel: AppSettingsViewModel = viewModel(),
    appListViewModel: ApplistViewmodel = viewModel(viewModelStoreOwner = rememberScopedStoreOwner(navController, "main")) 
) {
    val context = LocalContext.current
    val appDetails = remember(packageName) { getAppDetails(context, packageName) }
    val isGameApp = remember(packageName) { isGameCategory(context, packageName) }
    val colorScheme = MaterialTheme.colorScheme
    LaunchedEffect(packageName) { 
        viewModel.loadConfig() 
    }

    val config = viewModel.fullConfig[packageName]
    val settingsPrefs = remember(context) {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    }
    var infoBannerDismissed by remember {
        mutableStateOf(settingsPrefs.getBoolean("app_settings_info_dismissed", false))
    }
    var isFullModeEnabled by remember { mutableStateOf(false) }
    var bypassSupported by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val (fullMode, bypassOk) = withContext(Dispatchers.IO) {
            val path = ConfigUtils.load().standbyPath
            DebugUtils.isFullModeEnabled() to (path != "UNSUPPORTED" && path != "NEED_SETUP")
        }
        isFullModeEnabled = fullMode
        bypassSupported = bypassOk
    }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val coroutineScope = rememberCoroutineScope()

    var localMasterOn by remember(config != null) { mutableStateOf(config != null) }
    

    var userToggled by remember { mutableStateOf(false) }

    val booleanModes = listOf(
        stringResource(R.string.default_label),
        stringResource(R.string.on_label),
        stringResource(R.string.off_label)
    )

    val supportsThreadedRenderer = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
    val rendererDefaultLabel = stringResource(R.string.Renderer_Default)
    val rendererSkiaVkLabel = stringResource(R.string.renderer_skia_vk)
    val rendererSkiaVkThreadedLabel = stringResource(R.string.renderer_skia_vk_threaded)
    val rendererSkiaGlLabel = stringResource(R.string.renderer_skiagl)
    val rendererSkiaGlThreadedLabel = stringResource(R.string.renderer_skiagl_threaded)

    val rendererModes = buildList {
        add(rendererDefaultLabel)
        add(rendererSkiaVkLabel)
        if (supportsThreadedRenderer) add(rendererSkiaVkThreadedLabel)
        add(rendererSkiaGlLabel)
        if (supportsThreadedRenderer) add(rendererSkiaGlThreadedLabel)
    }

    val rendererValues = buildList {
        add("default")
        add("skiavk")
        if (supportsThreadedRenderer) add("skiavkthreaded")
        add("skiagl")
        if (supportsThreadedRenderer) add("skiaglthreaded")
    }

    val defaultLabel = stringResource(R.string.default_label)
    
    val rawRefreshModes = remember { getSupportedRefreshRates(context) }
    
    val rawDownscaleSteps = remember { getSupportedDownscaleFactors() }
    val rawFpsSteps = remember { getSupportedFpsTargets(context) }
    
    val downscaleDisplaySteps = remember(rawDownscaleSteps, defaultLabel) {
        rawDownscaleSteps.map { if (it == "default") defaultLabel else it }
    }
    val fpsDisplaySteps = remember(rawFpsSteps, defaultLabel) {
        rawFpsSteps.map { if (it == "default") defaultLabel else "${it}" }
    }
    
    val dynamicRefreshDisplayModes = remember(rawRefreshModes, defaultLabel) {
        rawRefreshModes.map { mode ->
            if (mode.equals("default", ignoreCase = true)) defaultLabel else mode
        }
    }

    fun getBoolIndex(v: String?): Int = when(v) {
        "true" -> 1
        "false" -> 2
        else -> 0
    }
    
    // Removed DisposableEffect calling loadApps onDispose to prevent animation lag.


    val isLandscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    // Landscape supplies the side padding itself, so the lists inside stop carrying theirs.
    val panePadding = if (isLandscape) 0.dp else 16.dp
    val portraitListState = rememberLazyListState()
    val landscapeRightListState = rememberLazyListState()

    RegisterGamepadActions(
        enabled = true,
        onBack = {
            appListViewModel.loadApps(context, forceRefresh = true)
            navController.safePopBackStack()
            true
        },
        scrollState = if (isLandscape) landscapeRightListState else portraitListState,
    )

    val activeOverrideCount = remember(config, isGameApp, bypassSupported, isFullModeEnabled) {
        val cfg = config ?: return@remember 0
        countActiveOverrides(
            cfg = cfg,
            isGameApp = isGameApp,
            bypassSupported = bypassSupported,
            isFullModeEnabled = isFullModeEnabled
        )
    }

    // Each region is built once and the layouts only decide where it goes: portrait stacks them
    // in one column, landscape keeps identity and its switch on the left and the tweaks they
    // gate on the right.
    val bannerItem: LazyListScope.() -> Unit = {
        item {
            val motionScheme = MaterialTheme.motionScheme
            AnimatedVisibility(
                visible = !infoBannerDismissed,
                enter = expandVertically(motionScheme.defaultSpatialSpec()) + fadeIn(motionScheme.defaultEffectsSpec()),
                exit = shrinkVertically(motionScheme.defaultSpatialSpec()) + fadeOut(motionScheme.defaultEffectsSpec())
            ) {
                Column {
                    Spacer(modifier = Modifier.height(14.dp))
                    ExpressiveList(
                        modifier = Modifier.padding(horizontal = panePadding),
                        content = listOf(
                            {
                                ExpressiveInfoCard(
                                    supportingContent = { Text(text = stringResource(R.string.str_app_specific_settings_will_ove)) },
                                    leadingContent = { LeadingIcon(icon = Icons.Filled.Info) },
                                    trailingContent = {
                                        IconButton(
                                            onClick = {
                                                infoBannerDismissed = true
                                                settingsPrefs.edit().putBoolean("app_settings_info_dismissed", true).apply()
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.gamespace_dismiss),
                                                modifier = Modifier.size(18.dp),
                                                tint = colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    containerColor = colorScheme.surfaceContainerLow,
                                    onClick = null
                                )
                            }
                        )
                    )
                }
            }
        }
    }

    val headerItem: LazyListScope.() -> Unit = {
        item {
            // The header is the app's icon and name, which are known from the
            // package manager regardless of how AZenith is configured for it.
            // It used to be gated on `config != null`, but turning the master
            // switch off REMOVES the app's entry from the config map, so the
            // header collapsed into a skeleton for every app AZenith was not
            // tuned for -- including one the user had just switched off. Only
            // the rows below depend on the config; those keep their own gate.
            AppHeader(
                appDetails = appDetails,
                packageName = packageName,
                compact = isLandscape,
                masterOn = localMasterOn,
                overrideCount = activeOverrideCount,
                onResetOverrides = {
                    packageName?.let { viewModel.resetOverrides(it) }
                }
            )
        }
    }

    // The switch gates every row under it, so it sits in the panel that holds them rather than
    // beside the app's name, where a long name used to push it off the first screenful.
    val switchItem: LazyListScope.() -> Unit = {
        item {
            ExpressiveList(
                modifier = Modifier.padding(horizontal = panePadding),
                content = listOf {
                    ExpressiveSwitchItem(
                        icon = Icons.Rounded.PowerSettingsNew,
                        title = stringResource(R.string.master_switch),
                        summary = stringResource(R.string.master_switch_desc),
                        checked = localMasterOn,
                        focusKey = "appsettings.master",
                        onCheckedChange = { isChecked ->
                            userToggled = true
                            localMasterOn = isChecked 
                            packageName?.let { pkg -> viewModel.toggleMasterSwitch(pkg, isChecked) } 
                        }
                    )
                }
            )
        }
    }

    val tweaks: LazyListScope.() -> Unit = {
        item {
            val motionScheme = MaterialTheme.motionScheme
            val sectionStartPadding = panePadding + 12.dp
            AnimatedVisibility(
                visible = localMasterOn,
                enter = if (userToggled) {
                    expandVertically(motionScheme.defaultSpatialSpec()) + fadeIn(motionScheme.defaultEffectsSpec())
                } else {
                    EnterTransition.None
                },
                exit = shrinkVertically(motionScheme.defaultSpatialSpec()) + fadeOut(motionScheme.defaultEffectsSpec())
            ) {
                val displayConfig = config ?: zx.azenith.ui.util.AppConfig()

                Column {
                    SectionHeader(stringResource(R.string.section_performance), horizontalPadding = sectionStartPadding)
                    ExpressiveList(
                        modifier = Modifier.padding(horizontal = panePadding),
                        content = buildList {
                            add {
                                ExpressiveDropdownItem(
                                    icon = Icons.Rounded.Bolt,
                                    title = stringResource(R.string.perf_lite_mode),
                                    summary = stringResource(R.string.perf_lite_mode_desc_short),
                                    items = booleanModes,
                                    selectedIndex = getBoolIndex(displayConfig.perf_lite_mode),
                                    focusKey = "appsettings.perf_lite",
                                    onItemSelected = { index ->
                                        val value = listOf("default", "true", "false")[index]
                                        packageName?.let { viewModel.updateSetting(it, "perf_lite_mode", value) }
                                    }
                                )
                            }
                        }
                    )
                
                    SectionHeader(stringResource(R.string.section_additionalsettings), horizontalPadding = sectionStartPadding)
                    ExpressiveList(
                        modifier = Modifier.padding(horizontal = panePadding),
                        content = buildList {
                            if (bypassSupported) {
                                add {
                                    ExpressiveDropdownItem(
                                        icon = Icons.Rounded.Cable,
                                        title = stringResource(R.string.bcharging),
                                        summary = stringResource(R.string.app_settings_standby_charge_desc),
                                        items = booleanModes,
                                        selectedIndex = getBoolIndex(displayConfig.bypass_charging),
                                        focusKey = "appsettings.bypass_charging",
                                        onItemSelected = { index ->
                                            val value = listOf("default", "true", "false")[index]
                                            packageName?.let { viewModel.updateSetting(it, "bypass_charging", value) }
                                        }
                                    )
                                }
                            }
                            add {
                                ExpressiveDropdownItem(
                                    icon = Icons.Rounded.RocketLaunch,
                                    title = stringResource(R.string.game_preload),
                                    summary = stringResource(R.string.game_preload_desc),
                                    items = booleanModes,
                                    selectedIndex = getBoolIndex(displayConfig.game_preload),
                                    focusKey = "appsettings.game_preload",
                                    onItemSelected = { index ->
                                        val value = listOf("default", "true", "false")[index]
                                        packageName?.let { viewModel.updateSetting(it, "game_preload", value) }
                                    }
                                )
                            }
                            if (isFullModeEnabled) {
                                add {
                                    ExpressiveDropdownItem(
                                        icon = Icons.Rounded.SwapVerticalCircle,
                                        title = stringResource(R.string.app_priority),
                                        summary = stringResource(R.string.app_priority_desc),
                                        items = booleanModes,
                                        selectedIndex = getBoolIndex(displayConfig.app_priority),
                                        focusKey = "appsettings.app_priority",
                                        onItemSelected = { index ->
                                            val value = listOf("default", "true", "false")[index]
                                            packageName?.let { viewModel.updateSetting(it, "app_priority", value) }
                                        }
                                    )
                                }
                            }
                            add {
                                ExpressiveDropdownItem(
                                    icon = Icons.Rounded.DoNotDisturbOn,
                                    title = stringResource(R.string.dnd_mode),
                                    summary = stringResource(R.string.dnd_mode_desc),
                                    items = booleanModes,
                                    selectedIndex = getBoolIndex(displayConfig.dnd_on_gaming),
                                    focusKey = "appsettings.dnd",
                                    onItemSelected = { index ->
                                        val value = listOf("default", "true", "false")[index]
                                        packageName?.let { viewModel.updateSetting(it, "dnd_on_gaming", value) }
                                    }
                                )
                            }
                        }
                    )
                
                    SectionHeader(stringResource(R.string.section_display_render_settings), horizontalPadding = sectionStartPadding)
                    ExpressiveList(
                        modifier = Modifier.padding(horizontal = panePadding),
                        content = buildList {
                            add {
                                val isMultiRefreshRate = remember(context) { isMultiRefreshRateSupported(context) }
                                val singleHz = rawRefreshModes.firstOrNull { !it.equals("default", ignoreCase = true) }
                                val rrSummary = if (isMultiRefreshRate) {
                                    stringResource(R.string.refreshrates_desc)
                                } else {
                                    if (singleHz != null) "Only $singleHz Hz supported on this display"
                                    else "Single refresh rate display"
                                }
                                ExpressiveDropdownItem(
                                    icon = Icons.Rounded.WebStories,
                                    title = stringResource(R.string.refreshrates),
                                    summary = rrSummary,
                                    items = dynamicRefreshDisplayModes,
                                    enabled = isMultiRefreshRate,
                                    selectedIndex = rawRefreshModes.indexOfFirst {
                                        it.equals(displayConfig.refresh_rate, ignoreCase = true)
                                    }.coerceAtLeast(0),
                                    focusKey = "appsettings.refresh_rate",
                                    onItemSelected = { index ->
                                        val value = rawRefreshModes[index]
                                        packageName?.let { viewModel.updateSetting(it, "refresh_rate", value) }
                                    }
                                )
                            }
                            
                            add {
                                ExpressiveDropdownItem(
                                    icon = Icons.Rounded.Layers,
                                    title = stringResource(R.string.renderengine),
                                    summary = stringResource(R.string.renderengine_desc),
                                    items = rendererModes,
                                    selectedIndex = rendererValues.indexOfFirst { it.equals(displayConfig.renderer, ignoreCase = true) }.coerceAtLeast(0),
                                    focusKey = "appsettings.renderer",
                                    onItemSelected = { index ->
                                        val value = rendererValues[index]
                                        packageName?.let { viewModel.updateSetting(it, "renderer", value) }
                                    }
                                )
                            }
                        }
                    )
                
                    if (isGameApp) {
                        SectionHeader(stringResource(R.string.section_resolution_settings), horizontalPadding = sectionStartPadding)
                        ExpressiveList(
                            modifier = Modifier.padding(horizontal = panePadding),
                            content = buildList {
                                add {
                                    val currentDownscaleIndex = rawDownscaleSteps.indexOf(displayConfig.resolution_downscale)
                                        .coerceAtLeast(0)
                                    var downscaleSliderPos by remember(displayConfig.resolution_downscale) {
                                        mutableStateOf(currentDownscaleIndex.toFloat())
                                    }
                
                                    ExpressiveSliderItem(
                                        icon = Icons.Rounded.AspectRatio,
                                        title = stringResource(R.string.resolution_downscale_title),
                                        subtitle = stringResource(R.string.resolution_downscale_desc),
                                        badgeText = downscaleDisplaySteps.getOrElse(downscaleSliderPos.toInt()) { defaultLabel },
                                        sliderPosition = downscaleSliderPos,
                                        valueRange = 0f..(rawDownscaleSteps.size - 1).toFloat(),
                                        steps = rawDownscaleSteps.size - 2,
                                        onValueChange = { downscaleSliderPos = it },
                                        onValueChangeFinished = {
                                            val value = rawDownscaleSteps[downscaleSliderPos.toInt()]
                                            packageName?.let { viewModel.updateSetting(it, "resolution_downscale", value) }
                                        }
                                    )
                                }
                                add {
                                    val currentFpsIndex = rawFpsSteps.indexOf(displayConfig.resolution_fps)
                                        .coerceAtLeast(0)
                                    var fpsSliderPos by remember(displayConfig.resolution_fps) {
                                        mutableStateOf(currentFpsIndex.toFloat())
                                    }
                                    val downscaleIsOff = displayConfig.resolution_downscale == "default"
                
                                    ExpressiveSliderItem(
                                        icon = Icons.Rounded.Speed,
                                        title = stringResource(R.string.resolution_fps_target_title),
                                        subtitle = stringResource(R.string.resolution_fps_target_desc),
                                        badgeText = "${fpsDisplaySteps.getOrElse(fpsSliderPos.toInt()) { "60" }}fps",
                                        sliderPosition = fpsSliderPos,
                                        valueRange = 0f..(rawFpsSteps.size - 1).toFloat(),
                                        steps = rawFpsSteps.size - 2,
                                        enabled = !downscaleIsOff,
                                        onValueChange = { fpsSliderPos = it },
                                        onValueChangeFinished = {
                                            val value = rawFpsSteps[fpsSliderPos.toInt()]
                                            packageName?.let { viewModel.updateSetting(it, "resolution_fps", value) }
                                        }
                                    )
                                }
                            }
                        )
                    }

                    AnimatedVisibility(
                        visible = !displayConfig.refresh_rate.equals("default", ignoreCase = true),
                        enter = expandVertically(motionScheme.defaultSpatialSpec()) + fadeIn(motionScheme.defaultEffectsSpec()),
                        exit = shrinkVertically(motionScheme.defaultSpatialSpec()) + fadeOut(motionScheme.defaultEffectsSpec())
                    ) {
                        Column {
                            Spacer(modifier = Modifier.height(16.dp))
                            ExpressiveList(
                                modifier = Modifier.padding(horizontal = panePadding),
                                content = listOf(
                                    {
                                        ExpressiveInfoCard(
                                            supportingContent = { Text(text = stringResource(R.string.str_by_using_per_app_refresh_rate)) },
                                            leadingContent = { LeadingIcon(icon = Icons.Filled.Info) },
                                            containerColor = colorScheme.surfaceContainerLow,
                                            onClick = null
                                        )
                                    }
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = { 
                AppSettingsTopAppBar(
                    onLaunchApp = {
                        packageName?.let { pkg ->
                            val intent = context.packageManager.getLaunchIntentForPackage(pkg)
                            if (intent != null) {
                                zx.azenith.ui.sidepanel.ZXSidePanelService.registerAppOpenedFromAzenith(pkg)
                                zx.azenith.ui.sidepanel.ZXSidePanelService.show(context, pkg)
                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                            } else {
                                Toast.makeText(context, context.getString(R.string.toast_app_launch_fail), Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onOpenAppInfo = {
                        packageName?.let { pkg ->
                            val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.parse("package:$pkg")
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }
                    },
                    onBack = { 
                        appListViewModel.loadApps(context, forceRefresh = true) 
                        navController.safePopBackStack()
                    },
                    scrollBehavior = scrollBehavior
                ) 
            },
            contentColor = ScaffoldContentColor(),
            containerColor = ScaffoldContainerColor(colorScheme.surface)
        ) { innerPadding ->
            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp)
                        .hazePageSource(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    // Left pane: what the app is. It holds no focus target of its own, so the
                    // d-pad seed stays in the pane below.
                    LazyColumn(
                        modifier = Modifier
                            .weight(0.36f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(
                            top = innerPadding.calculateTopPadding() + 8.dp,
                            bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                        ),
                        verticalArrangement = Arrangement.Center
                    ) {
                        headerItem()
                    }

                    // Right pane: the switch that gates the app, and everything AZenith does to it
                    // once that switch is on.
                    LazyColumn(
                        state = landscapeRightListState,
                        modifier = Modifier
                            .weight(0.64f)
                            .fillMaxHeight()
                            .gamepadScreenEntry(scopeKey = "subscreen:app_settings"),
                        contentPadding = PaddingValues(
                            top = innerPadding.calculateTopPadding() + 8.dp,
                            bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        switchItem()
                        bannerItem()
                        tweaks()
                    }
                }
            } else {
                LazyColumn(
                    state = portraitListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .hazePageSource()
                        .gamepadScreenEntry(scopeKey = "subscreen:app_settings"),
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    headerItem()
                    switchItem()
                    bannerItem()
                    tweaks()
                }
            }
    }
}


private fun countActiveOverrides(
    cfg: zx.azenith.ui.util.AppConfig,
    isGameApp: Boolean,
    bypassSupported: Boolean,
    isFullModeEnabled: Boolean
): Int {
    var count = 0
    if (!cfg.perf_lite_mode.equals("default", ignoreCase = true)) count++
    if (bypassSupported && !cfg.bypass_charging.equals("default", ignoreCase = true)) count++
    if (!cfg.game_preload.equals("default", ignoreCase = true)) count++
    if (isFullModeEnabled && !cfg.app_priority.equals("default", ignoreCase = true)) count++
    if (!cfg.dnd_on_gaming.equals("default", ignoreCase = true)) count++
    if (!cfg.refresh_rate.equals("default", ignoreCase = true)) count++
    if (!cfg.renderer.equals("default", ignoreCase = true)) count++
    if (isGameApp && !cfg.resolution_downscale.equals("default", ignoreCase = true)) {
        count++
        if (!cfg.resolution_fps.equals("60", ignoreCase = true) && !cfg.resolution_fps.equals("default", ignoreCase = true)) {
            count++
        }
    }
    return count
}

@Composable
fun SectionHeader(
    title: String,
    horizontalPadding: androidx.compose.ui.unit.Dp = 28.dp
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(
            start = horizontalPadding,
            end = horizontalPadding,
            top = 16.dp,
            bottom = 8.dp
        )
    )
}

@Composable
fun AppHeader(
    appDetails: Triple<String, android.content.pm.ApplicationInfo?, String>,
    packageName: String?,
    compact: Boolean = false,
    masterOn: Boolean = false,
    overrideCount: Int = 0,
    onResetOverrides: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val pm = context.packageManager
    val density = LocalDensity.current
    val colorScheme = MaterialTheme.colorScheme
    val motionScheme = MaterialTheme.motionScheme
    

    // A landscape side pane gives the same header a fraction of the height, so the tile and the
    // 32dp of breathing room that read as generous in portrait push the version chip off the pane.
    val tileSize = if (compact) 68.dp else 92.dp
    val targetSizePx = remember(tileSize, density) {
        with(density) { tileSize.roundToPx() }
    }


    var appBitmap by remember(packageName) {
        mutableStateOf(packageName?.let { AppIconCache.get(it) })
    }


    LaunchedEffect(packageName, targetSizePx) {
        if (appBitmap == null && packageName != null) {
            appDetails.second?.let { appInfo ->
                try {
                    appBitmap = AppIconCache.loadIcon(pm, appInfo, targetSizePx)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    val overrideTransition = updateTransition(
        targetState = overrideCount > 0,
        label = "appHeaderOverrideBadge"
    )
    val badgeBg by overrideTransition.animateColor(
        transitionSpec = { motionScheme.defaultEffectsSpec() },
        label = "overrideBadgeBg"
    ) { hasOverrides ->
        if (hasOverrides) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh
    }
    val badgeFg by overrideTransition.animateColor(
        transitionSpec = { motionScheme.defaultEffectsSpec() },
        label = "overrideBadgeFg"
    ) { hasOverrides ->
        if (hasOverrides) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = if (compact) 8.dp else 20.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = azShape(24.dp),
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier.size(tileSize)
        ) {
            Box(modifier = Modifier.padding(if (compact) 12.dp else 14.dp).fillMaxSize()) {
                Crossfade(
                    targetState = appBitmap,
                    animationSpec = tween(durationMillis = 200),
                    label = "HeaderIconFade"
                ) { icon ->
                    if (icon == null) {

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(azShape(8.dp))
                                .background(colorScheme.secondaryContainer.copy(alpha = 0.5f))
                        )
                    } else {

                        Image(
                            bitmap = icon,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(azShape(8.dp))
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = appDetails.first,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Text(
            text = packageName ?: stringResource(R.string.unknown_package),
            style = MaterialTheme.typography.bodyMedium,
            color = colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp)
        )

        Row(
            modifier = Modifier.padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = colorScheme.secondaryContainer,
                shape = CircleShape
            ) {
                Text(
                    text = stringResource(R.string.str_v_appdetails_third, appDetails.third),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.onSecondaryContainer
                )
            }

            AnimatedVisibility(
                visible = masterOn,
                enter = fadeIn(motionScheme.defaultEffectsSpec()) + expandHorizontally(motionScheme.defaultSpatialSpec()),
                exit = fadeOut(motionScheme.defaultEffectsSpec()) + shrinkHorizontally(motionScheme.defaultSpatialSpec())
            ) {
                Surface(
                    color = badgeBg,
                    shape = CircleShape
                ) {
                    BlurCrossfadeText(
                        text = when (overrideCount) {
                            0 -> "Using global"
                            1 -> "1 override"
                            else -> "$overrideCount overrides"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = masterOn && overrideCount > 0 && onResetOverrides != null,
            enter = expandVertically(motionScheme.defaultSpatialSpec()) + fadeIn(motionScheme.defaultEffectsSpec()),
            exit = shrinkVertically(motionScheme.defaultSpatialSpec()) + fadeOut(motionScheme.defaultEffectsSpec())
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = { onResetOverrides?.invoke() },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.gamespace_reset_overrides),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
fun isGameCategory(context: android.content.Context, packageName: String?): Boolean {
    if (packageName.isNullOrEmpty()) return false
    return try {
        val pm = context.packageManager
        val appInfo = pm.getApplicationInfo(packageName, 0)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            appInfo.category == ApplicationInfo.CATEGORY_GAME
        } else {
            appInfo.category == ApplicationInfo.CATEGORY_GAME ||
                (appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0
        }
    } catch (e: Exception) {
        false
    }
}

fun getAppDetails(context: android.content.Context, packageName: String?): Triple<String, android.content.pm.ApplicationInfo?, String> {
    return try {
        val pm = context.packageManager
        val info = pm.getApplicationInfo(packageName ?: "", 0)
        val packageInfo = pm.getPackageInfo(packageName ?: "", 0)
        val label = pm.getApplicationLabel(info).toString()

        val version = packageInfo.versionName ?: context.getString(R.string.status_unknown)
        Triple(label, info, version)
    } catch (e: Exception) {
        Triple(context.getString(R.string.unknown_app), null, "0.0.0")
    }
}



@Composable
fun AppSettingsTopAppBar(
    onLaunchApp: () -> Unit,
    onOpenAppInfo: () -> Unit,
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
                    text = stringResource(R.string.app_settings_title),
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
            actions = {

                IconButton(
                    onClick = onLaunchApp,
                    modifier = Modifier.focusProperties { canFocus = false }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Launch, 
                        contentDescription = stringResource(R.string.str_launch_app)
                    )
                }

                IconButton(
                    onClick = onOpenAppInfo,
                    modifier = Modifier.focusProperties { canFocus = false }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info, 
                        contentDescription = stringResource(R.string.str_app_info)
                    )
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
