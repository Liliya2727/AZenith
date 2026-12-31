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

package zx.azenith.ui.util

import android.content.Context
import com.topjohnwu.superuser.io.SuFile
import com.topjohnwu.superuser.io.SuFileInputStream
import org.json.JSONArray
import zx.azenith.ipc.AZenithIpcClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class TelemetryRating {
    EXCELLENT,
    GOOD,
    FAIR,
    BAD
}

data class TelemetrySessionSummary(
    val fileBase: String,
    val version: Int,
    val pkg: String,
    val appLabel: String,
    val profile: String,
    val startEpochSec: Long,
    val durationSec: Long,
    val stopReason: String,
    val incomplete: Boolean,
    val fpsAvg: Int?,
    val fpsMin: Int?,
    val fpsLow1: Double?,
    val fpsLow01: Double?,
    val fpsActiveAvg: Int?,
    val fpsActiveMin: Int?,
    val cpuTempMax: Double?,
    val batTempStart: Double?,
    val batTempEnd: Double?,
    val batTempDelta: Double?,
    val batTempMin: Double?,
    val batTempMax: Double?,
    val avgPowerMw: Int?,
    val jankCount: Int?,
    val rating: TelemetryRating
) {
    val primaryFpsAvg: Int?
        get() = fpsActiveAvg?.takeIf { it > 0 } ?: fpsAvg?.takeIf { it > 0 }

    val primaryFpsMin: Int?
        get() = fpsActiveMin?.takeIf { it > 0 } ?: fpsMin?.takeIf { it >= 0 }
}

data class TelemetryPackageGroup(
    val pkg: String,
    val appLabel: String,
    val sessions: List<TelemetrySessionSummary>
) {
    val totalDurationSec: Long get() = sessions.sumOf { it.durationSec }
    val maxDurationSec: Long get() = sessions.maxOfOrNull { it.durationSec } ?: 0L
}

data class TelemetryCsvSample(
    val t: Int,
    val fps: Float?,
    val refreshHz: Float?,
    val ftAvg: Float?,
    val ftMax: Float?,
    val cpuTemp: Float?,
    val batTemp: Float?,
    val gpuFreqKhz: Long?,
    val gpuLoad: Float?,
    val cpuFreqLKhz: Long?,
    val cpuFreqMKhz: Long?,
    val cpuFreqBKhz: Long?,
    val cpuLoad: Float?,
    val currentMa: Float?,
    val voltageMv: Float?,
    val batLevel: Int?
)

data class TelemetryCsvDetail(
    val samples: List<TelemetryCsvSample>,
    val avgRefreshHz: Int?,
    val avgFtMs: Double?,
    val maxFtMs: Double?,
    val avgCpuLoad: Int?,
    val avgGpuLoad: Int?,
    val avgGpuFreqMhz: Int?,
    val peakGpuFreqMhz: Int?,
    val avgCpuFreqLMhz: Int?,
    val avgCpuFreqMMhz: Int?,
    val avgCpuFreqBMhz: Int?,
    val avgCurrentMa: Int?,
    val avgVoltageMv: Int?,
    val batLevelStart: Int?,
    val batLevelEnd: Int?
)

object FpsTelemetryRepo {
    const val FRAMERATEDATA_DIR = "/data/adb/.config/AZenith/frameratedata"

    suspend fun loadAllSessions(context: Context): List<TelemetrySessionSummary> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val labelCache = HashMap<String, String>()

            fun resolveLabel(pkg: String): String = labelCache.getOrPut(pkg) {
                try {
                    val info = pm.getApplicationInfo(pkg, 0)
                    pm.getApplicationLabel(info).toString().takeIf { it.isNotBlank() } ?: pkg
                } catch (_: Exception) {
                    pkg
                }
            }

            val ipcListRaw = AZenithIpcClient.listFpsSessionsJson()
            if (ipcListRaw != null) {
                val arr = runCatching { JSONArray(ipcListRaw) }.getOrNull()
                if (arr != null) {
                    val out = ArrayList<TelemetrySessionSummary>(arr.length())
                    for (i in 0 until arr.length()) {
                        val fileBase = arr.optString(i)
                        if (!isSafeFileBase(fileBase)) continue
                        val raw = AZenithIpcClient.readFpsSessionFile(fileBase, false) ?: continue
                        runCatching { parseSummaryJson(raw, fileBase, ::resolveLabel) }
                            .getOrNull()
                            ?.let { out.add(it) }
                    }
                    return@withContext out
                }
            }

            val dir = SuFile(FRAMERATEDATA_DIR)
            if (!dir.exists() || !dir.isDirectory) return@withContext emptyList()

            val files = dir.listFiles() ?: return@withContext emptyList()

            files
                .asSequence()
                .filter { it.isFile && it.name.endsWith(".json") }
                .mapNotNull { file ->
                    try {
                        val raw = SuFileInputStream.open(file).bufferedReader().use { it.readText() }
                        val fileBase = file.name.removeSuffix(".json")
                        parseSummaryJson(raw, fileBase, ::resolveLabel)
                    } catch (_: Exception) {
                        null
                    }
                }
                .toList()
        }

    suspend fun loadSessionByBase(context: Context, fileBase: String): TelemetrySessionSummary? =
        withContext(Dispatchers.IO) {
            if (!isSafeFileBase(fileBase)) return@withContext null
            val pm = context.packageManager
            val raw = AZenithIpcClient.readFpsSessionFile(fileBase, false) ?: run {
                val file = SuFile("$FRAMERATEDATA_DIR/$fileBase.json")
                if (!file.exists() || !file.isFile) return@withContext null
                runCatching { SuFileInputStream.open(file).bufferedReader().use { it.readText() } }.getOrNull()
            } ?: return@withContext null
            try {
                parseSummaryJson(raw, fileBase) { pkg ->
                    try {
                        val info = pm.getApplicationInfo(pkg, 0)
                        pm.getApplicationLabel(info).toString().takeIf { it.isNotBlank() } ?: pkg
                    } catch (_: Exception) {
                        pkg
                    }
                }
            } catch (_: Exception) {
                null
            }
        }

    suspend fun loadSessionCsv(fileBase: String): TelemetryCsvDetail? =
        withContext(Dispatchers.IO) {
            if (!isSafeFileBase(fileBase)) return@withContext null
            val lines = AZenithIpcClient.readFpsSessionFile(fileBase, true)?.lines() ?: run {
                val file = SuFile("$FRAMERATEDATA_DIR/$fileBase.csv")
                if (!file.exists() || !file.isFile) return@withContext null
                runCatching { SuFileInputStream.open(file).bufferedReader().use { it.readLines() } }.getOrNull()
            } ?: return@withContext null
            try {
                parseCsvLines(lines)
            } catch (_: Exception) {
                null
            }
        }

    suspend fun deleteSession(fileBase: String): Boolean =
        withContext(Dispatchers.IO) {
            if (!isSafeFileBase(fileBase)) return@withContext false
            if (AZenithIpcClient.deleteFpsSession(fileBase)) return@withContext true
            val jsonDeleted = runCatching { SuFile("$FRAMERATEDATA_DIR/$fileBase.json").delete() }.getOrDefault(false)
            val csvFile = SuFile("$FRAMERATEDATA_DIR/$fileBase.csv")
            val csvDeleted = if (csvFile.exists()) runCatching { csvFile.delete() }.getOrDefault(false) else true
            jsonDeleted || csvDeleted
        }

    private fun isSafeFileBase(fileBase: String): Boolean {
        return fileBase.isNotBlank() &&
            !fileBase.contains('/') &&
            !fileBase.contains('\\') &&
            !fileBase.contains("..")
    }

    private fun parseSummaryJson(
        raw: String,
        fileBase: String,
        resolveLabel: (String) -> String
    ): TelemetrySessionSummary? {
        val obj = JSONObject(raw)
        val pkg = obj.optString("pkg", "").trim()
        if (pkg.isEmpty()) return null

        val version = obj.optInt("version", 1)
        val profile = obj.optString("profile", "").trim()
        val startEpochSec = obj.optLong("start", 0L).coerceAtLeast(0L)
        val durationSec = obj.optLong("duration", 0L).coerceAtLeast(0L)
        val stopReason = obj.optString("stop_reason", "").trim()
        val incomplete = obj.optBoolean("incomplete", false)

        val fpsObj = obj.optJSONObject("fps")
        val fpsAvg = fpsObj?.optValidInt("avg")
        val fpsMin = fpsObj?.optValidInt("min")
        val fpsLow1 = fpsObj?.optValidDouble("low1")
        val fpsLow01 = fpsObj?.optValidDouble("low01")

        val fpsActiveObj = obj.optJSONObject("fps_active")
        val fpsActiveAvg = fpsActiveObj?.optValidInt("avg")
        val fpsActiveMin = fpsActiveObj?.optValidInt("min")

        val tempObj = obj.optJSONObject("temp")
        val cpuTempMax = tempObj?.optValidDouble("cpu_max")
        val batTempStart = tempObj?.optValidDouble("bat_start")
        val batTempEnd = tempObj?.optValidDouble("bat_end")
        val batTempDelta = tempObj?.optSignedDouble("bat_delta")
        val batTempMin = tempObj?.optValidDouble("bat_min")
        val batTempMax = tempObj?.optValidDouble("bat_max")

        val powerObj = obj.optJSONObject("power")
        val avgPowerMw = powerObj?.optValidInt("avg_mw")?.takeIf { it > 0 }

        val jankCount = if (obj.has("jank") && !obj.isNull("jank")) {
            obj.optInt("jank", -1).takeIf { it >= 0 }
        } else {
            null
        }

        val rating = computeRating(
            fpsAvg = fpsActiveAvg?.takeIf { it > 0 } ?: fpsAvg,
            fpsMin = fpsActiveMin?.takeIf { it > 0 } ?: fpsMin,
            fpsLow1 = fpsLow1,
            jankCount = jankCount,
            durationSec = durationSec
        )

        return TelemetrySessionSummary(
            fileBase = fileBase,
            version = version,
            pkg = pkg,
            appLabel = resolveLabel(pkg),
            profile = profile,
            startEpochSec = startEpochSec,
            durationSec = durationSec,
            stopReason = stopReason,
            incomplete = incomplete,
            fpsAvg = fpsAvg,
            fpsMin = fpsMin,
            fpsLow1 = fpsLow1,
            fpsLow01 = fpsLow01,
            fpsActiveAvg = fpsActiveAvg,
            fpsActiveMin = fpsActiveMin,
            cpuTempMax = cpuTempMax,
            batTempStart = batTempStart,
            batTempEnd = batTempEnd,
            batTempDelta = batTempDelta,
            batTempMin = batTempMin,
            batTempMax = batTempMax,
            avgPowerMw = avgPowerMw,
            jankCount = jankCount,
            rating = rating
        )
    }

    private fun computeRating(
        fpsAvg: Int?,
        fpsMin: Int?,
        fpsLow1: Double?,
        jankCount: Int?,
        durationSec: Long
    ): TelemetryRating {
        val avg = fpsAvg?.takeIf { it > 0 }?.toDouble() ?: return TelemetryRating.FAIR

        val stabilityRatio = when {
            fpsLow1 != null && fpsLow1 > 0.0 -> (fpsLow1 / avg).coerceIn(0.0, 1.0)
            fpsMin != null && fpsMin >= 0 -> (fpsMin.toDouble() / avg).coerceIn(0.0, 1.0)
            else -> null
        }

        val minutes = (durationSec.coerceAtLeast(1L)) / 60.0
        val jankPerMin = jankCount?.let { it / minutes }

        var score = 0
        // Frame rate level (0..40)
        score += when {
            avg >= 55.0 -> 40
            avg >= 45.0 -> 32
            avg >= 30.0 -> 20
            avg >= 22.0 -> 10
            else -> 0
        }

        // Frame stability (0..40)
        score += if (stabilityRatio != null) {
            when {
                stabilityRatio >= 0.85 -> 40
                stabilityRatio >= 0.72 -> 30
                stabilityRatio >= 0.55 -> 18
                else -> 6
            }
        } else {
            24
        }

        // Jank smoothness (0..20)
        score += if (jankPerMin != null) {
            when {
                jankPerMin <= 2.0 -> 20
                jankPerMin <= 6.0 -> 14
                jankPerMin <= 15.0 -> 7
                else -> 0
            }
        } else {
            14
        }

        return when {
            score >= 82 -> TelemetryRating.EXCELLENT
            score >= 62 -> TelemetryRating.GOOD
            score >= 42 -> TelemetryRating.FAIR
            else -> TelemetryRating.BAD
        }
    }

    private fun parseCsvLines(lines: List<String>): TelemetryCsvDetail? {
        if (lines.size < 2) return null
        val header = lines.first().split(',').map { it.trim() }
        val idx = header.withIndex().associate { (i, name) -> name to i }

        fun List<String>.col(name: String): String? = idx[name]?.let { i -> getOrNull(i)?.trim() }

        fun String?.toPosFloat(): Float? {
            if (this.isNullOrEmpty()) return null
            val cleaned = removePrefix(">=").trim()
            val v = cleaned.toFloatOrNull() ?: return null
            return if (v < 0f || v.isNaN()) null else v
        }

        fun String?.toPosLong(): Long? {
            if (this.isNullOrEmpty()) return null
            val v = toLongOrNull() ?: return null
            return if (v <= 0L) null else v
        }

        fun String?.toCurrentMa(): Float? {
            if (this.isNullOrEmpty() || this == "-1") return null
            val v = toFloatOrNull() ?: return null
            return if (v.isNaN()) null else abs(v)
        }

        val samples = ArrayList<TelemetryCsvSample>(lines.size - 1)
        for (lineIndex in 1 until lines.size) {
            val line = lines[lineIndex].trim()
            if (line.isEmpty()) continue
            val cols = line.split(',')
            val t = cols.col("t")?.toIntOrNull() ?: (lineIndex - 1)
            samples.add(
                TelemetryCsvSample(
                    t = t,
                    fps = cols.col("fps").toPosFloat(),
                    refreshHz = cols.col("refresh_hz").toPosFloat()?.takeIf { it > 0f },
                    ftAvg = cols.col("ft_avg").toPosFloat()?.takeIf { it > 0f },
                    ftMax = cols.col("ft_max").toPosFloat()?.takeIf { it > 0f },
                    cpuTemp = cols.col("cpu_temp").toPosFloat()?.takeIf { it > 0f },
                    batTemp = cols.col("bat_temp").toPosFloat()?.takeIf { it > 0f },
                    gpuFreqKhz = cols.col("gpu_freq").toPosLong(),
                    gpuLoad = cols.col("gpu_load").toPosFloat(),
                    cpuFreqLKhz = cols.col("cpu_freq_l").toPosLong(),
                    cpuFreqMKhz = cols.col("cpu_freq_m").toPosLong(),
                    cpuFreqBKhz = cols.col("cpu_freq_b").toPosLong(),
                    cpuLoad = cols.col("cpu_load").toPosFloat(),
                    currentMa = cols.col("ma").toCurrentMa(),
                    voltageMv = cols.col("mv").toPosFloat()?.takeIf { it > 0f },
                    batLevel = cols.col("bat_lvl")?.toIntOrNull()?.takeIf { it in 1..100 }
                )
            )
        }

        if (samples.isEmpty()) return null

        val refreshVals = samples.mapNotNull { it.refreshHz }
        val ftAvgVals = samples.mapNotNull { it.ftAvg }
        val ftMaxVals = samples.mapNotNull { it.ftMax }
        val cpuLoadVals = samples.mapNotNull { it.cpuLoad }
        val gpuLoadVals = samples.mapNotNull { it.gpuLoad }
        val gpuFreqVals = samples.mapNotNull { it.gpuFreqKhz }
        val cpuLFreqs = samples.mapNotNull { it.cpuFreqLKhz }
        val cpuMFreqs = samples.mapNotNull { it.cpuFreqMKhz }
        val cpuBFreqs = samples.mapNotNull { it.cpuFreqBKhz }
        val maVals = samples.mapNotNull { it.currentMa }.filter { it > 0f }
        val mvVals = samples.mapNotNull { it.voltageMv }
        val batLevels = samples.mapNotNull { it.batLevel }

        return TelemetryCsvDetail(
            samples = samples,
            avgRefreshHz = refreshVals.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            avgFtMs = ftAvgVals.takeIf { it.isNotEmpty() }?.average(),
            maxFtMs = ftMaxVals.maxOrNull()?.toDouble(),
            avgCpuLoad = cpuLoadVals.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            avgGpuLoad = gpuLoadVals.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            avgGpuFreqMhz = gpuFreqVals.takeIf { it.isNotEmpty() }?.average()?.div(1000.0)?.roundToInt(),
            peakGpuFreqMhz = gpuFreqVals.maxOrNull()?.div(1000L)?.toInt(),
            avgCpuFreqLMhz = cpuLFreqs.takeIf { it.isNotEmpty() }?.average()?.div(1000.0)?.roundToInt(),
            avgCpuFreqMMhz = cpuMFreqs.takeIf { it.isNotEmpty() }?.average()?.div(1000.0)?.roundToInt(),
            avgCpuFreqBMhz = cpuBFreqs.takeIf { it.isNotEmpty() }?.average()?.div(1000.0)?.roundToInt(),
            avgCurrentMa = maVals.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            avgVoltageMv = mvVals.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            batLevelStart = batLevels.firstOrNull(),
            batLevelEnd = batLevels.lastOrNull()
        )
    }

    private fun JSONObject.optValidInt(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        val v = optInt(key, -1)
        return if (v < 0) null else v
    }

    private fun JSONObject.optValidDouble(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        val v = optDouble(key, Double.NaN)
        return if (v.isNaN() || v < 0.0) null else v
    }

    private fun JSONObject.optSignedDouble(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        val v = optDouble(key, Double.NaN)
        return if (v.isNaN()) null else v
    }

    fun formatDuration(seconds: Long): String {
        val safe = seconds.coerceAtLeast(0L)
        val hours = safe / 3600
        val mins = (safe % 3600) / 60
        val secs = safe % 60
        return when {
            hours > 0 -> String.format(Locale.US, "%dh %02dm %02ds", hours, mins, secs)
            mins > 0 -> String.format(Locale.US, "%dm %02ds", mins, secs)
            else -> String.format(Locale.US, "%ds", secs)
        }
    }

    fun formatTimestamp(epochSec: Long): String {
        if (epochSec <= 0L) return ""
        val sdf = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault())
        return sdf.format(Date(epochSec * 1000L))
    }

    fun formatProfileLabel(raw: String): String {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return ""
        return when (cleaned.lowercase(Locale.US)) {
            "1", "performance", "perf" -> "Performance"
            "2", "balanced", "balance" -> "Balanced"
            "3", "eco", "powersave", "power_save" -> "ECO Mode"
            "0", "initializing", "default" -> "Default"
            else -> cleaned.replace('_', ' ')
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        }
    }

    fun formatStopReason(raw: String): String {
        return when (raw.trim().lowercase(Locale.US)) {
            "manual" -> "Manual stop"
            "game_closed" -> "Game closed"
            "pkg_changed" -> "App switched"
            "daemon_stop" -> "Daemon stopped"
            "" -> ""
            else -> raw.replace('_', ' ')
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        }
    }
}
