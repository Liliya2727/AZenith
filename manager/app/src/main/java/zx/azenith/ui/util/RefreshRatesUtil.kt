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
 
package zx.azenith.ui.util

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display
import org.json.JSONArray
import zx.azenith.ipc.AZenithIpcClient
import java.io.File
import kotlin.math.roundToInt

private const val APP_API_RR_MODES = "/data/data/zx.azenith/API/rr_modes.json"

private fun parseRrModesJson(raw: String): List<Int> {
    if (raw.isBlank()) return emptyList()
    return try {
        val arr = JSONArray(raw.trim())
        val rates = mutableListOf<Int>()
        for (i in 0 until arr.length()) {
            val hz = arr.optJSONObject(i)?.optInt("hz", -1) ?: -1
            if (hz > 0) rates.add(hz)
        }
        rates.distinct().sorted()
    } catch (_: Exception) {
        emptyList()
    }
}

/**
 * Reads distinct sorted refresh rates from `azenith.sysdaemon` Binder IPC when
 * connected, falling back to `rr_modes.json` mirrored on disk.
 */
private fun getRrModesFromJson(context: Context): List<Int> {
    AZenithIpcClient.ensureConnected()
    if (AZenithIpcClient.sysDaemonConnected.value) {
        val fromIpc = parseRrModesJson(AZenithIpcClient.rrModesJson.value)
        if (fromIpc.isNotEmpty()) return fromIpc
    }
    return try {
        val candidates = listOf(
            File(context.dataDir, "API/rr_modes.json"),
            File(APP_API_RR_MODES)
        )
        val file = candidates.firstOrNull { it.isFile && it.canRead() } ?: return emptyList()
        parseRrModesJson(file.readText())
    } catch (_: Exception) {
        emptyList()
    }
}

private fun getActiveDisplayRefreshRate(context: Context): Int {
    return try {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val display = displayManager.getDisplay(Display.DEFAULT_DISPLAY) ?: return 0
        display.mode?.refreshRate?.roundToInt()?.takeIf { it > 0 }
            ?: display.refreshRate.roundToInt().takeIf { it > 0 }
            ?: 0
    } catch (_: Exception) {
        0
    }
}

/**
 * Primary source: `rr_modes.json` (mirrored from sysdaemon).
 * Fallback: Android DisplayManager `supportedModes` when the file is not yet present.
 */
fun getSystemRefreshRates(context: Context): List<Int> {
    val fromJson = getRrModesFromJson(context)
    if (fromJson.isNotEmpty()) return fromJson

    return try {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val display = displayManager.getDisplay(Display.DEFAULT_DISPLAY) ?: return emptyList()

        val supported = display.supportedModes
            .map { it.refreshRate.roundToInt() }
            .filter { it > 0 }
            .distinct()
            .sorted()
        if (supported.isNotEmpty()) return supported

        val active = getActiveDisplayRefreshRate(context)
        if (active > 0) listOf(active) else emptyList()
    } catch (_: Exception) {
        val active = getActiveDisplayRefreshRate(context)
        if (active > 0) listOf(active) else emptyList()
    }
}

fun isMultiRefreshRateSupported(context: Context): Boolean {
    return getSystemRefreshRates(context).size > 1
}

fun getSupportedRefreshRates(context: Context): List<String> {
    val systemRR = getSystemRefreshRates(context)

    val finalModes = mutableListOf("default")

    systemRR.forEach { mode ->
        finalModes.add(mode.toString())
    }

    if (finalModes.size == 1) {
        val active = getActiveDisplayRefreshRate(context)
        if (active > 0) {
            finalModes.add(active.toString())
        }
    }

    return finalModes
}

fun getSupportedRefreshRatesPicker(context: Context): List<String> {
    val systemRR = getSystemRefreshRates(context).sortedDescending()

    val finalModes = systemRR.map { it.toString() }.toMutableList()

    if (finalModes.isEmpty()) {
        val active = getActiveDisplayRefreshRate(context)
        if (active > 0) {
            finalModes.add(active.toString())
        }
    }

    return finalModes
}
