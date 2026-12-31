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

import android.content.Intent
import android.content.res.Configuration
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColor
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.filled.ThermostatAuto
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import com.topjohnwu.superuser.Shell
import zx.azenith.ipc.AZenithIpcClient
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import zx.azenith.R
import zx.azenith.ui.component.*
import zx.azenith.ui.navigation.safePopBackStack
import zx.azenith.ui.theme.azShape
import zx.azenith.ui.util.ConfigUtils
import java.util.Locale

private const val THERMAL_BIN = "/data/adb/modules/AZenith/system/bin/sys.azenith-service"
private const val THERMAL_DEBUG_DIR = "/data/adb/.config/AZenith/debug"
private const val DECISION_LOG_PATH = "$THERMAL_DEBUG_DIR/thermal-decisions.jsonl"
private const val LEARNING_DAT_PATH = "$THERMAL_DEBUG_DIR/learning.dat"
private const val BANDIT_DAT_PATH = "$THERMAL_DEBUG_DIR/bandit.dat"
private const val CHART_HISTORY_SAMPLES = 60

private enum class ThermalSeverity { Stopped, Cool, Warm, Critical }
private enum class ThermalResetTarget { Learning, Bandit }

private data class ThermalChartPoint(
    val controlC: Float,
    val targetC: Float,
    val forecastC: Float?
)

private data class ThermalLiveSnapshot(
    val runningPid: String? = null,
    val controlTempC: Float? = null,
    val targetTempC: Float? = null,
    val baseTargetTempC: Float? = null,
    val adaptiveOffsetC: Float = 0f,
    val socTempC: Float? = null,
    val battTempC: Float? = null,
    val mode: String = "—",
    val profile: String = "—",
    val actuator: String = "—",
    val blendedIntensity: Float = 0f,
    val pidOutput: Float = 0f,
    val predictBias: Float = 0f,
    val predictBiasWeight: Float = 0.5f,
    val predictorSamples: Int = 0,
    val predictorConfidence: Float = 0f,
    val predictorTrust: Float = 0f,
    val predictorForecastC: Float? = null,
    val banditArm: Int = 1,
    val banditActive: Boolean = false,
    val banditShielded: Boolean = false,
    val banditPulls: Int = 0,
    val banditMeanReward: Float = 0f,
    val effectivenessScore: Float = 0f,
    val adaptiveGainScale: Float = 1f,
    val history: List<ThermalChartPoint> = emptyList()
) {
    val severity: ThermalSeverity
        get() = when {
            runningPid == null -> ThermalSeverity.Stopped
            mode == "Critical" || (controlTempC != null && controlTempC >= 48.0f) -> ThermalSeverity.Critical
            mode == "Boost" || blendedIntensity > 0.10f ||
                (controlTempC != null && targetTempC != null && controlTempC >= targetTempC) -> ThermalSeverity.Warm
            else -> ThermalSeverity.Cool
        }
}

private data class ParsedReplaySummary(
    val raw: String,
    val sessions: String? = null,
    val duration: String? = null,
    val controlRange: String? = null,
    val forecastMae: Float? = null,
    val persistenceMae: Float? = null,
    val forecastDelta: Float? = null,
    val overSustained: String? = null,
    val overCritical: String? = null,
    val oscillations: String? = null,
    val banditRewards: String? = null
)

private fun parseReplaySummary(raw: String): ParsedReplaySummary {
    fun grab(regex: String): String? =
        Regex(regex).find(raw)?.groupValues?.getOrNull(1)

    return ParsedReplaySummary(
        raw = raw,
        sessions = grab("""sessions=(\d+)"""),
        duration = grab("""duration:\s*([0-9.]+s)"""),
        controlRange = grab("""control=([0-9.]+(?:\.\.[0-9.]+)?)"""),
        forecastMae = grab("""predictor_mae=([0-9.]+)""")?.toFloatOrNull(),
        persistenceMae = grab("""persistence_mae=([0-9.]+)""")?.toFloatOrNull(),
        forecastDelta = grab("""delta=([+-]?[0-9.]+)""")?.toFloatOrNull(),
        overSustained = grab("""over_sustained=([0-9.]+s)"""),
        overCritical = grab("""over_critical=([0-9.]+s)"""),
        oscillations = grab("""oscillation_changes=(\d+)"""),
        banditRewards = grab("""mean_reward=\[([^\]]+)\]""")
    )
}

/**
 * Single-fork shell read returning both the running `--thermal-run` PID and
 * the last 60 lines of `thermal-decisions.jsonl`.
 */
private fun readThermalLiveSnapshot(): ThermalLiveSnapshot {
    val lines = AZenithIpcClient.getThermalLiveSnapshot(CHART_HISTORY_SAMPLES)?.lines()
        ?: Shell.cmd(
            "pid=''; for p in \$(pidof az-thermalcore sys.azenith-service 2>/dev/null); do " +
                "cmd=\$(tr '\\0' ' ' < \"/proc/\$p/cmdline\" 2>/dev/null); " +
                "case \" \$cmd \" in *\" --thermal-run \"*) pid=\"\$p\"; break ;; esac; " +
                "done; echo \"PID:\$pid\"; " +
                "tail -n $CHART_HISTORY_SAMPLES '$DECISION_LOG_PATH' 2>/dev/null"
        ).exec().out

    if (lines.isEmpty()) return ThermalLiveSnapshot()

    val pidLine = lines.firstOrNull { it.startsWith("PID:") }
    val runningPid = pidLine?.removePrefix("PID:")?.trim()?.takeIf { it.isNotEmpty() }

    val jsonLines = lines.asSequence()
        .drop(if (pidLine != null) 1 else 0)
        .map { it.trim() }
        .filter { it.startsWith("{") && it.endsWith("}") }
        .toList()

    if (jsonLines.isEmpty()) {
        return ThermalLiveSnapshot(runningPid = runningPid)
    }

    val history = ArrayList<ThermalChartPoint>(jsonLines.size)
    var lastObj: JSONObject? = null
    for (raw in jsonLines) {
        runCatching {
            val obj = JSONObject(raw)
            val ctrl = obj.optInt("control_temp_deg10", Int.MIN_VALUE)
            val tgt = obj.optInt("target_temp_deg10", Int.MIN_VALUE)
            if (ctrl != Int.MIN_VALUE && tgt != Int.MIN_VALUE) {
                val fc = if (obj.has("predictor_forecast_deg10") && !obj.isNull("predictor_forecast_deg10")) {
                    obj.optInt("predictor_forecast_deg10") / 10f
                } else null
                history.add(ThermalChartPoint(ctrl / 10f, tgt / 10f, fc))
            }
            lastObj = obj
        }
    }

    val obj = lastObj ?: return ThermalLiveSnapshot(runningPid = runningPid)
    return ThermalLiveSnapshot(
        runningPid = runningPid,
        controlTempC = obj.optInt("control_temp_deg10", Int.MIN_VALUE)
            .takeIf { it != Int.MIN_VALUE }?.let { it / 10f },
        targetTempC = obj.optInt("target_temp_deg10", Int.MIN_VALUE)
            .takeIf { it != Int.MIN_VALUE }?.let { it / 10f },
        baseTargetTempC = obj.optInt("base_target_temp_deg10", Int.MIN_VALUE)
            .takeIf { it != Int.MIN_VALUE }?.let { it / 10f },
        adaptiveOffsetC = obj.optInt("adaptive_target_offset_deg10", 0) / 10f,
        socTempC = obj.optInt("soc_temp_deg10", Int.MIN_VALUE)
            .takeIf { it != Int.MIN_VALUE }?.let { it / 10f },
        battTempC = obj.optInt("filtered_temp_deg10", Int.MIN_VALUE)
            .takeIf { it != Int.MIN_VALUE }?.let { it / 10f },
        mode = obj.optString("mode", "—").ifBlank { "—" },
        profile = obj.optString("azenith_profile", "—").ifBlank { "—" },
        actuator = obj.optString("actuator_mode", "—").ifBlank { "—" },
        blendedIntensity = obj.optDouble("blended_intensity", 0.0).toFloat().coerceIn(0f, 1f),
        pidOutput = obj.optDouble("pid_output", 0.0).toFloat().coerceIn(0f, 1f),
        predictBias = obj.optDouble("predict_bias", 0.0).toFloat().coerceIn(0f, 1f),
        predictBiasWeight = obj.optDouble("predict_bias_weight", 0.5).toFloat().coerceIn(0f, 1f),
        predictorSamples = obj.optInt("predictor_samples", 0),
        predictorConfidence = obj.optDouble("predictor_confidence", 0.0).toFloat().coerceIn(0f, 1f),
        predictorTrust = obj.optDouble("predictor_trust", 0.0).toFloat().coerceIn(0f, 1f),
        predictorForecastC = if (obj.has("predictor_forecast_deg10") && !obj.isNull("predictor_forecast_deg10")) {
            obj.optInt("predictor_forecast_deg10") / 10f
        } else null,
        banditArm = obj.optInt("bandit_arm", 1),
        banditActive = obj.optBoolean("bandit_active", false),
        banditShielded = obj.optBoolean("bandit_shielded", false),
        banditPulls = obj.optInt("bandit_arm_pulls", 0),
        banditMeanReward = obj.optDouble("bandit_arm_mean_reward", 0.0).toFloat(),
        effectivenessScore = obj.optDouble("effectiveness_score", 0.0).toFloat(),
        adaptiveGainScale = obj.optDouble("adaptive_gain_scale", 1.0).toFloat(),
        history = history
    )
}

@Composable
fun ThermalCoreScreen(navController: NavController) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val listState = rememberLazyListState()
    val rightListState = rememberLazyListState()

    RegisterGamepadActions(
        enabled = true,
        onBack = {
            navController.safePopBackStack()
            true
        },
        scrollState = if (isLandscape) rightListState else listState
    )

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var enabled by remember { mutableStateOf<Boolean?>(null) }
    var toggling by remember { mutableStateOf(false) }
    var snapshot by remember { mutableStateOf(ThermalLiveSnapshot()) }
    var diagnosticsExpanded by remember { mutableStateOf(false) }
    var replaySummary by remember { mutableStateOf<ParsedReplaySummary?>(null) }
    var runningReplay by remember { mutableStateOf(false) }
    var pendingReset by remember { mutableStateOf<ThermalResetTarget?>(null) }
    var showExportSheet by remember { mutableStateOf(false) }
    var requestHideExportSheet by remember { mutableStateOf(false) }
    var showHandoffDialog by remember { mutableStateOf(false) }

    val saveLogLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val ok = runCatching {
                val cacheCopy = File(context.cacheDir, "thermal-decisions-export.jsonl")
                val copied = AZenithIpcClient.exportThermalLog(cacheCopy.absolutePath) || Shell.cmd(
                    "cp '$DECISION_LOG_PATH' '${cacheCopy.absolutePath}' && chmod 0644 '${cacheCopy.absolutePath}'"
                ).exec().isSuccess
                if (!copied || !cacheCopy.exists()) return@runCatching false
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    cacheCopy.inputStream().use { input -> input.copyTo(out) }
                } ?: return@runCatching false
                cacheCopy.delete()
                true
            }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                val msg = if (ok) {
                    context.getString(R.string.thermalcore_export_log_success)
                } else {
                    context.getString(R.string.thermalcore_export_log_fail)
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(Unit) {
        val initial = withContext(Dispatchers.IO) { ConfigUtils.load().thermalcore }
        enabled = initial
    }

    // Poll only while screen is RESUMED to avoid wasting CPU/heat in background.
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                snapshot = withContext(Dispatchers.IO) { readThermalLiveSnapshot() }
                delay(2000L)
            }
        }
    }

    val onToggleThermalCore: (Boolean) -> Unit = { checked ->
        enabled = checked
        toggling = true
        scope.launch(Dispatchers.IO) {
            val updates = if (checked) {
                mapOf("thermalcore" to "true")
            } else {
                mapOf("thermalcore" to "false", "disable_thermal" to "false")
            }
            ConfigUtils.setMany(updates)
            if (!AZenithIpcClient.setThermalCore(checked)) {
                Shell.cmd("$THERMAL_BIN --set-thermalcore ${if (checked) "1" else "0"}").exec()
            }
            val updated = readThermalLiveSnapshot()
            withContext(Dispatchers.Main) {
                snapshot = updated
                toggling = false
            }
        }
    }

    val runOfflineReplay: () -> Unit = {
        if (!runningReplay) {
            runningReplay = true
            scope.launch(Dispatchers.IO) {
                val ipcOut = AZenithIpcClient.replayThermalLog()
                val text = if (ipcOut != null) {
                    ipcOut.ifBlank { "No decision log data available." }
                } else {
                    val res = Shell.cmd("$THERMAL_BIN --thermal-replay '$DECISION_LOG_PATH' 2>&1").exec()
                    (res.out + res.err).joinToString("\n").ifBlank { "No decision log data available." }
                }
                val parsed = parseReplaySummary(text)
                withContext(Dispatchers.Main) {
                    replaySummary = parsed
                    runningReplay = false
                }
            }
        }
    }

    val shareDecisionLog: () -> Unit = {
        scope.launch(Dispatchers.IO) {
            val sharedFile = runCatching {
                val outFile = File(context.cacheDir, "AZenith-thermal-decisions.jsonl")
                val copied = AZenithIpcClient.exportThermalLog(outFile.absolutePath) || Shell.cmd(
                    "cp '$DECISION_LOG_PATH' '${outFile.absolutePath}' && chmod 0644 '${outFile.absolutePath}'"
                ).exec().isSuccess
                if (copied && outFile.exists()) outFile else null
            }.getOrNull()
            withContext(Dispatchers.Main) {
                if (sharedFile != null) {
                    runCatching {
                        val uri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.provider",
                            sharedFile
                        )
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        val chooser = Intent.createChooser(
                            sendIntent,
                            context.getString(R.string.thermalcore_export_share)
                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                        context.startActivity(chooser)
                    }.onFailure {
                        Toast.makeText(
                            context,
                            context.getString(R.string.thermalcore_export_log_fail),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    Toast.makeText(
                        context,
                        context.getString(R.string.thermalcore_export_log_fail),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    val confirmReset: (ThermalResetTarget) -> Unit = { target ->
        pendingReset = null
        scope.launch(Dispatchers.IO) {
            val wasRunning = enabled == true
            val targetId = when (target) {
                ThermalResetTarget.Learning -> 0
                ThermalResetTarget.Bandit -> 1
            }
            if (!AZenithIpcClient.resetThermalState(targetId, wasRunning)) {
                if (wasRunning) {
                    Shell.cmd("$THERMAL_BIN --set-thermalcore 0").exec()
                }
                val path = when (target) {
                    ThermalResetTarget.Learning -> LEARNING_DAT_PATH
                    ThermalResetTarget.Bandit -> BANDIT_DAT_PATH
                }
                Shell.cmd("rm -f '$path'").exec()
                if (wasRunning) {
                    Shell.cmd("$THERMAL_BIN --set-thermalcore 1").exec()
                }
            }
            val updated = readThermalLiveSnapshot()
            withContext(Dispatchers.Main) { snapshot = updated }
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            ThermalCoreTopAppBar(
                onBack = { navController.safePopBackStack() },
                scrollBehavior = scrollBehavior
            )
        },
        contentColor = ScaffoldContentColor(),
        containerColor = ScaffoldContainerColor(colorScheme.surface)
    ) { innerPadding ->
        val topPad = innerPadding.calculateTopPadding()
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
                        .weight(0.46f)
                        .fillMaxHeight()
                        .hazePageSource(),
                    contentPadding = PaddingValues(top = topPad + 8.dp, bottom = bottomPad),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        ThermalHeroPulseCard(snapshot = snapshot)
                    }
                }
                LazyColumn(
                    state = rightListState,
                    modifier = Modifier
                        .weight(0.54f)
                        .fillMaxHeight()
                        .hazePageSource(),
                    contentPadding = PaddingValues(top = topPad + 8.dp, bottom = bottomPad),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    thermalMasterToggleItem(
                        enabled = enabled,
                        toggling = toggling,
                        snapshot = snapshot,
                        onToggle = onToggleThermalCore
                    )
                    thermalDetailsPaneItems(
                        snapshot = snapshot,
                        diagnosticsExpanded = diagnosticsExpanded,
                        onToggleDiagnostics = { diagnosticsExpanded = !diagnosticsExpanded },
                        runningReplay = runningReplay,
                        onRunReplay = runOfflineReplay,
                        onExportLog = { showExportSheet = true },
                        onRequestReset = { pendingReset = it },
                        onShowHandoffDetails = { showHandoffDialog = true }
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .hazePageSource(),
                contentPadding = PaddingValues(
                    top = topPad + 8.dp,
                    bottom = bottomPad,
                    start = 16.dp,
                    end = 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                thermalMasterToggleItem(
                    enabled = enabled,
                    toggling = toggling,
                    snapshot = snapshot,
                    onToggle = onToggleThermalCore
                )
                item {
                    ThermalHeroPulseCard(snapshot = snapshot)
                }
                thermalDetailsPaneItems(
                    snapshot = snapshot,
                    diagnosticsExpanded = diagnosticsExpanded,
                    onToggleDiagnostics = { diagnosticsExpanded = !diagnosticsExpanded },
                    runningReplay = runningReplay,
                    onRunReplay = runOfflineReplay,
                    onExportLog = { showExportSheet = true },
                    onRequestReset = { pendingReset = it },
                    onShowHandoffDetails = { showHandoffDialog = true }
                )
            }
        }
    }

    // Structured offline replay dialog
    ThermalReplayDialog(
        summary = replaySummary,
        onDismiss = { replaySummary = null }
    )

    // Export decision log AZenithSheet (Save / Share matching Save Log UX)
    RootAppDialog {
        AZenithSheet(
            show = showExportSheet,
            onDismiss = {
                showExportSheet = false
                requestHideExportSheet = false
            },
            title = stringResource(R.string.thermalcore_export_log),
            style = SheetRowStyle.Action,
            items = listOf(
                SheetItem(
                    label = stringResource(R.string.thermalcore_export_save),
                    summary = stringResource(R.string.thermalcore_export_save_desc),
                    icon = Icons.Rounded.FolderSpecial
                ),
                SheetItem(
                    label = stringResource(R.string.thermalcore_export_share),
                    summary = stringResource(R.string.thermalcore_export_share_desc),
                    icon = Icons.Rounded.Share
                )
            ),
            onItemClick = { index ->
                if (index == 0) {
                    val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
                    saveLogLauncher.launch("AZenith_thermal_decisions_$ts.jsonl")
                } else {
                    shareDecisionLog()
                }
            },
            externalHideRequest = requestHideExportSheet,
            onExternalHideConsumed = { requestHideExportSheet = false }
        )
    }

    // Vendor handoff "Learn more" dialog
    RootAppDialog {
        AZenithDialog(
            visible = showHandoffDialog,
            onDismiss = { showHandoffDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.thermalcore_vendor_handoff_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.thermalcore_vendor_handoff_info),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(onClick = { showHandoffDialog = false }) {
                        Text(text = stringResource(android.R.string.ok))
                    }
                }
            }
        }
    }

    // Reset confirmation dialog (retain last non-null target so exit animation never goes blank)
    var displayedReset by remember { mutableStateOf<ThermalResetTarget?>(null) }
    if (pendingReset != null) {
        displayedReset = pendingReset
    }
    RootAppDialog {
        AZenithDialog(
            visible = pendingReset != null,
            onDismiss = { pendingReset = null }
        ) {
            val target = displayedReset ?: return@AZenithDialog
            val title = when (target) {
                ThermalResetTarget.Learning -> stringResource(R.string.thermalcore_reset_learning)
                ThermalResetTarget.Bandit -> stringResource(R.string.thermalcore_reset_bandit)
            }
            val message = when (target) {
                ThermalResetTarget.Learning -> stringResource(R.string.thermalcore_reset_learning_confirm)
                ThermalResetTarget.Bandit -> stringResource(R.string.thermalcore_reset_bandit_confirm)
            }
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    TextButton(onClick = { pendingReset = null }) {
                        Text(text = stringResource(android.R.string.cancel))
                    }
                    Button(
                        onClick = { pendingReset?.let(confirmReset) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text(text = stringResource(R.string.thermalcore_reset_action))
                    }
                }
            }
        }
    }
}

private fun LazyListScope.thermalMasterToggleItem(
    enabled: Boolean?,
    toggling: Boolean,
    snapshot: ThermalLiveSnapshot,
    onToggle: (Boolean) -> Unit
) {
    // Master Service Switch
    item {
        if (enabled != null) {
            val statusSummary = when {
                toggling -> stringResource(R.string.thermalcore_status_toggling)
                snapshot.runningPid != null -> stringResource(R.string.thermalcore_status_running)
                else -> stringResource(R.string.thermalcore_status_stopped)
            }
            ExpressiveList(
                content = listOf {
                    ExpressiveSwitchItem(
                        icon = Icons.Filled.ThermostatAuto,
                        title = stringResource(R.string.thermalcore_service),
                        summary = statusSummary,
                        checked = enabled,
                        enabled = !toggling,
                        onCheckedChange = onToggle
                    )
                }
            )
        } else {
            SkeletonSettingsList(rowCount = 1)
        }
    }
}

private fun LazyListScope.thermalDetailsPaneItems(
    snapshot: ThermalLiveSnapshot,
    diagnosticsExpanded: Boolean,
    onToggleDiagnostics: () -> Unit,
    runningReplay: Boolean,
    onRunReplay: () -> Unit,
    onExportLog: () -> Unit,
    onRequestReset: (ThermalResetTarget) -> Unit,
    onShowHandoffDetails: () -> Unit
) {
    // 3. Profile-Aware Thermal Envelope Strip (section title matches TweaksSectionTitle)
    item {
        Column {
            ThermalSectionTitle(stringResource(R.string.thermalcore_section_profile))
            ThermalProfileEnvelopeCard(activeProfile = snapshot.profile)
        }
    }

    // 4. Collapsible Engine & Diagnostics Drawer (calm default, deep detail on expand)
    item {
        ThermalDiagnosticsSection(
            snapshot = snapshot,
            expanded = diagnosticsExpanded,
            onToggleExpanded = onToggleDiagnostics,
            runningReplay = runningReplay,
            onRunReplay = onRunReplay,
            onExportLog = onExportLog,
            onRequestReset = onRequestReset
        )
    }

    // 5. Concise Vendor Handoff Info Card with "Learn more" dialog
    item {
        ExpressiveList(
            content = listOf {
                ExpressiveInfoCard(
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(text = stringResource(R.string.thermalcore_vendor_handoff_short))
                            Text(
                                text = stringResource(R.string.thermalcore_learn_more),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    },
                    leadingContent = { LeadingIcon(icon = Icons.Rounded.Shield) },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    onClick = onShowHandoffDetails
                )
            }
        )
    }
}

@Composable
private fun ThermalHeroPulseCard(snapshot: ThermalLiveSnapshot) {
    val colorScheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme

    // Synchronized color transition across severity states (Cool / Warm / Critical / Stopped).
    val severityTransition = updateTransition(
        targetState = snapshot.severity,
        label = "thermalSeverity"
    )
    val accentColor by severityTransition.animateColor(
        transitionSpec = { motion.defaultEffectsSpec() },
        label = "severityAccent"
    ) { severity ->
        when (severity) {
            ThermalSeverity.Critical -> colorScheme.error
            ThermalSeverity.Warm -> colorScheme.tertiary
            ThermalSeverity.Cool -> colorScheme.primary
            ThermalSeverity.Stopped -> colorScheme.outline
        }
    }
    val modeBadgeBg by severityTransition.animateColor(
        transitionSpec = { motion.defaultEffectsSpec() },
        label = "modeBadgeBg"
    ) { severity ->
        when (severity) {
            ThermalSeverity.Critical -> colorScheme.errorContainer
            ThermalSeverity.Warm -> colorScheme.tertiaryContainer
            ThermalSeverity.Cool -> colorScheme.primaryContainer
            ThermalSeverity.Stopped -> colorScheme.surfaceContainerHighest
        }
    }
    val modeBadgeFg by severityTransition.animateColor(
        transitionSpec = { motion.defaultEffectsSpec() },
        label = "modeBadgeFg"
    ) { severity ->
        when (severity) {
            ThermalSeverity.Critical -> colorScheme.onErrorContainer
            ThermalSeverity.Warm -> colorScheme.onTertiaryContainer
            ThermalSeverity.Cool -> colorScheme.onPrimaryContainer
            ThermalSeverity.Stopped -> colorScheme.onSurfaceVariant
        }
    }

    val cardContainer = lerp(colorScheme.surfaceContainerLow, accentColor, 0.06f)

    Surface(
        color = cardContainer,
        shape = azShape(26.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top status pills row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ThermalBadge(
                    label = if (snapshot.runningPid != null) snapshot.mode else stringResource(R.string.thermalcore_stopped),
                    containerColor = modeBadgeBg,
                    contentColor = modeBadgeFg,
                    leadingDotColor = accentColor
                )
                ThermalBadge(
                    label = snapshot.profile.replaceFirstChar { it.uppercase() },
                    containerColor = colorScheme.secondaryContainer,
                    contentColor = colorScheme.onSecondaryContainer
                )
                ThermalBadge(
                    label = snapshot.actuator.uppercase(Locale.ROOT),
                    containerColor = colorScheme.surfaceContainerHigh,
                    contentColor = colorScheme.onSurfaceVariant
                )
            }

            // Expressive hero temperature + secondary SoC/Battery pair
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.thermalcore_metric_control),
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                    AnimatedContent(
                        targetState = formatTemp(snapshot.controlTempC),
                        transitionSpec = {
                            fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
                        },
                        label = "controlTemp"
                    ) { tempText ->
                        Text(
                            text = tempText,
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = colorScheme.onSurface
                        )
                    }
                    val targetSub = if (snapshot.targetTempC != null) {
                        val offsetStr = if (snapshot.adaptiveOffsetC != 0f) {
                            String.format(Locale.ROOT, " (%+.1f°C)", snapshot.adaptiveOffsetC)
                        } else ""
                        "${stringResource(R.string.thermalcore_metric_target)} ${formatTemp(snapshot.targetTempC)}$offsetStr"
                    } else {
                        "${stringResource(R.string.thermalcore_metric_target)} —"
                    }
                    Text(
                        text = targetSub,
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = accentColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Compact recessed SoC + Battery pair
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThermalSubMetricTile(
                        label = stringResource(R.string.thermalcore_metric_soc),
                        value = formatTemp(snapshot.socTempC)
                    )
                    ThermalSubMetricTile(
                        label = stringResource(R.string.thermalcore_metric_battery),
                        value = formatTemp(snapshot.battTempC)
                    )
                }
            }

            // 60-second live trend chart
            ThermalTrendChart(
                history = snapshot.history,
                accentColor = accentColor,
                currentControlC = snapshot.controlTempC,
                forecastC = snapshot.predictorForecastC
            )

            // Split animated throttle bar (PID base + proactive bias)
            ThermalSplitThrottleBar(
                blendedIntensity = snapshot.blendedIntensity,
                pidOutput = snapshot.pidOutput,
                predictBias = snapshot.predictBias,
                predictBiasWeight = snapshot.predictBiasWeight,
                accentColor = accentColor
            )
        }
    }
}

@Composable
private fun ThermalTrendChart(
    history: List<ThermalChartPoint>,
    accentColor: Color,
    currentControlC: Float?,
    forecastC: Float?
) {
    val colorScheme = MaterialTheme.colorScheme
    val targetLineColor = colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val forecastColor = colorScheme.secondary

    Surface(
        color = colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
        shape = azShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    ChartLegendDot(color = accentColor, label = stringResource(R.string.thermalcore_metric_control))
                    ChartLegendDot(color = targetLineColor, label = stringResource(R.string.thermalcore_metric_target))
                    if (currentControlC != null) {
                        ChartLegendDot(
                            color = forecastColor,
                            label = "${stringResource(R.string.thermalcore_chart_now)} ${formatTemp(currentControlC)}"
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.thermalcore_chart_window),
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }

            if (history.size < 2) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.thermalcore_chart_waiting),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val allValues = buildList {
                    history.forEach { pt ->
                        add(pt.controlC)
                        add(pt.targetC)
                    }
                    if (forecastC != null) add(forecastC)
                }
                val rawMin = allValues.minOrNull() ?: 30f
                val rawMax = allValues.maxOrNull() ?: 48f
                val minY = (rawMin - 2f).coerceAtMost(rawMax - 4f)
                val maxY = (rawMax + 2f).coerceAtLeast(minY + 4f)
                val spanY = (maxY - minY).coerceAtLeast(1f)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Dedicated left Y-axis gutter so labels never collide with chart lines
                    Column(
                        modifier = Modifier
                            .width(26.dp)
                            .fillMaxHeight()
                            .padding(vertical = 2.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = String.format(Locale.ROOT, "%.0f°", maxY),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = String.format(Locale.ROOT, "%.0f°", minY),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        val w = size.width
                        val h = size.height
                        val padV = 6.dp.toPx()
                        val usableH = (h - padV * 2).coerceAtLeast(1f)
                        val count = history.size
                        val stepX = w / (count - 1).coerceAtLeast(1)

                        fun yFor(tempC: Float): Float {
                            val norm = ((tempC - minY) / spanY).coerceIn(0f, 1f)
                            return padV + (1f - norm) * usableH
                        }

                        // Dashed target path
                        val targetPath = Path()
                        history.forEachIndexed { idx, pt ->
                            val x = idx * stepX
                            val y = yFor(pt.targetC)
                            if (idx == 0) targetPath.moveTo(x, y) else targetPath.lineTo(x, y)
                        }
                        drawPath(
                            path = targetPath,
                            color = targetLineColor,
                            style = Stroke(
                                width = 1.5.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                                cap = StrokeCap.Round
                            )
                        )

                        // Solid control path + vertical gradient fill
                        val ctrlPath = Path()
                        val fillPath = Path()
                        history.forEachIndexed { idx, pt ->
                            val x = idx * stepX
                            val y = yFor(pt.controlC)
                            if (idx == 0) {
                                ctrlPath.moveTo(x, y)
                                fillPath.moveTo(x, h)
                                fillPath.lineTo(x, y)
                            } else {
                                ctrlPath.lineTo(x, y)
                                fillPath.lineTo(x, y)
                            }
                        }
                        fillPath.lineTo((count - 1) * stepX, h)
                        fillPath.close()

                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(accentColor.copy(alpha = 0.22f), Color.Transparent),
                                startY = 0f,
                                endY = h
                            )
                        )
                        drawPath(
                            path = ctrlPath,
                            color = accentColor,
                            style = Stroke(
                                width = 2.5.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )

                        // Latest sample dot + 45s forecast indicator
                        val lastX = (count - 1) * stepX
                        val lastY = yFor(history.last().controlC)
                        drawCircle(color = accentColor, radius = 3.5.dp.toPx(), center = Offset(lastX, lastY))

                        if (forecastC != null) {
                            val fcY = yFor(forecastC)
                            drawLine(
                                color = forecastColor,
                                start = Offset(lastX, lastY),
                                end = Offset(lastX, fcY),
                                strokeWidth = 1.5.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)
                            )
                            drawCircle(color = forecastColor, radius = 4.dp.toPx(), center = Offset(lastX, fcY))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThermalSplitThrottleBar(
    blendedIntensity: Float,
    pidOutput: Float,
    predictBias: Float,
    predictBiasWeight: Float,
    accentColor: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val animatedTotal by animateFloatAsState(
        targetValue = blendedIntensity.coerceIn(0f, 1f),
        animationSpec = motion.defaultSpatialSpec(),
        label = "throttleTotal"
    )
    val animatedPid by animateFloatAsState(
        targetValue = pidOutput.coerceIn(0f, blendedIntensity.coerceIn(0f, 1f)),
        animationSpec = motion.defaultSpatialSpec(),
        label = "throttlePid"
    )
    val biasContribution = (predictBias * predictBiasWeight).coerceIn(0f, 1f)
    val trackColor = colorScheme.surfaceContainerHighest
    val biasColor = colorScheme.secondary

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.thermalcore_metric_throttle),
                style = MaterialTheme.typography.labelMedium,
                color = colorScheme.onSurfaceVariant
            )
            Text(
                text = String.format(
                    Locale.ROOT,
                    "%d%% · PID %.2f + Bias %.2f",
                    (blendedIntensity * 100f).toInt(),
                    pidOutput,
                    biasContribution
                ),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
        ) {
            drawRect(color = trackColor)
            val totalW = size.width * animatedTotal
            if (totalW > 0f) {
                drawRect(color = biasColor, size = size.copy(width = totalW))
            }
            val pidW = size.width * animatedPid
            if (pidW > 0f) {
                drawRect(color = accentColor, size = size.copy(width = pidW))
            }
        }
    }
}

@Composable
private fun ThermalProfileEnvelopeCard(activeProfile: String) {
    val colorScheme = MaterialTheme.colorScheme
    val normalized = activeProfile.lowercase(Locale.ROOT)
    val items = listOf(
        Triple("eco", "Eco", "-2.0°C" to "1.10×"),
        Triple("balanced", "Balanced", "0.0°C" to "1.00×"),
        Triple("performance", "Perf", "+1.5°C" to "0.90×")
    )

    Surface(
        color = colorScheme.surfaceContainerLow,
        shape = azShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items.forEach { (key, title, metrics) ->
                    val (delta, gain) = metrics
                    val isSelected = normalized == key || (key == "balanced" && normalized == "common")
                    Surface(
                        color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                        contentColor = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                        shape = azShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = delta,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                ),
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = stringResource(R.string.thermalcore_gain, gain),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontFeatureSettings = "tnum"
                                ),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
            Text(
                text = stringResource(R.string.thermalcore_profile_footer),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ThermalDiagnosticsSection(
    snapshot: ThermalLiveSnapshot,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    runningReplay: Boolean,
    onRunReplay: () -> Unit,
    onExportLog: () -> Unit,
    onRequestReset: (ThermalResetTarget) -> Unit
) {
    val motion = MaterialTheme.motionScheme
    val colorScheme = MaterialTheme.colorScheme
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motion.defaultSpatialSpec(),
        label = "diagnosticsChevron"
    )

    Column {
        ExpressiveList(
            content = listOf {
                ExpressiveListItem(
                    leadingContent = { LeadingIcon(icon = Icons.Rounded.Tune) },
                    headlineContent = { Text(stringResource(R.string.thermalcore_section_ai)) },
                    supportingContent = { Text(stringResource(R.string.thermalcore_section_ai_summary)) },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.graphicsLayer { rotationZ = chevronRotation }
                        )
                    },
                    onClick = onToggleExpanded
                )
            }
        )

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                clip = true
            ) + fadeIn(animationSpec = tween(durationMillis = 200)),
            exit = shrinkVertically(
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                clip = true
            ) + fadeOut(animationSpec = tween(durationMillis = 160))
        ) {
            Column(
                modifier = Modifier.padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ThermalPredictorBanditCard(snapshot = snapshot)

                ExpressiveList(
                    content = listOf(
                        {
                            ExpressiveListItem(
                                leadingContent = { LeadingIcon(icon = Icons.Rounded.Analytics) },
                                headlineContent = { Text(stringResource(R.string.thermalcore_run_replay)) },
                                supportingContent = {
                                    Text(
                                        if (runningReplay) {
                                            stringResource(R.string.thermalcore_running_replay)
                                        } else {
                                            stringResource(R.string.thermalcore_run_replay_desc)
                                        }
                                    )
                                },
                                onClick = onRunReplay
                            )
                        },
                        {
                            ExpressiveListItem(
                                leadingContent = { LeadingIcon(icon = Icons.Rounded.FileDownload) },
                                headlineContent = { Text(stringResource(R.string.thermalcore_export_log)) },
                                supportingContent = { Text(stringResource(R.string.thermalcore_export_log_desc)) },
                                onClick = onExportLog
                            )
                        },
                        {
                            ExpressiveListItem(
                                leadingContent = { LeadingIcon(icon = Icons.Rounded.RestartAlt) },
                                headlineContent = { Text(stringResource(R.string.thermalcore_reset_learning)) },
                                supportingContent = { Text(stringResource(R.string.thermalcore_reset_learning_desc)) },
                                onClick = { onRequestReset(ThermalResetTarget.Learning) }
                            )
                        },
                        {
                            ExpressiveListItem(
                                leadingContent = { LeadingIcon(icon = Icons.Rounded.DeleteSweep) },
                                headlineContent = { Text(stringResource(R.string.thermalcore_reset_bandit)) },
                                supportingContent = { Text(stringResource(R.string.thermalcore_reset_bandit_desc)) },
                                onClick = { onRequestReset(ThermalResetTarget.Bandit) }
                            )
                        }
                    )
                )
            }
        }
    }
}

@Composable
private fun ThermalPredictorBanditCard(snapshot: ThermalLiveSnapshot) {
    val colorScheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme

    val gateLabel = when {
        snapshot.runningPid == null -> stringResource(R.string.thermalcore_stopped)
        snapshot.predictorConfidence < 0.60f -> "Low Conf"
        snapshot.predictorTrust <= 0f -> "Trust Gate"
        else -> "Active"
    }
    val gateActive = gateLabel == "Active"

    val banditBadge = when {
        snapshot.runningPid == null -> stringResource(R.string.thermalcore_stopped)
        snapshot.banditShielded -> "Shielded"
        snapshot.banditActive -> "Active"
        else -> "Warmup"
    }

    val animConf by animateFloatAsState(
        targetValue = snapshot.predictorConfidence.coerceIn(0f, 1f),
        animationSpec = motion.defaultSpatialSpec(),
        label = "predictorConf"
    )
    val animTrust by animateFloatAsState(
        targetValue = snapshot.predictorTrust.coerceIn(0f, 1f),
        animationSpec = motion.defaultSpatialSpec(),
        label = "predictorTrust"
    )
    val animReward by animateFloatAsState(
        targetValue = snapshot.banditMeanReward.coerceIn(0f, 1f),
        animationSpec = motion.defaultSpatialSpec(),
        label = "banditReward"
    )
    val animEff by animateFloatAsState(
        targetValue = snapshot.effectivenessScore.coerceIn(0f, 1f),
        animationSpec = motion.defaultSpatialSpec(),
        label = "banditEffectiveness"
    )

    Surface(
        color = colorScheme.surfaceContainerLow,
        shape = azShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Predictor v2 block
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.TrendingUp,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.thermalcore_predictor_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    ThermalBadge(
                        label = gateLabel,
                        containerColor = if (gateActive) colorScheme.primaryContainer else colorScheme.surfaceContainerHighest,
                        contentColor = if (gateActive) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                    )
                }

                ThermalGateMeter(
                    label = stringResource(R.string.thermalcore_confidence),
                    value = animConf,
                    valueText = String.format(Locale.ROOT, "%.2f", snapshot.predictorConfidence),
                    barColor = if (snapshot.predictorConfidence >= 0.60f) colorScheme.primary else colorScheme.tertiary,
                    thresholdMark = 0.60f
                )
                ThermalGateMeter(
                    label = stringResource(R.string.thermalcore_trust_vs_persistence),
                    value = animTrust,
                    valueText = String.format(Locale.ROOT, "%d%%", (snapshot.predictorTrust * 100f).toInt()),
                    barColor = colorScheme.secondary
                )
                Text(
                    text = String.format(
                        Locale.ROOT,
                        "Samples %d · 45s Forecast %s · Bias %.2f",
                        snapshot.predictorSamples,
                        formatTemp(snapshot.predictorForecastC),
                        snapshot.predictBias
                    ),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

            // Residual Bandit block
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Psychology,
                            contentDescription = null,
                            tint = colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.thermalcore_bandit_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    ThermalBadge(
                        label = banditBadge,
                        containerColor = when {
                            snapshot.banditShielded -> colorScheme.errorContainer
                            snapshot.banditActive -> colorScheme.secondaryContainer
                            else -> colorScheme.surfaceContainerHighest
                        },
                        contentColor = when {
                            snapshot.banditShielded -> colorScheme.onErrorContainer
                            snapshot.banditActive -> colorScheme.onSecondaryContainer
                            else -> colorScheme.onSurfaceVariant
                        }
                    )
                }

                // 3-arm segmented indicator matching the Profile Envelope strip rhythm
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val arms = listOf(
                        0 to stringResource(R.string.thermalcore_arm_conservative),
                        1 to stringResource(R.string.thermalcore_arm_neutral),
                        2 to stringResource(R.string.thermalcore_arm_assertive)
                    )
                    arms.forEach { (armId, label) ->
                        val isSelected = snapshot.banditArm == armId
                        Surface(
                            color = when {
                                isSelected && snapshot.banditShielded -> colorScheme.errorContainer
                                isSelected -> colorScheme.secondaryContainer
                                else -> colorScheme.surfaceContainerHigh
                            },
                            contentColor = when {
                                isSelected && snapshot.banditShielded -> colorScheme.onErrorContainer
                                isSelected -> colorScheme.onSecondaryContainer
                                else -> colorScheme.onSurfaceVariant
                            },
                            shape = azShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                ThermalGateMeter(
                    label = stringResource(R.string.thermalcore_mean_reward),
                    value = animReward,
                    valueText = String.format(Locale.ROOT, "%.2f", snapshot.banditMeanReward),
                    barColor = colorScheme.secondary
                )
                ThermalGateMeter(
                    label = stringResource(R.string.thermalcore_effectiveness),
                    value = animEff,
                    valueText = String.format(Locale.ROOT, "%.2f", snapshot.effectivenessScore),
                    barColor = colorScheme.primary
                )

                val metaText = buildString {
                    append(String.format(Locale.ROOT, "Pulls %d · Gain %.2f×", snapshot.banditPulls, snapshot.adaptiveGainScale))
                    if (snapshot.runningPid != null) {
                        append(" · PID ${snapshot.runningPid}")
                    }
                }
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ThermalGateMeter(
    label: String,
    value: Float,
    valueText: String,
    barColor: Color,
    thresholdMark: Float? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val trackColor = colorScheme.surfaceContainerHighest
    val markColor = colorScheme.onSurface.copy(alpha = 0.55f)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
        ) {
            drawRect(color = trackColor)
            val w = size.width * value.coerceIn(0f, 1f)
            if (w > 0f) {
                drawRect(color = barColor, size = size.copy(width = w))
            }
            if (thresholdMark != null) {
                val x = size.width * thresholdMark.coerceIn(0f, 1f)
                drawLine(
                    color = markColor,
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }
    }
}

@Composable
private fun ThermalReplayDialog(
    summary: ParsedReplaySummary?,
    onDismiss: () -> Unit
) {
    // Freeze last non-null summary so content stays visible during AZenithDialog's exit animation.
    var displayedSummary by remember { mutableStateOf(summary) }
    if (summary != null) {
        displayedSummary = summary
    }
    var showRaw by remember(displayedSummary) { mutableStateOf(false) }

    RootAppDialog {
        AZenithDialog(
            visible = summary != null,
            onDismiss = onDismiss
        ) {
            val s = displayedSummary ?: return@AZenithDialog
            val colorScheme = MaterialTheme.colorScheme
            val motion = MaterialTheme.motionScheme
            Column(
                modifier = Modifier.animateContentSize(animationSpec = motion.defaultSpatialSpec()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.thermalcore_replay_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )

                if (s.forecastMae != null && s.persistenceMae != null) {
                    val delta = s.forecastDelta ?: (s.forecastMae - s.persistenceMae)
                    val beatsPersistence = delta <= 0f
                    Surface(
                        color = if (beatsPersistence) {
                            colorScheme.primaryContainer.copy(alpha = 0.65f)
                        } else {
                            colorScheme.surfaceContainerHigh
                        },
                        shape = azShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.thermalcore_forecast_vs_persistence),
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = String.format(
                                    Locale.ROOT,
                                    "Predictor %.2f vs Persistence %.2f (%+.2f)",
                                    s.forecastMae,
                                    s.persistenceMae,
                                    delta
                                ),
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                        }
                    }

                    Surface(
                        color = colorScheme.surfaceContainerHigh,
                        shape = azShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.thermalcore_summary_sessions,
                                    s.sessions ?: "—",
                                    s.duration ?: "—"
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(
                                    R.string.thermalcore_summary_thresholds,
                                    s.overSustained ?: "—",
                                    s.overCritical ?: "—",
                                    s.oscillations ?: "—"
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = colorScheme.onSurfaceVariant
                            )
                            if (s.banditRewards != null) {
                                Text(
                                    text = stringResource(
                                        R.string.thermalcore_summary_bandit_rewards,
                                        s.banditRewards
                                    ),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Animated raw stdout drawer
                AnimatedVisibility(
                    visible = s.forecastMae == null || showRaw,
                    enter = expandVertically(animationSpec = motion.defaultSpatialSpec()) +
                        fadeIn(animationSpec = motion.defaultEffectsSpec()),
                    exit = shrinkVertically(animationSpec = motion.defaultSpatialSpec()) +
                        fadeOut(animationSpec = motion.defaultEffectsSpec())
                ) {
                    Surface(
                        color = colorScheme.surfaceContainerLowest,
                        shape = azShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                    ) {
                        Text(
                            text = s.raw,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 16.sp
                            ),
                            color = colorScheme.onSurface,
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (s.forecastMae != null) {
                        TextButton(onClick = { showRaw = !showRaw }) {
                            Text(
                                text = if (showRaw) {
                                    "Hide raw output"
                                } else {
                                    stringResource(R.string.thermalcore_replay_raw_toggle)
                                }
                            )
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    Button(onClick = onDismiss) {
                        Text(text = stringResource(android.R.string.ok))
                    }
                }
            }
        }
    }
}

@Composable
private fun ThermalSubMetricTile(label: String, value: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = azShape(14.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                )
            )
        }
    }
}

@Composable
private fun ChartLegendDot(color: Color, label: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ThermalBadge(
    label: String,
    containerColor: Color,
    contentColor: Color,
    leadingDotColor: Color? = null
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(999.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingDotColor != null) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(leadingDotColor)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

private fun formatTemp(tempC: Float?): String =
    tempC?.let { String.format(Locale.ROOT, "%.1f°C", it) } ?: "—"

@Composable
private fun ThermalSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(
            start = 12.dp,
            end = 12.dp,
            top = 4.dp,
            bottom = 8.dp
        )
    )
}

@Composable
private fun ThermalCoreTopAppBar(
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
                    text = stringResource(R.string.thermalcore_service),
                    fontWeight = FontWeight.Bold
                )
            },
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.focusProperties { canFocus = false }
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back)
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
