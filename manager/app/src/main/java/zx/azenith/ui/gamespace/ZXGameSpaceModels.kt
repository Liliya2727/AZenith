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

package zx.azenith.ui.gamespace

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import java.io.File
import android.hardware.input.InputManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.view.InputDevice
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddHome
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsSuggest
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapVerticalCircle
import androidx.compose.material.icons.rounded.ThermostatAuto
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WebStories
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.io.SuFileInputStream
import org.json.JSONObject
import zx.azenith.ipc.AZenithIpcClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import zx.azenith.R
import zx.azenith.ui.viewmodel.ApplistViewmodel

internal enum class TopCategory(val labelRes: Int) {
    Games(R.string.gamespace_tab_games),
    Settings(R.string.settings)
}

internal enum class RibbonStageType {
    Welcome,
    Game,
    Library,
    WrapToFirst
}

internal sealed interface RibbonEntry {
    val key: String
    val stageType: RibbonStageType

    data object Welcome : RibbonEntry {
        override val key: String = "__welcome__"
        override val stageType: RibbonStageType = RibbonStageType.Welcome
    }

    data class Game(val app: ApplistViewmodel.AppInfo) : RibbonEntry {
        override val key: String = app.packageName
        override val stageType: RibbonStageType = RibbonStageType.Game
    }

    data object Library : RibbonEntry {
        override val key: String = "__library__"
        override val stageType: RibbonStageType = RibbonStageType.Library
    }

    data object WrapToFirst : RibbonEntry {
        override val key: String = "__wrap_to_first__"
        override val stageType: RibbonStageType = RibbonStageType.WrapToFirst
    }
}

internal enum class SettingsSidebarTab(
    val labelRes: Int,
    val icon: ImageVector
) {
    General(R.string.gamespace_settings_general, Icons.Rounded.Tune),
    Tweaks(R.string.nav_tweaks, Icons.Rounded.Bolt),
    Sidepanel(R.string.sidepanels_title, Icons.AutoMirrored.Rounded.ViewSidebar),
    Appearance(R.string.appearance, Icons.Rounded.Palette),
    Audio(R.string.section_audio, Icons.AutoMirrored.Rounded.VolumeUp),
    About(R.string.section_about, Icons.Rounded.Info)
}

internal data class SettingsSearchItem(
    val titleRes: Int,
    val summaryRes: Int? = null,
    val summaryText: String? = null,
    val tab: SettingsSidebarTab,
    val icon: ImageVector
)

internal val SETTINGS_SEARCH_ITEMS = listOf(
    // General
    SettingsSearchItem(
        titleRes = R.string.show_notifications,
        summaryText = "Post status notifications when active profile switches",
        tab = SettingsSidebarTab.General,
        icon = Icons.Rounded.NotificationsActive
    ),
    SettingsSearchItem(
        titleRes = R.string.tap_haptic_feedback,
        summaryText = "Tactile impulse feedback on interactive taps and toggles",
        tab = SettingsSidebarTab.General,
        icon = Icons.Rounded.Vibration
    ),
    SettingsSearchItem(
        titleRes = R.string.show_toast,
        summaryText = "Display brief toast notifications on profile and state switches",
        tab = SettingsSidebarTab.General,
        icon = Icons.Rounded.Info
    ),
    SettingsSearchItem(
        titleRes = R.string.allow_verbose_log,
        summaryText = "Write extended debug diagnostics to /data/adb/.config/AZenith",
        tab = SettingsSidebarTab.General,
        icon = Icons.Rounded.BugReport
    ),
    SettingsSearchItem(
        titleRes = R.string.disable_auto_mode,
        summaryRes = R.string.disable_auto_mode_desc,
        tab = SettingsSidebarTab.General,
        icon = Icons.Rounded.Memory
    ),
    SettingsSearchItem(
        titleRes = R.string.disable_tweak,
        summaryRes = R.string.disable_tweak_desc,
        tab = SettingsSidebarTab.General,
        icon = Icons.Rounded.Security
    ),
    SettingsSearchItem(
        titleRes = R.string.profile_timeout,
        summaryRes = R.string.profile_timeout_desc,
        tab = SettingsSidebarTab.General,
        icon = Icons.Rounded.HourglassEmpty
    ),
    SettingsSearchItem(
        titleRes = R.string.restart_service,
        summaryRes = R.string.restart_service_desc,
        tab = SettingsSidebarTab.General,
        icon = Icons.Rounded.RestartAlt
    ),
    SettingsSearchItem(
        titleRes = R.string.save_log,
        summaryRes = R.string.save_log_desc,
        tab = SettingsSidebarTab.General,
        icon = Icons.Rounded.Save
    ),
    SettingsSearchItem(
        titleRes = R.string.show_icon,
        summaryText = "Show the AZenith launcher icon on the home screen",
        tab = SettingsSidebarTab.General,
        icon = Icons.Rounded.AddHome
    ),

    // Tweaks
    SettingsSearchItem(
        titleRes = R.string.perf_lite_mode,
        summaryRes = R.string.perf_lite_mode_desc,
        tab = SettingsSidebarTab.Tweaks,
        icon = Icons.Rounded.Speed
    ),
    SettingsSearchItem(
        titleRes = R.string.game_preload,
        summaryRes = R.string.game_preload_desc,
        tab = SettingsSidebarTab.Tweaks,
        icon = Icons.Rounded.RocketLaunch
    ),
    SettingsSearchItem(
        titleRes = R.string.memory_killer,
        summaryRes = R.string.memory_killer_desc,
        tab = SettingsSidebarTab.Tweaks,
        icon = Icons.Rounded.CleaningServices
    ),
    SettingsSearchItem(
        titleRes = R.string.app_priority_control,
        summaryRes = R.string.app_priority_control_desc,
        tab = SettingsSidebarTab.Tweaks,
        icon = Icons.Rounded.SwapVerticalCircle
    ),
    SettingsSearchItem(
        titleRes = R.string.dnd_mode_gaming,
        summaryRes = R.string.dnd_mode_gaming_desc,
        tab = SettingsSidebarTab.Tweaks,
        icon = Icons.Rounded.DoNotDisturbOn
    ),
    SettingsSearchItem(
        titleRes = R.string.trim_filesystem,
        summaryRes = R.string.trim_filesystem_desc,
        tab = SettingsSidebarTab.Tweaks,
        icon = Icons.Rounded.ContentCut
    ),
    SettingsSearchItem(
        titleRes = R.string.thermalcore_service,
        summaryRes = R.string.thermalcore_service_desc,
        tab = SettingsSidebarTab.Tweaks,
        icon = Icons.Rounded.ThermostatAuto
    ),
    SettingsSearchItem(
        titleRes = R.string.refreshrates,
        summaryText = "Display refresh rate locked during gaming",
        tab = SettingsSidebarTab.Tweaks,
        icon = Icons.Rounded.WebStories
    ),
    SettingsSearchItem(
        titleRes = R.string.renderengine,
        summaryText = "HWUI graphics compositing backend",
        tab = SettingsSidebarTab.Tweaks,
        icon = Icons.Rounded.SettingsSuggest
    ),

    // Sidepanel
    SettingsSearchItem(
        titleRes = R.string.sidepanels_title,
        summaryText = "Customize Side Panel dock position and edge bar length",
        tab = SettingsSidebarTab.Sidepanel,
        icon = Icons.AutoMirrored.Rounded.ViewSidebar
    ),

    // Appearance
    SettingsSearchItem(
        titleRes = R.string.appearance,
        summaryText = "Auto, Light, Dark, and AMOLED pure black modes",
        tab = SettingsSidebarTab.Appearance,
        icon = Icons.Rounded.BrightnessAuto
    ),
    SettingsSearchItem(
        titleRes = R.string.pers_text_scale,
        summaryText = "App scale percent from 60% downscale to 100% native scale",
        tab = SettingsSidebarTab.Appearance,
        icon = Icons.Rounded.ZoomIn
    ),
    SettingsSearchItem(
        titleRes = R.string.appearance,
        summaryText = "Follow dynamic colors or select a preset palette",
        tab = SettingsSidebarTab.Appearance,
        icon = Icons.Rounded.Palette
    ),

    // Audio
    SettingsSearchItem(
        titleRes = R.string.sound_effects,
        summaryRes = R.string.sound_effects_desc,
        tab = SettingsSidebarTab.Audio,
        icon = Icons.AutoMirrored.Rounded.VolumeUp
    ),

    // About
    SettingsSearchItem(
        titleRes = R.string.section_about,
        summaryRes = R.string.str_creator_maintainer,
        tab = SettingsSidebarTab.About,
        icon = Icons.Rounded.Info
    ),
    SettingsSearchItem(
        titleRes = R.string.str_licenses,
        summaryRes = R.string.str_open_source,
        tab = SettingsSidebarTab.About,
        icon = Icons.Rounded.WorkspacePremium
    )
)

internal enum class SearchScopeFilter(val label: String) {
    All("All"),
    Games("Games"),
    Tuned("Tuned"),
    Settings("Settings")
}

internal data class ResolvedSettingItem(
    val title: String,
    val summary: String,
    val tab: SettingsSidebarTab,
    val icon: ImageVector
)

internal data class QuickNetworkState(
    val isWifi: Boolean,
    val isCellular: Boolean,
    val isConnected: Boolean,
    val label: String,
    val ip: String?,
    val revision: Int = 0
)

@Composable
internal fun rememberQuickNetworkState(connectivityManager: ConnectivityManager?): QuickNetworkState {
    val context = LocalContext.current
    var state by remember { mutableStateOf(quickNetworkState(context, connectivityManager)) }

    DisposableEffect(connectivityManager) {
        if (connectivityManager == null) return@DisposableEffect onDispose {}

        fun refresh() {
            val nextRev = state.revision + 1
            state = quickNetworkState(context, connectivityManager).copy(revision = nextRev)
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = refresh()
            override fun onLost(network: Network) = refresh()
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = refresh()
            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) = refresh()
        }

        runCatching { connectivityManager.registerDefaultNetworkCallback(callback) }
        onDispose { runCatching { connectivityManager.unregisterNetworkCallback(callback) } }
    }

    return state
}

internal fun quickNetworkState(context: Context, manager: ConnectivityManager?): QuickNetworkState {
    if (manager == null) {
        return QuickNetworkState(isWifi = false, isCellular = false, isConnected = false, label = "Offline", ip = null)
    }

    val activeNetwork = manager.activeNetwork ?: return QuickNetworkState(
        isWifi = false, isCellular = false, isConnected = false, label = "Disconnected", ip = null
    )
    val caps = manager.getNetworkCapabilities(activeNetwork) ?: return QuickNetworkState(
        isWifi = false, isCellular = false, isConnected = false, label = "No Network", ip = null
    )

    val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    val isCellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    val lp = manager.getLinkProperties(activeNetwork)
    val ip = lp?.linkAddresses
        ?.map { it.address }
        ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
        ?.hostAddress

    val label = when {
        isWifi -> {
            val raw = runCatching {
                var ssid: String? = null
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val wifiInfo = caps.transportInfo as? WifiInfo
                    ssid = wifiInfo?.ssid
                }
                if (ssid == null || ssid == "<unknown ssid>") {
                    val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                    @Suppress("DEPRECATION")
                    ssid = wm?.connectionInfo?.ssid
                }
                ssid?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }?.removeSurrounding("\"")
            }.getOrNull()
            if (!raw.isNullOrBlank()) raw else "Wi-Fi"
        }
        isCellular -> "Cellular Data"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
        else -> "Connected"
    }

    return QuickNetworkState(
        isWifi = isWifi,
        isCellular = isCellular,
        isConnected = true,
        label = label,
        ip = ip
    )
}

internal enum class QuickBluetoothKind {
    Headphones, Speaker, Carkit, HearingAid, GenericAudio, Ble
}

internal data class QuickBluetoothEndpoint(val name: String, val kind: QuickBluetoothKind)

internal fun QuickBluetoothKind.labelRes(): Int = when (this) {
    QuickBluetoothKind.Headphones -> R.string.quick_settings_bt_le_headset
    QuickBluetoothKind.Speaker -> R.string.quick_settings_bt_le_speaker
    QuickBluetoothKind.Carkit -> R.string.quick_settings_bt_sco
    QuickBluetoothKind.HearingAid -> R.string.quick_settings_bt_le_hearing_aid
    QuickBluetoothKind.GenericAudio -> R.string.quick_settings_bt_unknown
    QuickBluetoothKind.Ble -> R.string.quick_settings_bt_le_broadcast
}

internal fun quickBluetoothKind(type: Int): QuickBluetoothKind = when (type) {
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> QuickBluetoothKind.Headphones
    AudioDeviceInfo.TYPE_HEARING_AID -> QuickBluetoothKind.HearingAid
    AudioDeviceInfo.TYPE_BLE_HEADSET -> QuickBluetoothKind.Headphones
    AudioDeviceInfo.TYPE_BLE_SPEAKER -> QuickBluetoothKind.Speaker
    AudioDeviceInfo.TYPE_BLE_BROADCAST -> QuickBluetoothKind.GenericAudio
    else -> QuickBluetoothKind.GenericAudio
}

@Composable
internal fun rememberQuickBluetoothEndpoints(
    audioManager: AudioManager?,
    bluetoothManager: BluetoothManager?
): List<QuickBluetoothEndpoint> {
    var endpoints by remember { mutableStateOf(emptyList<QuickBluetoothEndpoint>()) }

    DisposableEffect(audioManager) {
        if (audioManager == null) return@DisposableEffect onDispose {}

        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()

            private fun refresh() {
                val list = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                    .filter { dev ->
                        dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                            dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            dev.type == AudioDeviceInfo.TYPE_HEARING_AID ||
                            dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                            dev.type == AudioDeviceInfo.TYPE_BLE_BROADCAST
                    }
                    .map { dev ->
                        val label = dev.productName?.toString().takeUnless { it.isNullOrBlank() }
                            ?: "Bluetooth Audio"
                        QuickBluetoothEndpoint(label, quickBluetoothKind(dev.type))
                    }
                endpoints = list
            }
        }

        audioManager.registerAudioDeviceCallback(callback, null)
        callback.onAudioDevicesAdded(emptyArray())
        onDispose { audioManager.unregisterAudioDeviceCallback(callback) }
    }

    return endpoints
}

@Composable
internal fun rememberQuickWifiEnabled(
    context: Context,
    refreshKey: Boolean = true
): Boolean {
    val wifiManager = remember(context) {
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    }
    var enabled by remember(wifiManager) {
        mutableStateOf(runCatching { wifiManager?.isWifiEnabled == true }.getOrDefault(false))
    }

    LaunchedEffect(refreshKey, wifiManager) {
        enabled = runCatching { wifiManager?.isWifiEnabled == true }.getOrDefault(false)
    }

    DisposableEffect(context, wifiManager) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val state = intent?.getIntExtra(WifiManager.EXTRA_WIFI_STATE, WifiManager.WIFI_STATE_UNKNOWN)
                when (state) {
                    WifiManager.WIFI_STATE_ENABLED, WifiManager.WIFI_STATE_ENABLING -> enabled = true
                    WifiManager.WIFI_STATE_DISABLED, WifiManager.WIFI_STATE_DISABLING -> enabled = false
                    else -> enabled = runCatching { wifiManager?.isWifiEnabled == true }.getOrDefault(enabled)
                }
            }
        }
        val filter = IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION)
        runCatching { context.registerReceiver(receiver, filter) }
        enabled = runCatching { wifiManager?.isWifiEnabled == true }.getOrDefault(false)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    return enabled
}

@Composable
internal fun rememberQuickWifiSsid(
    active: Boolean,
    isWifiConnected: Boolean,
    apiLabel: String,
    refreshKey: Int = 0
): String? {
    var rootSsid by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(active, isWifiConnected, apiLabel, refreshKey) {
        if (!active || !isWifiConnected) {
            if (!isWifiConnected) rootSsid = null
            return@LaunchedEffect
        }
        if (apiLabel.isNotBlank() && apiLabel != "Wi-Fi" && apiLabel != "<unknown ssid>") {
            rootSsid = apiLabel
            return@LaunchedEffect
        }
        val resolved = withContext(Dispatchers.IO) {
            val statusOut = AZenithIpcClient.getWifiStateJson()?.let { raw ->
                runCatching { JSONObject(raw).optString("status").lines() }.getOrNull()
            } ?: Shell.cmd("cmd wifi status 2>/dev/null").exec().out
            val fromCmd = statusOut.firstNotNullOfOrNull { line ->
                Regex("Wifi is connected to \"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1)
            }?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
            if (fromCmd != null) return@withContext fromCmd

            val dumpOut = Shell.cmd("dumpsys wifi 2>/dev/null | grep -m1 'mWifiInfo SSID:'").exec().out
            dumpOut.firstNotNullOfOrNull { line ->
                Regex("SSID:\\s*\"?([^\",]+)\"?").find(line)?.groupValues?.getOrNull(1)?.trim()
            }?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
        }
        rootSsid = resolved
    }

    return rootSsid
}

@Composable
internal fun rememberQuickBluetoothEnabled(
    context: Context,
    bluetoothManager: BluetoothManager?
): Boolean {
    var enabled by remember(bluetoothManager) {
        mutableStateOf(runCatching { bluetoothManager?.adapter?.isEnabled == true }.getOrDefault(false))
    }

    DisposableEffect(context, bluetoothManager) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val state = intent?.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                when (state) {
                    BluetoothAdapter.STATE_ON, BluetoothAdapter.STATE_TURNING_ON -> enabled = true
                    BluetoothAdapter.STATE_OFF, BluetoothAdapter.STATE_TURNING_OFF -> enabled = false
                    else -> enabled = runCatching { bluetoothManager?.adapter?.isEnabled == true }.getOrDefault(enabled)
                }
            }
        }
        val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        runCatching { context.registerReceiver(receiver, filter) }
        enabled = runCatching { bluetoothManager?.adapter?.isEnabled == true }.getOrDefault(false)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    return enabled
}

internal data class BondedBtDevice(
    val mac: String,
    val factoryName: String?,
    val customAlias: String?
) {
    val displayName: String
        get() = customAlias?.takeIf { it.isNotBlank() }
            ?: factoryName?.takeIf { it.isNotBlank() }
            ?: mac

    fun matchesName(candidate: String): Boolean {
        val norm = candidate.trim()
        if (norm.isEmpty()) return false
        return norm.equals(factoryName?.trim(), ignoreCase = true) ||
            norm.equals(customAlias?.trim(), ignoreCase = true)
    }
}

private val BT_CONFIG_PATHS = listOf(
    "/data/misc/bluedroid/bt_config.conf",
    "/data/misc/bluedroid/bt_config.bak"
)

private val BT_MAC_REGEX = Regex("([0-9A-Fa-f]{2}(?::[0-9A-Fa-f]{2}){5})")

/**
 * Reads all paired/bonded Bluetooth devices (Classic + BLE, online or offline) from Bluedroid's
 * `bt_config.conf`, preferring user-defined `Alias` over factory `Name`. Never reads or logs keys.
 */
@SuppressLint("MissingPermission")
internal suspend fun loadBondedBluetoothDevices(
    bluetoothManager: BluetoothManager? = null
): List<BondedBtDevice> = withContext(Dispatchers.IO) {
    val byMac = LinkedHashMap<String, BondedBtDevice>()

    // 1. Parse Bluedroid bt_config.conf (works without runtime BT permission; includes offline devices).
    for (path in BT_CONFIG_PATHS) {
        val parsed = runCatching {
            SuFileInputStream.open(path).bufferedReader().useLines { lines ->
                val list = mutableListOf<BondedBtDevice>()
                var curMac: String? = null
                var curName: String? = null
                var curAlias: String? = null
                var curBonded = false

                fun flushSection() {
                    val mac = curMac
                    if (mac != null && curBonded) {
                        list.add(BondedBtDevice(mac = mac, factoryName = curName, customAlias = curAlias))
                    }
                    curMac = null
                    curName = null
                    curAlias = null
                    curBonded = false
                }

                for (raw in lines) {
                    val line = raw.trim()
                    if (line.isEmpty() || line.startsWith("#")) continue
                    if (line.startsWith("[") && line.endsWith("]")) {
                        flushSection()
                        val section = line.substring(1, line.length - 1).trim()
                        if (BT_MAC_REGEX.matches(section)) {
                            curMac = section.uppercase(Locale.US)
                        }
                        continue
                    }
                    if (curMac == null) continue
                    val eq = line.indexOf('=')
                    if (eq <= 0) continue
                    val key = line.substring(0, eq).trim()
                    when (key) {
                        "Name" -> curName = line.substring(eq + 1).trim().takeIf { it.isNotEmpty() }
                        "Alias", "FriendlyName", "DevName" -> {
                            val v = line.substring(eq + 1).trim().takeIf { it.isNotEmpty() }
                            if (v != null) curAlias = v
                        }
                        "LinkKey", "LE_KEY_PENC", "LE_KEY_PID", "LE_KEY_LENC", "LE_KEY_LID", "LE_KEY_PCSRK" -> {
                            curBonded = true
                        }
                    }
                }
                flushSection()
                list
            }
        }.getOrNull()

        if (!parsed.isNullOrEmpty()) {
            for (d in parsed) {
                byMac[d.mac] = d
            }
            break
        }
    }

    // 2. Enrich custom aliases from Android BluetoothAdapter.bondedDevices (API 30+ device.alias).
    runCatching {
        bluetoothManager?.adapter?.bondedDevices?.forEach { dev ->
            val mac = dev.address?.uppercase(Locale.US) ?: return@forEach
            val apiName = dev.name?.trim()?.takeIf { it.isNotEmpty() }
            val apiAlias = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                dev.alias?.trim()?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val existing = byMac[mac]
            val resolvedAlias = apiAlias?.takeIf { !it.equals(apiName, ignoreCase = true) }
                ?: existing?.customAlias
                ?: apiAlias
            byMac[mac] = BondedBtDevice(
                mac = mac,
                factoryName = existing?.factoryName ?: apiName,
                customAlias = resolvedAlias
            )
        }
    }

    // 3. Enrich / fallback from `dumpsys bluetooth_manager` (Bonded devices + Alias lines).
    val out = AZenithIpcClient.getBluetoothManagerDump()?.lines()
        ?: Shell.cmd("dumpsys bluetooth_manager 2>/dev/null").exec().out
    val bondedLineRegex = Regex("([0-9A-Fa-f]{2}(?::[0-9A-Fa-f]{2}){5})\\s+\\[[^]]*]\\s+(.+)$")
    val aliasLineRegex = Regex("([0-9A-Fa-f]{2}(?::[0-9A-Fa-f]{2}){5}).*?(?:alias|Alias)\\s*[:=]\\s*\"?([^\",}\\]]+)\"?")
    var inBonded = false
    for (raw in out) {
        val line = raw.trim()
        aliasLineRegex.find(line)?.let { am ->
            val mac = am.groupValues[1].uppercase(Locale.US)
            val alias = am.groupValues[2].trim().takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            if (alias != null) {
                val existing = byMac[mac]
                if (existing != null && existing.customAlias.isNullOrBlank()) {
                    byMac[mac] = existing.copy(customAlias = alias)
                }
            }
        }
        if (line.startsWith("Bonded devices:")) {
            inBonded = true
            continue
        }
        if (inBonded) {
            val m = bondedLineRegex.find(line)
            if (m != null) {
                val mac = m.groupValues[1].uppercase(Locale.US)
                val name = m.groupValues[2].trim().takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                if (name != null) {
                    val existing = byMac[mac]
                    if (existing == null) {
                        byMac[mac] = BondedBtDevice(mac = mac, factoryName = name, customAlias = null)
                    } else if (existing.customAlias.isNullOrBlank() && !name.equals(existing.factoryName, ignoreCase = true)) {
                        byMac[mac] = existing.copy(customAlias = name)
                    }
                }
            } else if (line.isEmpty() || !line.contains(":")) {
                inBonded = false
            }
        }
    }

    byMac.values.toList()
}

internal suspend fun loadConnectedBluetoothMacs(): Set<String> = withContext(Dispatchers.IO) {
    val out = AZenithIpcClient.getBluetoothManagerDump()?.lines()
        ?: Shell.cmd("dumpsys bluetooth_manager 2>/dev/null").exec().out
    val connected = LinkedHashSet<String>()
    for (raw in out) {
        val line = raw.trim()
        if (line.contains("STATE_CONNECTED", ignoreCase = true) ||
            line.contains("CurState=Connected", ignoreCase = true) ||
            line.contains("Connected: true", ignoreCase = true) ||
            line.contains("connectionState: 2", ignoreCase = true) ||
            line.contains("mCurrentState: Connected", ignoreCase = true) ||
            (line.contains("ActiveDevice", ignoreCase = true) && !line.contains("null", ignoreCase = true))
        ) {
            BT_MAC_REGEX.findAll(line).forEach { m ->
                connected.add(m.groupValues[1].uppercase(Locale.US))
            }
        }
    }
    connected
}

@Composable
internal fun rememberQuickConnectedBluetoothNames(
    active: Boolean,
    isBtOn: Boolean,
    audioEndpoints: List<QuickBluetoothEndpoint>,
    inputDevices: List<QuickInputDevice> = emptyList()
): List<String> {
    val context = LocalContext.current
    val btManager = remember(context) { context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager }
    var aclTick by remember { mutableIntStateOf(0) }
    var bondedDevices by remember { mutableStateOf<List<BondedBtDevice>>(emptyList()) }
    var connectedMacs by remember { mutableStateOf<Set<String>>(emptySet()) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                aclTick++
            }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        runCatching { context.registerReceiver(receiver, filter) }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    LaunchedEffect(active, isBtOn, aclTick) {
        if (!isBtOn) {
            connectedMacs = emptySet()
            return@LaunchedEffect
        }
        if (!active) return@LaunchedEffect
        bondedDevices = loadBondedBluetoothDevices(btManager)
        connectedMacs = loadConnectedBluetoothMacs()
    }

    return remember(audioEndpoints, inputDevices, bondedDevices, connectedMacs, isBtOn) {
        if (!isBtOn) return@remember emptyList()
        val resolved = LinkedHashSet<String>()

        // 1. Active Bluetooth audio endpoints first (Android API 30+ productName carries custom alias).
        for (ep in audioEndpoints) {
            val rawName = ep.name.trim()
            if (rawName.isBlank() || rawName == "Bluetooth Audio") continue
            val matched = bondedDevices.firstOrNull { it.matchesName(rawName) }
            resolved.add(matched?.customAlias?.takeIf { it.isNotBlank() } ?: rawName)
        }

        // 2. Connected MACs from dumpsys -> prefer custom alias; avoid duplicating an audio endpoint.
        for (dev in bondedDevices) {
            if (connectedMacs.contains(dev.mac)) {
                val alreadyAddedByAudio = audioEndpoints.any { dev.matchesName(it.name) }
                if (!alreadyAddedByAudio) {
                    resolved.add(dev.displayName)
                }
            }
        }

        // 3. Connected input devices (e.g. Bluetooth gamepads/keyboards/mice) that match a bonded BT device.
        for (input in inputDevices) {
            val matched = bondedDevices.firstOrNull { it.matchesName(input.name) }
            if (matched != null) {
                resolved.add(matched.displayName)
            }
        }

        resolved.toList().ifEmpty {
            audioEndpoints.map { it.name }.filter { it.isNotBlank() }.distinct()
        }
    }
}

internal enum class QuickInputKind {
    Controller, Keyboard, Mouse, Touchpad, Stylus, Generic
}

internal data class QuickInputDevice(
    val id: Int,
    val name: String,
    val kind: QuickInputKind
)

internal fun QuickInputKind.labelRes(): Int = when (this) {
    QuickInputKind.Controller -> R.string.quick_settings_gamepad
    QuickInputKind.Keyboard -> R.string.quick_settings_input_keyboard
    QuickInputKind.Mouse -> R.string.quick_settings_input_mouse
    QuickInputKind.Touchpad -> R.string.quick_settings_input_touchpad
    QuickInputKind.Stylus -> R.string.quick_settings_input_stylus
    QuickInputKind.Generic -> R.string.quick_settings_input_other
}

internal fun quickInputKind(sources: Int): QuickInputKind = when {
    (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
        (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK -> QuickInputKind.Controller
    (sources and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD -> QuickInputKind.Keyboard
    (sources and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE -> QuickInputKind.Mouse
    (sources and InputDevice.SOURCE_TOUCHPAD) == InputDevice.SOURCE_TOUCHPAD -> QuickInputKind.Touchpad
    (sources and InputDevice.SOURCE_STYLUS) == InputDevice.SOURCE_STYLUS -> QuickInputKind.Stylus
    else -> QuickInputKind.Generic
}

@Composable
internal fun rememberQuickInputDevices(manager: InputManager?): List<QuickInputDevice> {
    var devices by remember(manager) { mutableStateOf(emptyList<QuickInputDevice>()) }
    DisposableEffect(manager) {
        if (manager == null) {
            onDispose { }
        } else {
            fun refresh() {
                devices = runCatching {
                    manager.inputDeviceIds.toList()
                        .mapNotNull { id -> InputDevice.getDevice(id)?.takeIf { !it.isVirtual } }
                        .map { device ->
                            QuickInputDevice(
                                id = device.id,
                                name = device.name.orEmpty(),
                                kind = quickInputKind(device.sources),
                            )
                        }
                        .sortedWith(compareBy({ it.kind.ordinal }, { it.name }))
                }.getOrDefault(emptyList())
            }
            val listener = object : InputManager.InputDeviceListener {
                override fun onInputDeviceAdded(deviceId: Int) = refresh()
                override fun onInputDeviceChanged(deviceId: Int) = refresh()
                override fun onInputDeviceRemoved(deviceId: Int) = refresh()
            }
            runCatching { manager.registerInputDeviceListener(listener, null) }
            refresh()
            onDispose { runCatching { manager.unregisterInputDeviceListener(listener) } }
        }
    }
    return devices
}

internal val GAMESPACE_PRESET_KEY_COLORS = listOf(
    0xFFF44336.toInt() to "Crimson",
    0xFFE91E63.toInt() to "Sakura",
    0xFF9C27B0.toInt() to "Orchid",
    0xFF673AB7.toInt() to "Iris",
    0xFF3F51B5.toInt() to "Indigo",
    0xFF2196F3.toInt() to "Azure",
    0xFF00BCD4.toInt() to "Cyan",
    0xFF009688.toInt() to "Teal",
    0xFF4FAF50.toInt() to "Emerald",
    0xFFFFEB3B.toInt() to "Solar",
    0xFFFFC107.toInt() to "Amber",
    0xFFFF9800.toInt() to "Tangerine",
    0xFF795548.toInt() to "Mocha",
    0xFF607D8F.toInt() to "Slate",
    0xFFFF9CA8.toInt() to "Blossom"
)

@Composable
internal fun rememberClock(): String {
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            delay(10_000)
        }
    }
    return remember(now) { now.format(DateTimeFormatter.ofPattern("HH:mm")) }
}

data class BatteryState(
    val level: Int,
    val isCharging: Boolean,
    val temperatureC: Float? = null
) {
    val first: Int get() = level
    val second: Boolean get() = isCharging
}

@Composable
internal fun rememberBatteryState(): BatteryState {
    val context = LocalContext.current
    var state by remember { mutableStateOf(readBattery(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            state = readBattery(context)
            delay(10_000)
        }
    }
    return state
}

internal fun readBattery(context: Context): BatteryState {
    var level = 0
    var charging = false
    var tempC: Float? = null

    try {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (intent != null) {
            val rawLevel = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (rawLevel >= 0 && scale > 0) {
                level = (rawLevel * 100) / scale
            }
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            val rawTemp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            if (rawTemp != Int.MIN_VALUE && rawTemp > -500 && rawTemp < 1500) {
                tempC = rawTemp / 10f
            }
        }
    } catch (_: Exception) {}

    if (level <= 0) {
        val manager = context.getSystemService(BatteryManager::class.java)
        if (manager != null) {
            level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
            val status = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS)
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
        }
    }

    if (tempC == null) {
        try {
            val sysfs = File("/sys/class/power_supply/battery/temp")
            if (sysfs.canRead()) {
                val raw = sysfs.readText().trim().toIntOrNull()
                if (raw != null) {
                    tempC = if (raw > 1000) raw / 1000f else raw / 10f
                }
            }
        } catch (_: Exception) {}
    }

    return BatteryState(level = level, isCharging = charging, temperatureC = tempC)
}

@Composable
internal fun rememberRamState(): Pair<Float, String> {
    val context = LocalContext.current
    var state by remember { mutableStateOf(readRam(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            state = readRam(context)
            delay(15_000)
        }
    }
    return state
}

internal fun readRam(context: Context): Pair<Float, String> {
    val am = context.getSystemService(ActivityManager::class.java) ?: return 0.5f to "—"
    val info = ActivityManager.MemoryInfo()
    am.getMemoryInfo(info)
    if (info.totalMem <= 0L) return 0.5f to "—"
    val used = (info.totalMem - info.availMem).coerceAtLeast(0L)
    val fraction = (used.toFloat() / info.totalMem.toFloat()).coerceIn(0f, 1f)
    val usedGb = used.toDouble() / (1024.0 * 1024.0 * 1024.0)
    return fraction to String.format(Locale.US, "%.1fG", usedGb)
}
