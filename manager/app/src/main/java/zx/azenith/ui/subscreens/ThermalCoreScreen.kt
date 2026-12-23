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

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ThermostatAuto
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.topjohnwu.superuser.Shell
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
    val adaptiveGainScale: Float = 1f
)

private fun readThermalLiveSnapshot(): ThermalLiveSnapshot {
    val pidOut = Shell.cmd(
        "for p in /proc/[0-9]*; do " +
            "cmd=$(tr '\\0' ' ' < \"\$p/cmdline\" 2>/dev/null); " +
            "case \" \$cmd \" in *\" --thermal-run \"*) echo \"\${p##*/}\"; break ;; esac; " +
            "done"
    ).exec().out.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    val lastLine = Shell.cmd("tail -n 1 '$DECISION_LOG_PATH' 2>/dev/null")
        .exec().out.firstOrNull()?.trim()

    if (lastLine.isNullOrEmpty() || !lastLine.startsWith("{")) {
        return ThermalLiveSnapshot(runningPid = pidOut)
    }

    return runCatching {
        val obj = JSONObject(lastLine)
        ThermalLiveSnapshot(
            runningPid = pidOut,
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
            adaptiveGainScale = obj.optDouble("adaptive_gain_scale", 1.0).toFloat()
        )
    }.getOrElse { ThermalLiveSnapshot(runningPid = pidOut) }
}

private enum class ThermalResetTarget { Learning, Bandit }

@Composable
fun ThermalCoreScreen(navController: NavController) {
    val listState = rememberLazyListState()
    RegisterGamepadActions(
        enabled = true,
        onBack = {
            navController.safePopBackStack()
            true
        },
        scrollState = listState
    )

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val colorScheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    var enabled by remember { mutableStateOf<Boolean?>(null) }
    var toggling by remember { mutableStateOf(false) }
    var snapshot by remember { mutableStateOf(ThermalLiveSnapshot()) }
    var replayOutput by remember { mutableStateOf<String?>(null) }
    var runningReplay by remember { mutableStateOf(false) }
    var pendingReset by remember { mutableStateOf<ThermalResetTarget?>(null) }

    LaunchedEffect(Unit) {
        val initial = withContext(Dispatchers.IO) { ConfigUtils.load().thermalcore }
        enabled = initial
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            snapshot = withContext(Dispatchers.IO) { readThermalLiveSnapshot() }
            delay(2000L)
        }
    }

    val onToggleThermalCore: (Boolean) -> Unit = { checked ->
        enabled = checked
        toggling = true
        scope.launch(Dispatchers.IO) {
            ConfigUtils.setBool("thermalcore", checked)
            Shell.cmd("$THERMAL_BIN --set-thermalcore ${if (checked) "1" else "0"}").exec()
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
                val res = Shell.cmd("$THERMAL_BIN --thermal-replay '$DECISION_LOG_PATH' 2>&1").exec()
                val text = (res.out + res.err).joinToString("\n").ifBlank { "No decision log data available." }
                withContext(Dispatchers.Main) {
                    replayOutput = text
                    runningReplay = false
                }
            }
        }
    }

    val confirmReset: (ThermalResetTarget) -> Unit = { target ->
        pendingReset = null
        scope.launch(Dispatchers.IO) {
            val wasRunning = enabled == true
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
            // 1. Master Service Toggle (merged ThermalCore + safe vendor thermal handoff)
            item {
                if (enabled != null) {
                    val statusSummary = if (snapshot.runningPid != null) {
                        stringResource(
                            R.string.thermalcore_status_running,
                            snapshot.runningPid!!,
                            snapshot.actuator.uppercase(Locale.ROOT),
                            snapshot.profile.replaceFirstChar { it.uppercase() }
                        )
                    } else {
                        stringResource(R.string.thermalcore_service_merged_desc)
                    }
                    ExpressiveList(
                        content = listOf {
                            ExpressiveSwitchItem(
                                icon = Icons.Filled.ThermostatAuto,
                                title = stringResource(R.string.thermalcore_service),
                                summary = statusSummary,
                                checked = enabled!!,
                                enabled = !toggling,
                                onCheckedChange = onToggleThermalCore
                            )
                        }
                    )
                } else {
                    SkeletonSettingsList(rowCount = 1)
                }
            }

            // 2. Live Telemetry Card
            item {
                ThermalSectionTitle(stringResource(R.string.thermalcore_section_telemetry))
            }
            item {
                ThermalTelemetryCard(snapshot = snapshot)
            }

            // 3. Predictor v2 & Residual Bandit Diagnostics
            item {
                ThermalSectionTitle(stringResource(R.string.thermalcore_section_ai))
            }
            item {
                ThermalAiCard(snapshot = snapshot)
            }

            // 4. Diagnostics & Maintenance
            item {
                ThermalSectionTitle(stringResource(R.string.thermalcore_section_tools))
            }
            item {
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
                                onClick = runOfflineReplay
                            )
                        },
                        {
                            ExpressiveListItem(
                                leadingContent = { LeadingIcon(icon = Icons.Rounded.RestartAlt) },
                                headlineContent = { Text(stringResource(R.string.thermalcore_reset_learning)) },
                                supportingContent = { Text(stringResource(R.string.thermalcore_reset_learning_desc)) },
                                onClick = { pendingReset = ThermalResetTarget.Learning }
                            )
                        },
                        {
                            ExpressiveListItem(
                                leadingContent = { LeadingIcon(icon = Icons.Rounded.DeleteSweep) },
                                headlineContent = { Text(stringResource(R.string.thermalcore_reset_bandit)) },
                                supportingContent = { Text(stringResource(R.string.thermalcore_reset_bandit_desc)) },
                                onClick = { pendingReset = ThermalResetTarget.Bandit }
                            )
                        }
                    )
                )
            }

            // 5. Info note on vendor thermal handoff
            item {
                ExpressiveList(
                    content = listOf {
                        ExpressiveInfoCard(
                            supportingContent = {
                                Text(text = stringResource(R.string.thermalcore_vendor_handoff_info))
                            },
                            leadingContent = { LeadingIcon(icon = Icons.Rounded.Shield) },
                            containerColor = colorScheme.surfaceContainerLow,
                            onClick = {}
                        )
                    }
                )
            }
        }
    }

    // Offline replay dialog
    RootAppDialog {
        AZenithDialog(
            visible = replayOutput != null,
            onDismiss = { replayOutput = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.thermalcore_replay_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = azShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                ) {
                    Text(
                        text = replayOutput.orEmpty(),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        ),
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(onClick = { replayOutput = null }) {
                        Text(text = stringResource(android.R.string.ok))
                    }
                }
            }
        }
    }

    // Reset confirmation dialog
    val activeReset = pendingReset
    RootAppDialog {
        AZenithDialog(
            visible = activeReset != null,
            onDismiss = { pendingReset = null }
        ) {
            val title = when (activeReset) {
                ThermalResetTarget.Learning -> stringResource(R.string.thermalcore_reset_learning)
                ThermalResetTarget.Bandit -> stringResource(R.string.thermalcore_reset_bandit)
                null -> ""
            }
            val message = when (activeReset) {
                ThermalResetTarget.Learning -> stringResource(R.string.thermalcore_reset_learning_confirm)
                ThermalResetTarget.Bandit -> stringResource(R.string.thermalcore_reset_bandit_confirm)
                null -> ""
            }
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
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
                        onClick = { activeReset?.let(confirmReset) },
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

@Composable
private fun ThermalTelemetryCard(snapshot: ThermalLiveSnapshot) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        color = colorScheme.surfaceContainerLow,
        shape = azShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ThermalBadge(
                    label = snapshot.mode,
                    containerColor = if (snapshot.mode == "Critical") {
                        colorScheme.errorContainer
                    } else {
                        colorScheme.primaryContainer
                    },
                    contentColor = if (snapshot.mode == "Critical") {
                        colorScheme.onErrorContainer
                    } else {
                        colorScheme.onPrimaryContainer
                    }
                )
                ThermalBadge(
                    label = snapshot.profile.replaceFirstChar { it.uppercase() },
                    containerColor = colorScheme.secondaryContainer,
                    contentColor = colorScheme.onSecondaryContainer
                )
                ThermalBadge(
                    label = snapshot.actuator.uppercase(Locale.ROOT),
                    containerColor = colorScheme.tertiaryContainer,
                    contentColor = colorScheme.onTertiaryContainer
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ThermalMetricColumn(
                    label = stringResource(R.string.thermalcore_metric_control),
                    value = formatTemp(snapshot.controlTempC)
                )
                ThermalMetricColumn(
                    label = stringResource(R.string.thermalcore_metric_target),
                    value = formatTemp(snapshot.targetTempC)
                )
                ThermalMetricColumn(
                    label = stringResource(R.string.thermalcore_metric_soc),
                    value = formatTemp(snapshot.socTempC)
                )
                ThermalMetricColumn(
                    label = stringResource(R.string.thermalcore_metric_battery),
                    value = formatTemp(snapshot.battTempC)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.thermalcore_metric_throttle),
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = String.format(
                            Locale.ROOT,
                            "%d%% (PID %.2f · Bias %.2f)",
                            (snapshot.blendedIntensity * 100f).toInt(),
                            snapshot.pidOutput,
                            snapshot.predictBias
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                LinearProgressIndicator(
                    progress = { snapshot.blendedIntensity },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
            }
        }
    }
}

@Composable
private fun ThermalAiCard(snapshot: ThermalLiveSnapshot) {
    val colorScheme = MaterialTheme.colorScheme
    val armLabel = when (snapshot.banditArm) {
        0 -> "Conservative"
        2 -> "Assertive"
        else -> "Neutral"
    }
    val gateLabel = when {
        snapshot.runningPid == null -> "Stopped"
        snapshot.predictorConfidence < 0.60f -> "Low Conf (<0.60)"
        snapshot.predictorTrust <= 0f -> "Trust Gate"
        else -> "Active"
    }
    val banditLabel = when {
        snapshot.banditShielded -> "$armLabel · Shielded"
        snapshot.banditActive -> "$armLabel · Active"
        else -> "$armLabel · Warmup"
    }

    ExpressiveList(
        content = listOf(
            {
                ExpressiveListItem(
                    leadingContent = { LeadingIcon(icon = Icons.Rounded.TrendingUp) },
                    headlineContent = { Text(stringResource(R.string.thermalcore_predictor_title)) },
                    supportingContent = {
                        Text(
                            String.format(
                                Locale.ROOT,
                                "%s · Samples %d · Conf %.2f · Trust %.2f · 45s %s",
                                gateLabel,
                                snapshot.predictorSamples,
                                snapshot.predictorConfidence,
                                snapshot.predictorTrust,
                                formatTemp(snapshot.predictorForecastC)
                            )
                        )
                    },
                    onClick = {}
                )
            },
            {
                ExpressiveListItem(
                    leadingContent = { LeadingIcon(icon = Icons.Rounded.Psychology) },
                    headlineContent = { Text(stringResource(R.string.thermalcore_bandit_title)) },
                    supportingContent = {
                        Text(
                            String.format(
                                Locale.ROOT,
                                "%s · Pulls %d · Reward %.2f · Gain %.2f× · Eff %.2f",
                                banditLabel,
                                snapshot.banditPulls,
                                snapshot.banditMeanReward,
                                snapshot.adaptiveGainScale,
                                snapshot.effectivenessScore
                            )
                        )
                    },
                    onClick = {}
                )
            }
        )
    )
}

@Composable
private fun ThermalBadge(
    label: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun ThermalMetricColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

private fun formatTemp(tempC: Float?): String =
    tempC?.let { String.format(Locale.ROOT, "%.1f°C", it) } ?: "—"

@Composable
private fun ThermalSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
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
