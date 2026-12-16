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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

data class EnabledPerAppColorScheme(
    val packageName: String,
    val appLabel: String,
    val filterLabel: String,
    val summary: String
)

data class EnabledPerAppCrosshair(
    val packageName: String,
    val appLabel: String,
    val styleLabel: String,
    val summary: String
)

data class PerAppColorSchemeConfig(
    val visualFilter: String = "standard",
    val rgbRed: Int = 100,
    val rgbGreen: Int = 100,
    val rgbBlue: Int = 100,
    val saturation: Int = 100,
    val contrast: Int = 100
) {
    val isModified: Boolean
        get() = visualFilter != "standard" ||
            rgbRed != 100 || rgbGreen != 100 || rgbBlue != 100 ||
            saturation != 100 || contrast != 100

    fun withPreset(filterId: String): PerAppColorSchemeConfig = when (filterId) {
        "standard" -> copy(visualFilter = "standard", rgbRed = 100, rgbGreen = 100, rgbBlue = 100, saturation = 100, contrast = 100)
        "hdr" -> copy(visualFilter = "hdr", rgbRed = 104, rgbGreen = 103, rgbBlue = 102, saturation = 125, contrast = 108)
        "night" -> copy(visualFilter = "night", rgbRed = 106, rgbGreen = 108, rgbBlue = 104, saturation = 95, contrast = 106)
        "warm" -> copy(visualFilter = "warm", rgbRed = 106, rgbGreen = 98, rgbBlue = 82, saturation = 95, contrast = 100)
        else -> copy(visualFilter = filterId)
    }

    fun syncedFilter(): PerAppColorSchemeConfig {
        val synced = when {
            rgbRed == 100 && rgbGreen == 100 && rgbBlue == 100 && saturation == 100 && contrast == 100 -> "standard"
            rgbRed == 104 && rgbGreen == 103 && rgbBlue == 102 && saturation == 125 && contrast == 108 -> "hdr"
            rgbRed == 106 && rgbGreen == 108 && rgbBlue == 104 && saturation == 95 && contrast == 106 -> "night"
            rgbRed == 106 && rgbGreen == 98 && rgbBlue == 82 && saturation == 95 && contrast == 100 -> "warm"
            else -> "custom"
        }
        return copy(visualFilter = synced)
    }
}

object ZXSidePanelConfigStore {
    const val PREF_TOUCH_RECORDS_REV = "gs_touch_records_rev"
    const val PREF_PERAPP_REV = "gs_perapp_sidepanel_rev"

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
                            loopMode = obj.optBoolean("loopMode", false)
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

    fun shareTouchMacro(context: Context, item: SidePanelTouchRecordItem): Result<Unit> {
        return runCatching {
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

            val shareDir = File(context.cacheDir, "share_touch_macro").apply { if (!exists()) mkdirs() }
            val safeName = item.name.lowercase(Locale.US)
                .replace(Regex("[^a-z0-9_-]+"), "_")
                .trim('_')
                .ifEmpty { "touch_macro" }
            val outFile = File(shareDir, "${safeName}.aztouch.json")
            outFile.writeText(exportObj.toString())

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

    fun loadEnabledPerAppColorSchemes(context: Context, prefs: SharedPreferences): List<EnabledPerAppColorScheme> {
        val packages = prefs.all.keys.mapNotNull { key ->
            if (!key.startsWith("gs_app_")) return@mapNotNull null
            val rest = key.removePrefix("gs_app_")
            val marker = listOf("_disp_filter", "_disp_r", "_disp_g", "_disp_b", "_disp_sat", "_disp_con")
                .firstOrNull { rest.endsWith(it) } ?: return@mapNotNull null
            rest.removeSuffix(marker).takeIf { it.isNotBlank() && it != "default" }
        }.toSet()

        return packages.mapNotNull { pkg ->
            val p = "gs_app_${pkg}_"
            val filter = prefs.getString("${p}disp_filter", "standard") ?: "standard"
            val r = prefs.getInt("${p}disp_r", 100)
            val g = prefs.getInt("${p}disp_g", 100)
            val b = prefs.getInt("${p}disp_b", 100)
            val sat = prefs.getInt("${p}disp_sat", 100)
            val con = prefs.getInt("${p}disp_con", 100)
            val modified = filter != "standard" || r != 100 || g != 100 || b != 100 || sat != 100 || con != 100
            if (!modified) return@mapNotNull null

            val filterLabel = when (filter) {
                "hdr" -> "Vivid"
                "night" -> "Night vision"
                "warm" -> "Eye comfort"
                "custom" -> "Custom"
                else -> "Custom"
            }
            EnabledPerAppColorScheme(
                packageName = pkg,
                appLabel = resolveAppLabel(context, pkg),
                filterLabel = filterLabel,
                summary = "$filterLabel • RGB $r/$g/$b • Sat $sat% • Con $con%"
            )
        }.sortedBy { it.appLabel.lowercase(Locale.US) }
    }

    fun disablePerAppColorScheme(prefs: SharedPreferences, pkg: String) {
        val p = "gs_app_${pkg}_"
        prefs.edit()
            .putString("${p}disp_filter", "standard")
            .putInt("${p}disp_r", 100)
            .putInt("${p}disp_g", 100)
            .putInt("${p}disp_b", 100)
            .putInt("${p}disp_sat", 100)
            .putInt("${p}disp_con", 100)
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
            val p = "gs_app_${pkg}_"
            if (!prefs.getBoolean("${p}ch_enabled", false)) return@mapNotNull null
            val style = prefs.getString("${p}ch_style", "cross") ?: "cross"
            val size = prefs.getFloat("${p}ch_size", 28f).toInt()
            val color = prefs.getString("${p}ch_color", "#d0bcff") ?: "#d0bcff"
            val styleLabel = style.replaceFirstChar { it.uppercase() }
            EnabledPerAppCrosshair(
                packageName = pkg,
                appLabel = resolveAppLabel(context, pkg),
                styleLabel = styleLabel,
                summary = "$styleLabel • ${size}dp • $color"
            )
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
            visualFilter = prefs.getString("${p}disp_filter", "standard") ?: "standard",
            rgbRed = prefs.getInt("${p}disp_r", 100).coerceIn(50, 150),
            rgbGreen = prefs.getInt("${p}disp_g", 100).coerceIn(50, 150),
            rgbBlue = prefs.getInt("${p}disp_b", 100).coerceIn(50, 150),
            saturation = prefs.getInt("${p}disp_sat", 100).coerceIn(0, 200),
            contrast = prefs.getInt("${p}disp_con", 100).coerceIn(50, 150)
        )
    }

    fun savePerAppColorSchemeConfig(prefs: SharedPreferences, pkg: String, cfg: PerAppColorSchemeConfig) {
        val p = "gs_app_${pkg}_"
        prefs.edit()
            .putString("${p}disp_filter", cfg.visualFilter)
            .putInt("${p}disp_r", cfg.rgbRed.coerceIn(50, 150))
            .putInt("${p}disp_g", cfg.rgbGreen.coerceIn(50, 150))
            .putInt("${p}disp_b", cfg.rgbBlue.coerceIn(50, 150))
            .putInt("${p}disp_sat", cfg.saturation.coerceIn(0, 200))
            .putInt("${p}disp_con", cfg.contrast.coerceIn(50, 150))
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
}
