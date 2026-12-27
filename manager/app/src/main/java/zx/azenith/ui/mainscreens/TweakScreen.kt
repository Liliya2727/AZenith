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

@file:OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalSharedTransitionApi::class
)

package zx.azenith.ui.mainscreens

import zx.azenith.ui.theme.azShape


import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateColor
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow

import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.topjohnwu.superuser.Shell
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import zx.azenith.R
import zx.azenith.ui.component.*
import zx.azenith.ui.util.ConfigUtils
import zx.azenith.ui.util.*
import zx.azenith.ui.viewmodel.SearchTab
import zx.azenith.ui.viewmodel.TweakViewModel
import zx.azenith.ui.component.ZenithSlider


/**
 * Which LazyColumn item holds each searchable row, so a search result can scroll
 * to it. Positional: the list is built inline and the rows carry no keys of their
 * own. Sections are in here too -- a heading is a legitimate landing spot.
 */
private val TWEAK_ROW_ITEMS: Map<String, Int> = mapOf(
    "tweaks.app_priority" to 7,
    "tweaks.bypass_charge" to 10,
    "tweaks.colors" to 12,
    "tweaks.disable_tweak" to 3,
    "tweaks.dnd" to 7,
    "tweaks.fps_telemetry" to 1,
    "tweaks.fpsgo" to 5,
    "tweaks.fstrim" to 7,
    "tweaks.game_preload" to 7,
    "tweaks.governors" to 7,
    "tweaks.memory_killer" to 7,
    "tweaks.perf_lite" to 5,
    "tweaks.prefs" to 12,
    "tweaks.refresh_rate" to 8,
    "tweaks.renderer" to 8,
    "tweaks.section_additional" to 6,
    "tweaks.section_addons" to 11,
    "tweaks.section_general" to 2,
    "tweaks.section_performance" to 4,
    "tweaks.section_power_thermal" to 9,
    "tweaks.sidepanels" to 1,
    "tweaks.thermalcore" to 10,
)

@Composable
fun TweakScreen(
    navController: NavController,
    viewModel: TweakViewModel = viewModel()
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val colorScheme = MaterialTheme.colorScheme
    val settingsPrefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    val blurOn = settingsPrefs.getBoolean("expressive_blur_ui", false)
    var sidepanelOn by remember { mutableStateOf(settingsPrefs.getBoolean("gamespace_sidepanel_enabled", false)) }
    val scaffoldColor = ScaffoldContainerColor(MaterialTheme.colorScheme.surface)

    // Search results land here: entry id -> the LazyColumn item holding that row.
    // Item indices, not titles, because the list is built inline and the rows
    // are only addressable by position.
    val jumpPulse = listState.searchJumpTarget(
        owns = { it.startsWith("tweaks.") },
        indexOf = { id -> TWEAK_ROW_ITEMS[id] }
    )
    var showBackupRestoreSheet by remember { mutableStateOf(false) }
    var requestHideBackupRestoreSheet by remember { mutableStateOf(false) }
    var showRendererDialog by remember { mutableStateOf(false) }
    val rendererOrigin = rememberDialogOrigin()
    var showRefreshRateDialog by remember { mutableStateOf(false) }
    val refreshRateOrigin = rememberDialogOrigin()
    val sharedScope = LocalSharedTransitionScope.current
    val refreshRateSharedKey = "tweak_refresh_rate_dialog"
    val rendererSharedKey = "tweak_renderer_dialog"
    val backupOptionsOrigin = rememberDialogOrigin()
    val restoreDialogOrigin = rememberDialogOrigin()
    var pendingRestoreData by remember { mutableStateOf<Map<String, String>?>(null) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    
    var showBackupOptionsDialog by remember { mutableStateOf(false) }
    var optBackupTweaks by remember { mutableStateOf(true) }
    var optBackupApplist by remember { mutableStateOf(true) }

    var pendingRestoreResult by remember { mutableStateOf<TweakViewModel.ValidationResult?>(null) }
    var optRestoreTweaks by remember { mutableStateOf(true) }
    var optRestoreApplist by remember { mutableStateOf(true) }
    
    val loadingDialog = rememberLoadingDialog()
    val confirmDialog = rememberConfirmDialog(onConfirm = {}, onDismiss = {})

    val revertVersion by RebootManager.revertVersion.collectAsState()
    LaunchedEffect(revertVersion) {
        if (revertVersion > 0) {
            viewModel.refreshDisableTweak()
        }
    }

    LaunchedEffect(viewModel.disableTweakState) {
        viewModel.disableTweakState?.let {
            RebootManager.captureBaselineOnce("disable_tweak", it)
        }
    }

    LoadingDialogHost(handle = loadingDialog)
    ConfirmDialogHost(handle = confirmDialog)

    // Gamepad shortcuts: Square opens Tweaks search, Triangle toggles the cloud
    // (backup/restore) sheet beside it.
    val isCurrentPage = LocalIsCurrentPagerPage.current
    val isPagerActive = LocalMainPagerActive.current
    val pageIndex = LocalPagerPageIndex.current
    RegisterGamepadActions(
        enabled = isCurrentPage && isPagerActive,
        hasSearch = true,
        isSearchOpen = false,
        onSearchToggle = { navController.navigate(SearchTab.Tweaks.searchRoute) },
        hasTopAction = true,
        isTopActionOpen = showBackupRestoreSheet,
        onTopAction = { showBackupRestoreSheet = !showBackupRestoreSheet },
        onCloseOverlay = {
            var closed = false
            if (showBackupRestoreSheet && !requestHideBackupRestoreSheet) { requestHideBackupRestoreSheet = true; closed = true }
            if (showRendererDialog) { showRendererDialog = false; closed = true }
            if (showRefreshRateDialog) { showRefreshRateDialog = false; closed = true }
            if (showBackupOptionsDialog) { showBackupOptionsDialog = false; closed = true }
            if (showRestoreDialog) { showRestoreDialog = false; closed = true }
            closed
        },
        scrollState = listState,
        onScrollDelta = { delta ->
            scrollBehavior.state.heightOffset =
                (scrollBehavior.state.heightOffset - delta)
                    .coerceIn(scrollBehavior.state.heightOffsetLimit, 0f)
        }
    )

    val createDocLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        uri?.let {
            scope.launch {
                val success = loadingDialog.withLoading {
                    viewModel.createConfigFileBackup(context, it, optBackupTweaks, optBackupApplist)
                }
                if (success) {
                    snackbarHostState.showSnackbar(context.getString(R.string.dialog_backup_success))
                } else {
                    snackbarHostState.showSnackbar(context.getString(R.string.dialog_backup_fail))
                }
            }
        }
    }
    
    val openDocLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            showBackupRestoreSheet = false
            scope.launch {
                loadingDialog.withLoading {
                    val result = viewModel.validateAndRestoreFile(context, it)
                    if (result.isValid && result.data != null) {
                        pendingRestoreResult = result
                        optRestoreTweaks = result.hasTweaks
                        optRestoreApplist = result.hasApplist
                        showRestoreDialog = true
                    } else {
                        confirmDialog.showConfirm(context.getString(R.string.dialog_restore_fail_title), result.message, context.getString(android.R.string.ok), null)
                    }
                }
            }
        }
    }

    // .exec() is a blocking su round-trip. Left on the main thread it stalls the
    // first frame of the Tweaks tab, which is exactly when this screen is
    // entered, so move it off and let the row render immediately.
    var isFullModeEnabled by remember { mutableStateOf(false) }
    var socType by remember { mutableStateOf<String?>(null) }
    var infoCardDismissed by remember {
        mutableStateOf(settingsPrefs.getBoolean("tweaks_info_card_dismissed", false))
    }
    LaunchedEffect(Unit) {
        isFullModeEnabled = withContext(Dispatchers.IO) {
            DebugUtils.isFullModeEnabled()
        }
        socType = withContext(Dispatchers.IO) {
            getChipsetVendor(context)
        }
    }

    // Read once for the whole screen. The restore dialog compared the backup's
    // SoC against this property in three separate places, two of them inside
    // content lambdas, so every recomposition of that dialog paid a fresh
    // property read. The value is fixed for as long as the screen is composed.
    // produceState rather than a plain read because the read needs a dispatcher
    // hop, and a bare `remember` block is not a suspend context.
    val currentSocType by produceState("") {
        value = withContext(Dispatchers.IO) {
            ConfigUtils.load().socType?.toString().orEmpty()
        }
    }

    // The renderer prop and the display mode can be changed from outside the app (the
    // module's CLI, another app, a shell). Poll the small read so the tiles follow those
    // changes while the screen is composed, instead of waiting for the app to be reopened.
    LaunchedEffect(Unit) {
        viewModel.loadAllConfiguration(context)
        while (true) {
            delay(2_000)
            viewModel.refreshDisplayState(context)
        }
    }

    // Coming back from another app should be instant, without waiting for the next poll.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                sidepanelOn = settingsPrefs.getBoolean("gamespace_sidepanel_enabled", false)
                scope.launch(Dispatchers.IO) { viewModel.refreshDisplayState(context) }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        modifier = if (!isLandscapeNav()) Modifier.nestedScroll(scrollBehavior.nestedScrollConnection) else Modifier,
        topBar = {
            // Landscape drops the bar: the dock names the page and carries both actions.
            if (!isLandscapeNav()) {
                TweakScreenTopAppBar(
                    scrollBehavior = scrollBehavior,
                    onSearchClick = { navController.navigate(SearchTab.Tweaks.searchRoute) },
                    onMoreClick = { showBackupRestoreSheet = true },
                    modifier = backupOptionsOrigin.trackedModifier(),
                    onMoreModifier = backupOptionsOrigin.trackedModifier(),
                )
            }
            PublishNavDockActions(
                listOf(
                    NavDockAction(
                        icon = Icons.Default.Search,
                        contentDescription = stringResource(R.string.cd_search),
                        onClick = { navController.navigate(SearchTab.Tweaks.searchRoute) }
                    ),
                    NavDockAction(
                        icon = Icons.Outlined.Cloud,
                        contentDescription = stringResource(R.string.cd_menu),
                        onClick = { showBackupRestoreSheet = true },
                        topActionBadge = true
                    )
                )
            )
        },
        snackbarHost = {
            ZenithSnackbarHost(
                hostState = snackbarHostState,
                portraitBottomPadding = 100.dp,
                landscapeDockClearance = true
            )
        },
        containerColor = scaffoldColor,
        contentColor = ScaffoldContentColor()
    ) { innerPadding ->

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().hazePageSource().gamepadScreenEntry(page = pageIndex),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding(),
                start = 16.dp + safeAreaStartInset(),
                end = 16.dp + navBarEndClearance(),
                bottom = navBarBottomClearance(
                    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                )
            )
        ) {

            item {
                val motionScheme = MaterialTheme.motionScheme
                AnimatedVisibility(
                    visible = !infoCardDismissed,
                    enter = expandVertically(motionScheme.defaultSpatialSpec()) + fadeIn(motionScheme.defaultEffectsSpec()),
                    exit = shrinkVertically(motionScheme.defaultSpatialSpec()) + fadeOut(motionScheme.defaultEffectsSpec())
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(16.dp))
                        ExpressiveList(
                            content = listOf(
                                {
                                    ExpressiveInfoCard(
                                        supportingContent = { Text(text = stringResource(R.string.str_these_settings_apply_to_all_en)) },
                                        leadingContent = { LeadingIcon(icon = Icons.Filled.Info) },
                                        trailingContent = {
                                            IconButton(
                                                onClick = {
                                                    infoCardDismissed = true
                                                    settingsPrefs.edit().putBoolean("tweaks_info_card_dismissed", true).apply()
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

            item {
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    JumpRow(
                        activeId = jumpPulse,
                        entryId = "tweaks.sidepanels",
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        ExpressiveTile(
                            modifier = Modifier.fillMaxSize(),
                            icon = Icons.AutoMirrored.Rounded.ViewSidebar,
                            label = stringResource(R.string.sidepanels_title),
                            value = stringResource(if (sidepanelOn) R.string.enabled else R.string.disabled),
                            highlight = sidepanelOn,
                            showArrow = true,
                            focusKey = "tweaks.sidepanels",
                            focusIndex = 1,
                            horizontalNav = HorizontalNav.BLOCK_LEFT
                        ) {
                            navController.navigate("sidepanelscreen")
                        }
                    }

                    JumpRow(
                        activeId = jumpPulse,
                        entryId = "tweaks.fps_telemetry",
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        ExpressiveTile(
                            modifier = Modifier.fillMaxSize(),
                            icon = Icons.Rounded.QueryStats,
                            label = stringResource(R.string.fps_telemetry_title),
                            value = stringResource(R.string.fps_telemetry_subtitle),
                            highlight = true,
                            showArrow = true,
                            focusKey = "tweaks.fps_telemetry",
                            focusIndex = 1,
                            horizontalNav = HorizontalNav.BLOCK_RIGHT
                        ) {
                            navController.navigate("fpstelemetryscreen")
                        }
                    }
                }
            }

            item { JumpRow(activeId = jumpPulse, entryId = "tweaks.section_general", highlightShape = azShape(14.dp)) { TweaksSectionTitle(text = stringResource(R.string.section_general)) } }
            item {
                val motionScheme = MaterialTheme.motionScheme
                AnimatedContent(
                    targetState = viewModel.disableTweakState != null,
                    transitionSpec = {
                        fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.defaultEffectsSpec())
                    },
                    label = "tweaksGeneralLoaded"
                ) { loaded ->
                    if (loaded) {
                        val isDisabled = viewModel.disableTweakState == true
                        Column {
                            ExpressiveList(
                                content = listOf(
                                    {
                                        JumpRow(activeId = jumpPulse, entryId = "tweaks.disable_tweak") {
                                            ExpressiveSwitchItem(
                                                icon = Icons.Filled.DeveloperBoardOff,
                                                title = stringResource(R.string.disable_tweak),
                                                summary = stringResource(R.string.disable_tweak_desc),
                                                checked = isDisabled,
                                                onCheckedChange = { isChecked ->
                                                    viewModel.updateDisableTweak(isChecked)
                                                    RebootManager.checkAgainstBaseline("disable_tweak", isChecked)
                                                },
                                                focusKey = "tweaks.disable_tweak",
                                                focusIndex = 3
                                            )
                                        }
                                    }
                                )
                            )
                            AnimatedVisibility(
                                visible = isDisabled,
                                enter = expandVertically(motionScheme.defaultSpatialSpec()) + fadeIn(motionScheme.defaultEffectsSpec()),
                                exit = shrinkVertically(motionScheme.defaultSpatialSpec()) + fadeOut(motionScheme.defaultEffectsSpec())
                            ) {
                                Column {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    ExpressiveList(
                                        content = listOf(
                                            {
                                                ExpressiveInfoCard(
                                                    leadingContent = {
                                                        LeadingIcon(
                                                            icon = Icons.Rounded.WarningAmber,
                                                            containerColor = colorScheme.errorContainer,
                                                            contentColor = colorScheme.onErrorContainer
                                                        )
                                                    },
                                                    supportingContent = {
                                                        Text(
                                                            text = stringResource(R.string.tweaks_paused_desc),
                                                            color = colorScheme.onSurface
                                                        )
                                                    },
                                                    containerColor = colorScheme.errorContainer.copy(alpha = 0.35f),
                                                    onClick = null
                                                )
                                            }
                                        )
                                    )
                                }
                            }
                        }
                    } else {
                        SectionLoadingIndicator(rowCount = 1)
                    }
                }
            }

            item { JumpRow(activeId = jumpPulse, entryId = "tweaks.section_performance", highlightShape = azShape(14.dp)) { TweaksSectionTitle(text = stringResource(R.string.section_performance)) } }
            item {
                val motionScheme = MaterialTheme.motionScheme
                AnimatedContent(
                    targetState = socType != null && viewModel.liteState != null,
                    transitionSpec = {
                        fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.defaultEffectsSpec())
                    },
                    label = "tweaksPerfLoaded"
                ) { loaded ->
                    if (loaded) {
                        val isMediaTek = socType == "mediatek"

                        ExpressiveList(
                            content = listOf(
                                {
                                    JumpRow(activeId = jumpPulse, entryId = "tweaks.perf_lite") {
                                        ExpressiveSwitchItem(
                                            icon = Icons.Rounded.Bolt,
                                            title = stringResource(R.string.perf_lite_mode),
                                            summary = stringResource(R.string.perf_lite_mode_desc),
                                            checked = viewModel.liteState == true,
                                            onCheckedChange = { viewModel.updateLiteMode(it) },
                                            focusKey = "tweaks.perf_lite",
                                            focusIndex = 5
                                        )
                                    }
                                },
                                {
                                    JumpRow(activeId = jumpPulse, entryId = "tweaks.fpsgo") {
                                        ExpressiveListItem(
                                            leadingContent = { LeadingIcon(icon = Icons.Rounded.Speed) },
                                            onClick = {
                                                if (isMediaTek) {
                                                    navController.navigate("fpsgoscreen")
                                                }
                                            },
                                            enabled = isMediaTek,
                                            headlineContent = { Text(text = stringResource(R.string.str_fpsgo_settings)) },
                                            supportingContent = {
                                                Text(
                                                    text = if (isMediaTek)
                                                        stringResource(R.string.str_fpsgo_desc)
                                                    else
                                                        stringResource(R.string.str_fpsgo_unavailable)
                                                )
                                            },
                                            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                                            focusKey = "tweaks.fpsgo",
                                            focusIndex = 5
                                        )
                                    }
                                }
                            )
                        )
                    } else {
                        SectionLoadingIndicator(rowCount = 2)
                    }
                }
            }

            item { JumpRow(activeId = jumpPulse, entryId = "tweaks.section_additional", highlightShape = azShape(14.dp)) { TweaksSectionTitle(stringResource(R.string.section_additionalsettings)) } }
            item {
                val motionScheme = MaterialTheme.motionScheme
                val additionalLoaded = viewModel.preloadState != null &&
                    viewModel.memKillerState != null &&
                    viewModel.appPriorState != null &&
                    viewModel.dndState != null &&
                    viewModel.fstrimState != null
                AnimatedContent(
                    targetState = additionalLoaded,
                    transitionSpec = {
                        fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.defaultEffectsSpec())
                    },
                    label = "tweaksAdditionalLoaded"
                ) { loaded ->
                    if (loaded) {
                        ExpressiveList(
                            content = buildList {
                                add {
                                    JumpRow(activeId = jumpPulse, entryId = "tweaks.game_preload") {
                                        ExpressiveSwitchItem(
                                            icon = Icons.Rounded.RocketLaunch,
                                            title = stringResource(R.string.game_preload),
                                            summary = stringResource(R.string.game_preload_desc),
                                            checked = viewModel.preloadState == true,
                                            onCheckedChange = { viewModel.updatePreloadMode(it) },
                                            focusKey = "tweaks.game_preload",
                                            focusIndex = 7
                                        )
                                    }
                                }
                                if (isFullModeEnabled) {
                                    add {
                                        JumpRow(activeId = jumpPulse, entryId = "tweaks.memory_killer") {
                                            ExpressiveSwitchItem(
                                                icon = Icons.Rounded.CleaningServices,
                                                title = stringResource(R.string.memory_killer),
                                                summary = stringResource(R.string.memory_killer_desc),
                                                checked = viewModel.memKillerState == true,
                                                onCheckedChange = { viewModel.updateMemoryKiller(it) },
                                                focusKey = "tweaks.memory_killer",
                                                focusIndex = 7
                                            )
                                        }
                                    }
                                }
                                if (isFullModeEnabled) {
                                    add {
                                        JumpRow(activeId = jumpPulse, entryId = "tweaks.app_priority") {
                                            ExpressiveSwitchItem(
                                                icon = Icons.Rounded.SwapVerticalCircle,
                                                title = stringResource(R.string.app_priority_control),
                                                summary = stringResource(R.string.app_priority_control_desc),
                                                checked = viewModel.appPriorState == true,
                                                onCheckedChange = { viewModel.updateAppPriority(it) },
                                                focusKey = "tweaks.app_priority",
                                                focusIndex = 7
                                            )
                                        }
                                    }
                                }
                                add {
                                    JumpRow(activeId = jumpPulse, entryId = "tweaks.dnd") {
                                        ExpressiveSwitchItem(
                                            icon = Icons.Rounded.DoNotDisturbOn,
                                            title = stringResource(R.string.dnd_mode_gaming),
                                            summary = stringResource(R.string.dnd_mode_gaming_desc),
                                            checked = viewModel.dndState == true,
                                            onCheckedChange = { viewModel.updateDndMode(it) },
                                            focusKey = "tweaks.dnd",
                                            focusIndex = 7
                                        )
                                    }
                                }
                                if (isFullModeEnabled) {
                                    add {
                                        JumpRow(activeId = jumpPulse, entryId = "tweaks.fstrim") {
                                            ExpressiveSwitchItem(
                                                icon = Icons.Outlined.ContentCut,
                                                title = stringResource(R.string.trim_filesystem),
                                                summary = stringResource(R.string.trim_filesystem_desc),
                                                checked = viewModel.fstrimState == true,
                                                onCheckedChange = { viewModel.updateFstrim(it) },
                                                focusKey = "tweaks.fstrim",
                                                focusIndex = 7
                                            )
                                        }
                                    }
                                }
                                add {
                                    JumpRow(activeId = jumpPulse, entryId = "tweaks.governors") {
                                        ExpressiveListItem(
                                            leadingContent = { LeadingIcon(icon = Icons.Filled.Ballot) },
                                            onClick = { navController.navigate("governorsettings") },
                                            headlineContent = { Text(stringResource(R.string.gov_settings)) },
                                            supportingContent = { Text(stringResource(R.string.gov_settingsdesc)) },
                                            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                                            focusKey = "tweaks.governors",
                                            focusIndex = 7
                                        )
                                    }
                                }
                            }
                        )
                    } else {
                        SectionLoadingIndicator(rowCount = 3)
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
                val motionScheme = MaterialTheme.motionScheme
                AnimatedContent(
                    targetState = viewModel.currentRefreshRate != null && viewModel.currentRenderer != null,
                    transitionSpec = {
                        fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.defaultEffectsSpec())
                    },
                    label = "tweaksDisplayTilesLoaded"
                ) { loaded ->
                    if (loaded) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            JumpRow(
                                activeId = jumpPulse,
                                entryId = "tweaks.refresh_rate",
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .then(refreshRateOrigin.trackedModifier())
                            ) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = !showRefreshRateDialog,
                                    enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 180))),
                                    exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 120))),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    val tileShape = azShape(26.dp)
                                    val sharedTileModifier = if (sharedScope != null) {
                                        with(sharedScope) {
                                            Modifier.sharedBounds(
                                                sharedContentState = rememberSharedContentState(key = refreshRateSharedKey),
                                                animatedVisibilityScope = this@AnimatedVisibility,
                                                enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 180))),
                                                exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 120))),
                                                boundsTransform = FixedMotion.fixedBoundsTransform(context),
                                                zIndexInOverlay = if (showRefreshRateDialog) 2f else 0f,
                                                clipInOverlayDuringTransition = OverlayClip(tileShape)
                                            )
                                        }
                                    } else {
                                        Modifier
                                    }
                                    val isMultiRefreshRate = remember(context) { isMultiRefreshRateSupported(context) }
                                    ExpressiveTile(
                                        modifier = Modifier.fillMaxSize().then(sharedTileModifier),
                                        icon = Icons.Rounded.WebStories,
                                        label = stringResource(R.string.refreshrates),
                                        value = stringResource(R.string.refresh_rate_format, viewModel.currentRefreshRate.toString()),
                                        showArrow = isMultiRefreshRate,
                                        highlight = isMultiRefreshRate,
                                        enabled = isMultiRefreshRate,
                                        isLoading = viewModel.isRefreshRateLoading,
                                        focusKey = "tweaks.refresh_rate",
                                        focusIndex = 8,
                                        horizontalNav = HorizontalNav.BLOCK_LEFT
                                    ) {
                                        if (isMultiRefreshRate) showRefreshRateDialog = true
                                    }
                                }
                            }

                            JumpRow(
                                activeId = jumpPulse,
                                entryId = "tweaks.renderer",
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .then(rendererOrigin.trackedModifier())
                            ) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = !showRendererDialog,
                                    enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 180))),
                                    exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 120))),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    val tileShape = azShape(26.dp)
                                    val sharedTileModifier = if (sharedScope != null) {
                                        with(sharedScope) {
                                            Modifier.sharedBounds(
                                                sharedContentState = rememberSharedContentState(key = rendererSharedKey),
                                                animatedVisibilityScope = this@AnimatedVisibility,
                                                enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 180))),
                                                exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 120))),
                                                boundsTransform = FixedMotion.fixedBoundsTransform(context),
                                                zIndexInOverlay = if (showRendererDialog) 2f else 0f,
                                                clipInOverlayDuringTransition = OverlayClip(tileShape)
                                            )
                                        }
                                    } else {
                                        Modifier
                                    }
                                    ExpressiveTile(
                                        modifier = Modifier.fillMaxSize().then(sharedTileModifier),
                                        icon = Icons.Rounded.SettingsSuggest,
                                        label = stringResource(R.string.renderer_label),
                                        value = formatRendererLabel(context, viewModel.currentRenderer ?: ""),
                                        showArrow = true,
                                        highlight = true,
                                        isLoading = viewModel.isRendererLoading,
                                        focusKey = "tweaks.renderer",
                                        focusIndex = 8,
                                        horizontalNav = HorizontalNav.BLOCK_RIGHT
                                    ) {
                                        showRendererDialog = true
                                    }
                                }
                            }
                        }
                    } else {
                        SectionLoadingIndicator(rowCount = 2)
                    }
                }
            }

            item { JumpRow(activeId = jumpPulse, entryId = "tweaks.section_power_thermal", highlightShape = azShape(14.dp)) { TweaksSectionTitle(text = stringResource(R.string.section_power_thermal)) } }
            item {
                val motionScheme = MaterialTheme.motionScheme
                AnimatedContent(
                    targetState = viewModel.thermalState != null,
                    transitionSpec = {
                        fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.defaultEffectsSpec())
                    },
                    label = "tweaksPowerThermalLoaded"
                ) { loaded ->
                    if (loaded) {
                        val thermalActive = viewModel.thermalState == true
                        ExpressiveList(
                            content = listOf(
                                {
                                    JumpRow(activeId = jumpPulse, entryId = "tweaks.bypass_charge") {
                                        ExpressiveListItem(
                                            leadingContent = { LeadingIcon(icon = Icons.Filled.Cable) },
                                            onClick = { navController.navigate("bypasschg") },
                                            headlineContent = { Text(stringResource(R.string.bcharging)) },
                                            supportingContent = { Text(stringResource(R.string.bcharging_desc)) },
                                            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                                            focusKey = "tweaks.bypass_charge",
                                            focusIndex = 10
                                        )
                                    }
                                },
                                {
                                    JumpRow(activeId = jumpPulse, entryId = "tweaks.thermalcore") {
                                        ExpressiveListItem(
                                            leadingContent = { LeadingIcon(icon = Icons.Filled.ThermostatAuto) },
                                            onClick = { navController.navigate("thermalcore") },
                                            headlineContent = { Text(stringResource(R.string.thermalcore_service)) },
                                            supportingContent = {
                                                val pillColor = if (thermalActive) {
                                                    colorScheme.primary
                                                } else {
                                                    colorScheme.onSurfaceVariant
                                                }
                                                Column {
                                                    Text(
                                                        text = stringResource(R.string.thermalcore_service_merged_desc),
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Surface(
                                                        color = pillColor.copy(alpha = 0.1f),
                                                        shape = azShape(14.dp),
                                                        modifier = Modifier.padding(top = 4.dp)
                                                    ) {
                                                        Text(
                                                            text = stringResource(if (thermalActive) R.string.common_active else R.string.common_off),
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                            color = pillColor,
                                                            style = MaterialTheme.typography.bodySmall.copy(
                                                                fontSize = 9.sp,
                                                                fontWeight = FontWeight.ExtraBold
                                                            )
                                                        )
                                                    }
                                                }
                                            },
                                            trailingContent = {
                                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                                            },
                                            focusKey = "tweaks.thermalcore",
                                            focusIndex = 10
                                        )
                                    }
                                }
                            )
                        )
                    } else {
                        SectionLoadingIndicator(rowCount = 2)
                    }
                }
            }

            item { JumpRow(activeId = jumpPulse, entryId = "tweaks.section_addons", highlightShape = azShape(14.dp)) { TweaksSectionTitle(stringResource(R.string.section_addons)) } }
            item {
                ExpressiveList(
                    content = listOf(
                        {
                            JumpRow(activeId = jumpPulse, entryId = "tweaks.colors") {
                                ExpressiveListItem(
                                    leadingContent = { LeadingIcon(icon = Icons.Filled.FilterBAndW) },
                                    onClick = { navController.navigate("colorscheme") },
                                    headlineContent = { Text(stringResource(R.string.color_scheme)) },
                                    supportingContent = { Text(stringResource(R.string.schemecolordesc)) },
                                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                                    focusKey = "tweaks.colors",
                                    focusIndex = 12
                                )
                            }
                        },
                        {
                            JumpRow(activeId = jumpPulse, entryId = "tweaks.prefs") {
                                ExpressiveListItem(
                                    leadingContent = { LeadingIcon(icon = Icons.Filled.AddToPhotos) },
                                    onClick = { navController.navigate("preferenced") },
                                    headlineContent = { Text(stringResource(R.string.prefs)) },
                                    supportingContent = { Text(stringResource(R.string.prefsdesc)) },
                                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                                    focusKey = "tweaks.prefs",
                                    focusIndex = 12
                                )
                            }
                        }
                    )
                )
            }
        }
    }

    RootAppDialog {
        BackupRestoreBottomSheet(
            show = showBackupRestoreSheet,
            onDismiss = {
                showBackupRestoreSheet = false
                requestHideBackupRestoreSheet = false
            },
            onBackup = {
                showBackupRestoreSheet = false
                requestHideBackupRestoreSheet = false
                showBackupOptionsDialog = true
            },
            onRestore = {
                openDocLauncher.launch(arrayOf("application/octet-stream", "*/*"))
            },
            externalHideRequest = requestHideBackupRestoreSheet,
            onExternalHideConsumed = { requestHideBackupRestoreSheet = false }
        )
    }

    RootAppDialog {
        CustomContentDialog(
            visible = showBackupOptionsDialog,
            title = context.getString(R.string.dialog_backup_options_title),
            origin = backupOptionsOrigin.origin,
            confirmText = context.getString(R.string.dialog_backup_options_confirm),
            confirmEnabled = optBackupTweaks || optBackupApplist,
            onDismiss = { showBackupOptionsDialog = false },
            onConfirm = {
                showBackupOptionsDialog = false
                val sdf = java.text.SimpleDateFormat("ddMMyyyy_HHmmss", java.util.Locale.getDefault())
                val timestamp = sdf.format(java.util.Date())
                val dynamicFileName = "AZenithConfig_Backup_$timestamp.zx"
                createDocLauncher.launch(dynamicFileName)
            }
        ) {
            Column {
                Text(
                    text = stringResource(R.string.str_select_the_configurations_you),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .gamepadFocusOutline(
                            shape = RoundedCornerShape(12.dp),
                            focusKey = "dialog.backup.tweaks",
                            onActivate = { optBackupTweaks = !optBackupTweaks }
                        )
                        .clickable { optBackupTweaks = !optBackupTweaks }
                ) {
                    Checkbox(checked = optBackupTweaks, onCheckedChange = { optBackupTweaks = it })
                    Text(stringResource(R.string.str_tweak_configuration_settings), color = MaterialTheme.colorScheme.onSurface)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .gamepadFocusOutline(
                            shape = RoundedCornerShape(12.dp),
                            focusKey = "dialog.backup.applist",
                            onActivate = { optBackupApplist = !optBackupApplist }
                        )
                        .clickable { optBackupApplist = !optBackupApplist }
                ) {
                    Checkbox(checked = optBackupApplist, onCheckedChange = { optBackupApplist = it })
                    Text(stringResource(R.string.str_per_app_applist_settings), color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }

    RootAppDialog {
        CustomContentDialog(
            visible = showRestoreDialog,
            title = context.getString(R.string.str_restore_configuration),
            origin = restoreDialogOrigin.origin,
            confirmText = context.getString(R.string.dialog_restore_confirm),
            confirmEnabled = pendingRestoreResult?.let { result ->
                val isSocMismatch = result.socType != currentSocType
                (optRestoreTweaks && !isSocMismatch) || optRestoreApplist
            } ?: false,
            onDismiss = { showRestoreDialog = false },
            onConfirm = {
                showRestoreDialog = false


                pendingRestoreResult?.let { result ->
                    val dataToRestore = result.data
                    val isSocMismatch = result.socType != currentSocType

                    if (dataToRestore != null) {
                        scope.launch {
                            loadingDialog.withLoading {
                                viewModel.applyRestoreData(context, dataToRestore, optRestoreTweaks && !isSocMismatch, optRestoreApplist)
                                viewModel.loadAllConfiguration(context)
                            }
                        }
                    }
                }
            }
        ) {

            pendingRestoreResult?.let { result ->
                val socName = zx.azenith.ui.util.BackupManager.getSocName(context, result.socType)
                val isSocMismatch = result.socType != currentSocType

                Column {
                    Text(
                        text = stringResource(R.string.str_backup_content_detected_select),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))

                    if (isSocMismatch && result.hasTweaks) {
                        Text(
                            stringResource(R.string.str_warning_backup_is_for_socname, socName),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(8.dp))
                    }

                    if (result.hasTweaks) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .gamepadFocusOutline(
                                    shape = RoundedCornerShape(12.dp),
                                    focusKey = "dialog.restore.tweaks",
                                    onActivate = { if (!isSocMismatch) optRestoreTweaks = !optRestoreTweaks }
                                )
                                .clickable { if (!isSocMismatch) optRestoreTweaks = !optRestoreTweaks }
                        ) {
                            Checkbox(
                                checked = optRestoreTweaks && !isSocMismatch,
                                onCheckedChange = { if (!isSocMismatch) optRestoreTweaks = it },
                                enabled = !isSocMismatch
                            )
                            Text(stringResource(R.string.str_tweak_configuration_settings), color = if (isSocMismatch) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    if (result.hasApplist) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .gamepadFocusOutline(
                                    shape = RoundedCornerShape(12.dp),
                                    focusKey = "dialog.restore.applist",
                                    onActivate = { optRestoreApplist = !optRestoreApplist }
                                )
                                .clickable { optRestoreApplist = !optRestoreApplist }
                        ) {
                            Checkbox(checked = optRestoreApplist, onCheckedChange = { optRestoreApplist = it })
                            Text(stringResource(R.string.str_per_app_applist_settings), color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
    }

    RootAppDialog {
        RendererDialog(
            show = showRendererDialog,
            onDismiss = { showRendererDialog = false },
            onRenderer = { reason -> viewModel.executeSetRenderer(reason, context) },
            origin = rendererOrigin.origin,
            sharedKey = rendererSharedKey,
            currentRenderer = viewModel.currentRenderer
        )
    }

    RootAppDialog {
        RefreshRatePickerDialog(
            show = showRefreshRateDialog,
            onDismiss = { showRefreshRateDialog = false },
            onRefreshRatePicker = { reason -> viewModel.executeSetRefreshRates(reason, context) },
            origin = refreshRateOrigin.origin,
            sharedKey = refreshRateSharedKey,
            currentRefreshRate = viewModel.currentRefreshRate?.toString()
        )
    }
}

@Composable
fun SectionLoadingIndicator(rowCount: Int = 3) {
    SkeletonSettingsList(rowCount = rowCount)
}

@Composable
fun TweaksSectionTitle(text: String) {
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

@Composable
fun FreqLimitSliderItem(
    icon: ImageVector? = null,
    initialValue: Float,
    labels: List<String>,
    onSaved: (Float) -> Unit
) {
    var sliderValue by remember { mutableStateOf(initialValue) }
    val colorScheme = MaterialTheme.colorScheme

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
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (icon != null) {
                    LeadingIcon(icon = icon, contentDescription = stringResource(R.string.freq_offset))
                    Spacer(modifier = Modifier.width(16.dp))
                }
                Text(
                    text = stringResource(R.string.freq_offset),
                    style = MaterialTheme.typography.titleMedium,
                    color = colorScheme.onSurface
                )
            }
            
            Surface(
                color = if (sliderValue.roundToInt() == 0) colorScheme.surfaceVariant else colorScheme.primaryContainer,
                shape = azShape(12.dp)
            ) {
                Text(
                    text = if (sliderValue.roundToInt() == 0) stringResource(R.string.disabled) else labels[sliderValue.roundToInt()],
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (sliderValue.roundToInt() == 0) colorScheme.onSurfaceVariant else colorScheme.onPrimaryContainer
                )
            }
        }
        
        Spacer(modifier = Modifier.height(4.dp))
        ZenithSlider(
            value = sliderValue,
            onValueChange = { sliderValue = it },
            onValueChangeFinished = { onSaved(sliderValue) },
            valueRange = 0f..6f,
            steps = 5,
            modifier = Modifier.fillMaxWidth().height(40.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(stringResource(R.string.disabled), style = MaterialTheme.typography.labelSmall, color = colorScheme.outline)
            Text(stringResource(R.string.str_40), style = MaterialTheme.typography.labelSmall, color = colorScheme.outline)
        }
    }
}

@Composable
fun ExpressiveTile(
    modifier: Modifier,
    icon: ImageVector,
    label: String,
    value: String,
    highlight: Boolean,
    showArrow: Boolean = false,
    isLoading: Boolean = false,
    enabled: Boolean = true,
    wide: Boolean = false,
    focusKey: String? = null,
    focusIndex: Int? = null,
    horizontalNav: HorizontalNav = HorizontalNav.BLOCK_BOTH,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val motionScheme = MaterialTheme.motionScheme

    val cardBgColor = colorScheme.surfaceContainerLow
    val tileShape = azShape(26.dp)
    val animatedAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.5f,
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "ExpressiveTileAlpha"
    )

    val highlightTransition = updateTransition(
        targetState = highlight,
        label = "ExpressiveTileHighlight"
    )

    val iconBoxBgColor by highlightTransition.animateColor(
        transitionSpec = { motionScheme.defaultEffectsSpec() },
        label = "iconBoxBgColorAnim"
    ) { isHighlighted ->
        if (isHighlighted) colorScheme.primaryContainer else colorScheme.surfaceVariant.copy(alpha = 0.5f)
    }

    val iconColor by highlightTransition.animateColor(
        transitionSpec = { motionScheme.defaultEffectsSpec() },
        label = "iconColorAnim"
    ) { isHighlighted ->
        if (isHighlighted) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier
            .graphicsLayer { alpha = animatedAlpha }
            .clip(tileShape)
            .then(
                if (enabled) {
                    Modifier
                        .gamepadFocusOutline(
                            shape = tileShape,
                            onActivate = onClick,
                            focusKey = focusKey,
                            focusIndex = focusIndex,
                            horizontalNav = horizontalNav
                        )
                        .clickable { onClick() }
                } else {
                    Modifier
                }
            )
            .animateContentSize(animationSpec = tween(BlurCrossfadeDurationMillis)),
        color = cardBgColor,
        shape = tileShape
    ) {
        if (wide) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExpressiveTileIconBox(
                    modifier = Modifier.size(82.dp),
                    icon = icon,
                    iconColor = iconColor,
                    boxColor = iconBoxBgColor,
                    showArrow = showArrow
                )
                Spacer(modifier = Modifier.width(14.dp))
                ExpressiveTileContent(
                    label = label,
                    value = value,
                    isLoading = isLoading,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                )
            }
        } else {
            Column(
                modifier = Modifier.padding(14.dp)
            ) {
                ExpressiveTileIconBox(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(82.dp),
                    icon = icon,
                    iconColor = iconColor,
                    boxColor = iconBoxBgColor,
                    showArrow = showArrow
                )

                Spacer(modifier = Modifier.height(14.dp))

                ExpressiveTileContent(
                    label = label,
                    value = value,
                    isLoading = isLoading,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun ExpressiveTileIconBox(
    modifier: Modifier,
    icon: ImageVector,
    iconColor: Color,
    boxColor: Color,
    showArrow: Boolean
) {
    Box(
        modifier = modifier
            .clip(azShape(18.dp))
            .background(boxColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(36.dp)
        )

        if (showArrow) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(20.dp),
                tint = iconColor.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
private fun ExpressiveTileContent(
    label: String,
    value: String,
    isLoading: Boolean,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BlurCrossfadeText(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = colorScheme.primary
                )
            }
        }
    }
}


@Composable
fun TweakScreenTopAppBar(
    scrollBehavior: TopAppBarScrollBehavior,
    onSearchClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    onMoreModifier: Modifier = Modifier
) {

    Box(
    modifier = modifier
        .fillMaxWidth()
        .gamepadNotFocusable()
        .appBarFade(MaterialTheme.colorScheme.surface, scrollBehavior.state.overlappedFraction)
        .statusBarsPadding()
    ) {
        LargeFlexibleTopAppBar(
            navigationIcon = {
                Box(
                    modifier = Modifier
                        .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Image(
                        painter = painterResource(R.drawable.avatar),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            },
            title = {
                Text(
                    text = stringResource(R.string.nav_tweaks),
                    fontWeight = FontWeight.Bold
                )
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent
            ),
            actions = {
                GamepadActionBadge(topAction = false) {
                    IconButton(
                        onClick = onSearchClick,
                        modifier = Modifier.focusProperties { canFocus = false }
                    ) {
                        Icon(Icons.Default.Search, contentDescription = stringResource(R.string.cd_search))
                    }
                }
                GamepadActionBadge(topAction = true) {
                    IconButton(
                        onClick = onMoreClick,
                        modifier = onMoreModifier.focusProperties { canFocus = false }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Cloud,
                            contentDescription = stringResource(R.string.cd_menu)
                        )
                    }
                }
            },
            scrollBehavior = scrollBehavior,
            windowInsets = WindowInsets(0, 0, 0, 0)
        )
    }
}
