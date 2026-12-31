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

package zx.azenith.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.util.Log
import com.topjohnwu.superuser.io.SuFile
import com.topjohnwu.superuser.io.SuFileInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import zx.azenith.ipc.AZenithIpcClient
import zx.azenith.ui.util.AppConfig
import zx.azenith.ui.util.RootUtils
import java.io.File

/**
 * Automatically adds newly installed games to AZenith's gamelist (`azenithApplist.json`).
 * Updates (`EXTRA_REPLACING == true`) are ignored so games manually removed by the user
 * are not re-added when updated from an app store.
 */
class PackageInstallReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "PackageInstallReceiver"
        private const val CONFIG_PATH = "/data/adb/.config/AZenith/gamelist/azenithApplist.json"
        private const val MIRROR_PATH = "/data/data/zx.azenith/API/azenithApplist.json"

        private val jsonHandler = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_PACKAGE_ADDED) return
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return

        val pkg = intent.data?.schemeSpecificPart?.takeIf { it.isNotBlank() } ?: return
        if (pkg == context.packageName) return

        val appInfo = runCatching {
            context.packageManager.getApplicationInfo(pkg, 0)
        }.getOrNull() ?: return

        if ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0) return

        @Suppress("DEPRECATION")
        val isGame = appInfo.category == ApplicationInfo.CATEGORY_GAME ||
            (appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0
        if (!isGame) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                autoAddGame(pkg)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to auto-add game $pkg: ${e.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun autoAddGame(pkg: String) {
        val defaultEntryJson = jsonHandler.encodeToString(AppConfig())
        if (AZenithIpcClient.upsertApplistEntry(pkg, defaultEntryJson)) {
            Log.i(TAG, "Auto-added newly installed game via IPC: $pkg")
            return
        }

        val existingContent = runCatching {
            val rootFile = SuFile(CONFIG_PATH)
            if (rootFile.exists()) {
                SuFileInputStream.open(rootFile).bufferedReader().use { it.readText() }
            } else {
                val mirrorFile = File(MIRROR_PATH)
                if (mirrorFile.exists()) mirrorFile.readText() else ""
            }
        }.getOrDefault("")

        val currentMap: MutableMap<String, AppConfig> = if (existingContent.isNotBlank()) {
            runCatching {
                jsonHandler.decodeFromString<Map<String, AppConfig>>(existingContent).toMutableMap()
            }.getOrElse {
                Log.w(TAG, "Could not parse existing gamelist; skipping auto-add for $pkg")
                return
            }
        } else {
            mutableMapOf()
        }

        if (currentMap.containsKey(pkg)) return

        currentMap[pkg] = AppConfig()
        val encoded = jsonHandler.encodeToString(currentMap)

        runCatching {
            val mirrorFile = File(MIRROR_PATH)
            mirrorFile.parentFile?.mkdirs()
            val tmp = File(mirrorFile.parentFile, "azenithApplist.json.tmp")
            tmp.writeText(encoded)
            tmp.renameTo(mirrorFile)
        }

        RootUtils.writeRootFile(CONFIG_PATH, encoded)
        Log.i(TAG, "Auto-added newly installed game: $pkg")
    }
}
