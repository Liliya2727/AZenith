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

package zx.azenith.ui.sidepanel

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.core.content.FileProvider
import com.topjohnwu.superuser.io.SuFile
import com.topjohnwu.superuser.io.SuFileInputStream
import zx.azenith.ipc.AZenithIpcClient
import org.json.JSONArray
import org.json.JSONObject
import zx.azenith.ui.livemonitor.SidePanelLiveMonitorState
import zx.azenith.ui.livemonitor.loadGlobalLiveMonitorState
import zx.azenith.ui.livemonitor.saveGlobalLiveMonitorState
import zx.azenith.ui.viewmodel.ApplistViewmodel
import java.io.File
import java.util.Locale

data class EnabledPerAppColorScheme(
    val packageName: String,
    val appLabel: String,
    val filterLabel: String,
    val summary: String,
    val isActive: Boolean = true
)

data class EnabledPerAppCrosshair(
    val packageName: String,
    val appLabel: String,
    val styleLabel: String,
    val summary: String,
    val isActive: Boolean = true
)

data class PerAppColorSchemeConfig(
    val visualFilter: String = "default",
    val rgbRed: Int = 100,
    val rgbGreen: Int = 100,
    val rgbBlue: Int = 100,
    val saturation: Int = 100
) {
    val isModified: Boolean
        get() = normalizeColorFilterId(visualFilter) != "default" ||
            rgbRed != 100 || rgbGreen != 100 || rgbBlue != 100 ||
            saturation != 100

    fun withPreset(filterId: String): PerAppColorSchemeConfig = when (normalizeColorFilterId(filterId)) {
        "default" -> copy(visualFilter = "default", rgbRed = 100, rgbGreen = 100, rgbBlue = 100, saturation = 100)
        "vivid" -> copy(visualFilter = "vivid", rgbRed = 100, rgbGreen = 100, rgbBlue = 100, saturation = 125)
        "warm" -> copy(visualFilter = "warm", rgbRed = 105, rgbGreen = 100, rgbBlue = 95, saturation = 110)
        "cool" -> copy(visualFilter = "cool", rgbRed = 95, rgbGreen = 95, rgbBlue = 105, saturation = 100)
        "amoled" -> copy(visualFilter = "amoled", rgbRed = 102, rgbGreen = 102, rgbBlue = 102, saturation = 115)
        else -> copy(visualFilter = "custom")
    }

    fun syncedFilter(): PerAppColorSchemeConfig {
        val synced = when {
            rgbRed == 100 && rgbGreen == 100 && rgbBlue == 100 && saturation == 100 -> "default"
            rgbRed == 100 && rgbGreen == 100 && rgbBlue == 100 && saturation == 125 -> "vivid"
            rgbRed == 105 && rgbGreen == 100 && rgbBlue == 95 && saturation == 110 -> "warm"
            rgbRed == 95 && rgbGreen == 95 && rgbBlue == 105 && saturation == 100 -> "cool"
            rgbRed == 102 && rgbGreen == 102 && rgbBlue == 102 && saturation == 115 -> "amoled"
            else -> "custom"
        }
        return copy(visualFilter = synced)
    }
}

fun normalizeColorFilterId(raw: String?): String = when (raw?.lowercase(Locale.US)) {
    null, "", "standard", "default" -> "default"
    "hdr", "vivid" -> "vivid"
    "warm" -> "warm"
    "cool" -> "cool"
    "amoled" -> "amoled"
    else -> "custom"
}

object ZXSidePanelConfigStore {
    const val PREF_TOUCH_RECORDS_REV = "gs_touch_records_rev"
    const val PREF_PERAPP_REV = "gs_perapp_sidepanel_rev"
    const val PREF_ACTIVE_WIDGETS = "gs_global_active_widgets"
    const val PREF_LIBRARY_WIDGETS = "gs_global_library_widgets"

    private fun touchRecordDir(context: Context): File =
        File(context.filesDir, "touch_records").apply { if (!exists()) mkdirs() }

    private fun settingsPrefs(context: Context): SharedPreferences =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun loadTouchMacros(context: Context): List<SidePanelTouchRecordItem> {
        val indexFile = File(touchRecordDir(context), "index.json")
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val filePath = obj.optString("filePath", "")
                    if (filePath.isBlank() || !File(filePath).exists()) continue
                    val enabledPkgs = buildSet {
                        val pkgArr = obj.optJSONArray("enabledPackages")
                        if (pkgArr != null) {
                            for (j in 0 until pkgArr.length()) {
                                val p = pkgArr.optString(j, "").trim()
                                if (p.isNotEmpty()) add(p)
                            }
                        }
                    }
                    add(
                        SidePanelTouchRecordItem(
                            id = obj.optString("id", "rec_$i"),
                            name = obj.optString("name", "Record ${i + 1}"),
                            filePath = filePath,
                            durationMs = obj.optLong("durationMs", 0L),
                            label = obj.optString("label", "R${i + 1}"),
                            overlayVisible = obj.optBoolean("overlayVisible", true),
                            overlayX = obj.optDouble("overlayX", 0.85).toFloat().coerceIn(0f, 1f),
                            overlayY = obj.optDouble("overlayY", 0.45).toFloat().coerceIn(0f, 1f),
                            sizeDp = obj.optInt("sizeDp", 44).coerceIn(34, 64),
                            opacity = obj.optInt("opacity", 85).coerceIn(35, 100),
                            speed = obj.optDouble("speed", 1.0).toFloat().coerceIn(0.5f, 2.0f),
                            loopMode = obj.optBoolean("loopMode", false),
                            enabledPackages = enabledPkgs
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveTouchMacros(context: Context, items: List<SidePanelTouchRecordItem>) {
        runCatching {
            val arr = JSONArray()
            for (item in items) {
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("name", item.name)
                        put("filePath", item.filePath)
                        put("durationMs", item.durationMs)
                        put("label", item.label)
                        put("overlayVisible", item.overlayVisible)
                        put("overlayX", item.overlayX.toDouble())
                        put("overlayY", item.overlayY.toDouble())
                        put("sizeDp", item.sizeDp)
                        put("opacity", item.opacity)
                        put("speed", item.speed.toDouble())
                        put("loopMode", item.loopMode)
                        put("enabledPackages", JSONArray(item.enabledPackages.sorted()))
                    }
                )
            }
            File(touchRecordDir(context), "index.json").writeText(arr.toString())
            settingsPrefs(context).edit()
                .putLong(PREF_TOUCH_RECORDS_REV, System.currentTimeMillis())
                .apply()
        }
    }

    fun renameTouchMacro(context: Context, id: String, newName: String): List<SidePanelTouchRecordItem> {
        val trimmed = newName.trim().take(24)
        val list = loadTouchMacros(context)
        if (trimmed.isEmpty()) return list
        val updated = list.map { if (it.id == id) it.copy(name = trimmed) else it }
        saveTouchMacros(context, updated)
        return updated
    }

    fun updateTouchMacroSize(context: Context, id: String, sizeDp: Int): List<SidePanelTouchRecordItem> {
        val clamped = sizeDp.coerceIn(34, 64)
        val list = loadTouchMacros(context)
        val updated = list.map { if (it.id == id) it.copy(sizeDp = clamped) else it }
        saveTouchMacros(context, updated)
        return updated
    }

    fun updateTouchMacroEnabledPackages(
        context: Context,
        id: String,
        packages: Set<String>
    ): List<SidePanelTouchRecordItem> {
        val cleaned = packages.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val list = loadTouchMacros(context)
        val updated = list.map {
            if (it.id == id) {
                it.copy(
                    enabledPackages = cleaned,
                    overlayVisible = if (cleaned.isNotEmpty()) true else it.overlayVisible
                )
            } else it
        }
        saveTouchMacros(context, updated)
        return updated
    }

    fun deleteTouchMacro(context: Context, id: String): List<SidePanelTouchRecordItem> {
        val list = loadTouchMacros(context)
        val target = list.firstOrNull { it.id == id }
        val updated = list.filterNot { it.id == id }
        if (target != null) {
            runCatching { File(target.filePath).delete() }
        }
        saveTouchMacros(context, updated)
        return updated
    }

    private const val APPLIST_PATH = "/data/adb/.config/AZenith/gamelist/azenithApplist.json"
    private const val APP_APPLIST_PATH = "/data/data/zx.azenith/API/azenithApplist.json"

    fun suggestedTouchMacroFileName(item: SidePanelTouchRecordItem): String {
        val safeName = item.name.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9_-]+"), "_")
            .trim('_')
            .ifEmpty { "touch_macro" }
        return "${safeName}.aztouch.json"
    }

    private fun buildTouchMacroExportJson(item: SidePanelTouchRecordItem): String {
        val src = File(item.filePath)
        require(src.exists()) { "Recording file missing" }
        val rawObj = JSONObject(src.readText())
        val maxX = rawObj.optInt("max_x", 0)
        val maxY = rawObj.optInt("max_y", 0)
        val events = rawObj.optJSONArray("events") ?: error("Invalid recording data")

        val exportObj = JSONObject().apply {
            put("format", "azenith_touch_macro")
            put("version", 1)
            put("name", item.name)
            put("label", item.label)
            put("duration_ms", item.durationMs.takeIf { it > 0L } ?: rawObj.optLong("duration_ms", 0L))
            put("size_dp", item.sizeDp)
            put("opacity", item.opacity)
            put("speed", item.speed.toDouble())
            put("loop_mode", item.loopMode)
            put("max_x", maxX)
            put("max_y", maxY)
            put("events", events)
        }
        return exportObj.toString()
    }

    fun exportTouchMacroToUri(context: Context, item: SidePanelTouchRecordItem, uri: Uri): Result<Unit> {
        return runCatching {
            val payload = buildTouchMacroExportJson(item)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("Unable to open destination file")
        }
    }

    fun shareTouchMacro(context: Context, item: SidePanelTouchRecordItem): Result<Unit> {
        return runCatching {
            val payload = buildTouchMacroExportJson(item)
            val shareDir = File(context.cacheDir, "share_touch_macro").apply { if (!exists()) mkdirs() }
            val outFile = File(shareDir, suggestedTouchMacroFileName(item))
            outFile.writeText(payload)

            val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", outFile)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "AZenith Touch Macro: ${item.name}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Share ${item.name}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    fun importTouchMacroFromUri(context: Context, uri: Uri): Result<SidePanelTouchRecordItem> {
        return runCatching {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Unable to read file")
            require(text.length <= 8 * 1024 * 1024) { "File too large" }
            val obj = JSONObject(text)
            val maxX = obj.optInt("max_x", 0)
            val maxY = obj.optInt("max_y", 0)
            val events = obj.optJSONArray("events")
            require(maxX > 0 && maxY > 0 && events != null && events.length() > 0) {
                "Invalid AZenith Touch Macro file"
            }

            val existing = loadTouchMacros(context)
            val usedNums = existing.mapNotNull { it.name.removePrefix("Record ").trim().toIntOrNull() }.toSet()
            var nextNum = 1
            while (nextNum in usedNums) nextNum++

            val importedName = obj.optString("name", "").trim().take(24).ifEmpty { "Record $nextNum" }
            val importedLabel = obj.optString("label", "").trim().take(3).ifEmpty { "R$nextNum" }
            val durationMs = obj.optLong("duration_ms", 0L).coerceAtLeast(0L)
            val sizeDp = obj.optInt("size_dp", 44).coerceIn(34, 64)
            val opacity = obj.optInt("opacity", 85).coerceIn(35, 100)
            val speed = obj.optDouble("speed", 1.0).toFloat().coerceIn(0.5f, 2.0f)
            val loopMode = obj.optBoolean("loop_mode", false)

            val id = "rec_${System.currentTimeMillis()}"
            val outFile = File(touchRecordDir(context), "$id.json")
            val rawRecording = JSONObject().apply {
                put("max_x", maxX)
                put("max_y", maxY)
                put("duration_ms", durationMs)
                put("events", events)
            }
            outFile.writeText(rawRecording.toString())

            val newItem = SidePanelTouchRecordItem(
                id = id,
                name = importedName,
                filePath = outFile.absolutePath,
                durationMs = durationMs,
                label = importedLabel,
                overlayVisible = true,
                overlayX = 0.85f,
                overlayY = (0.28f + (existing.size % 5) * 0.11f).coerceIn(0.15f, 0.82f),
                sizeDp = sizeDp,
                opacity = opacity,
                speed = speed,
                loopMode = loopMode
            )
            saveTouchMacros(context, existing + newItem)
            newItem
        }
    }

    fun resolveAppLabel(context: Context, pkg: String): String {
        if (pkg == "default") return "Default"
        return runCatching {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(info).toString().ifBlank { pkg }
        }.getOrDefault(pkg)
    }

    fun resetGlobalLiveMonitorConfig(prefs: SharedPreferences): SidePanelLiveMonitorState {
        val preserveEnabled = loadGlobalLiveMonitorState(prefs).enabled
        val defaults = SidePanelLiveMonitorState(enabled = preserveEnabled)
        val editor = prefs.edit()
        prefs.all.keys
            .filter { it.startsWith("gs_app_") && it.contains("_lm_") }
            .forEach { editor.remove(it) }
        editor.apply()
        saveGlobalLiveMonitorState(prefs, defaults)
        return defaults
    }

    fun loadEnabledApplistPackages(context: Context): Set<String> {
        val result = LinkedHashSet<String>()
        val inMemory = ApplistViewmodel.apps.filter { it.isEnabledInConfig }
        inMemory.forEach { result.add(it.packageName) }

        val raw = AZenithIpcClient.readApplistJson()?.takeIf { it.isNotBlank() } ?: runCatching {
            val apiFile = File(APP_APPLIST_PATH)
            if (apiFile.exists() && apiFile.canRead()) {
                apiFile.readText()
            } else {
                null
            }
        }.getOrNull() ?: runCatching {
            val rootFile = SuFile(APPLIST_PATH)
            if (rootFile.exists()) {
                SuFileInputStream.open(rootFile).bufferedReader().use { it.readText() }
            } else {
                null
            }
        }.getOrNull()

        if (!raw.isNullOrBlank()) {
            runCatching {
                val json = JSONObject(raw)
                val keys = json.keys()
                while (keys.hasNext()) {
                    val pkg = keys.next()
                    if (pkg.isNotBlank() && pkg != "default") {
                        result.add(pkg)
                    }
                }
            }
        }
        return result
    }

    private fun filterLabelFor(filterId: String): String = when (normalizeColorFilterId(filterId)) {
        "default" -> "Default"
        "vivid" -> "Vivid"
        "warm" -> "Warm"
        "cool" -> "Cool"
        "amoled" -> "AMOLED"
        else -> "Custom"
    }

    private fun buildColorSchemeEntry(
        context: Context,
        prefs: SharedPreferences,
        pkg: String
    ): EnabledPerAppColorScheme {
        val cfg = loadPerAppColorSchemeConfig(prefs, pkg)
        val filterLabel = filterLabelFor(cfg.visualFilter)
        val summary = filterLabel
        return EnabledPerAppColorScheme(
            packageName = pkg,
            appLabel = resolveAppLabel(context, pkg),
            filterLabel = filterLabel,
            summary = summary,
            isActive = cfg.isModified
        )
    }

    private fun buildCrosshairEntry(
        context: Context,
        prefs: SharedPreferences,
        pkg: String
    ): EnabledPerAppCrosshair {
        val ch = loadPerAppCrosshairConfig(prefs, pkg)
        val styleLabel = ch.style.replaceFirstChar { it.uppercase() }
        val summary = if (ch.enabled) {
            "$styleLabel • ${ch.size.toInt()}dp • ${ch.colorHex}"
        } else {
            "Disabled"
        }
        return EnabledPerAppCrosshair(
            packageName = pkg,
            appLabel = resolveAppLabel(context, pkg),
            styleLabel = styleLabel,
            summary = summary,
            isActive = ch.enabled
        )
    }

    fun loadApplistPerAppColorSchemes(
        context: Context,
        prefs: SharedPreferences
    ): List<EnabledPerAppColorScheme> {
        val packages = loadEnabledApplistPackages(context)
        return packages.map { pkg -> buildColorSchemeEntry(context, prefs, pkg) }
            .sortedWith(
                compareByDescending<EnabledPerAppColorScheme> { it.isActive }
                    .thenBy { it.appLabel.lowercase(Locale.US) }
            )
    }

    fun loadApplistPerAppCrosshairs(
        context: Context,
        prefs: SharedPreferences
    ): List<EnabledPerAppCrosshair> {
        val packages = loadEnabledApplistPackages(context)
        return packages.map { pkg -> buildCrosshairEntry(context, prefs, pkg) }
            .sortedWith(
                compareByDescending<EnabledPerAppCrosshair> { it.isActive }
                    .thenBy { it.appLabel.lowercase(Locale.US) }
            )
    }

    fun loadEnabledPerAppColorSchemes(context: Context, prefs: SharedPreferences): List<EnabledPerAppColorScheme> {
        val packages = prefs.all.keys.mapNotNull { key ->
            if (!key.startsWith("gs_app_")) return@mapNotNull null
            val rest = key.removePrefix("gs_app_")
            val marker = listOf("_disp_filter", "_disp_r", "_disp_g", "_disp_b", "_disp_sat")
                .firstOrNull { rest.endsWith(it) } ?: return@mapNotNull null
            rest.removeSuffix(marker).takeIf { it.isNotBlank() && it != "default" }
        }.toSet()

        return packages.mapNotNull { pkg ->
            val entry = buildColorSchemeEntry(context, prefs, pkg)
            entry.takeIf { it.isActive }
        }.sortedBy { it.appLabel.lowercase(Locale.US) }
    }

    fun disablePerAppColorScheme(prefs: SharedPreferences, pkg: String) {
        val p = "gs_app_${pkg}_"
        prefs.edit()
            .putString("${p}disp_filter", "default")
            .putInt("${p}disp_r", 100)
            .putInt("${p}disp_g", 100)
            .putInt("${p}disp_b", 100)
            .putInt("${p}disp_sat", 100)
            .remove("${p}disp_con")
            .putLong(PREF_PERAPP_REV, System.currentTimeMillis())
            .apply()
    }

    fun loadEnabledPerAppCrosshairs(context: Context, prefs: SharedPreferences): List<EnabledPerAppCrosshair> {
        val packages = prefs.all.keys.mapNotNull { key ->
            if (!key.startsWith("gs_app_") || !key.endsWith("_ch_enabled")) return@mapNotNull null
            key.removePrefix("gs_app_").removeSuffix("_ch_enabled")
                .takeIf { it.isNotBlank() && it != "default" }
        }.toSet()

        return packages.mapNotNull { pkg ->
            val entry = buildCrosshairEntry(context, prefs, pkg)
            entry.takeIf { it.isActive }
        }.sortedBy { it.appLabel.lowercase(Locale.US) }
    }

    fun disablePerAppCrosshair(prefs: SharedPreferences, pkg: String) {
        val p = "gs_app_${pkg}_"
        prefs.edit()
            .putBoolean("${p}ch_enabled", false)
            .putLong(PREF_PERAPP_REV, System.currentTimeMillis())
            .apply()
    }

    fun loadPerAppColorSchemeConfig(prefs: SharedPreferences, pkg: String): PerAppColorSchemeConfig {
        val p = "gs_app_${pkg}_"
        return PerAppColorSchemeConfig(
            visualFilter = normalizeColorFilterId(prefs.getString("${p}disp_filter", "default")),
            rgbRed = prefs.getInt("${p}disp_r", 100).coerceIn(0, 200),
            rgbGreen = prefs.getInt("${p}disp_g", 100).coerceIn(0, 200),
            rgbBlue = prefs.getInt("${p}disp_b", 100).coerceIn(0, 200),
            saturation = prefs.getInt("${p}disp_sat", 100).coerceIn(0, 200)
        )
    }

    fun savePerAppColorSchemeConfig(prefs: SharedPreferences, pkg: String, cfg: PerAppColorSchemeConfig) {
        val p = "gs_app_${pkg}_"
        prefs.edit()
            .putString("${p}disp_filter", normalizeColorFilterId(cfg.visualFilter))
            .putInt("${p}disp_r", cfg.rgbRed.coerceIn(0, 200))
            .putInt("${p}disp_g", cfg.rgbGreen.coerceIn(0, 200))
            .putInt("${p}disp_b", cfg.rgbBlue.coerceIn(0, 200))
            .putInt("${p}disp_sat", cfg.saturation.coerceIn(0, 200))
            .remove("${p}disp_con")
            .putLong(PREF_PERAPP_REV, System.currentTimeMillis())
            .apply()
    }

    fun loadPerAppCrosshairConfig(prefs: SharedPreferences, pkg: String): SidePanelCrosshairState {
        val p = "gs_app_${pkg}_"
        return SidePanelCrosshairState(
            enabled = prefs.getBoolean("${p}ch_enabled", false),
            style = prefs.getString("${p}ch_style", "cross") ?: "cross",
            showDot = prefs.getBoolean("${p}ch_dot", true),
            showCross = prefs.getBoolean("${p}ch_cross", true),
            showCircle = prefs.getBoolean("${p}ch_circle", false),
            showAngle = prefs.getBoolean("${p}ch_angle", false),
            outline = prefs.getBoolean("${p}ch_outline", true),
            colorHex = prefs.getString("${p}ch_color", "#d0bcff") ?: "#d0bcff",
            size = prefs.getFloat("${p}ch_size", 28f).coerceIn(8f, 56f),
            thickness = prefs.getFloat("${p}ch_thick", 3f).coerceIn(1f, 8f),
            gap = prefs.getFloat("${p}ch_gap", 6f).coerceIn(0f, 28f)
        )
    }

    fun savePerAppCrosshairConfig(prefs: SharedPreferences, pkg: String, ch: SidePanelCrosshairState) {
        val p = "gs_app_${pkg}_"
        prefs.edit()
            .putBoolean("${p}ch_enabled", ch.enabled)
            .putString("${p}ch_style", ch.style)
            .putBoolean("${p}ch_dot", ch.showDot)
            .putBoolean("${p}ch_cross", ch.showCross)
            .putBoolean("${p}ch_circle", ch.showCircle)
            .putBoolean("${p}ch_angle", ch.showAngle)
            .putBoolean("${p}ch_outline", ch.outline)
            .putString("${p}ch_color", ch.colorHex)
            .putFloat("${p}ch_size", ch.size.coerceIn(8f, 56f))
            .putFloat("${p}ch_thick", ch.thickness.coerceIn(1f, 8f))
            .putFloat("${p}ch_gap", ch.gap.coerceIn(0f, 28f))
            .putLong(PREF_PERAPP_REV, System.currentTimeMillis())
            .apply()
    }

    fun overviewWidgetCatalog(): Map<String, SidePanelWidgetMeta> {
        val recSupported = ZXSidePanelStateHolder.isScreenRecordSupported
        return linkedMapOf(
            "networkClock" to SidePanelWidgetMeta(
                id = "networkClock",
                title = "Status Banner",
                subtitle = "Clock, FPS, ping & battery",
                icon = "schedule",
                category = "overview",
                titleRes = zx.azenith.R.string.sidepanel_widget_status_banner_title,
                subtitleRes = zx.azenith.R.string.sidepanel_widget_status_banner_desc
            ),
            "speedometers" to SidePanelWidgetMeta(
                id = "speedometers",
                title = "CPU & GPU Load",
                subtitle = "Live usage gauges",
                icon = "donut_large",
                category = "overview",
                titleRes = zx.azenith.R.string.sidepanel_widget_cpu_gpu_title,
                subtitleRes = zx.azenith.R.string.sidepanel_widget_cpu_gpu_desc
            ),
            "fpsHeader" to SidePanelWidgetMeta(
                id = "fpsHeader",
                title = "FPS Record",
                subtitle = "Record gameplay FPS data",
                icon = "videocam",
                category = "overview",
                titleRes = zx.azenith.R.string.sidepanel_fps_record_title,
                subtitleRes = zx.azenith.R.string.sidepanel_widget_fps_record_desc
            ),
            "profileSwitch" to SidePanelWidgetMeta(
                id = "profileSwitch",
                title = "Profile Switch",
                subtitle = "Switch power profile",
                icon = "bolt",
                category = "overview",
                titleRes = zx.azenith.R.string.sidepanel_widget_profile_switch_title,
                subtitleRes = zx.azenith.R.string.sidepanel_widget_profile_switch_desc
            ),
            "refreshRate" to SidePanelWidgetMeta(
                id = "refreshRate",
                title = "Refresh Rate",
                subtitle = "Quick Hz switcher",
                icon = "speed",
                category = "overview",
                titleRes = zx.azenith.R.string.sidepanel_widget_refresh_rate_title,
                subtitleRes = zx.azenith.R.string.sidepanel_widget_refresh_rate_desc
            ),
            "nowPlaying" to SidePanelWidgetMeta(
                id = "nowPlaying",
                title = "Now Playing",
                subtitle = "Media info & playback",
                icon = "music_note",
                category = "overview",
                titleRes = zx.azenith.R.string.sidepanel_widget_now_playing_title,
                subtitleRes = zx.azenith.R.string.sidepanel_widget_now_playing_desc
            ),
            "screenRecord" to SidePanelWidgetMeta(
                id = "screenRecord",
                title = "Screen Record",
                subtitle = "Record screen to MP4",
                icon = "videocam",
                category = "overview",
                titleRes = zx.azenith.R.string.screenrec_widget_title,
                subtitleRes = zx.azenith.R.string.sidepanel_widget_screen_record_desc
            ),
            "sliders" to SidePanelWidgetMeta(
                id = "sliders",
                title = "Brightness & Volume",
                subtitle = "Display & audio sliders",
                icon = "tune",
                category = "overview",
                titleRes = zx.azenith.R.string.sidepanel_widget_sliders_title,
                subtitleRes = zx.azenith.R.string.sidepanel_widget_sliders_desc
            )
        ).filterKeys { it != "screenRecord" || recSupported }
    }

    fun loadWidgetLayout(prefs: SharedPreferences): Pair<List<String>, List<String>> {
        val catalog = overviewWidgetCatalog()
        val defaults = ZXSidePanelStateHolder.DEFAULT_ACTIVE_WIDGETS.filter { catalog.containsKey(it) }
        val savedActive = prefs.getString(PREF_ACTIVE_WIDGETS, null)
        val savedLib = prefs.getString(PREF_LIBRARY_WIDGETS, null)
        if (savedActive == null && savedLib == null) {
            return defaults to emptyList()
        }
        val activeList = (savedActive ?: "")
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() && catalog.containsKey(it) }
            .distinct()
            .toMutableList()
        val libList = (savedLib ?: "")
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() && catalog.containsKey(it) && !activeList.contains(it) }
            .distinct()
            .toMutableList()
        for (wId in defaults) {
            if (!activeList.contains(wId) && !libList.contains(wId)) {
                val idx = defaults.indexOf(wId).coerceIn(0, activeList.size)
                activeList.add(idx, wId)
            }
        }
        return activeList to libList
    }

    fun saveWidgetLayout(prefs: SharedPreferences, active: List<String>, library: List<String>) {
        prefs.edit()
            .putString(PREF_ACTIVE_WIDGETS, active.joinToString(","))
            .putString(PREF_LIBRARY_WIDGETS, library.joinToString(","))
            .apply()
    }

    fun resetWidgetLayout(prefs: SharedPreferences): Pair<List<String>, List<String>> {
        val catalog = overviewWidgetCatalog()
        val defaults = ZXSidePanelStateHolder.DEFAULT_ACTIVE_WIDGETS.filter { catalog.containsKey(it) }
        saveWidgetLayout(prefs, defaults, emptyList())
        return defaults to emptyList()
    }
}
