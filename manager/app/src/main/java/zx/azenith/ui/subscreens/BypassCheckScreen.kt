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

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ManageSearch
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ElectricBolt
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.fox2code.androidansi.ktx.parseAsAnsiAnnotatedString
import com.topjohnwu.superuser.CallbackList
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.io.SuFileInputStream
import zx.azenith.ipc.AZenithIpcClient
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import zx.azenith.R
import zx.azenith.ui.component.AZenithSheet
import zx.azenith.ui.component.AZenithSheetContent
import zx.azenith.ui.component.ConfirmDialogHost
import zx.azenith.ui.component.ConfirmResult
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.ExpressiveListItem
import zx.azenith.ui.component.ExpressiveListItemHighlight
import zx.azenith.ui.component.LeadingIcon
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.RootAppDialog
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.SheetItem
import zx.azenith.ui.component.SheetRowStyle
import zx.azenith.ui.component.SkeletonSettingsList
import zx.azenith.ui.component.appBarFade
import zx.azenith.ui.component.gamepadFocusOutline
import zx.azenith.ui.component.gamepadNotFocusable
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.component.rememberConfirmDialog
import zx.azenith.ui.navigation.safePopBackStack
import zx.azenith.ui.theme.azShape
import zx.azenith.ui.util.ConfigUtils
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

data class ShellOutput(
    val text: String,
    val annotated: AnnotatedString = text.parseAsAnsiAnnotatedString()
)

internal enum class TelemetryPhase {
    Idle,
    Initializing,
    Testing,
    Compatible,
    NoCompatible,
    Aborted
}

internal data class BypassTelemetryState(
    val phase: TelemetryPhase = TelemetryPhase.Idle,
    val currentNodeName: String? = null,
    val currentNodeIndex: Int = 0,
    val totalNodes: Int = 0,
    val elapsedSec: Int = 0,
    val totalSec: Int = 0,
    val baselineMa: Int? = null,
    val passedCount: Int = 0,
    val failedCount: Int = 0,
    val bestNodeName: String? = null,
    val steadyPct: Int? = null,
    val restorePct: Int? = null,
    val statusNote: String? = null,
    val restoredPendingNode: Boolean = false
)

internal data class LiveBypassBatteryStats(
    val isChargerConnected: Boolean = false,
    val batteryVoltageMv: Int? = null,
    val liveCurrentMa: Int? = null,
    val liveSamples: List<Int> = emptyList(),
    val liveBatteryStatus: String? = null
)

@Composable
internal fun rememberLiveBypassBatteryStats(context: Context): LiveBypassBatteryStats {
    var stats by remember { mutableStateOf(LiveBypassBatteryStats()) }

    LaunchedEffect(context) {
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        var inMicroAmps = false
        var cachedSysfsPath: String? = null
        var cachedUseRoot = false
        var probedSysfs = false

        while (isActive) {
            var chargerConnected = stats.isChargerConnected
            var voltageMvOut = stats.batteryVoltageMv
            var statusLabel = stats.liveBatteryStatus

            val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (sticky != null) {
                val status = sticky.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val plugged = sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                val voltageMv = sticky.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
                chargerConnected = plugged != 0 ||
                    status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
                if (voltageMv > 0) {
                    voltageMvOut = voltageMv
                }
                batteryStatusLabel(status)?.let { statusLabel = it }
            }

            val rawValue: Long? = withContext(Dispatchers.IO) {
                val cached = cachedSysfsPath
                if (cached != null) {
                    val line = if (cachedUseRoot) readFirstLineRoot(cached) else readFirstLineDirect(cached)
                    val parsed = parseRawSysfsLong(line)
                    if (parsed != null) return@withContext parsed
                    cachedSysfsPath = null
                    probedSysfs = false
                }

                if (!probedSysfs) {
                    probedSysfs = true
                    for (p in BATTERY_CURRENT_SYSFS_PATHS) {
                        val direct = parseRawSysfsLong(readFirstLineDirect(p))
                        if (direct != null) {
                            cachedSysfsPath = p
                            cachedUseRoot = false
                            return@withContext direct
                        }
                    }
                    for (p in BATTERY_CURRENT_SYSFS_PATHS) {
                        val viaRoot = parseRawSysfsLong(readFirstLineRoot(p))
                        if (viaRoot != null) {
                            cachedSysfsPath = p
                            cachedUseRoot = true
                            return@withContext viaRoot
                        }
                    }
                }

                val prop = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
                    ?: Int.MIN_VALUE
                if (prop != Int.MIN_VALUE) prop.toLong() else null
            }

            var currentMa = stats.liveCurrentMa
            var samples = stats.liveSamples
            if (rawValue != null) {
                val mag = abs(rawValue)
                if (mag >= 10_000L) inMicroAmps = true
                val ma = (if (inMicroAmps) mag / 1000L else mag).toInt()
                currentMa = ma
                samples = (samples + ma).takeLast(MAX_SPARKLINE_SAMPLES)
            }

            stats = LiveBypassBatteryStats(
                isChargerConnected = chargerConnected,
                batteryVoltageMv = voltageMvOut,
                liveCurrentMa = currentMa,
                liveSamples = samples,
                liveBatteryStatus = statusLabel
            )
            delay(1000L)
        }
    }

    return stats
}

private const val MAX_BYPASS_LOG_LINES = 1500
private const val MAX_SPARKLINE_SAMPLES = 48
private const val BYPASS_BINARY_PATH = "/data/adb/modules/AZenith/system/bin/sys.azenith-service"

// Exact same sysfs lookup order as archdaemon/src/bypass.rs (BATTERY_CURRENT_PATHS).
private val BATTERY_CURRENT_SYSFS_PATHS = listOf(
    "/sys/class/power_supply/battery/current_now",
    "/sys/class/power_supply/battery/current_avg",
    "/sys/class/power_supply/battery/BatteryAverageCurrent"
)

private fun readFirstLineDirect(path: String): String? = try {
    File(path).bufferedReader().use { it.readLine()?.trim() }?.takeIf { it.isNotEmpty() }
} catch (_: Exception) {
    null
}

private fun readFirstLineRoot(path: String): String? = try {
    AZenithIpcClient.readSysfsFile(path)?.lineSequence()?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        ?: SuFileInputStream.open(path).bufferedReader().use { it.readLine()?.trim() }?.takeIf { it.isNotEmpty() }
} catch (_: Exception) {
    null
}

private fun parseRawSysfsLong(raw: String?): Long? {
    val s = raw?.trim() ?: return null
    val unsigned = s.trimStart('+', '-')
    if (unsigned.isEmpty() || !unsigned[0].isDigit()) return null
    return s.toLongOrNull()
}

private val ANSI_REGEX = "\u001B\\[[;\\d]*m".toRegex()
private val BASELINE_REGEX = "Baseline(?: battery current| before this node):\\s*(-?\\d+)\\s*mA".toRegex()
private val TESTING_INDEXED_REGEX = "Testing Node \\((\\d+)/(\\d+)\\):\\s*(\\S+)".toRegex()
private val TESTING_SINGLE_REGEX = "Testing Node:\\s*(\\S+)".toRegex()
private val SAMPLE_TIMER_REGEX = "Checking current \\((\\d+)/(\\d+)s\\):".toRegex()
private val NODE_STOPS_CHARGING_REGEX = "\\[SUCCESS]\\s+(\\S+)\\s+stops charging:".toRegex()
private val FOUND_WORKING_REGEX = "Found working node:\\s*(\\S+)".toRegex()
private val BEST_QUALITY_REGEX = "Best of \\d+ working node\\(s\\):\\s*steady\\s*(\\d+)%,\\s*restore\\s*(\\d+)%".toRegex()
private val SINGLE_COMPAT_REGEX =
    "Node is compatible:\\s*(\\S+).*?steady\\s*(\\d+)%,\\s*restore\\s*(\\d+)%".toRegex()
private val FAILED_NODE_REGEX = "\\[FAILED]\\s+([^:]+):\\s*(.+)".toRegex()
private val ABORTED_REGEX = "\\[!\\]\\s+ABORTED\\s*(.*)".toRegex()
private val WARNING_REGEX = "\\[!\\]\\s+WARNING:\\s*(.+)".toRegex()

private fun stripAnsi(line: String): String = line.replace(ANSI_REGEX, "")

private fun escapeShellSingleQuotes(value: String): String =
    "'" + value.replace("'", "'\\''") + "'"

private fun batteryStatusLabel(status: Int): String? = when (status) {
    BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
    BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
    BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
    BatteryManager.BATTERY_STATUS_FULL -> "Full"
    else -> null
}

internal fun reduceTelemetry(state: BypassTelemetryState, rawLine: String): BypassTelemetryState {
    val line = stripAnsi(rawLine).trim()
    if (line.isEmpty()) return state

    BASELINE_REGEX.find(line)?.let { match ->
        val ma = match.groupValues[1].toIntOrNull()
        if (ma != null) {
            return state.copy(baselineMa = ma)
        }
    }

    TESTING_INDEXED_REGEX.find(line)?.let { match ->
        val idx = match.groupValues[1].toIntOrNull() ?: state.currentNodeIndex
        val total = match.groupValues[2].toIntOrNull() ?: state.totalNodes
        val name = match.groupValues[3]
        return state.copy(
            phase = TelemetryPhase.Testing,
            currentNodeName = name,
            currentNodeIndex = idx,
            totalNodes = total,
            elapsedSec = 0,
            totalSec = 0,
            statusNote = null
        )
    }

    TESTING_SINGLE_REGEX.find(line)?.let { match ->
        val name = match.groupValues[1]
        return state.copy(
            phase = TelemetryPhase.Testing,
            currentNodeName = name,
            currentNodeIndex = 1,
            totalNodes = 1,
            elapsedSec = 0,
            totalSec = 0,
            statusNote = null
        )
    }

    SAMPLE_TIMER_REGEX.find(line)?.let { match ->
        val elapsed = match.groupValues[1].toIntOrNull() ?: state.elapsedSec
        val total = match.groupValues[2].toIntOrNull() ?: state.totalSec
        return state.copy(
            phase = TelemetryPhase.Testing,
            elapsedSec = elapsed,
            totalSec = total
        )
    }

    if (NODE_STOPS_CHARGING_REGEX.containsMatchIn(line)) {
        return state.copy(passedCount = state.passedCount + 1)
    }

    SINGLE_COMPAT_REGEX.find(line)?.let { match ->
        return state.copy(
            phase = TelemetryPhase.Compatible,
            bestNodeName = match.groupValues[1],
            steadyPct = match.groupValues[2].toIntOrNull(),
            restorePct = match.groupValues[3].toIntOrNull(),
            passedCount = max(1, state.passedCount),
            statusNote = null
        )
    }

    FOUND_WORKING_REGEX.find(line)?.let { match ->
        return state.copy(
            phase = TelemetryPhase.Compatible,
            bestNodeName = match.groupValues[1],
            statusNote = null
        )
    }

    BEST_QUALITY_REGEX.find(line)?.let { match ->
        return state.copy(
            steadyPct = match.groupValues[1].toIntOrNull(),
            restorePct = match.groupValues[2].toIntOrNull()
        )
    }

    FAILED_NODE_REGEX.find(line)?.let { match ->
        val reason = match.groupValues[2].trim()
        return state.copy(
            failedCount = state.failedCount + 1,
            statusNote = reason
        )
    }

    if (line.contains("No compatible standby charge node found")) {
        return state.copy(phase = TelemetryPhase.NoCompatible)
    }

    ABORTED_REGEX.find(line)?.let { match ->
        return state.copy(
            phase = TelemetryPhase.Aborted,
            statusNote = match.groupValues[1].trim().ifEmpty { state.statusNote }
        )
    }

    WARNING_REGEX.find(line)?.let { match ->
        return state.copy(statusNote = match.groupValues[1].trim())
    }

    return state
}

@Composable
fun BypassChargeCheckScreen(navController: NavController) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val portraitListState = rememberLazyListState()
    val landscapeRightListState = rememberLazyListState()

    val confirmDialogHandle = rememberConfirmDialog()

    RegisterGamepadActions(
        enabled = true,
        onBack = {
            navController.safePopBackStack()
            true
        },
        scrollState = if (isLandscape) landscapeRightListState else portraitListState,
    )

    var activePath by remember { mutableStateOf("") }
    var availablePaths by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    // availablePaths is empty both while the node scan is still running and when
    // it genuinely finds nothing, and the two states show different content, so
    // the scan needs its own flag rather than inferring from an empty list.
    var isLoadingPaths by remember { mutableStateOf(true) }
    var isChargerConnected by remember { mutableStateOf(false) }
    var batteryVoltageMv by remember { mutableStateOf<Int?>(null) }
    var liveBatteryStatus by remember { mutableStateOf<String?>(null) }
    var liveCurrentMa by remember { mutableStateOf<Int?>(null) }
    var liveSamples by remember { mutableStateOf<List<Int>>(emptyList()) }
    // Node whose action sheet is open. Tapping a node never switches it directly:
    // the sheet offers switching or running a single node test first.
    var sheetNode by remember { mutableStateOf<Pair<String, String>?>(null) }

    val logs = remember { mutableStateListOf<ShellOutput>() }
    var telemetry by remember { mutableStateOf(BypassTelemetryState()) }
    var isRunning by remember { mutableStateOf(false) }
    var showRawLogSheet by remember { mutableStateOf(false) }
    var isScreenActive by remember { mutableStateOf(true) }
    DisposableEffect(Unit) {
        onDispose { isScreenActive = false }
    }

    fun refreshBypassData(onComplete: ((List<Pair<String, String>>) -> Unit)? = null) {
        scope.launch(Dispatchers.IO) {
            val loadedPath = ConfigUtils.load().standbyPath.ifEmpty { "UNSUPPORTED" }

            // A previous diagnosis can be killed while a charge node is ON: the
            // shell process dies and nobody restores the node. The daemon records
            // that intent on disk, so replay it here and the user does not have
            // to reboot just to charge again.
            val restoreOut = AZenithIpcClient.runBypassRestore()?.lines()
                ?: Shell.cmd("$BYPASS_BINARY_PATH -rp").exec().out
            val restored = restoreOut.any { it.contains("Restored a charge node") }

            val output = AZenithIpcClient.listBypassPaths()?.lines()
                ?: Shell.cmd("$BYPASS_BINARY_PATH -bpl").exec().out
            val parsedList = output
                .map { stripAnsi(it) }
                .filter { it.contains("FOUND") && !it.contains("NOT FOUND") }
                .map { line ->
                    val parts = line.split("|")
                    val name = parts.getOrNull(0)?.trim() ?: context.getString(R.string.status_unknown)
                    val path = parts.getOrNull(2)?.trim() ?: ""
                    Pair(name, path)
                }
            withContext(Dispatchers.Main) {
                if (!isScreenActive) return@withContext
                activePath = loadedPath
                if (restored) {
                    val notice = context.getString(R.string.bypass_telemetry_restored_banner)
                    logs.add(ShellOutput("[INFO] $notice"))
                    telemetry = telemetry.copy(restoredPendingNode = true)
                }
                availablePaths = parsedList
                isLoadingPaths = false
                onComplete?.invoke(parsedList)
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshBypassData()
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
                val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
                isChargerConnected = plugged != 0 ||
                    status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
                if (voltageMv > 0) {
                    batteryVoltageMv = voltageMv
                }
                batteryStatusLabel(status)?.let { liveBatteryStatus = it }
            }
        }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        onDispose {
            context.unregisterReceiver(receiver)
        }
    }

    // Keep Current, Voltage, status, and the sparkline ticking live continuously
    // (including during init and baseline settling), using the same sysfs
    // current_now sources and uA/mA unit heuristic as archdaemon/src/bypass.rs.
    LaunchedEffect(context) {
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        var inMicroAmps = false
        var cachedSysfsPath: String? = null
        var cachedUseRoot = false
        var probedSysfs = false

        while (isActive) {
            val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (sticky != null) {
                val status = sticky.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val plugged = sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                val voltageMv = sticky.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
                isChargerConnected = plugged != 0 ||
                    status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
                if (voltageMv > 0) {
                    batteryVoltageMv = voltageMv
                }
                batteryStatusLabel(status)?.let { liveBatteryStatus = it }
            }

            val rawValue: Long? = withContext(Dispatchers.IO) {
                // 1. Read from the cached sysfs path if already resolved.
                val cached = cachedSysfsPath
                if (cached != null) {
                    val line = if (cachedUseRoot) readFirstLineRoot(cached) else readFirstLineDirect(cached)
                    val parsed = parseRawSysfsLong(line)
                    if (parsed != null) return@withContext parsed
                    // Path became unreadable; re-probe on next pass.
                    cachedSysfsPath = null
                    probedSysfs = false
                }

                // 2. Probe BATTERY_CURRENT_SYSFS_PATHS in the exact archdaemon order.
                if (!probedSysfs) {
                    probedSysfs = true
                    for (p in BATTERY_CURRENT_SYSFS_PATHS) {
                        val direct = parseRawSysfsLong(readFirstLineDirect(p))
                        if (direct != null) {
                            cachedSysfsPath = p
                            cachedUseRoot = false
                            return@withContext direct
                        }
                    }
                    for (p in BATTERY_CURRENT_SYSFS_PATHS) {
                        val viaRoot = parseRawSysfsLong(readFirstLineRoot(p))
                        if (viaRoot != null) {
                            cachedSysfsPath = p
                            cachedUseRoot = true
                            return@withContext viaRoot
                        }
                    }
                }

                // 3. Fallback to Android BatteryManager if sysfs is inaccessible.
                val prop = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
                    ?: Int.MIN_VALUE
                if (prop != Int.MIN_VALUE) prop.toLong() else null
            }

            if (rawValue != null) {
                val mag = abs(rawValue)
                if (mag >= 10_000L) inMicroAmps = true
                val ma = (if (inMicroAmps) mag / 1000L else mag).toInt()
                liveCurrentMa = ma
                liveSamples = (liveSamples + ma).takeLast(MAX_SPARKLINE_SAMPLES)
            }
            delay(1000L)
        }
    }

    fun applyBypassNode(nodeName: String) {
        ConfigUtils.set("standby_path", nodeName)
        activePath = nodeName
    }

    fun confirmSwitchNode(nodeName: String) {
        scope.launch {
            val result = confirmDialogHandle.awaitConfirm(
                title = context.getString(R.string.dialog_switch_node_title),
                content = context.getString(R.string.dialog_switch_node_content, nodeName),
                confirm = context.getString(R.string.dialog_apply_path),
                dismiss = context.getString(R.string.dialog_dismiss)
            )
            if (result == ConfirmResult.Confirmed) {
                applyBypassNode(nodeName)
            }
        }
    }

    fun runBypassCommand(
        command: String,
        successRegex: Regex,
        initialNodeName: String? = null,
        totalNodes: Int = 0,
        ipcFlag: String? = null,
        ipcNode: String = ""
    ) {
        if (isRunning || !isChargerConnected) return

        // Keep previous raw logs bounded while resetting the live telemetry card
        // cleanly for the new run.
        val excess = logs.size - MAX_BYPASS_LOG_LINES
        if (excess > 0) {
            repeat(excess) { logs.removeAt(0) }
        }
        if (logs.isNotEmpty()) {
            logs.add(ShellOutput(""))
        }
        val firstNewLog = logs.size

        isRunning = true
        telemetry = BypassTelemetryState(
            phase = TelemetryPhase.Initializing,
            currentNodeName = initialNodeName,
            currentNodeIndex = if (initialNodeName != null) 1 else 0,
            totalNodes = totalNodes
        )

        fun finishRun() {
            if (!isScreenActive) return
            isRunning = false

            // Only inspect this run's lines so an older success never re-applies.
            val cleanLogs = logs.drop(firstNewLog).map { stripAnsi(it.text) }
            val matchedNode = cleanLogs.firstNotNullOfOrNull { successRegex.find(it)?.groupValues?.get(1) }

            telemetry = when {
                matchedNode != null -> telemetry.copy(
                    phase = TelemetryPhase.Compatible,
                    bestNodeName = matchedNode
                )
                telemetry.phase == TelemetryPhase.Aborted -> telemetry
                telemetry.phase == TelemetryPhase.Initializing || telemetry.phase == TelemetryPhase.Testing -> {
                    val endPhase = if (telemetry.failedCount == 0 && telemetry.statusNote != null) {
                        TelemetryPhase.Aborted
                    } else {
                        TelemetryPhase.NoCompatible
                    }
                    telemetry.copy(phase = endPhase)
                }
                else -> telemetry
            }

            refreshBypassData()

            if (matchedNode != null) {
                scope.launch {
                    val dialogResult = confirmDialogHandle.awaitConfirm(
                        title = context.getString(R.string.dialog_diagnosis_complete_title),
                        content = context.getString(R.string.dialog_diagnosis_complete_content, matchedNode),
                        confirm = context.getString(R.string.dialog_apply),
                        dismiss = context.getString(R.string.dialog_dismiss)
                    )
                    if (dialogResult == ConfirmResult.Confirmed) {
                        applyBypassNode(matchedNode)
                    }
                }
            }
        }

        if (ipcFlag != null) {
            val started = AZenithIpcClient.runBypassCheck(
                flagArg = ipcFlag,
                nodeArg = ipcNode,
                onLine = { line ->
                    if (!isScreenActive) return@runBypassCheck
                    scope.launch(Dispatchers.Main.immediate) {
                        if (isScreenActive) {
                            logs.add(ShellOutput(line))
                            telemetry = reduceTelemetry(telemetry, line)
                        }
                    }
                },
                onDone = {
                    scope.launch(Dispatchers.Main.immediate) {
                        finishRun()
                    }
                }
            )
            if (started) return
        }

        val callbackList = object : CallbackList<String>() {
            override fun onAddElement(line: String) {
                if (!isScreenActive) return
                scope.launch(Dispatchers.Main.immediate) {
                    if (isScreenActive) {
                        logs.add(ShellOutput(line))
                        telemetry = reduceTelemetry(telemetry, line)
                    }
                }
            }
        }

        Shell.cmd("$command 2>&1").to(callbackList).submit {
            finishRun()
        }
    }

    fun runSingleNodeTest(nodeName: String) {
        val safeArg = escapeShellSingleQuotes(nodeName)
        runBypassCommand(
            command = "$BYPASS_BINARY_PATH -tb $safeArg",
            successRegex = SINGLE_COMPAT_REGEX,
            initialNodeName = nodeName,
            totalNodes = 1,
            ipcFlag = "-tb",
            ipcNode = nodeName
        )
    }

    fun runCompatibilityCheck() {
        runBypassCommand(
            command = "$BYPASS_BINARY_PATH -cbc",
            successRegex = FOUND_WORKING_REGEX,
            totalNodes = availablePaths.size,
            ipcFlag = "-cbc"
        )
    }

    ConfirmDialogHost(handle = confirmDialogHandle)

    RootAppDialog {
        val node = sheetNode
        AZenithSheet(
            show = node != null,
            onDismiss = { sheetNode = null },
            title = node?.first ?: "",
            subtitle = node?.second,
            style = SheetRowStyle.Action,
            items = listOf(
                SheetItem(
                    label = stringResource(R.string.str_switch_node),
                    summary = stringResource(R.string.str_switch_node_desc),
                    icon = Icons.Rounded.SwapHoriz,
                ),
                SheetItem(
                    label = stringResource(R.string.str_test_this_node),
                    summary = if (isChargerConnected) stringResource(R.string.str_test_this_node_desc)
                    else stringResource(R.string.str_plug_in_charger),
                    icon = Icons.Rounded.PlayArrow,
                    enabled = isChargerConnected && !isRunning,
                ),
            ),
            onItemClick = { index ->
                val target = sheetNode
                if (target != null) {
                    if (index == 0) confirmSwitchNode(target.first) else runSingleNodeTest(target.first)
                }
            },
        )
    }

    RootAppDialog {
        AZenithSheetContent(
            show = showRawLogSheet,
            onDismiss = { showRawLogSheet = false },
            title = stringResource(R.string.bypass_telemetry_raw_log_title),
            content = {
                RawBypassLogSheetBody(logs = logs)
            }
        )
    }

    // Confirmation shared by the portrait button and the landscape one.
    val startCompatibilityCheck: () -> Unit = {
        scope.launch {
            val result = confirmDialogHandle.awaitConfirm(
                title = context.getString(R.string.dialog_start_hw_test_title),
                content = context.getString(R.string.dialog_start_hw_test_content),
                confirm = context.getString(R.string.dialog_begin_check),
                dismiss = context.getString(R.string.dialog_cancel)
            )
            if (result == ConfirmResult.Confirmed) {
                runCompatibilityCheck()
            }
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            BypassChgCheckTopAppBar(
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
                Box(
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight()
                        .padding(top = topPad, bottom = bottomPad)
                        .hazePageSource()
                ) {
                    BypassTelemetryCard(
                        telemetry = telemetry,
                        batteryVoltageMv = batteryVoltageMv,
                        liveCurrentMa = liveCurrentMa,
                        liveSamples = liveSamples,
                        liveBatteryStatus = liveBatteryStatus,
                        isRunning = isRunning,
                        isChargerConnected = isChargerConnected,
                        hasRawLogs = logs.isNotEmpty(),
                        fillHeight = true,
                        onOpenRawLogs = { showRawLogSheet = true },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                LazyColumn(
                    state = landscapeRightListState,
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight()
                        .hazePageSource()
                        .gamepadScreenEntry(scopeKey = "subscreen:bypass_check"),
                    contentPadding = PaddingValues(
                        top = topPad,
                        bottom = bottomPad
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    bypassStatusItems(activePath = activePath)
                    bypassDiagnosticsItems(
                        showTelemetryCard = false,
                        telemetry = telemetry,
                        batteryVoltageMv = batteryVoltageMv,
                        liveCurrentMa = liveCurrentMa,
                        liveSamples = liveSamples,
                        liveBatteryStatus = liveBatteryStatus,
                        hasRawLogs = logs.isNotEmpty(),
                        onOpenRawLogs = { showRawLogSheet = true },
                        isChargerConnected = isChargerConnected,
                        isRunning = isRunning,
                        onStart = startCompatibilityCheck
                    )
                    bypassNodesItems(
                        activePath = activePath,
                        isLoadingPaths = isLoadingPaths,
                        availablePaths = availablePaths,
                        isRunning = isRunning,
                        onNodeClick = { sheetNode = it }
                    )
                }
            }
        } else {
            LazyColumn(
                state = portraitListState,
                modifier = Modifier
                    .fillMaxSize()
                    .hazePageSource()
                    .gamepadScreenEntry(scopeKey = "subscreen:bypass_check"),
                contentPadding = PaddingValues(
                    top = topPad,
                    start = 16.dp,
                    end = 16.dp,
                    bottom = bottomPad
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                bypassStatusItems(activePath = activePath)
                bypassDiagnosticsItems(
                    showTelemetryCard = true,
                    telemetry = telemetry,
                    batteryVoltageMv = batteryVoltageMv,
                    liveCurrentMa = liveCurrentMa,
                    liveSamples = liveSamples,
                    liveBatteryStatus = liveBatteryStatus,
                    hasRawLogs = logs.isNotEmpty(),
                    onOpenRawLogs = { showRawLogSheet = true },
                    isChargerConnected = isChargerConnected,
                    isRunning = isRunning,
                    onStart = startCompatibilityCheck
                )
                bypassNodesItems(
                    activePath = activePath,
                    isLoadingPaths = isLoadingPaths,
                    availablePaths = availablePaths,
                    isRunning = isRunning,
                    onNodeClick = { sheetNode = it }
                )
            }
        }
    }
}

/** The active node card at the top of the screen. */
private fun LazyListScope.bypassStatusItems(activePath: String) {
    item {
        BypassCheckTitle(text = stringResource(R.string.section_current_status))

        ExpressiveList(
            content = listOf {
                val isUnsupported = activePath == "UNSUPPORTED" || activePath.isEmpty()
                ExpressiveListItem(
                    headlineContent = {
                        AnimatedContent(targetState = activePath, label = "activePathAnim") { path ->
                            Text(
                                text = if (path == "UNSUPPORTED" || path.isEmpty()) stringResource(R.string.str_no_active_nodes) else path,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    },
                    supportingContent = {
                        Text(if (isUnsupported) stringResource(R.string.str_no_active_nodes_desc) else stringResource(R.string.str_active_bypass_node))
                    },
                    leadingContent = {
                        LeadingIcon(
                            icon = if (isUnsupported) Icons.Rounded.Block else Icons.Rounded.ElectricBolt,
                            containerColor = if (isUnsupported) MaterialTheme.colorScheme.error.copy(alpha = 0.12f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            contentColor = if (isUnsupported) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                    }
                )
            }
        )
    }
}

/** The diagnostics card, with the live telemetry card below it in portrait. */
private fun LazyListScope.bypassDiagnosticsItems(
    showTelemetryCard: Boolean,
    telemetry: BypassTelemetryState,
    batteryVoltageMv: Int?,
    liveCurrentMa: Int?,
    liveSamples: List<Int>,
    liveBatteryStatus: String?,
    hasRawLogs: Boolean,
    onOpenRawLogs: () -> Unit,
    isChargerConnected: Boolean,
    isRunning: Boolean,
    onStart: () -> Unit
) {
    item {
        Column {
            BypassCheckTitle(text = stringResource(R.string.section_diagnostics))

            Surface(
                shape = azShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AnimatedContent(
                                    targetState = isRunning,
                                    label = "scanIconAnim"
                                ) { running ->
                                    LeadingIcon(
                                        icon = if (running) Icons.Rounded.Memory else Icons.AutoMirrored.Rounded.ManageSearch,
                                        contentDescription = stringResource(R.string.cd_scan_icon)
                                    )
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(
                                    text = if (isRunning) stringResource(R.string.str_diagnostic_in_progress_title) else stringResource(R.string.str_scan_nodes),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            AnimatedContent(
                                targetState = Pair(isChargerConnected, isRunning),
                                label = "chargerStatusAnim"
                            ) { (connected, running) ->
                                Text(
                                    text = if (!connected) stringResource(R.string.str_plug_in_charger)
                                    else if (running) stringResource(R.string.str_checking_current)
                                    else stringResource(R.string.str_safely_test),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (!connected) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = isRunning,
                            enter = fadeIn() + scaleIn(),
                            exit = fadeOut() + scaleOut()
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 3.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    val canStart = isChargerConnected && !isRunning
                    Button(
                        onClick = onStart,
                        enabled = canStart,
                        // A plain Button never publishes activation, so Cross could
                        // not launch the test even while the ring sat on it.
                        modifier = Modifier
                            .fillMaxWidth()
                            .gamepadFocusOutline(
                                shape = azShape(16.dp),
                                focusKey = "bypass_check.launch_test",
                                onActivate = { if (canStart) onStart() }
                            ),
                        shape = azShape(16.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.str_launch_compatibility_check))
                    }
                }
            }

            if (showTelemetryCard) {
                Spacer(modifier = Modifier.height(16.dp))
                BypassTelemetryCard(
                    telemetry = telemetry,
                    batteryVoltageMv = batteryVoltageMv,
                    liveCurrentMa = liveCurrentMa,
                    liveSamples = liveSamples,
                    liveBatteryStatus = liveBatteryStatus,
                    isRunning = isRunning,
                    isChargerConnected = isChargerConnected,
                    hasRawLogs = hasRawLogs,
                    fillHeight = false,
                    onOpenRawLogs = onOpenRawLogs,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** The list of detected charge nodes. */
private fun LazyListScope.bypassNodesItems(
    activePath: String,
    isLoadingPaths: Boolean,
    availablePaths: List<Pair<String, String>>,
    isRunning: Boolean,
    onNodeClick: (Pair<String, String>) -> Unit
) {
    item {
        BypassCheckTitle(text = stringResource(R.string.str_available_nodes, availablePaths.size))

        if (isLoadingPaths) {
            SkeletonSettingsList(rowCount = 2)
        } else if (availablePaths.isEmpty()) {
            ExpressiveList(
                content = listOf {
                    ExpressiveListItem(
                        headlineContent = { Text(stringResource(R.string.str_no_compatible_nodes)) },
                        supportingContent = { Text(stringResource(R.string.str_run_diagnostics_above_or_check)) },
                        leadingContent = { LeadingIcon(icon = Icons.Rounded.SearchOff) }
                    )
                }
            )
        } else {
            ExpressiveList(
                content = availablePaths.map { pathNode ->
                    {
                        val colorScheme = MaterialTheme.colorScheme
                        val isSelected = activePath == pathNode.first

                        val textScale by animateFloatAsState(
                            targetValue = if (isSelected) 1.08f else 1.0f,
                            animationSpec = tween(durationMillis = 200, easing = LinearOutSlowInEasing),
                            label = "textScaleAnim"
                        )

                        ExpressiveListItemHighlight(
                            containerColor = if (isSelected) colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent,
                            onClick = {
                                // Tapping opens the action sheet; switching is
                                // only ever done from an explicit choice there.
                                if (!isRunning) {
                                    onNodeClick(pathNode)
                                }
                            },
                            headlineContent = {
                                Text(
                                    text = pathNode.first,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) colorScheme.primary else colorScheme.onSurface,
                                    modifier = Modifier.graphicsLayer {
                                        scaleX = textScale
                                        scaleY = textScale
                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                    }
                                )
                            },
                            supportingContent = { Text(pathNode.second) },
                            leadingContent = {
                                LeadingIcon(
                                    icon = Icons.Rounded.FolderOpen,
                                    containerColor = if (isSelected) colorScheme.primary.copy(alpha = 0.15f) else colorScheme.surfaceVariant,
                                    contentColor = if (isSelected) colorScheme.primary else colorScheme.onSurfaceVariant
                                )
                            },
                            trailingContent = {
                                AnimatedVisibility(
                                    visible = isSelected,
                                    enter = scaleIn(tween(durationMillis = 200, easing = LinearOutSlowInEasing)) + fadeIn(tween(200)),
                                    exit = scaleOut(tween(durationMillis = 150)) + fadeOut(tween(150))
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = colorScheme.primary
                                    )
                                }
                            }
                        )
                    }
                }
            )
        }
    }
}

/**
 * Live M3 Expressive telemetry card replacing the raw black terminal console.
 * Renders real-time phase/progress, live battery/baseline/input current, a mini
 * current sparkline, and an optional trigger to open the raw diagnostic log sheet.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BypassTelemetryCard(
    telemetry: BypassTelemetryState,
    batteryVoltageMv: Int?,
    liveCurrentMa: Int?,
    liveSamples: List<Int>,
    liveBatteryStatus: String?,
    isRunning: Boolean,
    isChargerConnected: Boolean,
    hasRawLogs: Boolean,
    fillHeight: Boolean,
    onOpenRawLogs: () -> Unit,
    modifier: Modifier = Modifier,
    cardShape: androidx.compose.ui.graphics.Shape = azShape(26.dp),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow
) {
    val colorScheme = MaterialTheme.colorScheme

    val accentColor = when (telemetry.phase) {
        TelemetryPhase.Compatible -> colorScheme.primary
        TelemetryPhase.NoCompatible -> colorScheme.error
        TelemetryPhase.Aborted -> colorScheme.tertiary
        TelemetryPhase.Testing, TelemetryPhase.Initializing -> colorScheme.primary
        TelemetryPhase.Idle -> if (isChargerConnected) colorScheme.primary else colorScheme.onSurfaceVariant
    }

    val phaseIcon = when (telemetry.phase) {
        TelemetryPhase.Compatible -> Icons.Rounded.CheckCircle
        TelemetryPhase.NoCompatible -> Icons.Rounded.ErrorOutline
        TelemetryPhase.Aborted -> Icons.Rounded.WarningAmber
        TelemetryPhase.Testing, TelemetryPhase.Initializing -> Icons.Rounded.Bolt
        TelemetryPhase.Idle -> Icons.Rounded.Bolt
    }

    val phaseLabel = when (telemetry.phase) {
        TelemetryPhase.Idle -> stringResource(R.string.bypass_telemetry_title)
        TelemetryPhase.Initializing -> stringResource(R.string.bypass_telemetry_initializing)
        TelemetryPhase.Testing -> if (telemetry.totalNodes > 1 && telemetry.currentNodeIndex > 0) {
            stringResource(R.string.bypass_telemetry_testing_node, telemetry.currentNodeIndex, telemetry.totalNodes)
        } else {
            stringResource(R.string.bypass_telemetry_testing_single)
        }
        TelemetryPhase.Compatible -> stringResource(R.string.bypass_telemetry_compatible)
        TelemetryPhase.NoCompatible -> stringResource(R.string.bypass_telemetry_no_compatible)
        TelemetryPhase.Aborted -> stringResource(R.string.bypass_telemetry_aborted)
    }

    val displayCurrentMa = liveCurrentMa
    val displaySamples = liveSamples
    val displayBatteryStatus = liveBatteryStatus
    val isDischargingNow = !isRunning && !isChargerConnected
    val currentLow = isChargerConnected && displayCurrentMa != null && abs(displayCurrentMa) < 150
    val curveColor = when {
        isDischargingNow -> colorScheme.error
        telemetry.phase == TelemetryPhase.NoCompatible -> colorScheme.error
        telemetry.phase == TelemetryPhase.Compatible -> colorScheme.primary
        currentLow -> colorScheme.primary
        else -> colorScheme.tertiary
    }

    Surface(
        shape = cardShape,
        color = containerColor,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .then(if (fillHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header row: status badge + optional raw log trigger
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    LeadingIcon(
                        icon = phaseIcon,
                        containerColor = accentColor.copy(alpha = 0.12f),
                        contentColor = accentColor
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = phaseLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subtitleNode = telemetry.bestNodeName ?: telemetry.currentNodeName
                        if (subtitleNode != null) {
                            Text(
                                text = subtitleNode,
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                color = accentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else if (telemetry.phase == TelemetryPhase.Idle) {
                            Text(
                                text = if (isChargerConnected) {
                                    stringResource(R.string.bypass_telemetry_idle_ready)
                                } else {
                                    stringResource(R.string.bypass_telemetry_idle_unplugged)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isChargerConnected) colorScheme.onSurfaceVariant else colorScheme.error,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (hasRawLogs) {
                    val rawLogShape = azShape(12.dp)
                    FilledTonalIconButton(
                        onClick = onOpenRawLogs,
                        shape = rawLogShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = colorScheme.surfaceContainerHigh,
                            contentColor = colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier
                            .size(36.dp)
                            .gamepadFocusOutline(
                                shape = rawLogShape,
                                focusKey = "bypass_check.raw_log",
                                onActivate = onOpenRawLogs
                            )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = stringResource(R.string.bypass_telemetry_view_raw_log),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Progress bar while running
            if (isRunning) {
                val hasTimer = telemetry.totalSec > 0 && telemetry.elapsedSec > 0
                if (hasTimer) {
                    val progressTarget = (telemetry.elapsedSec.toFloat() / telemetry.totalSec.toFloat()).coerceIn(0f, 1f)
                    val animatedProgress by animateFloatAsState(
                        targetValue = progressTarget,
                        animationSpec = tween(durationMillis = 350, easing = LinearOutSlowInEasing),
                        label = "telemetryProgressAnim"
                    )
                    LinearWavyProgressIndicator(
                        progress = { animatedProgress },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearWavyProgressIndicator(
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Live current, voltage, and baseline readout metrics
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val formattedCurrent = when {
                    displayCurrentMa == null -> "N/A"
                    isDischargingNow && displayCurrentMa > 0 -> "-$displayCurrentMa mA"
                    else -> "$displayCurrentMa mA"
                }
                val currentValueColor = when {
                    currentLow -> colorScheme.primary
                    isDischargingNow -> colorScheme.error
                    else -> colorScheme.onSurface
                }
                TelemetryMetricTile(
                    label = stringResource(R.string.bypass_telemetry_battery_ma),
                    value = formattedCurrent,
                    valueColor = currentValueColor,
                    modifier = Modifier.weight(1f)
                )
                TelemetryMetricTile(
                    label = stringResource(R.string.bypass_telemetry_voltage),
                    value = batteryVoltageMv?.let { String.format(Locale.US, "%.2f V", it / 1000f) } ?: "N/A",
                    valueColor = colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                TelemetryMetricTile(
                    label = stringResource(R.string.bypass_telemetry_baseline_ma),
                    value = telemetry.baselineMa?.let { "$it mA" } ?: "N/A",
                    valueColor = colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            }

            // Mini current sparkline
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (fillHeight) Modifier.weight(1f, fill = true).heightIn(min = 96.dp) else Modifier.height(104.dp))
                    .clip(azShape(16.dp))
                    .background(colorScheme.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                if (displaySamples.isEmpty()) {
                    Text(
                        text = when {
                            isRunning && telemetry.phase == TelemetryPhase.Testing ->
                                stringResource(R.string.bypass_telemetry_settling)
                            isRunning ->
                                stringResource(R.string.bypass_telemetry_chart_waiting)
                            telemetry.phase == TelemetryPhase.Idle && isChargerConnected ->
                                stringResource(R.string.bypass_telemetry_idle_ready)
                            telemetry.phase == TelemetryPhase.Idle ->
                                stringResource(R.string.bypass_telemetry_idle_unplugged)
                            else ->
                                stringResource(R.string.bypass_telemetry_chart_waiting)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                } else {
                    CurrentSparkline(
                        samples = displaySamples,
                        baselineMa = telemetry.baselineMa,
                        lineColor = curveColor,
                        baselineColor = colorScheme.outlineVariant,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Subtle live sample timer overlay in top-right corner of the chart
                if (isRunning && telemetry.totalSec > 0) {
                    Text(
                        text = "${telemetry.elapsedSec}/${telemetry.totalSec}s",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.TopEnd)
                    )
                }
            }

            // Footer pills: battery status, steady/restore quality, pass/fail count
            val hasFooterChips = displayBatteryStatus != null ||
                telemetry.steadyPct != null ||
                telemetry.restorePct != null ||
                (telemetry.passedCount + telemetry.failedCount) > 0

            if (hasFooterChips) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    displayBatteryStatus?.let { status ->
                        TelemetryPill(
                            text = status,
                            containerColor = colorScheme.surfaceContainerHigh,
                            contentColor = colorScheme.onSurface
                        )
                    }
                    telemetry.steadyPct?.let { steady ->
                        TelemetryPill(
                            text = stringResource(R.string.bypass_telemetry_steady, steady),
                            containerColor = colorScheme.primaryContainer,
                            contentColor = colorScheme.onPrimaryContainer
                        )
                    }
                    telemetry.restorePct?.let { restore ->
                        TelemetryPill(
                            text = stringResource(R.string.bypass_telemetry_restore, restore),
                            containerColor = colorScheme.secondaryContainer,
                            contentColor = colorScheme.onSecondaryContainer
                        )
                    }
                    if (telemetry.passedCount + telemetry.failedCount > 0) {
                        TelemetryPill(
                            text = stringResource(
                                R.string.bypass_telemetry_node_summary,
                                telemetry.passedCount,
                                telemetry.failedCount
                            ),
                            containerColor = colorScheme.surfaceContainerHigh,
                            contentColor = colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Failure / warning note or pending-restore notice
            val bannerText = telemetry.statusNote
                ?: if (telemetry.restoredPendingNode) {
                    stringResource(R.string.bypass_telemetry_restored_banner)
                } else {
                    null
                }

            if (bannerText != null) {
                val isErrorNote = telemetry.phase == TelemetryPhase.NoCompatible || telemetry.phase == TelemetryPhase.Aborted
                Surface(
                    shape = azShape(16.dp),
                    color = if (isErrorNote) colorScheme.errorContainer.copy(alpha = 0.65f) else colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isErrorNote) Icons.Rounded.WarningAmber else Icons.Rounded.Info,
                            contentDescription = null,
                            tint = if (isErrorNote) colorScheme.onErrorContainer else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = bannerText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isErrorNote) colorScheme.onErrorContainer else colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryMetricTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = azShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TelemetryPill(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = azShape(12.dp),
        color = containerColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun CurrentSparkline(
    samples: List<Int>,
    baselineMa: Int?,
    lineColor: Color,
    baselineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (samples.isEmpty()) return@Canvas

        val values = samples.map { abs(it).toFloat() }
        val baselineVal = baselineMa?.let { abs(it).toFloat() }
        val maxVal = max(
            100f,
            max(values.maxOrNull() ?: 100f, baselineVal ?: 0f) * 1.15f
        )

        val w = size.width
        val h = size.height
        val topPad = 6.dp.toPx()
        val bottomPad = 6.dp.toPx()
        val chartHeight = (h - topPad - bottomPad).coerceAtLeast(1f)

        fun yFor(v: Float): Float {
            val normalized = (v / maxVal).coerceIn(0f, 1f)
            return topPad + chartHeight * (1f - normalized)
        }

        // Baseline dashed reference line
        if (baselineVal != null && baselineVal > 0f) {
            val by = yFor(baselineVal)
            drawLine(
                color = baselineColor,
                start = Offset(0f, by),
                end = Offset(w, by),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
            )
        }

        // Zero-current floor line
        val zeroY = yFor(0f)
        drawLine(
            color = baselineColor.copy(alpha = 0.5f),
            start = Offset(0f, zeroY),
            end = Offset(w, zeroY),
            strokeWidth = 1.dp.toPx()
        )

        val stepX = if (values.size > 1) w / (values.size - 1).toFloat() else 0f
        val points = values.mapIndexed { index, v ->
            val x = if (values.size > 1) index * stepX else w * 0.5f
            Offset(x, yFor(v))
        }

        if (points.size >= 2) {
            val linePath = Path().apply {
                moveTo(points.first().x, points.first().y)
                for (i in 1 until points.size) {
                    val prev = points[i - 1]
                    val curr = points[i]
                    val midX = (prev.x + curr.x) / 2f
                    cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                }
            }

            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(points.last().x, zeroY)
                lineTo(points.first().x, zeroY)
                close()
            }

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        lineColor.copy(alpha = 0.28f),
                        lineColor.copy(alpha = 0.0f)
                    ),
                    startY = topPad,
                    endY = zeroY
                )
            )

            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(
                    width = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        // Highlight latest sample point
        val last = points.last()
        drawCircle(
            color = lineColor.copy(alpha = 0.25f),
            radius = 7.dp.toPx(),
            center = last
        )
        drawCircle(
            color = lineColor,
            radius = 3.5.dp.toPx(),
            center = last
        )
    }
}

@Composable
private fun RawBypassLogSheetBody(logs: List<ShellOutput>) {
    val listState = rememberLazyListState()
    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.lastIndex)
        }
    }

    if (logs.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.bypass_telemetry_raw_log_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    Surface(
        shape = azShape(20.dp),
        color = Color.Black,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .heightIn(min = 200.dp, max = 420.dp)
    ) {
        SelectionContainer(modifier = Modifier.gamepadNotFocusable()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                contentPadding = PaddingValues(12.dp)
            ) {
                items(logs) { line ->
                    Text(
                        text = line.annotated,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 16.sp
                        ),
                        color = Color.White,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
fun BypassCheckTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(
            start = 12.dp,
            end = 12.dp,
            bottom = 8.dp
        )
    )
}

@Composable
fun BypassChgCheckTopAppBar(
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
                    text = stringResource(R.string.CompatibilityCheck),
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
