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

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import zx.azenith.R
import zx.azenith.ui.component.AZenithSheet
import zx.azenith.ui.component.BlurCrossfadeText
import zx.azenith.ui.component.ConfirmDialogHost
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.PackageIconImage
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.RootAppDialog
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.SheetItem
import zx.azenith.ui.component.SheetRowStyle
import zx.azenith.ui.component.SkeletonSettingsList
import zx.azenith.ui.component.appBarFade
import zx.azenith.ui.component.gamepadNotFocusable
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.component.rememberConfirmDialog
import zx.azenith.ui.mainscreens.SettingsSectionTitle
import zx.azenith.ui.navigation.safePopBackStack
import zx.azenith.ui.theme.azShape
import zx.azenith.ui.util.FpsTelemetryRepo
import zx.azenith.ui.util.TelemetryCsvDetail
import zx.azenith.ui.util.TelemetryCsvSample
import zx.azenith.ui.util.TelemetryRating
import zx.azenith.ui.util.TelemetrySessionSummary
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

private data class TelemetryMetricRow(
    val label: String,
    val value: String,
    val progress: Float? = null,
    val valueColor: Color? = null
)

private data class TelemetryTile(
    val label: String,
    val value: String,
    val unit: String? = null,
    val valueColor: Color? = null
) {
    fun toMetricRow(): TelemetryMetricRow = TelemetryMetricRow(
        label = label,
        value = if (unit != null) "$value $unit" else value,
        valueColor = valueColor
    )
}

private enum class TelemetryChartTab(
    val label: String,
    val description: String,
    val icon: ImageVector
) {
    FPS("FPS", "Frames per second & refresh rate", Icons.Rounded.Speed),
    FRAMETIME("Frametime", "Average & peak frame time (ms)", Icons.Rounded.Timer),
    THERMAL("Temperature", "CPU & battery temperature (°C)", Icons.Rounded.Thermostat),
    LOAD("CPU & GPU Load", "Processor & graphics utilization (%)", Icons.Rounded.Memory),
    POWER("Power", "Estimated power draw (W)", Icons.Rounded.Bolt)
}

private data class ChartSeries(
    val name: String,
    val values: List<Float?>,
    val color: Color,
    val dashed: Boolean = false,
    val unit: String? = null
)

@Composable
fun FpsTelemetryDetailScreen(
    navController: NavController,
    fileBase: String
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()

    var summary by remember(fileBase) { mutableStateOf<TelemetrySessionSummary?>(null) }
    var csvDetail by remember(fileBase) { mutableStateOf<TelemetryCsvDetail?>(null) }
    var isLoading by remember(fileBase) { mutableStateOf(true) }
    var selectedChartTab by remember(fileBase) { mutableStateOf<TelemetryChartTab?>(null) }
    var showMetricSheet by remember { mutableStateOf(false) }
    var requestHideMetricSheet by remember { mutableStateOf(false) }

    val availableTabs = remember(csvDetail) {
        val samples = csvDetail?.samples ?: emptyList()
        if (samples.size >= 2) availableChartTabs(samples) else emptyList()
    }
    val activeChartTab = selectedChartTab?.takeIf { it in availableTabs } ?: availableTabs.firstOrNull()

    LaunchedEffect(fileBase) {
        isLoading = true
        summary = FpsTelemetryRepo.loadSessionByBase(context, fileBase)
        isLoading = false
        if (summary != null) {
            csvDetail = FpsTelemetryRepo.loadSessionCsv(fileBase)
        }
    }

    val deleteDialog = rememberConfirmDialog(
        onConfirm = {
            coroutineScope.launch {
                FpsTelemetryRepo.deleteSession(fileBase)
                navController.safePopBackStack()
            }
        },
        onDismiss = {}
    )

    RegisterGamepadActions(
        enabled = true,
        onCloseOverlay = {
            when {
                showMetricSheet && !requestHideMetricSheet -> {
                    requestHideMetricSheet = true
                    true
                }
                deleteDialog.isShown -> {
                    deleteDialog.cancel()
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

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                FpsTelemetryDetailTopAppBar(
                    title = summary?.appLabel ?: stringResource(R.string.fps_telemetry_title),
                    showDelete = summary != null,
                    onBack = { navController.safePopBackStack() },
                    onDelete = {
                        deleteDialog.showConfirm(
                            title = context.getString(R.string.fps_telemetry_delete_title),
                            content = context.getString(R.string.fps_telemetry_delete_msg),
                            confirm = context.getString(R.string.yes),
                            dismiss = context.getString(R.string.no)
                        )
                    },
                    scrollBehavior = scrollBehavior
                )
            },
            contentColor = ScaffoldContentColor(),
            containerColor = ScaffoldContainerColor(MaterialTheme.colorScheme.surface)
        ) { innerPadding ->
            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                start = 16.dp,
                end = 16.dp,
                bottom = 16.dp + navBottom
            )

            when {
                isLoading -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().hazePageSource(),
                        contentPadding = contentPadding
                    ) {
                        item { SkeletonSettingsList(rowCount = 4) }
                    }
                }

                summary == null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .hazePageSource()
                            .padding(innerPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.fps_telemetry_not_found),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                else -> {
                    val s = summary!!
                    val csv = csvDetail

                    val frameAvgForTile = s.fpsActiveAvg?.takeIf { it > 0 } ?: s.fpsAvg?.takeIf { it > 0 }
                    val frameTiles = buildList {
                        frameAvgForTile?.let { add(TelemetryTile(stringResource(R.string.fps_telemetry_metric_avg_fps), "$it", "FPS")) }
                        s.fpsLow1?.let { add(TelemetryTile(stringResource(R.string.fps_telemetry_metric_low_1), String.format(Locale.US, "%.1f", it), "FPS")) }
                        csv?.avgFtMs?.let { add(TelemetryTile(stringResource(R.string.fps_telemetry_metric_avg_frametime), String.format(Locale.US, "%.1f", it), "ms")) }
                        s.jankCount?.let { add(TelemetryTile(stringResource(R.string.fps_telemetry_metric_jank_frames), "$it")) }
                    }

                    val frameRows = buildList {
                        s.fpsAvg?.takeIf { it > 0 && s.fpsActiveAvg != null && s.fpsActiveAvg > 0 && it != s.fpsActiveAvg }?.let {
                            add(TelemetryMetricRow(stringResource(R.string.fps_telemetry_metric_overall_avg_fps), "$it FPS"))
                        }
                        s.fpsActiveMin?.takeIf { it > 0 }?.let { add(TelemetryMetricRow(stringResource(R.string.fps_telemetry_metric_active_min_fps), "$it FPS")) }
                        s.fpsMin?.takeIf { it > 0 && it != s.fpsActiveMin }?.let { add(TelemetryMetricRow(stringResource(R.string.fps_telemetry_metric_overall_min_fps), "$it FPS")) }
                        s.fpsLow01?.let { add(TelemetryMetricRow(stringResource(R.string.fps_telemetry_metric_low_01), String.format(Locale.US, "%.1f FPS", it))) }
                        csv?.maxFtMs?.let {
                            val label = if (it >= 500.0) "≥500.0 ms" else String.format(Locale.US, "%.1f ms", it)
                            add(TelemetryMetricRow(stringResource(R.string.fps_telemetry_metric_worst_frametime), label))
                        }
                        csv?.avgRefreshHz?.let { add(TelemetryMetricRow(stringResource(R.string.fps_telemetry_metric_refresh_rate), "$it Hz")) }
                    }

                    val thermalPowerTiles = buildList {
                        s.cpuTempMax?.let { add(TelemetryTile(stringResource(R.string.fps_telemetry_metric_cpu_peak_temp), String.format(Locale.US, "%.1f", it), "°C")) }
                        s.avgPowerMw?.let { add(TelemetryTile(stringResource(R.string.fps_telemetry_metric_avg_power), String.format(Locale.US, "%.2f", it / 1000.0), "W")) }
                        if (csv?.batLevelStart != null && csv.batLevelEnd != null) {
                            add(TelemetryTile(stringResource(R.string.fps_telemetry_metric_battery_level), "${csv.batLevelStart}% → ${csv.batLevelEnd}%"))
                        }
                    }

                    val thermalRows = buildList {
                        if (s.batTempStart != null && s.batTempEnd != null) {
                            add(
                                TelemetryMetricRow(
                                    stringResource(R.string.fps_telemetry_metric_battery_temp),
                                    String.format(Locale.US, "%.1f °C → %.1f °C", s.batTempStart, s.batTempEnd)
                                )
                            )
                        }
                        s.batTempDelta?.let {
                            val sign = if (it > 0) "+" else ""
                            val deltaColor = when {
                                it > 0.0 -> Color(0xFFFF9800)
                                it < 0.0 -> Color(0xFF4CAF50)
                                else -> null
                            }
                            add(
                                TelemetryMetricRow(
                                    label = stringResource(R.string.fps_telemetry_metric_battery_temp_delta),
                                    value = String.format(Locale.US, "%s%.1f °C", sign, it),
                                    valueColor = deltaColor
                                )
                            )
                        }
                        if (s.batTempMin != null && s.batTempMax != null) {
                            add(
                                TelemetryMetricRow(
                                    stringResource(R.string.fps_telemetry_metric_battery_temp_range),
                                    String.format(Locale.US, "%.1f °C – %.1f °C", s.batTempMin, s.batTempMax)
                                )
                            )
                        }
                    }

                    val powerRows = buildList {
                        csv?.avgCurrentMa?.let { add(TelemetryMetricRow(stringResource(R.string.fps_telemetry_metric_avg_current), "$it mA")) }
                        csv?.avgVoltageMv?.let { add(TelemetryMetricRow(stringResource(R.string.fps_telemetry_metric_avg_voltage), String.format(Locale.US, "%.2f V", it / 1000.0))) }
                    }

                    val cpuClusters = buildList {
                        csv?.avgCpuFreqLMhz?.let { add(stringResource(R.string.fps_telemetry_metric_cpu_cluster_little) to "$it MHz") }
                        csv?.avgCpuFreqMMhz?.let { add(stringResource(R.string.fps_telemetry_metric_cpu_cluster_mid) to "$it MHz") }
                        csv?.avgCpuFreqBMhz?.let { add(stringResource(R.string.fps_telemetry_metric_cpu_cluster_big) to "$it MHz") }
                    }

                    val hardwareRows = buildList {
                        csv?.avgCpuLoad?.let {
                            add(
                                TelemetryMetricRow(
                                    label = stringResource(R.string.fps_telemetry_metric_avg_cpu_load),
                                    value = "$it%",
                                    progress = (it / 100f).coerceIn(0f, 1f)
                                )
                            )
                        }
                        csv?.avgGpuLoad?.let {
                            add(
                                TelemetryMetricRow(
                                    label = stringResource(R.string.fps_telemetry_metric_avg_gpu_load),
                                    value = "$it%",
                                    progress = (it / 100f).coerceIn(0f, 1f)
                                )
                            )
                        }
                        if (csv?.avgGpuFreqMhz != null) {
                            val peakPart = csv.peakGpuFreqMhz?.let { " (peak $it MHz)" } ?: ""
                            add(TelemetryMetricRow(stringResource(R.string.fps_telemetry_metric_gpu_freq), "${csv.avgGpuFreqMhz} MHz$peakPart"))
                        }
                        if (cpuClusters.size == 1) {
                            val (clusterName, freq) = cpuClusters.first()
                            add(TelemetryMetricRow(stringResource(R.string.fps_telemetry_metric_cpu_cluster_format, clusterName), freq))
                        }
                    }

                    val profileLabel = FpsTelemetryRepo.formatProfileLabel(s.profile)
                    val stopReasonLabel = FpsTelemetryRepo.formatStopReason(s.stopReason)
                    val startTimeLabel = FpsTelemetryRepo.formatTimestamp(s.startEpochSec)

                    val sessionRows = buildList {
                        if (profileLabel.isNotEmpty()) add(TelemetryMetricRow(stringResource(R.string.fps_telemetry_metric_profile_mode), profileLabel))
                        if (s.durationSec > 0L) add(TelemetryMetricRow(stringResource(R.string.fps_telemetry_metric_duration), FpsTelemetryRepo.formatDuration(s.durationSec)))
                        if (startTimeLabel.isNotEmpty()) add(TelemetryMetricRow(stringResource(R.string.fps_telemetry_metric_recorded_at), startTimeLabel))
                        if (stopReasonLabel.isNotEmpty()) add(TelemetryMetricRow(stringResource(R.string.fps_telemetry_metric_stop_reason), stopReasonLabel))
                        if (s.incomplete) add(TelemetryMetricRow(stringResource(R.string.fps_telemetry_metric_status), stringResource(R.string.fps_telemetry_metric_status_incomplete)))
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .hazePageSource()
                            .gamepadScreenEntry(scopeKey = "subscreen:fps_telemetry_detail"),
                        contentPadding = contentPadding
                    ) {
                        item(key = "hero") {
                            TelemetryHeroCard(session = s, samples = csv?.samples)
                        }

                        if (csv != null && activeChartTab != null) {
                            item(key = "timeline_title") {
                                SettingsSectionTitle(stringResource(R.string.fps_telemetry_section_timeline))
                            }
                            item(key = "timeline_chart") {
                                TelemetryTimelineCard(
                                    samples = csv.samples,
                                    activeTab = activeChartTab,
                                    canSwitchMetric = availableTabs.size > 1,
                                    onOpenMetricSheet = { showMetricSheet = true }
                                )
                            }
                        }

                        if (sessionRows.isNotEmpty()) {
                            item(key = "session") {
                                TelemetryCollapsibleSection(
                                    title = stringResource(R.string.fps_telemetry_section_session),
                                    key = "session",
                                    defaultExpanded = true
                                ) {
                                    TelemetryMetricSection(rows = sessionRows)
                                }
                            }
                        }

                        val showFrameTiles = frameTiles.size >= 2
                        val displayFrameRows = if (showFrameTiles) frameRows else frameTiles.map { it.toMetricRow() } + frameRows
                        if (showFrameTiles || displayFrameRows.isNotEmpty()) {
                            item(key = "frame") {
                                TelemetryCollapsibleSection(
                                    title = stringResource(R.string.fps_telemetry_section_framerate),
                                    key = "frame",
                                    defaultExpanded = true
                                ) {
                                    if (showFrameTiles) {
                                        TelemetryTileGrid(tiles = frameTiles)
                                    }
                                    if (showFrameTiles && displayFrameRows.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                    }
                                    if (displayFrameRows.isNotEmpty()) {
                                        TelemetryMetricSection(rows = displayFrameRows)
                                    }
                                }
                            }
                        }

                        val thermalPowerRows = thermalRows + powerRows
                        val showThermalPowerTiles = thermalPowerTiles.size >= 2
                        val displayThermalPowerRows = if (showThermalPowerTiles) {
                            thermalPowerRows
                        } else {
                            thermalPowerTiles.map { it.toMetricRow() } + thermalPowerRows
                        }
                        if (showThermalPowerTiles || displayThermalPowerRows.isNotEmpty()) {
                            item(key = "thermal_power") {
                                TelemetryCollapsibleSection(
                                    title = stringResource(R.string.fps_telemetry_section_thermal_power),
                                    key = "thermal_power",
                                    defaultExpanded = false
                                ) {
                                    if (showThermalPowerTiles) {
                                        TelemetryTileGrid(tiles = thermalPowerTiles)
                                    }
                                    if (showThermalPowerTiles && displayThermalPowerRows.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                    }
                                    if (displayThermalPowerRows.isNotEmpty()) {
                                        TelemetryMetricSection(rows = displayThermalPowerRows)
                                    }
                                }
                            }
                        }

                        if (hardwareRows.isNotEmpty() || cpuClusters.size >= 2) {
                            item(key = "hw") {
                                TelemetryCollapsibleSection(
                                    title = stringResource(R.string.fps_telemetry_section_hardware),
                                    key = "hw",
                                    defaultExpanded = false
                                ) {
                                    TelemetryMetricSection(
                                        rows = hardwareRows,
                                        extraItems = if (cpuClusters.size >= 2) {
                                            listOf { TelemetryClusterRow(clusters = cpuClusters) }
                                        } else {
                                            emptyList()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        ConfirmDialogHost(handle = deleteDialog)

        RootAppDialog {
            AZenithSheet(
                show = showMetricSheet && availableTabs.isNotEmpty(),
                onDismiss = {
                    showMetricSheet = false
                    requestHideMetricSheet = false
                },
                title = stringResource(R.string.fps_telemetry_chart_metric),
                style = SheetRowStyle.SingleSelect,
                items = availableTabs.map { tab ->
                    SheetItem(
                        label = tab.label,
                        summary = tab.description,
                        icon = tab.icon,
                        selected = tab == activeChartTab
                    )
                },
                onItemClick = { index ->
                    availableTabs.getOrNull(index)?.let { selectedChartTab = it }
                },
                externalHideRequest = requestHideMetricSheet,
                onExternalHideConsumed = { requestHideMetricSheet = false }
            )
        }
    }
}

private fun computeSmoothnessPct(
    session: TelemetrySessionSummary,
    samples: List<TelemetryCsvSample>?
): Int? {
    val avg = session.primaryFpsAvg?.takeIf { it > 0 }?.toFloat() ?: return null
    if (!samples.isNullOrEmpty()) {
        val active = samples.mapNotNull { it.fps }.filter { it > 0f }
        if (active.isNotEmpty()) {
            val threshold = avg * 0.90f
            val stable = active.count { it >= threshold }
            return ((stable * 100.0) / active.size).roundToInt().coerceIn(0, 100)
        }
    }
    val low = session.fpsLow1?.takeIf { it > 0.0 }
        ?: session.primaryFpsMin?.takeIf { it >= 0 }?.toDouble()
        ?: return null
    return ((low / avg.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
}

@Composable
private fun TelemetryHeroCard(
    session: TelemetrySessionSummary,
    samples: List<TelemetryCsvSample>?
) {
    val colorScheme = MaterialTheme.colorScheme
    val ratingLabel = telemetryRatingLabel(session.rating)
    val ratingColor = telemetryRatingColor(session.rating)
    val ratingIcon = when (session.rating) {
        TelemetryRating.EXCELLENT -> Icons.Rounded.CheckCircle
        TelemetryRating.GOOD -> Icons.Rounded.ThumbUp
        TelemetryRating.FAIR -> Icons.Rounded.WarningAmber
        TelemetryRating.BAD -> Icons.Rounded.ErrorOutline
    }
    val timestamp = FpsTelemetryRepo.formatTimestamp(session.startEpochSec)
    val smoothnessPct = remember(session, samples) { computeSmoothnessPct(session, samples) }

    // Pick up to 3 non-empty headline KPIs for the bottom strip
    val kpiItems = buildList {
        session.primaryFpsAvg?.let { add(TelemetryMetricRow("Avg FPS", "$it")) }
        session.fpsLow1?.let { add(TelemetryMetricRow("1% Low", String.format(Locale.US, "%.1f", it))) }
            ?: session.primaryFpsMin?.let { add(TelemetryMetricRow("Min FPS", "$it")) }
        when {
            smoothnessPct != null -> add(TelemetryMetricRow("Smoothness", "$smoothnessPct%"))
            session.cpuTempMax != null -> add(TelemetryMetricRow("CPU Peak", String.format(Locale.US, "%.1f°C", session.cpuTempMax)))
            session.batTempMax != null -> add(TelemetryMetricRow("Bat Peak", String.format(Locale.US, "%.1f°C", session.batTempMax)))
            session.avgPowerMw != null -> add(TelemetryMetricRow("Power", String.format(Locale.US, "%.1fW", session.avgPowerMw / 1000.0)))
            session.jankCount != null -> add(TelemetryMetricRow("Jank", "${session.jankCount}"))
        }
    }.take(3)

    val sections = buildList<@Composable () -> Unit> {
        add {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    PackageIconImage(
                        packageName = session.pkg,
                        contentDescription = session.appLabel,
                        size = 56.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = session.appLabel,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = session.pkg,
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            modifier = Modifier.padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = ratingColor.copy(alpha = 0.14f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = ratingIcon,
                                        contentDescription = null,
                                        tint = ratingColor,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = ratingLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = ratingColor,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            if (timestamp.isNotEmpty()) {
                                Text(
                                    text = timestamp,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (session.incomplete) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.errorContainer
                        ) {
                            Text(
                                text = stringResource(R.string.fps_telemetry_incomplete),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        if (kpiItems.isNotEmpty()) {
            add {
                val stripBg = lerp(colorScheme.surfaceContainerLow, ratingColor, 0.08f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(stripBg)
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    kpiItems.forEachIndexed { index, kpi ->
                        if (index > 0) {
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(30.dp)
                                    .background(colorScheme.outlineVariant.copy(alpha = 0.55f))
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = kpi.value,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (index == 0) ratingColor else colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = kpi.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    ExpressiveList(content = sections)
}

@Composable
private fun TelemetryCollapsibleSection(
    title: String,
    key: String,
    defaultExpanded: Boolean,
    content: @Composable () -> Unit
) {
    var expanded by rememberSaveable(key) { mutableStateOf(defaultExpanded) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(250),
        label = "sectionChevronRotation"
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 4.dp)
                .clip(azShape(14.dp))
                .clickable { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(chevronRotation)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun TelemetryTileGrid(tiles: List<TelemetryTile>) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        tiles.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { tile ->
                    Surface(
                        shape = azShape(20.dp),
                        color = colorScheme.surfaceContainerLow,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = tile.value,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = tile.valueColor ?: colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (tile.unit != null) {
                                    Text(
                                        text = tile.unit,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        modifier = Modifier.padding(bottom = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = tile.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TelemetryMetricSection(
    rows: List<TelemetryMetricRow>,
    extraItems: List<@Composable () -> Unit> = emptyList()
) {
    val colorScheme = MaterialTheme.colorScheme
    val rowItems: List<@Composable () -> Unit> = rows.map { row ->
        {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = row.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = row.value,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = row.valueColor ?: colorScheme.onSurface
                    )
                }

                row.progress?.let { fraction ->
                    val pct = fraction * 100f
                    val indicatorColor = when {
                        pct > 90f -> colorScheme.error
                        pct >= 70f -> Color(0xFFFF9800)
                        else -> colorScheme.primary
                    }
                    LinearProgressIndicator(
                        progress = { fraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape),
                        color = indicatorColor,
                        trackColor = colorScheme.surfaceContainerHighest,
                        drawStopIndicator = {}
                    )
                }
            }
        }
    }

    ExpressiveList(content = rowItems + extraItems)
}

@Composable
private fun TelemetryClusterRow(clusters: List<Pair<String, String>>) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        clusters.forEach { (label, freq) ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = freq,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun availableChartTabs(samples: List<TelemetryCsvSample>): List<TelemetryChartTab> {
    return buildList {
        if (samples.any { it.fps != null }) add(TelemetryChartTab.FPS)
        if (samples.any { it.ftAvg != null || it.ftMax != null }) add(TelemetryChartTab.FRAMETIME)
        if (samples.any { it.cpuTemp != null || it.batTemp != null }) add(TelemetryChartTab.THERMAL)
        if (samples.any { it.cpuLoad != null || it.gpuLoad != null }) add(TelemetryChartTab.LOAD)
        if (samples.any { it.currentMa != null && it.voltageMv != null }) add(TelemetryChartTab.POWER)
    }
}

private fun buildChartSeries(
    samples: List<TelemetryCsvSample>,
    tab: TelemetryChartTab,
    primaryColor: Color,
    secondaryColor: Color,
    warningColor: Color
): List<ChartSeries> = buildList {
    when (tab) {
        TelemetryChartTab.FPS -> {
            val fpsVals = samples.map { it.fps }
            if (fpsVals.any { it != null }) {
                add(ChartSeries("FPS", fpsVals, primaryColor, dashed = false))
            }
            val rrVals = samples.map { it.refreshHz }
            if (rrVals.any { it != null }) {
                add(ChartSeries("Refresh Rate", rrVals, secondaryColor, dashed = true, unit = "Hz"))
            }
        }
        TelemetryChartTab.FRAMETIME -> {
            val avgVals = samples.map { it.ftAvg }
            if (avgVals.any { it != null }) {
                add(ChartSeries("Avg Frametime", avgVals, primaryColor, dashed = false))
            }
            val maxVals = samples.map { it.ftMax }
            if (maxVals.any { it != null }) {
                add(ChartSeries("Peak Frametime", maxVals, warningColor, dashed = false))
            }
        }
        TelemetryChartTab.THERMAL -> {
            val cpuVals = samples.map { it.cpuTemp }
            if (cpuVals.any { it != null }) {
                add(ChartSeries("CPU Temp", cpuVals, primaryColor, dashed = false))
            }
            val batVals = samples.map { it.batTemp }
            if (batVals.any { it != null }) {
                add(ChartSeries("Battery Temp", batVals, secondaryColor, dashed = false))
            }
        }
        TelemetryChartTab.LOAD -> {
            val cpuVals = samples.map { it.cpuLoad }
            if (cpuVals.any { it != null }) {
                add(ChartSeries("CPU Load", cpuVals, primaryColor, dashed = false))
            }
            val gpuVals = samples.map { it.gpuLoad }
            if (gpuVals.any { it != null }) {
                add(ChartSeries("GPU Load", gpuVals, secondaryColor, dashed = false))
            }
        }
        TelemetryChartTab.POWER -> {
            val pwrVals = samples.map { s ->
                if (s.currentMa != null && s.voltageMv != null) (s.currentMa * s.voltageMv) / 1_000_000f else null
            }
            if (pwrVals.any { it != null }) {
                add(ChartSeries("Power", pwrVals, primaryColor, dashed = false))
            }
        }
    }
}

private fun niceAxisRange(
    rawMin: Float,
    rawMax: Float,
    tickCount: Int = 4
): Triple<Float, Float, Float> {
    val safeTicks = tickCount.coerceAtLeast(1)
    val safeMin: Float
    val safeMax: Float
    if (rawMax <= rawMin) {
        safeMin = if (rawMin > 0f) (rawMin - 1f).coerceAtLeast(0f) else rawMin - 1f
        safeMax = rawMax + 1f
    } else {
        safeMin = rawMin
        safeMax = rawMax
    }
    val roughStep = (safeMax - safeMin) / safeTicks
    val exponent = floor(log10(roughStep.toDouble()))
    val mag = 10.0.pow(exponent).toFloat()
    val fraction = roughStep / mag
    val niceFraction = when {
        fraction <= 1f -> 1f
        fraction <= 2f -> 2f
        fraction <= 2.5f -> 2.5f
        fraction <= 5f -> 5f
        else -> 10f
    }
    val step = niceFraction * mag
    val niceMin = floor(safeMin / step) * step
    var niceMax = ceil(safeMax / step) * step
    if (niceMax <= niceMin) {
        niceMax = niceMin + step * safeTicks
    }
    return Triple(niceMin, niceMax, step)
}

private fun computeFrametimeTargetMs(samples: List<TelemetryCsvSample>): Float? {
    val rrVals = samples.mapNotNull { it.refreshHz }
    if (rrVals.isEmpty()) return null
    val avgHz = rrVals.average()
    val refHz = listOf(30, 60, 90, 120, 144).minBy { abs(it - avgHz) }
    return 1000f / refHz.toFloat()
}

private fun chartAxisRange(
    tab: TelemetryChartTab,
    validValues: List<Float>
): Triple<Float, Float, Float> = when (tab) {
    TelemetryChartTab.LOAD -> Triple(0f, 100f, 25f)
    TelemetryChartTab.FPS, TelemetryChartTab.POWER -> {
        val rawMax = max(validValues.maxOrNull() ?: 1f, 1f)
        niceAxisRange(0f, rawMax, tickCount = 4)
    }
    else -> {
        val rawMin = validValues.minOrNull() ?: 0f
        val rawMax = validValues.maxOrNull() ?: 1f
        niceAxisRange(rawMin, rawMax, tickCount = 4)
    }
}

private fun chartUnitSuffix(tab: TelemetryChartTab): String = when (tab) {
    TelemetryChartTab.FPS -> "FPS"
    TelemetryChartTab.FRAMETIME -> "ms"
    TelemetryChartTab.THERMAL -> "°C"
    TelemetryChartTab.LOAD -> "%"
    TelemetryChartTab.POWER -> "W"
}

@Composable
private fun TelemetryTimelineCard(
    samples: List<TelemetryCsvSample>,
    activeTab: TelemetryChartTab,
    canSwitchMetric: Boolean,
    onOpenMetricSheet: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var scrubIndex by remember(activeTab) { mutableStateOf<Int?>(null) }

    val primaryColor = colorScheme.primary
    val secondaryColor = colorScheme.tertiary
    val warningColor = Color(0xFFFF9800)

    val seriesList = remember(samples, activeTab, primaryColor, secondaryColor) {
        buildChartSeries(samples, activeTab, primaryColor, secondaryColor, warningColor)
    }

    val allValidValues = remember(seriesList) { seriesList.flatMap { it.values.filterNotNull() } }
    val unitSuffix = chartUnitSuffix(activeTab)

    val activeSampleIdx = scrubIndex?.coerceIn(0, samples.lastIndex)
    var lastScrubLabel by remember { mutableStateOf("") }
    if (activeSampleIdx != null) {
        lastScrubLabel = "t = ${FpsTelemetryRepo.formatDuration(samples[activeSampleIdx].t.toLong())}"
    }

    Surface(
        shape = azShape(26.dp),
        color = colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header row: metric selector pill (opens AZenithSheet) + scrub time / peak readout
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = colorScheme.primaryContainer,
                    modifier = Modifier
                        .clip(CircleShape)
                        .then(if (canSwitchMetric) Modifier.clickable { onOpenMetricSheet() } else Modifier)
                ) {
                    Row(
                        modifier = Modifier.padding(
                            start = 12.dp,
                            end = if (canSwitchMetric) 8.dp else 12.dp,
                            top = 6.dp,
                            bottom = 6.dp
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AnimatedContent(
                            targetState = activeTab.icon,
                            transitionSpec = {
                                (fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(160)))
                                    .using(SizeTransform(clip = false))
                            },
                            label = "chartMetricIcon"
                        ) { icon ->
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        BlurCrossfadeText(
                            text = activeTab.label,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (canSwitchMetric) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.fps_telemetry_chart_metric),
                                tint = colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                AnimatedContent(
                    targetState = activeSampleIdx != null,
                    transitionSpec = {
                        (fadeIn(animationSpec = tween(180)) + scaleIn(initialScale = 0.86f, animationSpec = tween(180)))
                            .togetherWith(
                                fadeOut(animationSpec = tween(140)) + scaleOut(targetScale = 0.86f, animationSpec = tween(140))
                            )
                            .using(SizeTransform(clip = false))
                    },
                    contentAlignment = Alignment.CenterEnd,
                    label = "scrubTimestampPill"
                ) { isScrubbing ->
                    if (isScrubbing) {
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.secondaryContainer,
                            modifier = Modifier
                                .clip(CircleShape)
                                .animateContentSize(animationSpec = tween(150))
                                .clickable { scrubIndex = null }
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = lastScrubLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSecondaryContainer
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cd_clear),
                                    tint = colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    } else {
                        BlurCrossfadeText(
                            text = String.format(Locale.US, "Peak %.0f %s", allValidValues.maxOrNull() ?: 0f, unitSuffix),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            val textMeasurer = rememberTextMeasurer()
            val density = LocalDensity.current
            val yLabelStyle = MaterialTheme.typography.labelSmall
            val yLabelColor = colorScheme.onSurfaceVariant
            val frametimeTargetMs = remember(samples) { computeFrametimeTargetMs(samples) }

            Crossfade(
                targetState = activeTab,
                animationSpec = tween(durationMillis = 320),
                label = "telemetryGraphCrossfade"
            ) { tab ->
                val tabSeries = remember(samples, tab, primaryColor, secondaryColor) {
                    buildChartSeries(samples, tab, primaryColor, secondaryColor, warningColor)
                }
                val tabValid = remember(tabSeries) { tabSeries.flatMap { it.values.filterNotNull() } }
                val (tabMin, tabMax, tabStep) = remember(tabValid, tab) {
                    chartAxisRange(tab, tabValid)
                }
                val tickValues = remember(tabMin, tabMax, tabStep) {
                    val count = ((tabMax - tabMin) / tabStep).roundToInt().coerceIn(1, 10)
                    List(count + 1) { i -> tabMin + i * tabStep }
                }
                val measuredTicks = remember(tickValues, tabStep, yLabelStyle) {
                    tickValues.map { v ->
                        val text = if (tabStep >= 1f) {
                            String.format(Locale.US, "%.0f", v)
                        } else {
                            String.format(Locale.US, "%.1f", v)
                        }
                        v to textMeasurer.measure(text = text, style = yLabelStyle)
                    }
                }
                val labelGapPx = with(density) { 6.dp.toPx() }
                val leftPadPx = (measuredTicks.maxOfOrNull { it.second.size.width } ?: 0) + labelGapPx
                val leftPadDp = with(density) { leftPadPx.toDp() }

                val gridColor = colorScheme.outlineVariant.copy(alpha = 0.45f)
                val baselineColor = colorScheme.outlineVariant.copy(alpha = 0.8f)
                val crosshairColor = colorScheme.onSurface.copy(alpha = 0.65f)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .pointerInput(samples, tab, leftPadPx) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val plotWidthPx = (size.width - leftPadPx).coerceAtLeast(1f)
                                    fun updateScrub(x: Float) {
                                        val frac = ((x - leftPadPx) / plotWidthPx).coerceIn(0f, 1f)
                                        scrubIndex = (frac * (samples.size - 1)).roundToInt()
                                    }

                                    val startPos = down.position
                                    var horizontalLocked = false
                                    val slop = viewConfiguration.touchSlop
                                    updateScrub(startPos.x)

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break

                                        val dx = abs(change.position.x - startPos.x)
                                        val dy = abs(change.position.y - startPos.y)
                                        if (!horizontalLocked) {
                                            if (dy > slop && dy > dx * 1.5f) {
                                                // Let parent LazyColumn handle clear vertical scrolls.
                                                break
                                            }
                                            if (dx > slop * 0.5f) {
                                                horizontalLocked = true
                                            }
                                        }
                                        if (horizontalLocked) {
                                            change.consume()
                                            updateScrub(change.position.x)
                                        }
                                    }
                                }
                            }
                    ) {
                        val w = size.width
                        val h = size.height
                        val plotLeft = leftPadPx
                        val plotWidth = (w - plotLeft).coerceAtLeast(1f)
                        val span = (tabMax - tabMin).coerceAtLeast(0.01f)
                        val gridDash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))

                        measuredTicks.forEachIndexed { idx, (tickVal, layoutResult) ->
                            val yLine = h - (((tickVal - tabMin) / span).coerceIn(0f, 1f) * h)
                            drawLine(
                                color = if (idx == 0) baselineColor else gridColor,
                                start = Offset(plotLeft, yLine),
                                end = Offset(w, yLine),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = if (idx == 0) null else gridDash
                            )
                            val labelX = (plotLeft - labelGapPx - layoutResult.size.width).coerceAtLeast(0f)
                            val labelY = (yLine - layoutResult.size.height / 2f)
                                .coerceIn(0f, (h - layoutResult.size.height).coerceAtLeast(0f))
                            drawText(
                                textLayoutResult = layoutResult,
                                color = yLabelColor,
                                topLeft = Offset(labelX, labelY)
                            )
                        }

                        if (tab == TelemetryChartTab.FRAMETIME && frametimeTargetMs != null && frametimeTargetMs in tabMin..tabMax) {
                            val refY = h - (((frametimeTargetMs - tabMin) / span).coerceIn(0f, 1f) * h)
                            drawLine(
                                color = secondaryColor,
                                start = Offset(plotLeft, refY),
                                end = Offset(w, refY),
                                strokeWidth = 1.6.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                            )
                        }

                        tabSeries.forEachIndexed { sIdx, series ->
                            val path = Path()
                            val fillPath = Path()
                            var started = false
                            var firstX = plotLeft
                            var lastX = plotLeft

                            for (i in series.values.indices) {
                                val v = series.values[i] ?: continue
                                val x = plotLeft + if (series.values.size == 1) plotWidth / 2f else (i.toFloat() / (series.values.size - 1)) * plotWidth
                                val y = h - (((v - tabMin) / span).coerceIn(0f, 1f) * h)
                                if (!started) {
                                    path.moveTo(x, y)
                                    if (sIdx == 0) {
                                        fillPath.moveTo(x, h)
                                        fillPath.lineTo(x, y)
                                        firstX = x
                                    }
                                    started = true
                                } else {
                                    path.lineTo(x, y)
                                    if (sIdx == 0) fillPath.lineTo(x, y)
                                }
                                lastX = x
                            }

                            if (started) {
                                if (sIdx == 0) {
                                    fillPath.lineTo(lastX, h)
                                    fillPath.lineTo(firstX, h)
                                    fillPath.close()
                                    drawPath(
                                        path = fillPath,
                                        brush = Brush.verticalGradient(
                                            colors = listOf(series.color.copy(alpha = 0.22f), Color.Transparent)
                                        )
                                    )
                                }
                                drawPath(
                                    path = path,
                                    color = series.color,
                                    style = Stroke(
                                        width = if (sIdx == 0) 2.2.dp.toPx() else 1.8.dp.toPx(),
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round,
                                        pathEffect = if (series.dashed) PathEffect.dashPathEffect(floatArrayOf(12f, 8f)) else null
                                    )
                                )
                            }
                        }

                        activeSampleIdx?.let { idx ->
                            val x = plotLeft + if (samples.size == 1) plotWidth / 2f else (idx.toFloat() / (samples.size - 1)) * plotWidth
                            drawLine(
                                color = crosshairColor,
                                start = Offset(x, 0f),
                                end = Offset(x, h),
                                strokeWidth = 1.2.dp.toPx()
                            )
                            tabSeries.forEach { series ->
                                series.values.getOrNull(idx)?.let { v ->
                                    val y = h - (((v - tabMin) / span).coerceIn(0f, 1f) * h)
                                    drawCircle(
                                        color = series.color,
                                        radius = 4.dp.toPx(),
                                        center = Offset(x, y)
                                    )
                                }
                            }
                        }
                    }

                    // X-axis time bounds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = leftPadDp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = FpsTelemetryRepo.formatDuration(samples.first().t.toLong()),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = FpsTelemetryRepo.formatDuration(samples.last().t.toLong()),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Legend with smooth crossfade + height animation (both growing and shrinking)
            AnimatedContent(
                targetState = activeTab,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(320)) togetherWith fadeOut(animationSpec = tween(220)))
                        .using(SizeTransform(clip = false) { _, _ -> tween(320) })
                },
                label = "telemetryLegendCrossfade"
            ) { tab ->
                val legendSeries = remember(samples, tab, primaryColor, secondaryColor) {
                    buildChartSeries(samples, tab, primaryColor, secondaryColor, warningColor)
                }
                val legendUnit = chartUnitSuffix(tab)
                val showFrametimeTarget = remember(legendSeries, tab, frametimeTargetMs) {
                    if (tab != TelemetryChartTab.FRAMETIME || frametimeTargetMs == null) {
                        false
                    } else {
                        val valid = legendSeries.flatMap { it.values.filterNotNull() }
                        val (minY, maxY, _) = chartAxisRange(tab, valid)
                        frametimeTargetMs in minY..maxY
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    legendSeries.forEach { series ->
                        val seriesUnit = series.unit ?: legendUnit
                        val valueText = if (activeSampleIdx != null) {
                            series.values.getOrNull(activeSampleIdx)
                                ?.let { String.format(Locale.US, "%.1f %s", it, seriesUnit) }
                                ?: "—"
                        } else {
                            val valid = series.values.filterNotNull()
                            valid.takeIf { it.isNotEmpty() }
                                ?.average()
                                ?.let { String.format(Locale.US, "%.1f %s", it, seriesUnit) }
                                ?: ""
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (series.dashed) {
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .width(6.dp)
                                            .height(3.dp)
                                            .clip(CircleShape)
                                            .background(series.color)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(6.dp)
                                            .height(3.dp)
                                            .clip(CircleShape)
                                            .background(series.color)
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(series.color)
                                )
                            }
                            Text(
                                text = series.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                            if (valueText.isNotEmpty()) {
                                Text(
                                    text = valueText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface
                                )
                            }
                        }
                    }

                    if (showFrametimeTarget && frametimeTargetMs != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                Box(
                                    modifier = Modifier
                                        .width(6.dp)
                                        .height(3.dp)
                                        .clip(CircleShape)
                                        .background(secondaryColor)
                                )
                                Box(
                                    modifier = Modifier
                                        .width(6.dp)
                                        .height(3.dp)
                                        .clip(CircleShape)
                                        .background(secondaryColor)
                                )
                            }
                            Text(
                                text = stringResource(
                                    R.string.fps_target_frametime,
                                    String.format(Locale.getDefault(), "%.1f", frametimeTargetMs)
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FpsTelemetryDetailTopAppBar(
    title: String,
    showDelete: Boolean,
    onBack: () -> Unit,
    onDelete: () -> Unit,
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
                    text = title,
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
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back)
                    )
                }
            },
            actions = {
                if (showDelete) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.focusProperties { canFocus = false }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.fps_telemetry_delete_title)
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
