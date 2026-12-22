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


import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import zx.azenith.ui.util.RootUtils
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import zx.azenith.R
import zx.azenith.ui.component.*
import zx.azenith.ui.gamespace.launchGameSpaceSeamless
import zx.azenith.ui.util.FixedMotion
import zx.azenith.ui.util.RebootManager
import zx.azenith.ui.theme.azShape
import zx.azenith.ui.theme.currentPersonalization
import zx.azenith.ui.viewmodel.HomeViewModel
import zx.azenith.ui.viewmodel.RootStatusState
import zx.azenith.ui.viewmodel.StartupStage


private const val LAUNCH_SPACE_SHARED_KEY = "home_launch_azenith_space_shared"
private const val PROFILE_DIALOG_SHARED_KEY = "home_profile_dialog_shared"
private const val REBOOT_DIALOG_SHARED_KEY = "home_pending_reboot_dialog_shared"

@Composable
fun HomeScreen(viewModel: HomeViewModel = viewModel()) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val uiState by viewModel.uiState.collectAsState()
    val pendingReboot by RebootManager.pendingReboot.collectAsState()
    val dirtyRebootKeys by RebootManager.dirtyKeys.collectAsState()
    var showPendingRebootDialog by remember { mutableStateOf(false) }
    var cancellingReboot by remember { mutableStateOf(false) }
    LaunchedEffect(pendingReboot) {
        if (!pendingReboot) cancellingReboot = false
    }

    val settingsPrefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var isBlurEnabled by remember { mutableStateOf(settingsPrefs.getBoolean("expressive_blur_ui", false)) }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val hapticFeedback = LocalHapticFeedback.current

    var showRebootSheet by remember { mutableStateOf(false) }
    var requestHideRebootSheet by remember { mutableStateOf(false) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var enteringGameSpace by remember { mutableStateOf(false) }
    val profileDialogOrigin = rememberDialogOrigin()
    val profileTileModifier = profileDialogOrigin.trackedModifier()
    val rebootDialogOrigin = rememberDialogOrigin()
    val rebootBannerModifier = rebootDialogOrigin.trackedModifier()
    val sharedScope = LocalSharedTransitionScope.current

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

    LaunchedEffect(Unit) {
        listState.scrollToItem(0)
    }
    
    LaunchedEffect(Unit) {
        RebootManager.attachContext(context)
        viewModel.refreshAiMode()
        isBlurEnabled = settingsPrefs.getBoolean("expressive_blur_ui", false)
    }

    // Gamepad: Home has no search, so Square does nothing. Triangle toggles the
    // power action (the reboot sheet) that sits beside search.
    val isCurrentPage = LocalIsCurrentPagerPage.current
    val isPagerActive = LocalMainPagerActive.current
    val pageIndex = LocalPagerPageIndex.current
    RegisterGamepadActions(
        enabled = isCurrentPage && isPagerActive,
        hasSearch = false,
        hasTopAction = true,
        isTopActionOpen = showRebootSheet,
        onTopAction = { showRebootSheet = !showRebootSheet },
        onCloseOverlay = {
            when {
                enteringGameSpace -> { enteringGameSpace = false; true }
                showRebootSheet && !requestHideRebootSheet -> { requestHideRebootSheet = true; true }
                showPendingRebootDialog -> { showPendingRebootDialog = false; true }
                showProfileDialog -> { showProfileDialog = false; true }
                else -> false
            }
        },
        scrollState = listState,
        onScrollDelta = { delta ->
            scrollBehavior.state.heightOffset =
                (scrollBehavior.state.heightOffset - delta)
                    .coerceIn(scrollBehavior.state.heightOffsetLimit, 0f)
        }
    )

    // Turning auto mode back on takes manual switching away, so a dialog left
    // open across that change would keep offering a choice that no longer applies.
    LaunchedEffect(uiState.autoMode) {
        if (uiState.autoMode != "0") showProfileDialog = false
    }

    LaunchedEffect(enteringGameSpace) {
        if (!enteringGameSpace) return@LaunchedEffect
        // Let the sharedBounds morph expand the row into the pitch-black full screen first.
        delay(270)
        launchGameSpaceSeamless(context)
        delay(380)
        enteringGameSpace = false
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = if (!isLandscapeNav()) Modifier.nestedScroll(scrollBehavior.nestedScrollConnection) else Modifier,
        topBar = {
            // Landscape drops the bar: the dock names the page and carries the reboot
            // action at its bottom, and the height goes to the page.
            if (!isLandscapeNav()) {
                HomeTopAppBar(
                    scrollBehavior = scrollBehavior,
                    onRebootClick = { showRebootSheet = true }
                )
            }
            PublishNavDockActions(
                listOf(
                    NavDockAction(
                        icon = Icons.Rounded.PowerSettingsNew,
                        contentDescription = stringResource(R.string.reboot),
                        onClick = { showRebootSheet = true },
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
        contentColor = ScaffoldContentColor(),
        containerColor = ScaffoldContainerColor(MaterialTheme.colorScheme.surface)
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().hazePageSource().gamepadScreenEntry(page = pageIndex),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 16.dp,
                start = 16.dp + safeAreaStartInset(),
                end = 16.dp + navBarEndClearance(),
                bottom = navBarBottomClearance(
                    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                )
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                // The handshake gates the status text: the module cannot be judged until the
                // shell is up, so anything earlier reports root progress rather than a verdict.
                val bannerStatus = when (uiState.startupStage) {
                    StartupStage.WaitingForRoot -> stringResource(R.string.status_waiting_for_root)
                    StartupStage.RootGranted -> stringResource(R.string.root_granted)
                    StartupStage.FetchingModule -> stringResource(R.string.status_fetching)
                    StartupStage.RootUnavailable -> stringResource(R.string.status_root_unavailable)
                    StartupStage.Ready ->
                        if (!uiState.moduleInstalled) stringResource(R.string.module_not_installed)
                        else stringResource(uiState.serviceStatusRes)
                }
                val bannerTone = when (uiState.startupStage) {
                    StartupStage.RootGranted, StartupStage.Ready -> BannerTone.Good
                    StartupStage.RootUnavailable -> BannerTone.Bad
                    else -> BannerTone.Neutral
                }
                // The pid belongs to the daemon, so it is only meaningful once the module
                // check has run and the service poll returned its first id.
                val bannerPid = if (uiState.startupStage == StartupStage.Ready) uiState.servicePid else ""

                // The running-game card (with its elapsed time) is driven by
                // gameinfo only: show it whenever gameinfo reports a running
                // game, regardless of the current profile or auto/manual mode.
                val showGameCard = !uiState.runningGamePkg.isNullOrEmpty()

                var retainedPkg by remember { mutableStateOf("") }
                var retainedStartTime by remember { mutableStateOf("00:00:00") }

                LaunchedEffect(uiState.runningGamePkg, uiState.runningGameStartTime) {
                    if (!uiState.runningGamePkg.isNullOrEmpty()) {
                        retainedPkg = uiState.runningGamePkg!!
                        retainedStartTime = uiState.runningGameStartTime ?: "00:00:00"
                    }
                }

                if (isLandscape) {


                    Column() {

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                BannerWithEasterEgg(
                                    status = bannerStatus, pid = bannerPid,
                                    isBannerEnabled = uiState.isBannerEnabled,
                                    isBlurEnabled = isBlurEnabled,
                                    modifier = Modifier.fillMaxSize(),
                                    tone = bannerTone,
                                    horizontalNav = HorizontalNav.PASS_BOTH,
                                    trailingPill = if (uiState.isBannerEnabled) {
                                        { bannerHazeState ->
                                            LaunchAZenithSpacePill(
                                                isBlurEnabled = isBlurEnabled,
                                                bannerHazeState = bannerHazeState,
                                                isEntering = enteringGameSpace,
                                                onClick = { enteringGameSpace = true }
                                            )
                                        }
                                    } else null
                                ) { }
                            }

                            Row(
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SharedProfileTile(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .then(profileTileModifier),
                                    hidden = showProfileDialog
                                ) { tileModifier ->
                                    val isServiceSuspended =
                                        uiState.serviceStatusRes == R.string.status_suspended
                                    val profileDisplayValue = if (isServiceSuspended) {
                                        stringResource(R.string.status_unknown)
                                    } else {
                                        stringResource(uiState.currentProfileRes)
                                    }
                                    InfoTile(
                                        modifier = tileModifier,
                                        icon = Icons.Rounded.Token,
                                        label = stringResource(R.string.current_profile),
                                        value = profileDisplayValue,
                                        highlight = !isServiceSuspended &&
                                            (uiState.currentProfileRes != R.string.status_initializing),
                                        isLoading = uiState.isProfileApplying,
                                        horizontalNav = HorizontalNav.PASS_BOTH,
                                        expandIconBox = true,
                                        bentoProfileValue = if (isServiceSuspended) "" else uiState.currentProfileValue,
                                        isManualMode = uiState.autoMode == "0",
                                        onLongClick = {
                                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                            viewModel.toggleAutoMode()
                                        }
                                    ) {
                                        if (uiState.autoMode == "0") {
                                            showProfileDialog = true
                                        } else {
                                            coroutineScope.launch {
                                                snackbarHostState.currentSnackbarData?.dismiss()
                                                snackbarHostState.showSnackbar(
                                                    context.getString(R.string.hold_to_switch_mode)
                                                )
                                            }
                                        }
                                    }
                                }

                                InfoTile(
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    icon = Icons.Rounded.Security,
                                    iconOverride = rootIcon(uiState.rootStatusState),
                                    label = stringResource(R.string.root_access),
                                    value = stringResource(rootValueRes(uiState.rootStatusState)),
                                    tone = rootTone(uiState.rootStatusState),
                                    highlight = false,
                                    horizontalNav = HorizontalNav.BLOCK_RIGHT,
                                    expandIconBox = true
                                ) {
                                    viewModel.refreshRootStatus { changed ->
                                        if (changed) {
                                            coroutineScope.launch {
                                                snackbarHostState.showSnackbar(
                                                    context.getString(R.string.root_status_changed)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = pendingReboot && uiState.startupStage == StartupStage.Ready,
                            enter = expandVertically(animationSpec = tween(260, easing = FastOutSlowInEasing)) +
                                fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)),
                            exit = shrinkVertically(animationSpec = tween(260, easing = FastOutSlowInEasing)) +
                                fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing))
                        ) {
                            Column {
                                Spacer(modifier = Modifier.height(16.dp))
                                RebootRequiredBanner(
                                    dirtyCount = dirtyRebootKeys.size,
                                    hidden = showPendingRebootDialog || cancellingReboot,
                                    useSharedBounds = !cancellingReboot,
                                    modifier = rebootBannerModifier,
                                    onClick = {
                                        cancellingReboot = false
                                        showPendingRebootDialog = true
                                    }
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = showGameCard,
                            enter = expandVertically(animationSpec = spring()) + fadeIn(),
                            exit = shrinkVertically(animationSpec = spring()) + fadeOut()
                        ) {

                            Column {
                                Spacer(modifier = Modifier.height(16.dp))
                                if (retainedPkg.isNotEmpty()) {
                                    RunningGameCard(
                                        pkgName = retainedPkg,
                                        startTimeStr = retainedStartTime
                                    )
                                }
                            }
                        }

                        if (!uiState.isBannerEnabled) {
                            Spacer(modifier = Modifier.height(16.dp))
                            LaunchAZenithSpaceCard(
                                tone = bannerTone,
                                isEntering = enteringGameSpace,
                                onClick = { enteringGameSpace = true }
                            )
                        }
                    }
                } else {


                    Column() {
                        BannerWithEasterEgg(
                            status = bannerStatus, pid = bannerPid,
                            isBannerEnabled = uiState.isBannerEnabled,
                            isBlurEnabled = isBlurEnabled,
                            modifier = if (uiState.isBannerEnabled) Modifier.fillMaxWidth().aspectRatio(20 / 9f) else Modifier.fillMaxWidth().height(100.dp),
                            tone = bannerTone,
                            trailingPill = if (uiState.isBannerEnabled) {
                                { bannerHazeState ->
                                    LaunchAZenithSpacePill(
                                        isBlurEnabled = isBlurEnabled,
                                        bannerHazeState = bannerHazeState,
                                        isEntering = enteringGameSpace,
                                        onClick = { enteringGameSpace = true }
                                    )
                                }
                            } else null
                        ) { }

                        AnimatedVisibility(
                            visible = pendingReboot && uiState.startupStage == StartupStage.Ready,
                            enter = expandVertically(animationSpec = tween(260, easing = FastOutSlowInEasing)) +
                                fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)),
                            exit = shrinkVertically(animationSpec = tween(260, easing = FastOutSlowInEasing)) +
                                fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing))
                        ) {
                            Column {
                                Spacer(modifier = Modifier.height(16.dp))
                                RebootRequiredBanner(
                                    dirtyCount = dirtyRebootKeys.size,
                                    hidden = showPendingRebootDialog || cancellingReboot,
                                    useSharedBounds = !cancellingReboot,
                                    modifier = rebootBannerModifier,
                                    onClick = {
                                        cancellingReboot = false
                                        showPendingRebootDialog = true
                                    }
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = showGameCard,
                            enter = expandVertically(animationSpec = spring()) + fadeIn(),
                            exit = shrinkVertically(animationSpec = spring()) + fadeOut()
                        ) {

                            Column {
                                Spacer(modifier = Modifier.height(16.dp))
                                if (retainedPkg.isNotEmpty()) { 
                                    RunningGameCard(
                                        pkgName = retainedPkg,
                                        startTimeStr = retainedStartTime
                                    )
                                }
                            }
                        }

                        if (!uiState.isBannerEnabled) {
                            Spacer(modifier = Modifier.height(16.dp))
                            LaunchAZenithSpaceCard(
                                tone = bannerTone,
                                isEntering = enteringGameSpace,
                                onClick = { enteringGameSpace = true }
                            )
                        }


                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SharedProfileTile(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .then(profileTileModifier),
                                hidden = showProfileDialog
                            ) { tileModifier ->
                                val isServiceSuspended =
                                    uiState.serviceStatusRes == R.string.status_suspended
                                val profileDisplayValue = if (isServiceSuspended) {
                                    stringResource(R.string.status_unknown)
                                } else {
                                    stringResource(uiState.currentProfileRes)
                                }
                                InfoTile(
                                    modifier = tileModifier,
                                    icon = Icons.Rounded.Token,
                                    label = stringResource(R.string.current_profile),
                                    value = profileDisplayValue,
                                    highlight = !isServiceSuspended &&
                                        (uiState.currentProfileRes != R.string.status_initializing),
                                    isLoading = uiState.isProfileApplying,
                                    horizontalNav = HorizontalNav.BLOCK_LEFT,
                                    bentoProfileValue = if (isServiceSuspended) "" else uiState.currentProfileValue,
                                    isManualMode = uiState.autoMode == "0",
                                    onLongClick = {
                                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.toggleAutoMode()
                                    }
                                ) {
                                    if (uiState.autoMode == "0") {
                                        showProfileDialog = true
                                    } else {
                                        coroutineScope.launch {
                                            snackbarHostState.currentSnackbarData?.dismiss()
                                            snackbarHostState.showSnackbar(
                                                context.getString(R.string.hold_to_switch_mode)
                                            )
                                        }
                                    }
                                }
                            }

                            InfoTile(
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                icon = Icons.Rounded.Security,
                                iconOverride = rootIcon(uiState.rootStatusState),
                                label = stringResource(R.string.root_access),
                                value = stringResource(rootValueRes(uiState.rootStatusState)),
                                tone = rootTone(uiState.rootStatusState),
                                highlight = false,
                                horizontalNav = HorizontalNav.BLOCK_RIGHT
                            ) {
                                viewModel.refreshRootStatus { changed ->
                                    if (changed) {
                                        coroutineScope.launch {
                                            snackbarHostState.showSnackbar(
                                                context.getString(R.string.root_status_changed)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

            }

            item { DeviceInfoCard() }
            item { LinkCard(Icons.Rounded.Favorite, R.string.support_us, R.string.support_us_desc) { uriHandler.openUri("https://t.me/ZeshArch") } }
            item { LinkCard(Icons.Rounded.Info, R.string.learn_more, R.string.learn_more_desc) { uriHandler.openUri("https://github.com/Liliya2727/AZenith") } }
        }
        }
    }

    RootAppDialog {
        AnimatedVisibility(
            visible = enteringGameSpace,
            enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 260))),
            exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 200))),
            modifier = Modifier.fillMaxSize()
        ) {
            val sharedOverlayModifier = if (sharedScope != null) {
                with(sharedScope) {
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = LAUNCH_SPACE_SHARED_KEY),
                        animatedVisibilityScope = this@AnimatedVisibility,
                        enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 260))),
                        exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 200))),
                        boundsTransform = FixedMotion.fixedBoundsTransform(context),
                        resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                        zIndexInOverlay = 3f
                    )
                }
            } else {
                Modifier
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(sharedOverlayModifier)
                    .background(Color.Black)
            )
        }
    }

    RootAppDialog {
        RebootBottomSheet(
            show = showRebootSheet,
            onDismiss = {
                showRebootSheet = false
                requestHideRebootSheet = false
            },
            onReboot = { reason -> viewModel.rebootDevice(reason) },
            externalHideRequest = requestHideRebootSheet,
            onExternalHideConsumed = { requestHideRebootSheet = false }
        )
    }

    RootAppDialog {
        PendingRebootDialog(
            show = showPendingRebootDialog,
            dirtyKeys = dirtyRebootKeys,
            origin = rebootDialogOrigin.origin,
            useSharedBounds = !cancellingReboot,
            onDismiss = { showPendingRebootDialog = false },
            onRebootNow = {
                showPendingRebootDialog = false
                viewModel.rebootDevice("")
            },
            onCancelChanges = {
                cancellingReboot = true
                showPendingRebootDialog = false
                coroutineScope.launch { RebootManager.cancelAllChanges() }
            }
        )
    }


    RootAppDialog {
        ProfileDialog(
            show = showProfileDialog,
            onDismiss = { showProfileDialog = false },
            origin = profileDialogOrigin.origin,
            sharedKey = PROFILE_DIALOG_SHARED_KEY,
            currentProfile = uiState.currentProfileValue,
            onProfile = { profileReason ->
                viewModel.applyProfile(profileReason) {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(context.getString(R.string.toast_applying_profile))
                    }
                }
            }
        )
    }
}

private fun rootValueRes(state: RootStatusState): Int = when (state) {
    RootStatusState.Checking -> R.string.status_checking
    RootStatusState.Granted -> R.string.root_granted
    RootStatusState.NotGranted -> R.string.root_not_granted
}

private fun rootIcon(state: RootStatusState) = when (state) {
    RootStatusState.Checking -> Icons.Rounded.Security
    RootStatusState.Granted -> Icons.Rounded.VerifiedUser
    RootStatusState.NotGranted -> Icons.Rounded.LockPerson
}

private fun rootTone(state: RootStatusState) = when (state) {
    RootStatusState.Checking -> InfoTileTone.Neutral
    RootStatusState.Granted -> InfoTileTone.Good
    RootStatusState.NotGranted -> InfoTileTone.Bad
}

@Composable
private fun SharedProfileTile(
    modifier: Modifier,
    hidden: Boolean,
    content: @Composable (Modifier) -> Unit
) {
    val context = LocalContext.current
    val sharedScope = LocalSharedTransitionScope.current
    Box(modifier = modifier) {
        AnimatedVisibility(
            visible = !hidden,
            enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 180))),
            exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 120))),
            modifier = Modifier.fillMaxSize()
        ) {
            val tileShape = azShape(26.dp)
            val sharedTileModifier = if (sharedScope != null) {
                with(sharedScope) {
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = PROFILE_DIALOG_SHARED_KEY),
                        animatedVisibilityScope = this@AnimatedVisibility,
                        enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 180))),
                        exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 120))),
                        boundsTransform = FixedMotion.fixedBoundsTransform(context),
                        zIndexInOverlay = if (hidden) 2f else 0f,
                        clipInOverlayDuringTransition = OverlayClip(tileShape)
                    )
                }
            } else {
                Modifier
            }
            content(Modifier.fillMaxSize().then(sharedTileModifier))
        }
    }
}

@Composable
private fun LaunchAZenithSpacePill(
    isBlurEnabled: Boolean,
    bannerHazeState: HazeState,
    isEntering: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val sharedScope = LocalSharedTransitionScope.current
    val pillContentColor = if (isBlurEnabled) colorScheme.onSurface else colorScheme.onPrimaryContainer
    val cardFrostedTint = colorScheme.surfaceContainerLow.copy(alpha = 0.40f)

    AnimatedVisibility(
        visible = !isEntering,
        enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 180))),
        exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 140)))
    ) {
        val sharedPillModifier = if (sharedScope != null) {
            with(sharedScope) {
                Modifier.sharedBounds(
                    sharedContentState = rememberSharedContentState(key = LAUNCH_SPACE_SHARED_KEY),
                    animatedVisibilityScope = this@AnimatedVisibility,
                    enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 220))),
                    exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 140))),
                    boundsTransform = FixedMotion.fixedBoundsTransform(context),
                    resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                    clipInOverlayDuringTransition = OverlayClip(CircleShape),
                    zIndexInOverlay = if (isEntering) 0f else 2f
                )
            }
        } else {
            Modifier
        }

        Surface(
            color = if (isBlurEnabled) Color.Transparent else colorScheme.primaryContainer,
            shape = CircleShape,
            modifier = sharedPillModifier
                .then(
                    if (isBlurEnabled) {
                        Modifier.bannerFrostedGlass(
                            hazeState = bannerHazeState,
                            tintColor = cardFrostedTint
                        )
                    } else {
                        Modifier.clip(CircleShape)
                    }
                )
                .gamepadFocusOutline(
                    shape = CircleShape,
                    focusKey = "home.launch_azenith_space",
                    onActivate = onClick
                )
                .clickable(onClick = onClick)
        ) {
            Row(
                modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Box(
                    modifier = Modifier.size(22.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_launcher_gamespace_monochrome),
                        contentDescription = stringResource(R.string.launch_azenith_space),
                        modifier = Modifier.requiredSize(38.dp),
                        tint = pillContentColor
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = pillContentColor
                )
            }
        }
    }
}

@Composable
private fun LaunchAZenithSpaceCard(
    tone: BannerTone,
    isEntering: Boolean,
    modifier: Modifier = Modifier,
    horizontalNav: HorizontalNav = HorizontalNav.BLOCK_BOTH,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val sharedScope = LocalSharedTransitionScope.current
    val shape = currentPersonalization().widgetCorner(26.dp)

    val targetBgColor = when (tone) {
        BannerTone.Good -> colorScheme.primaryContainer
        BannerTone.Bad -> colorScheme.errorContainer
        BannerTone.Neutral -> colorScheme.surfaceContainerLow
    }
    val targetContentColor = when (tone) {
        BannerTone.Good -> colorScheme.onPrimaryContainer
        BannerTone.Bad -> colorScheme.onErrorContainer
        BannerTone.Neutral -> colorScheme.onSurfaceVariant
    }

    val cardBgColor by animateColorAsState(
        targetValue = targetBgColor,
        animationSpec = tween(200),
        label = "LaunchSpaceCardBg"
    )
    val contentColor by animateColorAsState(
        targetValue = targetContentColor,
        animationSpec = tween(200),
        label = "LaunchSpaceCardContent"
    )

    AnimatedVisibility(
        visible = !isEntering,
        enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 180))),
        exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 140))),
        modifier = modifier
    ) {
        val sharedCardModifier = if (sharedScope != null) {
            with(sharedScope) {
                Modifier.sharedBounds(
                    sharedContentState = rememberSharedContentState(key = LAUNCH_SPACE_SHARED_KEY),
                    animatedVisibilityScope = this@AnimatedVisibility,
                    enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 220))),
                    exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 140))),
                    boundsTransform = FixedMotion.fixedBoundsTransform(context),
                    resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                    clipInOverlayDuringTransition = OverlayClip(shape),
                    zIndexInOverlay = if (isEntering) 0f else 2f
                )
            }
        } else {
            Modifier
        }

        Surface(
            shape = shape,
            color = cardBgColor,
            modifier = sharedCardModifier
                .fillMaxWidth()
                .clip(shape)
                .gamepadFocusOutline(
                    shape = shape,
                    focusKey = "home.launch_azenith_space",
                    onActivate = onClick,
                    register = true,
                    horizontalNav = horizontalNav
                )
                .clickable(onClick = onClick)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = azShape(12.dp),
                    color = contentColor.copy(alpha = 0.14f),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_launcher_gamespace_monochrome),
                            contentDescription = null,
                            modifier = Modifier.requiredSize(44.dp),
                            tint = contentColor
                        )
                    }
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.zx_gamespace_name),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = stringResource(R.string.launch_azenith_space_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentColor.copy(alpha = 0.8f)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.launch_azenith_space),
                    modifier = Modifier.size(22.dp),
                    tint = contentColor.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@Composable
private fun RebootRequiredBanner(
    dirtyCount: Int,
    hidden: Boolean,
    useSharedBounds: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val colorScheme = MaterialTheme.colorScheme
    val sharedScope = LocalSharedTransitionScope.current
    val cardShape = currentPersonalization().widgetCorner(26.dp)
    var slotHeightPx by remember { mutableIntStateOf(0) }
    var displayedDirtyCount by remember { mutableIntStateOf(dirtyCount) }
    if (dirtyCount > 0) displayedDirtyCount = dirtyCount
    val subtitle = if (displayedDirtyCount > 0) {
        if (displayedDirtyCount == 1) "1 pending change requires a reboot"
        else "$displayedDirtyCount pending changes require a reboot"
    } else {
        stringResource(R.string.dialog_reboot_required_content)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (slotHeightPx > 0) {
                    Modifier.heightIn(min = with(density) { slotHeightPx.toDp() })
                } else {
                    Modifier
                }
            )
    ) {
        AnimatedVisibility(
            visible = !hidden,
            enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 180))),
            exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 120))),
            modifier = Modifier.onSizeChanged { size ->
                if (size.height > 0) slotHeightPx = size.height
            }
        ) {
            val sharedModifier = if (useSharedBounds && sharedScope != null) {
                with(sharedScope) {
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = REBOOT_DIALOG_SHARED_KEY),
                        animatedVisibilityScope = this@AnimatedVisibility,
                        enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 180))),
                        exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 120))),
                        boundsTransform = FixedMotion.fixedBoundsTransform(context),
                        zIndexInOverlay = if (hidden) 2f else 0f,
                        clipInOverlayDuringTransition = OverlayClip(cardShape)
                    )
                }
            } else {
                Modifier
            }
            ExpressiveList(
                modifier = sharedModifier.fillMaxWidth(),
                containerColor = colorScheme.primaryContainer,
                content = listOf {
                    ExpressiveListItem(
                        onClick = onClick,
                        focusKey = "home.pending_reboot",
                        leadingContent = {
                            LeadingIcon(
                                icon = Icons.Rounded.RestartAlt,
                                contentDescription = stringResource(R.string.reboot),
                                contentColor = colorScheme.onPrimaryContainer
                            )
                        },
                        headlineContent = {
                            Text(
                                text = stringResource(R.string.dialog_reboot_required_title),
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onPrimaryContainer
                            )
                        },
                        supportingContent = {
                            Text(
                                text = subtitle,
                                color = colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        },
                        trailingContent = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = stringResource(R.string.reboot),
                                modifier = Modifier.size(22.dp),
                                tint = colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    )
                }
            )
        }
    }
}

@Composable
private fun PendingRebootDialog(
    show: Boolean,
    dirtyKeys: Set<String>,
    origin: androidx.compose.ui.geometry.Offset,
    useSharedBounds: Boolean = true,
    onDismiss: () -> Unit,
    onRebootNow: () -> Unit,
    onCancelChanges: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var displayedKeys by remember { mutableStateOf(dirtyKeys) }
    if (dirtyKeys.isNotEmpty()) displayedKeys = dirtyKeys
    val count = displayedKeys.size
    AZenithDialog(
        visible = show,
        onDismiss = onDismiss,
        origin = if (useSharedBounds) origin else androidx.compose.ui.geometry.Offset(0.5f, 0.5f),
        sharedKey = if (useSharedBounds) REBOOT_DIALOG_SHARED_KEY else null
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = stringResource(R.string.dialog_reboot_required_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
            }
            Text(
                text = if (count > 0) {
                    if (count == 1) "1 pending change requires a device reboot:"
                    else "$count pending changes require a device reboot:"
                } else {
                    stringResource(R.string.dialog_reboot_required_content)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colorScheme.onSurfaceVariant
            )
            if (displayedKeys.isNotEmpty()) {
                Surface(
                    shape = azShape(14.dp),
                    color = colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        displayedKeys.forEach { key ->
                            Text(
                                text = "• ${RebootManager.labelFor(key)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .gamepadFocusOutline(
                                shape = CircleShape,
                                onActivate = onDismiss
                            )
                    ) {
                        Text("Later", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = onRebootNow,
                        modifier = Modifier
                            .weight(1f)
                            .gamepadFocusOutline(
                                shape = CircleShape,
                                onActivate = onRebootNow
                            )
                    ) {
                        Text("Reboot now", maxLines = 1, softWrap = false)
                    }
                }
                if (displayedKeys.isNotEmpty()) {
                    TextButton(
                        onClick = onCancelChanges,
                        modifier = Modifier
                            .fillMaxWidth()
                            .gamepadFocusOutline(
                                shape = CircleShape,
                                onActivate = onCancelChanges
                            )
                    ) {
                        Text(
                            text = "Cancel changes",
                            color = colorScheme.error,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

