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
    ExperimentalLayoutApi::class
)

package zx.azenith.ui.subscreens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import kotlinx.coroutines.delay
import zx.azenith.R
import zx.azenith.ui.component.AZenithSheetContent
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.ExpressiveListItem
import zx.azenith.ui.component.FilterToggleButton
import zx.azenith.ui.component.GamepadActionBadge
import zx.azenith.ui.component.PackageIconImage
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.RootAppDialog
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.SkeletonSettingsList
import zx.azenith.ui.component.SolidSectionBox
import zx.azenith.ui.component.appBarFade
import zx.azenith.ui.component.bottomShape
import zx.azenith.ui.component.gamepadNotFocusable
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.component.middleShape
import zx.azenith.ui.component.topShape
import zx.azenith.ui.mainscreens.LabelText
import zx.azenith.ui.navigation.safePopBackStack
import zx.azenith.ui.theme.azShape
import zx.azenith.ui.theme.currentPersonalization
import zx.azenith.ui.util.FpsTelemetryRepo
import zx.azenith.ui.util.TelemetryRating
import zx.azenith.ui.util.TelemetrySessionSummary
import zx.azenith.ui.viewmodel.FpsTelemetryViewModel
import zx.azenith.ui.viewmodel.TelemetrySortBy
import zx.azenith.ui.viewmodel.TelemetrySortOrder
import java.util.Locale

@Composable
fun FpsTelemetryScreen(
    navController: NavController,
    viewModel: FpsTelemetryViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val pullToRefreshState = rememberPullToRefreshState()

    var isSearchMode by remember { mutableStateOf(false) }
    var showSortSheet by rememberSaveable { mutableStateOf(false) }
    var requestHideSortSheet by rememberSaveable { mutableStateOf(false) }
    var showSkeleton by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.loadSessions(context)
    }

    LaunchedEffect(viewModel.isLoading) {
        if (viewModel.isLoading) {
            delay(120)
            showSkeleton = true
        } else {
            showSkeleton = false
        }
    }

    DisposableEffect(lifecycleOwner) {
        var wasPaused = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> wasPaused = true
                Lifecycle.Event.ON_RESUME -> {
                    if (wasPaused && !viewModel.isLoading) {
                        wasPaused = false
                        viewModel.loadSessions(context)
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = isSearchMode) {
        viewModel.clearSearch()
        isSearchMode = false
        focusManager.clearFocus()
    }

    LaunchedEffect(isSearchMode) {
        if (isSearchMode) {
            focusRequester.requestFocus()
        } else {
            viewModel.clearSearch()
            focusManager.clearFocus()
        }
    }

    RegisterGamepadActions(
        enabled = true,
        hasSearch = true,
        isSearchOpen = isSearchMode,
        onSearchToggle = {
            isSearchMode = !isSearchMode
            if (!isSearchMode) viewModel.clearSearch()
        },
        onSearchClose = {
            isSearchMode = false
            viewModel.clearSearch()
        },
        hasTopAction = true,
        isTopActionOpen = showSortSheet,
        onTopAction = { showSortSheet = !showSortSheet },
        onCloseOverlay = {
            when {
                showSortSheet && !requestHideSortSheet -> {
                    requestHideSortSheet = true
                    true
                }
                isSearchMode -> {
                    isSearchMode = false
                    viewModel.clearSearch()
                    true
                }
                else -> false
            }
        },
        onBack = {
            navController.safePopBackStack()
            true
        },
        scrollState = listState,
    )

    val groups = viewModel.groupedPackages

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                FpsTelemetryTopAppBar(
                    scrollBehavior = scrollBehavior,
                    isSearchMode = isSearchMode,
                    onSearchModeChange = {
                        isSearchMode = it
                        if (!it) viewModel.clearSearch()
                    },
                    searchQuery = viewModel.searchTextFieldValue,
                    onSearchChange = { viewModel.updateSearch(it) },
                    onBack = { navController.safePopBackStack() },
                    onOpenSort = { showSortSheet = true },
                    activeFilterCount = viewModel.activeFilterCount,
                    focusRequester = focusRequester
                )
            },
            contentColor = ScaffoldContentColor(),
            containerColor = ScaffoldContainerColor(MaterialTheme.colorScheme.surface)
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazePageSource()
                    .pullToRefresh(
                        state = pullToRefreshState,
                        isRefreshing = viewModel.isRefreshing,
                        onRefresh = { viewModel.loadSessions(context, isRefresh = true) }
                    )
            ) {
                val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                val contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    start = 16.dp,
                    end = 16.dp,
                    bottom = 16.dp + navBottomPadding
                )

                val bodyPhase = when {
                    viewModel.isLoading && showSkeleton -> 1
                    viewModel.isLoading -> 0
                    groups.isEmpty() -> 2
                    else -> 3
                }

                AnimatedContent(
                    targetState = bodyPhase,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(140))
                    },
                    label = "telemetry_body_transition"
                ) { phase ->
                    when (phase) {
                        0 -> {
                            Box(modifier = Modifier.fillMaxSize())
                        }

                        1 -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = contentPadding,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item { SkeletonSettingsList(rowCount = 4) }
                            }
                        }

                        2 -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(
                                        top = innerPadding.calculateTopPadding(),
                                        start = 32.dp,
                                        end = 32.dp,
                                        bottom = navBottomPadding
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(80.dp)
                                            .clip(azShape(26.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.QueryStats,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(40.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(20.dp))
                                    Text(
                                        text = stringResource(
                                            when {
                                                viewModel.searchTextFieldValue.text.isNotBlank() -> R.string.fps_telemetry_no_matches
                                                viewModel.activeFilterCount > 0 -> R.string.fps_telemetry_no_filter_matches
                                                else -> R.string.fps_telemetry_empty_title
                                            }
                                        ),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center
                                    )
                                    if (viewModel.activeFilterCount > 0) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        TextButton(onClick = { viewModel.resetFilters() }) {
                                            Text(stringResource(R.string.reset))
                                        }
                                    } else if (viewModel.searchTextFieldValue.text.isBlank()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = stringResource(R.string.fps_telemetry_empty_desc),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }

                        else -> {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .gamepadScreenEntry(scopeKey = "subscreen:fps_telemetry"),
                                contentPadding = contentPadding
                            ) {
                                groups.forEachIndexed { groupIdx, group ->
                                    item(key = "header_${group.pkg}") {
                                        TelemetryPackageSectionHeader(
                                            appLabel = group.appLabel,
                                            sessionCount = group.sessions.size,
                                            isFirst = groupIdx == 0
                                        )
                                    }

                                    item(key = "list_${group.pkg}") {
                                        ExpressiveList(
                                            content = group.sessions.map { session ->
                                                {
                                                    TelemetrySessionRow(
                                                        session = session,
                                                        onClick = {
                                                            navController.navigate(
                                                                "fpstelemetry_detail/${Uri.encode(session.fileBase)}"
                                                            )
                                                        }
                                                    )
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                PullToRefreshDefaults.LoadingIndicator(
                    state = pullToRefreshState,
                    isRefreshing = viewModel.isRefreshing,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = innerPadding.calculateTopPadding())
                )
            }
        }

        RootAppDialog {
            TelemetryFilterSheet(
                show = showSortSheet,
                viewModel = viewModel,
                onDismiss = {
                    showSortSheet = false
                    requestHideSortSheet = false
                },
                externalHideRequest = requestHideSortSheet,
                onExternalHideConsumed = { requestHideSortSheet = false }
            )
        }
    }
}

@Composable
private fun FpsTelemetryTopAppBar(
    scrollBehavior: TopAppBarScrollBehavior,
    isSearchMode: Boolean,
    onSearchModeChange: (Boolean) -> Unit,
    searchQuery: TextFieldValue,
    onSearchChange: (TextFieldValue) -> Unit,
    onBack: () -> Unit,
    onOpenSort: () -> Unit,
    activeFilterCount: Int,
    focusRequester: FocusRequester
) {
    val colorScheme = MaterialTheme.colorScheme

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (!isSearchMode) Modifier.gamepadNotFocusable() else Modifier)
            .appBarFade(colorScheme.surface, scrollBehavior.state.overlappedFraction)
            .statusBarsPadding()
    ) {
        AnimatedContent(
            targetState = isSearchMode,
            transitionSpec = {
                fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(200))
            },
            label = "telemetry_search_bar_transition"
        ) { searching ->
            if (searching) {
                LaunchedEffect(Unit) {
                    focusRequester.requestFocus()
                }
                TopAppBar(
                    title = {
                        TextField(
                            value = searchQuery,
                            onValueChange = onSearchChange,
                            placeholder = { Text(stringResource(R.string.fps_telemetry_search_hint)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester),
                            textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent
                            )
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = { onSearchModeChange(false) },
                            modifier = Modifier.focusProperties { canFocus = false }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back))
                        }
                    },
                    actions = {
                        if (searchQuery.text.isNotEmpty()) {
                            IconButton(
                                onClick = { onSearchChange(TextFieldValue("")) },
                                modifier = Modifier.focusProperties { canFocus = false }
                            ) {
                                Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.cd_clear))
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent
                    ),
                    windowInsets = WindowInsets(0, 0, 0, 0)
                )
            } else {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.fps_telemetry_title),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.focusProperties { canFocus = false }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back))
                        }
                    },
                    actions = {
                        GamepadActionBadge(topAction = false) {
                            IconButton(
                                onClick = { onSearchModeChange(true) },
                                modifier = Modifier.focusProperties { canFocus = false }
                            ) {
                                Icon(Icons.Default.Search, contentDescription = stringResource(R.string.cd_search))
                            }
                        }
                        GamepadActionBadge(topAction = true) {
                            IconButton(
                                onClick = onOpenSort,
                                modifier = Modifier.focusProperties { canFocus = false }
                            ) {
                                BadgedBox(
                                    badge = {
                                        if (activeFilterCount > 0) {
                                            Badge { Text(activeFilterCount.toString()) }
                                        }
                                    }
                                ) {
                                    Icon(
                                        Icons.Default.FilterList,
                                        contentDescription = stringResource(R.string.fps_telemetry_filter_title),
                                        tint = if (activeFilterCount > 0) colorScheme.primary
                                        else colorScheme.onSurfaceVariant
                                    )
                                }
                            }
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
    }
}

@Composable
private fun TelemetryPackageSectionHeader(
    appLabel: String,
    sessionCount: Int,
    isFirst: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 12.dp,
                end = 12.dp,
                top = if (isFirst) 6.dp else 18.dp,
                bottom = 8.dp
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = appLabel,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        val countLabel = if (sessionCount == 1) {
            stringResource(R.string.fps_telemetry_session_single)
        } else {
            stringResource(R.string.fps_telemetry_sessions_count, sessionCount)
        }
        Text(
            text = countLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

@Composable
private fun TelemetrySessionRow(
    session: TelemetrySessionSummary,
    onClick: () -> Unit
) {
    val timestamp = FpsTelemetryRepo.formatTimestamp(session.startEpochSec)
    val duration = FpsTelemetryRepo.formatDuration(session.durationSec)
    val headline = if (timestamp.isNotEmpty()) "$timestamp · $duration" else duration

    val metricParts = buildList {
        session.primaryFpsAvg?.let { add("AVG $it FPS") }
        session.fpsLow1?.let { add(String.format(Locale.US, "1%% %.1f", it)) }
        session.cpuTempMax?.let { add(String.format(Locale.US, "%.1f°C", it)) }
            ?: session.batTempMax?.let { add(String.format(Locale.US, "%.1f°C", it)) }
        session.avgPowerMw?.let { add(String.format(Locale.US, "%.1fW", it / 1000.0)) }
    }

    val profileLabel = FpsTelemetryRepo.formatProfileLabel(session.profile)
    val ratingLabel = telemetryRatingLabel(session.rating)
    val ratingColor = telemetryRatingColor(session.rating)

    ExpressiveListItem(
        onClick = onClick,
        leadingContent = {
            PackageIconImage(
                packageName = session.pkg,
                contentDescription = session.appLabel,
                size = 48.dp
            )
        },
        headlineContent = {
            Text(
                text = headline,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        supportingContent = {
            Column {
                if (metricParts.isNotEmpty()) {
                    Text(
                        text = metricParts.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(modifier = Modifier.padding(top = 4.dp)) {
                    LabelText(text = ratingLabel, color = ratingColor)
                    if (profileLabel.isNotEmpty()) {
                        LabelText(text = profileLabel, color = MaterialTheme.colorScheme.primary)
                    }
                    if (session.incomplete) {
                        LabelText(
                            text = stringResource(R.string.fps_telemetry_incomplete),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        trailingContent = {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        },
        focusKey = "telemetry.${session.fileBase}"
    )
}

private fun telemetryOdometerSpecs(motion: MotionScheme): ContentTransform =
    (fadeIn(motion.defaultEffectsSpec()) + slideInVertically(motion.defaultSpatialSpec()) { it / 2 }) togetherWith
        (fadeOut(motion.defaultEffectsSpec()) + slideOutVertically(motion.defaultSpatialSpec()) { -it / 2 })

@Composable
private fun TelemetryFilterSheet(
    show: Boolean,
    viewModel: FpsTelemetryViewModel,
    onDismiss: () -> Unit,
    externalHideRequest: Boolean,
    onExternalHideConsumed: () -> Unit
) {
    if (!show) return

    val shownCount = viewModel.filteredSessions.size
    val availableProfiles = viewModel.availableProfiles

    AZenithSheetContent(
        show = show,
        onDismiss = onDismiss,
        title = stringResource(R.string.fps_telemetry_filter_title),
        subtitle = stringResource(R.string.fps_telemetry_filter_subtitle),
        titleBlurBoxed = true,
        externalHideRequest = externalHideRequest,
        onExternalHideConsumed = onExternalHideConsumed,
        content = { dismissSheet ->
            val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val context = LocalContext.current
            val settingsPrefs = remember(context) {
                context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
            }
            val isBlurEnabled = settingsPrefs.getBoolean("expressive_blur_ui", false)
            val sectionGap = if (isBlurEnabled) 2.dp else 16.dp
            val m = currentPersonalization().cornerMultiplier

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .padding(top = if (isBlurEnabled) 8.dp else 4.dp, bottom = navBar + 16.dp)
            ) {
                TelemetryShownCountBadge(shownCount = shownCount)

                Spacer(modifier = Modifier.height(16.dp))
                TelemetryFilterGroup(
                    title = stringResource(R.string.fps_telemetry_filter_rating),
                    boxed = isBlurEnabled,
                    shape = topShape(m)
                ) {
                    TelemetryRating.entries.forEach { rating ->
                        FilterToggleButton(
                            label = telemetryRatingLabel(rating),
                            selected = rating in viewModel.selectedRatings,
                            count = viewModel.countForRating(rating),
                            onClick = { viewModel.toggleRating(rating) }
                        )
                    }
                }

                if (availableProfiles.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(sectionGap))
                    TelemetryFilterGroup(
                        title = stringResource(R.string.fps_telemetry_filter_profile),
                        boxed = isBlurEnabled
                    ) {
                        availableProfiles.forEach { profileLabel ->
                            FilterToggleButton(
                                label = profileLabel,
                                selected = profileLabel in viewModel.selectedProfiles,
                                count = viewModel.countForProfile(profileLabel),
                                onClick = { viewModel.toggleProfile(profileLabel) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(sectionGap))
                TelemetryFilterGroup(
                    title = stringResource(R.string.fps_telemetry_sort),
                    boxed = isBlurEnabled
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = viewModel.sortBy == TelemetrySortBy.NAME,
                                onClick = { viewModel.sortBy = TelemetrySortBy.NAME },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                            ) {
                                Text(
                                    text = stringResource(R.string.fps_telemetry_sort_name),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            SegmentedButton(
                                selected = viewModel.sortBy == TelemetrySortBy.DURATION,
                                onClick = { viewModel.sortBy = TelemetrySortBy.DURATION },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                            ) {
                                Text(
                                    text = stringResource(R.string.fps_telemetry_sort_duration),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = viewModel.sortOrder == TelemetrySortOrder.ASCENDING,
                                onClick = { viewModel.sortOrder = TelemetrySortOrder.ASCENDING },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                            ) {
                                Text(
                                    text = stringResource(R.string.fps_telemetry_sort_asc),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            SegmentedButton(
                                selected = viewModel.sortOrder == TelemetrySortOrder.DESCENDING,
                                onClick = { viewModel.sortOrder = TelemetrySortOrder.DESCENDING },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                            ) {
                                Text(
                                    text = stringResource(R.string.fps_telemetry_sort_desc),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(if (isBlurEnabled) 2.dp else 24.dp))
                if (isBlurEnabled) {
                    SolidSectionBox(shape = bottomShape(m)) {
                        TelemetryFilterActions(
                            onReset = { viewModel.resetFilters() },
                            onDismiss = dismissSheet
                        )
                    }
                } else {
                    TelemetryFilterActions(
                        onReset = { viewModel.resetFilters() },
                        onDismiss = dismissSheet
                    )
                }
            }
        }
    )
}

@Composable
private fun TelemetryShownCountBadge(shownCount: Int) {
    val motion = MaterialTheme.motionScheme
    val scheme = MaterialTheme.colorScheme
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            color = scheme.primaryContainer,
            shape = CircleShape
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                AnimatedContent(
                    targetState = shownCount,
                    transitionSpec = { telemetryOdometerSpecs(motion) },
                    label = "telemetryShownCount"
                ) { n ->
                    val label = if (n == 1) {
                        stringResource(R.string.fps_telemetry_session_single)
                    } else {
                        stringResource(R.string.fps_telemetry_sessions_count, n)
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetryFilterGroup(
    title: String,
    boxed: Boolean,
    shape: Shape? = null,
    modifier: Modifier = Modifier,
    content: @Composable FlowRowScope.() -> Unit,
) {
    val resolvedShape = shape ?: middleShape(currentPersonalization().cornerMultiplier)
    if (boxed) {
        SolidSectionBox(shape = resolvedShape, modifier = modifier) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )
        }
    } else {
        Column(modifier = modifier.fillMaxWidth()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
            )
            Surface(
                shape = azShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                FlowRow(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content
                )
            }
        }
    }
}

@Composable
private fun TelemetryFilterActions(onReset: () -> Unit, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onReset) {
            Text(stringResource(R.string.reset))
        }
        Button(onClick = onDismiss) {
            Text(stringResource(R.string.done))
        }
    }
}

@Composable
internal fun telemetryRatingLabel(rating: TelemetryRating): String = when (rating) {
    TelemetryRating.EXCELLENT -> stringResource(R.string.fps_telemetry_rating_excellent)
    TelemetryRating.GOOD -> stringResource(R.string.fps_telemetry_rating_good)
    TelemetryRating.FAIR -> stringResource(R.string.fps_telemetry_rating_fair)
    TelemetryRating.BAD -> stringResource(R.string.fps_telemetry_rating_bad)
}

@Composable
internal fun telemetryRatingColor(rating: TelemetryRating): Color = when (rating) {
    TelemetryRating.EXCELLENT -> Color(0xFF4CAF50)
    TelemetryRating.GOOD -> MaterialTheme.colorScheme.primary
    TelemetryRating.FAIR -> Color(0xFFFF9800)
    TelemetryRating.BAD -> MaterialTheme.colorScheme.error
}
