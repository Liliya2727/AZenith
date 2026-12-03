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

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package zx.azenith.ui.subscreens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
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
import zx.azenith.ui.component.GamepadActionBadge
import zx.azenith.ui.component.PackageIconImage
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.RootAppDialog
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.SkeletonSettingsList
import zx.azenith.ui.component.appBarFade
import zx.azenith.ui.component.gamepadNotFocusable
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.mainscreens.LabelText
import zx.azenith.ui.navigation.safePopBackStack
import zx.azenith.ui.theme.azShape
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
                                            if (viewModel.searchTextFieldValue.text.isNotBlank())
                                                R.string.fps_telemetry_no_matches
                                            else
                                                R.string.fps_telemetry_empty_title
                                        ),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center
                                    )
                                    if (viewModel.searchTextFieldValue.text.isBlank()) {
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
                                            pkg = group.pkg,
                                            sessionCount = group.sessions.size,
                                            totalDurationSec = group.totalDurationSec,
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
            TelemetrySortSheet(
                show = showSortSheet,
                sortBy = viewModel.sortBy,
                sortOrder = viewModel.sortOrder,
                onSortByChange = { viewModel.sortBy = it },
                onSortOrderChange = { viewModel.sortOrder = it },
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
                                Icon(
                                    Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = stringResource(R.string.fps_telemetry_sort)
                                )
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
    pkg: String,
    sessionCount: Int,
    totalDurationSec: Long,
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
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = appLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (pkg != appLabel) {
                Text(
                    text = pkg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        val countLabel = if (sessionCount == 1) {
            stringResource(R.string.fps_telemetry_session_single)
        } else {
            stringResource(R.string.fps_telemetry_sessions_count, sessionCount)
        }
        Text(
            text = "$countLabel · ${FpsTelemetryRepo.formatDuration(totalDurationSec)}",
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

@Composable
private fun TelemetrySortSheet(
    show: Boolean,
    sortBy: TelemetrySortBy,
    sortOrder: TelemetrySortOrder,
    onSortByChange: (TelemetrySortBy) -> Unit,
    onSortOrderChange: (TelemetrySortOrder) -> Unit,
    onDismiss: () -> Unit,
    externalHideRequest: Boolean,
    onExternalHideConsumed: () -> Unit
) {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    AZenithSheetContent(
        show = show,
        onDismiss = onDismiss,
        title = stringResource(R.string.fps_telemetry_sort),
        externalHideRequest = externalHideRequest,
        onExternalHideConsumed = onExternalHideConsumed,
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = navBottom + 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.fps_telemetry_sort_by),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = sortBy == TelemetrySortBy.NAME,
                            onClick = { onSortByChange(TelemetrySortBy.NAME) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                        ) {
                            Text(stringResource(R.string.fps_telemetry_sort_name))
                        }
                        SegmentedButton(
                            selected = sortBy == TelemetrySortBy.DURATION,
                            onClick = { onSortByChange(TelemetrySortBy.DURATION) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                        ) {
                            Text(stringResource(R.string.fps_telemetry_sort_duration))
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.fps_telemetry_sort_order),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = sortOrder == TelemetrySortOrder.ASCENDING,
                            onClick = { onSortOrderChange(TelemetrySortOrder.ASCENDING) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                        ) {
                            Text(stringResource(R.string.fps_telemetry_sort_asc))
                        }
                        SegmentedButton(
                            selected = sortOrder == TelemetrySortOrder.DESCENDING,
                            onClick = { onSortOrderChange(TelemetrySortOrder.DESCENDING) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                        ) {
                            Text(stringResource(R.string.fps_telemetry_sort_desc))
                        }
                    }
                }
            }
        }
    )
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
