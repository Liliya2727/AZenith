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

package zx.azenith.ui.viewmodel


import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.topjohnwu.superuser.io.SuFile
import com.topjohnwu.superuser.io.SuFileInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import zx.azenith.ipc.AZenithIpcClient
import zx.azenith.ui.util.AppConfig
import zx.azenith.ui.util.RootUtils


class AppSettingsViewModel : ViewModel() {
    private val configPath = "/data/adb/.config/AZenith/gamelist/azenithApplist.json"
    private val mirrorPath = "/data/data/zx.azenith/API/azenithApplist.json"
    private val jsonHandler = Json { 
        prettyPrint = true
        ignoreUnknownKeys = true 
        encodeDefaults = true
    }

    var fullConfig by mutableStateOf<Map<String, AppConfig>>(emptyMap())
        private set

    fun loadConfig() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val mirrorFile = java.io.File(mirrorPath)
                val content = AZenithIpcClient.readApplistJson()?.takeIf { it.isNotBlank() }
                    ?: if (mirrorFile.exists()) {
                        mirrorFile.readText()
                    } else {
                        val file = SuFile(configPath)
                        if (file.exists()) {
                            SuFileInputStream.open(file).bufferedReader().use { it.readText() }
                        } else ""
                    }
                if (content.isNotEmpty()) {
                    val decoded = jsonHandler.decodeFromString<Map<String, AppConfig>>(content)
                    withContext(Dispatchers.Main) { fullConfig = decoded }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun saveAndRefresh(newMap: Map<String, AppConfig>) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val jsonString = jsonHandler.encodeToString(newMap)
                runCatching {
                    val mirrorFile = java.io.File(mirrorPath)
                    mirrorFile.parentFile?.mkdirs()
                    val tmp = java.io.File(mirrorFile.parentFile, "azenithApplist.json.tmp")
                    tmp.writeText(jsonString)
                    tmp.renameTo(mirrorFile)
                }
                if (!AZenithIpcClient.writeApplistJson(jsonString)) {
                    RootUtils.writeRootFile(configPath, jsonString)
                }

                withContext(Dispatchers.Main) { fullConfig = newMap }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun toggleMasterSwitch(packageName: String, isEnabled: Boolean) {
        val newMap = fullConfig.toMutableMap()
        if (isEnabled) {
            if (!newMap.containsKey(packageName)) {
                newMap[packageName] = AppConfig()
            }
        } else {
            newMap.remove(packageName)
        }
        saveAndRefresh(newMap)
    }

    fun updateSetting(packageName: String, key: String, value: String) {
        val currentAppConfig = fullConfig[packageName] ?: AppConfig()
        val updated = when (key) {
            "perf_lite_mode" -> currentAppConfig.copy(perf_lite_mode = value)
            "dnd_on_gaming" -> currentAppConfig.copy(dnd_on_gaming = value)
            "app_priority" -> currentAppConfig.copy(app_priority = value)
            "game_preload" -> currentAppConfig.copy(game_preload = value)
            "refresh_rate" -> currentAppConfig.copy(refresh_rate = value)
            "renderer" -> currentAppConfig.copy(renderer = value)
            "resolution_downscale" -> currentAppConfig.copy(
                resolution_downscale = value,
                resolution_fps = if (value == "default") "60" else currentAppConfig.resolution_fps
            )
            "resolution_fps" -> currentAppConfig.copy(resolution_fps = value)
            "bypass_charging" -> currentAppConfig.copy(bypass_charging = value)
            else -> currentAppConfig
        }
        val newMap = fullConfig.toMutableMap()
        newMap[packageName] = updated
        saveAndRefresh(newMap)
    }

    fun resetOverrides(packageName: String) {
        val newMap = fullConfig.toMutableMap()
        if (newMap.containsKey(packageName)) {
            newMap[packageName] = AppConfig()
            saveAndRefresh(newMap)
        }
    }
}
