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

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package zx.azenith.ui.gamespace

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.provider.Settings
import android.util.Xml
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DisplaySettings
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkWifi1Bar
import androidx.compose.material.icons.rounded.NetworkWifi2Bar
import androidx.compose.material.icons.rounded.NetworkWifi3Bar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SignalWifi0Bar
import androidx.compose.material.icons.rounded.SignalWifi4Bar
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.io.SuFileInputStream
import org.json.JSONObject
import zx.azenith.ipc.AZenithIpcClient
import java.util.Locale
import org.xmlpull.v1.XmlPullParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import zx.azenith.R
import zx.azenith.ui.component.DialogSpec
import zx.azenith.ui.component.HorizontalNav
import zx.azenith.ui.component.gamepadFocusOutline
import zx.azenith.ui.util.AudioUtil

internal data class QuickWifiEntry(
    val ssid: String,
    val networkId: Int? = null,
    val rssi: Int? = null,
    val frequencyMhz: Int? = null,
    val isSecured: Boolean = false,
    val securityType: String = "wpa2",
    val isConnected: Boolean = false
)

private fun QuickWifiEntry.bandLabel(): String? = when (frequencyMhz) {
    in 2400..2500 -> "2.4 GHz"
    in 4900..5900 -> "5 GHz"
    in 5925..7125 -> "6 GHz"
    else -> null
}

internal data class QuickBtDeviceEntry(
    val name: String,
    val mac: String,
    val isConnected: Boolean
)

private fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

private suspend fun loadWifiEntries(connectedSsid: String?): List<QuickWifiEntry> = withContext(Dispatchers.IO) {
    val ipcWifiObj = AZenithIpcClient.getWifiStateJson()?.let { raw ->
        runCatching { JSONObject(raw) }.getOrNull()
    }

    // 1. Read saved networks ONLY as metadata lookup (networkId + security) for in-range networks.
    val savedBySsid = LinkedHashMap<String, Pair<Int, String>>()
    val savedOut = ipcWifiObj?.optString("networks")?.lines()
        ?: Shell.cmd("cmd wifi list-networks 2>/dev/null").exec().out
    val savedRegex = Regex("^(\\d+)\\s+(.+?)\\s{2,}(\\S+)\\s*$")
    for (raw in savedOut) {
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("Network Id", ignoreCase = true)) continue
        val m = savedRegex.find(line)
        if (m != null) {
            val id = m.groupValues[1].toIntOrNull() ?: continue
            val ssid = m.groupValues[2].trim().removeSurrounding("\"")
            val sec = m.groupValues[3].trim().lowercase(Locale.US)
            if (ssid.isNotBlank()) {
                savedBySsid[ssid] = id to sec
            }
        }
    }

    // 2. Read live connected SSID + RSSI + Frequency directly from `cmd wifi status` FIRST
    // so a stale `connectedSsid` parameter can never shadow a freshly switched network.
    val statusOut = ipcWifiObj?.optString("status")?.lines()
        ?: Shell.cmd("cmd wifi status 2>/dev/null").exec().out
    var liveConnectedSsid: String? = null
    var liveConnectedRssi: Int? = null
    var liveConnectedFreq: Int? = null
    for (line in statusOut) {
        if (liveConnectedSsid == null) {
            Regex("Wifi is connected to \"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1)
                ?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
                ?.let { liveConnectedSsid = it }
        }
        if (liveConnectedRssi == null) {
            Regex("RSSI:\\s*(-?\\d+)").find(line)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?.takeIf { it in -127..-1 }
                ?.let { liveConnectedRssi = it }
        }
        if (liveConnectedFreq == null) {
            Regex("Frequency:\\s*(\\d+)").find(line)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?.takeIf { it in 2400..7200 }
                ?.let { liveConnectedFreq = it }
        }
    }
    if (liveConnectedSsid == null) {
        liveConnectedSsid = connectedSsid?.takeIf { it.isNotBlank() && it != "Wi-Fi" && it != "<unknown ssid>" }
    }

    // 3. Parse ONLY actually nearby / in-range networks from live scan results.
    val entriesBySsid = LinkedHashMap<String, QuickWifiEntry>()

    fun recordScanEntry(ssid: String, rssi: Int?, freqMhz: Int?, flags: String) {
        val cleanSsid = ssid.trim().removeSurrounding("\"")
        if (cleanSsid.isBlank() || cleanSsid == "<hidden>" || cleanSsid == "<unknown ssid>") return
        val isWpa3 = flags.contains("SAE", ignoreCase = true) || flags.contains("WPA3", ignoreCase = true)
        val isSecured = isWpa3 || flags.contains("WPA", ignoreCase = true) || flags.contains("WEP", ignoreCase = true) || flags.contains("EAP", ignoreCase = true)
        val secType = when {
            isWpa3 -> "wpa3"
            isSecured -> "wpa2"
            else -> "open"
        }
        val saved = savedBySsid[cleanSsid]
        val isConn = !liveConnectedSsid.isNullOrBlank() && cleanSsid == liveConnectedSsid
        val effectiveRssi = if (isConn && liveConnectedRssi != null) liveConnectedRssi else rssi
        val effectiveFreq = if (isConn && liveConnectedFreq != null) liveConnectedFreq else freqMhz
        val existing = entriesBySsid[cleanSsid]
        if (existing == null || (effectiveRssi != null && (existing.rssi == null || effectiveRssi > existing.rssi))) {
            entriesBySsid[cleanSsid] = QuickWifiEntry(
                ssid = cleanSsid,
                networkId = saved?.first,
                rssi = effectiveRssi,
                frequencyMhz = effectiveFreq ?: existing?.frequencyMhz,
                isSecured = isSecured || (saved != null && !saved.second.contains("open") && !saved.second.contains("none")),
                securityType = secType,
                isConnected = isConn
            )
        }
    }

    // Primary: `cmd wifi list-scan-results`
    // AOSP columns: BSSID  Frequency  RSSI  Age(sec)  SSID  Flags
    val scanOut = ipcWifiObj?.optString("scan")?.lines()
        ?: Shell.cmd("cmd wifi list-scan-results 2>/dev/null").exec().out
    val scanPrefixRegex = Regex("^([0-9a-fA-F:]{17})\\s+(\\d+)\\s+(-?\\d+)\\s+([0-9.]+)\\s+(.*)$")
    for (raw in scanOut) {
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("BSSID", ignoreCase = true)) continue
        val m = scanPrefixRegex.find(line) ?: continue
        val freqMhz = m.groupValues[2].toIntOrNull()?.takeIf { it in 2400..7200 }
        val rssi = m.groupValues[3].toIntOrNull()?.takeIf { it in -127..-1 }
        val ageSec = m.groupValues[4].toDoubleOrNull()
        if (ageSec != null && ageSec > 120.0) continue
        val rest = m.groupValues[5].trim()
        val flagsIdx = rest.indexOf('[')
        val ssidPart = if (flagsIdx >= 0) rest.substring(0, flagsIdx).trim() else rest
        val flagsPart = if (flagsIdx >= 0) rest.substring(flagsIdx).trim() else ""
        recordScanEntry(ssidPart, rssi, freqMhz, flagsPart)
    }

    // Fallback: `wpa_cli -i wlan0 scan_results` (tab-separated: bssid \t freq \t rssi \t flags \t ssid)
    if (entriesBySsid.isEmpty()) {
        val wpaOut = ipcWifiObj?.optString("wpaScan")?.takeIf { it.isNotBlank() }?.lines()
            ?: Shell.cmd("wpa_cli -i wlan0 scan_results 2>/dev/null").exec().out
        for (raw in wpaOut) {
            val parts = raw.split('\t')
            if (parts.size < 5) continue
            val freqMhz = parts[1].trim().toIntOrNull()?.takeIf { it in 2400..7200 }
            val rssi = parts[2].trim().toIntOrNull()?.takeIf { it in -127..-1 }
            val flags = parts[3].trim()
            val ssid = parts.subList(4, parts.size).joinToString("\t").trim()
            recordScanEntry(ssid, rssi, freqMhz, flags)
        }
    }

    // Ensure currently connected SSID is always present at top with live RSSI & band.
    val activeSsid = liveConnectedSsid
    if (!activeSsid.isNullOrBlank()) {
        val existing = entriesBySsid[activeSsid]
        if (existing == null) {
            entriesBySsid[activeSsid] = QuickWifiEntry(
                ssid = activeSsid,
                networkId = savedBySsid[activeSsid]?.first,
                rssi = liveConnectedRssi,
                frequencyMhz = liveConnectedFreq,
                isConnected = true
            )
        } else {
            entriesBySsid[activeSsid] = existing.copy(
                rssi = liveConnectedRssi ?: existing.rssi,
                frequencyMhz = liveConnectedFreq ?: existing.frequencyMhz,
                isConnected = true
            )
        }
    }

    entriesBySsid.values.sortedWith(
        compareByDescending<QuickWifiEntry> { it.isConnected }
            .thenByDescending { it.rssi ?: Int.MIN_VALUE }
            .thenBy { it.ssid.lowercase(Locale.US) }
    )
}

private suspend fun readConnectedWifiSsid(): String? = withContext(Dispatchers.IO) {
    val statusOut = AZenithIpcClient.getWifiStateJson()?.let { raw ->
        runCatching { JSONObject(raw).optString("status").lines() }.getOrNull()
    } ?: Shell.cmd("cmd wifi status 2>/dev/null").exec().out
    statusOut.firstNotNullOfOrNull { line ->
        Regex("Wifi is connected to \"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1)
    }?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
}

private data class SavedWifiCred(
    val security: String,
    val psk: String?
)

private val WIFI_CONFIG_STORE_PATHS = listOf(
    "/data/misc/apexdata/com.android.wifi/WifiConfigStore.xml",
    "/data/misc/wifi/WifiConfigStore.xml"
)

/**
 * Looks up a saved network's security type and passphrase in memory from Android's
 * WifiConfigStore.xml so `cmd wifi connect-network` can switch to it natively via WifiService.
 * Never logs or persists the passphrase.
 */
private fun readSavedWifiCredentials(targetSsid: String): SavedWifiCred? {
    for (path in WIFI_CONFIG_STORE_PATHS) {
        val result = runCatching {
            SuFileInputStream.open(path).use { stream ->
                val parser = Xml.newPullParser()
                parser.setInput(stream, "UTF-8")
                var inWifiConfig = false
                var curSsid: String? = null
                var curPsk: String? = null
                var curConfigKey: String? = null

                var eventType = parser.eventType
                while (eventType != XmlPullParser.END_DOCUMENT) {
                    when (eventType) {
                        XmlPullParser.START_TAG -> {
                            when (parser.name) {
                                "WifiConfiguration" -> {
                                    inWifiConfig = true
                                    curSsid = null
                                    curPsk = null
                                    curConfigKey = null
                                }
                                "string" -> if (inWifiConfig) {
                                    when (parser.getAttributeValue(null, "name")) {
                                        "SSID" -> curSsid = parser.nextText().trim().removeSurrounding("\"")
                                        "PreSharedKey" -> curPsk = parser.nextText().trim().removeSurrounding("\"")
                                        "ConfigKey" -> curConfigKey = parser.nextText().trim()
                                    }
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            if (parser.name == "WifiConfiguration" && inWifiConfig) {
                                inWifiConfig = false
                                if (curSsid == targetSsid) {
                                    val keyUpper = curConfigKey.orEmpty().uppercase(Locale.US)
                                    val security = when {
                                        keyUpper.endsWith("SAE") -> "wpa3"
                                        keyUpper.endsWith("OWE") -> "owe"
                                        keyUpper.endsWith("NONE") -> "open"
                                        else -> "wpa2"
                                    }
                                    return@use SavedWifiCred(
                                        security = security,
                                        psk = curPsk?.takeIf { it.isNotEmpty() }
                                    )
                                }
                            }
                        }
                    }
                    eventType = parser.next()
                }
                null
            }
        }.getOrNull()
        if (result != null) return result
    }
    return null
}

private suspend fun connectWifiEntry(entry: QuickWifiEntry) =
    withContext(Dispatchers.IO) {
        if (AZenithIpcClient.connectWifi(entry.ssid, entry.isSecured, entry.networkId ?: -1)) {
            return@withContext
        }
        val quotedSsid = shellQuote(entry.ssid)
        val saved = readSavedWifiCredentials(entry.ssid)
        when {
            saved != null && (saved.security == "open" || saved.security == "owe") -> {
                Shell.cmd("cmd wifi connect-network $quotedSsid ${saved.security} >/dev/null 2>&1").submit()
            }
            saved != null && !saved.psk.isNullOrEmpty() -> {
                Shell.cmd(
                    "cmd wifi connect-network $quotedSsid ${saved.security} ${shellQuote(saved.psk)} >/dev/null 2>&1"
                ).submit()
            }
            !entry.isSecured -> {
                Shell.cmd("cmd wifi connect-network $quotedSsid open >/dev/null 2>&1").submit()
            }
            entry.networkId != null -> {
                Shell.cmd(
                    "wpa_cli -i wlan0 enable_network ${entry.networkId} >/dev/null 2>&1; " +
                        "wpa_cli -i wlan0 select_network ${entry.networkId} >/dev/null 2>&1"
                ).submit()
            }
        }
    }

private suspend fun loadPairedBluetoothEntries(
    bluetoothManager: BluetoothManager?,
    audioEndpoints: List<QuickBluetoothEndpoint>,
    inputDevices: List<QuickInputDevice>
): List<QuickBtDeviceEntry> = withContext(Dispatchers.IO) {
    val bonded = loadBondedBluetoothDevices(bluetoothManager)
    val connectedMacs = loadConnectedBluetoothMacs()

    val entries = bonded.map { dev ->
        val connectedByMac = connectedMacs.contains(dev.mac)
        val matchedAudio = audioEndpoints.firstOrNull { dev.matchesName(it.name) }
        val connectedByInput = inputDevices.any { dev.matchesName(it.name) }
        val preferredName = dev.customAlias?.takeIf { it.isNotBlank() }
            ?: matchedAudio?.name?.takeIf { it.isNotBlank() && it != "Bluetooth Audio" }
            ?: dev.displayName
        QuickBtDeviceEntry(
            name = preferredName,
            mac = dev.mac,
            isConnected = connectedByMac || matchedAudio != null || connectedByInput
        )
    }.toMutableList()

    // Include any active audio endpoint not matched in bonded list.
    for (ep in audioEndpoints) {
        val rawName = ep.name.trim()
        if (rawName.isBlank() || rawName == "Bluetooth Audio") continue
        if (bonded.none { it.matchesName(rawName) } && entries.none { it.name.equals(rawName, ignoreCase = true) }) {
            entries.add(QuickBtDeviceEntry(name = rawName, mac = "", isConnected = true))
        }
    }

    entries.sortedWith(
        compareByDescending<QuickBtDeviceEntry> { it.isConnected }
            .thenBy { it.name.lowercase(Locale.US) }
    )
}

@SuppressLint("MissingPermission")
private suspend fun toggleBluetoothDeviceConnection(
    context: Context,
    bluetoothManager: BluetoothManager?,
    mac: String,
    connect: Boolean
): Boolean {
    if (mac.isBlank()) return false
    val adapter: BluetoothAdapter = bluetoothManager?.adapter ?: return false
    val device: BluetoothDevice = runCatching { adapter.getRemoteDevice(mac) }.getOrNull() ?: return false
    val methodName = if (connect) "connect" else "disconnect"

    // Try A2DP and HEADSET profile proxies first (covers audio & headsets when permitted).
    for (profileId in intArrayOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET)) {
        val proxy = withTimeoutOrNull(1500L) {
            suspendCancellableCoroutine<BluetoothProfile?> { cont ->
                val listener = object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                        if (cont.isActive) cont.resume(proxy)
                    }
                    override fun onServiceDisconnected(profile: Int) = Unit
                }
                val ok = runCatching { adapter.getProfileProxy(context, listener, profileId) }.getOrDefault(false)
                if (!ok && cont.isActive) cont.resume(null)
            }
        }
        if (proxy != null) {
            val invoked = runCatching {
                val method = proxy.javaClass.getMethod(methodName, BluetoothDevice::class.java)
                (method.invoke(proxy, device) as? Boolean) ?: true
            }.getOrDefault(false)
            runCatching { adapter.closeProfileProxy(profileId, proxy) }
            if (invoked) return true
        }
    }

    return false
}

@Composable
internal fun QuickSettingsWifiDialog(
    visible: Boolean,
    isWifiOn: Boolean,
    connectedSsid: String?,
    onToggleWifi: (Boolean) -> Unit,
    onWifiConnected: (String) -> Unit = {},
    onDismiss: () -> Unit,
    sharedKey: String
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val wifiManager = remember(context) {
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    }
    var entries by remember { mutableStateOf<List<QuickWifiEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var isSettlingWifi by remember { mutableStateOf(false) }
    var wasWifiOn by remember { mutableStateOf(isWifiOn) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var busySsid by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(visible, isWifiOn, refreshTick) {
        if (!visible) return@LaunchedEffect
        if (!isWifiOn) {
            wasWifiOn = false
            isSettlingWifi = false
            entries = emptyList()
            isLoading = false
            return@LaunchedEffect
        }
        val justTurnedOn = !wasWifiOn
        wasWifiOn = true
        val radioNotReady = runCatching {
            wifiManager?.wifiState != WifiManager.WIFI_STATE_ENABLED
        }.getOrDefault(false)

        if (justTurnedOn || radioNotReady) {
            // Keep loading spinner visible and hide Available Networks while Wi-Fi radio settles.
            isSettlingWifi = true
            isLoading = true
            entries = emptyList()

            for (attempt in 0 until 20) {
                val ready = runCatching {
                    wifiManager?.wifiState == WifiManager.WIFI_STATE_ENABLED
                }.getOrDefault(true)
                if (ready) break
                delay(300L)
            }

            withContext(Dispatchers.IO) {
                if (!AZenithIpcClient.triggerWifiScan()) {
                    Shell.cmd("cmd wifi start-scan 2>/dev/null").exec()
                }
            }
            delay(1800L)
            var loaded = loadWifiEntries(connectedSsid)
            if (loaded.isEmpty()) {
                delay(1200L)
                loaded = loadWifiEntries(connectedSsid)
            }
            entries = loaded
            loaded.firstOrNull { it.isConnected }?.let { onWifiConnected(it.ssid) }
            isSettlingWifi = false
            isLoading = false
        } else {
            isLoading = entries.isEmpty()
            val loaded = loadWifiEntries(connectedSsid)
            entries = loaded
            loaded.firstOrNull { it.isConnected }?.let { onWifiConnected(it.ssid) }
            isLoading = false
        }
    }

    // Quietly refresh list when connected SSID changes after Wi-Fi has settled.
    LaunchedEffect(connectedSsid) {
        if (visible && isWifiOn && !isSettlingWifi) {
            entries = loadWifiEntries(connectedSsid)
        }
    }

    // Clear connecting state immediately once the target SSID reports connected.
    LaunchedEffect(connectedSsid, entries, busySsid) {
        val target = busySsid ?: return@LaunchedEffect
        if (connectedSsid == target || entries.any { it.ssid == target && it.isConnected }) {
            busySsid = null
        }
    }

    val startConnectWifi: (QuickWifiEntry) -> Unit = { entry ->
        busySsid = entry.ssid
        scope.launch {
            connectWifiEntry(entry)
            // Poll briefly until Wi-Fi links up (exits immediately once connected).
            for (attempt in 0 until 15) {
                delay(400L)
                if (busySsid != entry.ssid) break
                val live = readConnectedWifiSsid()
                if (live == entry.ssid) {
                    entries = loadWifiEntries(live)
                    onWifiConnected(live)
                    busySsid = null
                    break
                }
            }
            if (busySsid == entry.ssid) {
                busySsid = null
                refreshTick++
            }
        }
    }

    // Trigger a fresh hardware scan when opening while Wi-Fi is already enabled & settled.
    LaunchedEffect(visible, isWifiOn, isSettlingWifi) {
        if (!visible || !isWifiOn || isSettlingWifi) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            if (!AZenithIpcClient.triggerWifiScan()) {
                Shell.cmd("cmd wifi start-scan 2>/dev/null").exec()
            }
        }
        delay(1500L)
        if (visible && isWifiOn && !isSettlingWifi) {
            entries = loadWifiEntries(connectedSsid)
        }
    }

    GameSpaceDialog(
        visible = visible,
        overlayTag = "QuickSettingsWifiDialog",
        onDismiss = onDismiss,
        sharedKey = sharedKey,
        spec = DialogSpec(
            minWidth = 380.dp,
            maxWidth = 480.dp,
            cornerRadius = 28.dp,
            contentPadding = 20.dp
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isWifiOn) scheme.primaryContainer else scheme.surfaceContainerHighest,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isWifiOn) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                                contentDescription = null,
                                tint = if (isWifiOn) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.quick_settings_net_wifi),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isWifiOn) {
                        val refreshAction: () -> Unit = {
                            AudioUtil.playOk(context)
                            scope.launch(Dispatchers.IO) {
                                if (!AZenithIpcClient.triggerWifiScan()) {
                                    Shell.cmd("cmd wifi start-scan 2>/dev/null").exec()
                                }
                                delay(900L)
                                refreshTick++
                            }
                        }
                        IconButton(
                            onClick = refreshAction,
                            modifier = Modifier
                                .size(34.dp)
                                .gamepadFocusOutline(
                                    shape = CircleShape,
                                    register = true,
                                    horizontalNav = HorizontalNav.BLOCK_LEFT,
                                    onActivate = refreshAction
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    GameSpaceSwitch(
                        checked = isWifiOn,
                        onCheckedChange = { onToggleWifi(it) },
                        modifier = Modifier.gamepadFocusOutline(
                            shape = CircleShape,
                            register = true,
                            horizontalNav = if (isWifiOn) HorizontalNav.BLOCK_RIGHT else HorizontalNav.BLOCK_BOTH,
                            onActivate = { onToggleWifi(!isWifiOn) }
                        )
                    )
                }
            }

            // Body
            if (!isWifiOn) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.quick_settings_wifi_off_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant
                    )
                }
            } else if (isSettlingWifi || (isLoading && entries.isEmpty())) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularWavyProgressIndicator(
                        modifier = Modifier.size(34.dp),
                        color = scheme.primary
                    )
                }
            } else if (entries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.quick_settings_wifi_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant
                    )
                }
            } else {
                val connectedList = entries.filter { it.isConnected }
                val availableList = entries.filter { !it.isConnected }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (connectedList.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.quick_settings_connected_section).uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            ),
                            color = scheme.primary
                        )
                        connectedList.forEach { entry ->
                            WifiDeviceRow(
                                entry = entry,
                                isBusy = busySsid == entry.ssid,
                                onClick = {}
                            )
                        }
                    }

                    if (availableList.isNotEmpty()) {
                        if (connectedList.isNotEmpty()) Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.quick_settings_available_section).uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            ),
                            color = scheme.onSurfaceVariant
                        )
                        availableList.forEach { entry ->
                            WifiDeviceRow(
                                entry = entry,
                                isBusy = busySsid == entry.ssid,
                                onClick = {
                                    if (busySsid != null) return@WifiDeviceRow
                                    AudioUtil.playOk(context)
                                    if (entry.networkId != null || !entry.isSecured) {
                                        startConnectWifi(entry)
                                    } else {
                                        onDismiss()
                                        runCatching {
                                            context.startActivity(
                                                Intent(Settings.ACTION_WIFI_SETTINGS)
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val openWifiSystemSettings: () -> Unit = {
                    AudioUtil.playOk(context)
                    onDismiss()
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                TextButton(
                    onClick = openWifiSystemSettings,
                    modifier = Modifier.gamepadFocusOutline(
                        shape = CircleShape,
                        register = true,
                        horizontalNav = HorizontalNav.BLOCK_LEFT,
                        onActivate = openWifiSystemSettings
                    )
                ) {
                    Text(stringResource(R.string.quick_settings_more_settings))
                }
                val doneAction: () -> Unit = {
                    AudioUtil.playCancel(context)
                    onDismiss()
                }
                Button(
                    onClick = doneAction,
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    modifier = Modifier.gamepadFocusOutline(
                        shape = CircleShape,
                        register = true,
                        horizontalNav = HorizontalNav.BLOCK_RIGHT,
                        onActivate = doneAction
                    )
                ) {
                    Text(stringResource(R.string.quick_settings_done))
                }
            }
        }
    }
}

@Composable
private fun WifiDeviceRow(
    entry: QuickWifiEntry,
    isBusy: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val signalIcon = when {
        entry.rssi == null -> Icons.Rounded.Wifi
        entry.rssi >= -55 -> Icons.Rounded.SignalWifi4Bar
        entry.rssi >= -66 -> Icons.Rounded.NetworkWifi3Bar
        entry.rssi >= -77 -> Icons.Rounded.NetworkWifi2Bar
        entry.rssi >= -88 -> Icons.Rounded.NetworkWifi1Bar
        else -> Icons.Rounded.SignalWifi0Bar
    }

    val showBusy = isBusy && !entry.isConnected
    Surface(
        shape = shape,
        color = if (entry.isConnected) scheme.primaryContainer else scheme.surfaceContainerHighest,
        contentColor = if (entry.isConnected) scheme.onPrimaryContainer else scheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .gamepadFocusOutline(
                shape = shape,
                register = true,
                onActivate = onClick
            )
            .clip(shape)
            .focusProperties { canFocus = false }
            .clickable(enabled = !entry.isConnected && !showBusy, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = signalIcon,
                contentDescription = null,
                tint = if (entry.isConnected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = entry.ssid,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    entry.bandLabel()?.let { band ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (entry.isConnected) {
                                scheme.onPrimaryContainer.copy(alpha = 0.14f)
                            } else {
                                scheme.surfaceContainerHigh
                            }
                        ) {
                            Text(
                                text = band,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (entry.isConnected) {
                                    scheme.onPrimaryContainer
                                } else {
                                    scheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                val subtitle = when {
                    showBusy -> stringResource(R.string.quick_settings_connecting)
                    entry.isConnected -> stringResource(R.string.quick_settings_connected_section)
                    entry.networkId != null -> stringResource(R.string.quick_settings_saved_label)
                    else -> null
                }
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (entry.isConnected) {
                            scheme.onPrimaryContainer.copy(alpha = 0.8f)
                        } else {
                            scheme.onSurfaceVariant
                        },
                        maxLines = 1
                    )
                }
            }
            when {
                showBusy -> CircularWavyProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = scheme.primary
                )
                entry.isConnected -> Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = scheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
                entry.isSecured -> Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
internal fun QuickSettingsBluetoothDialog(
    visible: Boolean,
    isBtOn: Boolean,
    audioEndpoints: List<QuickBluetoothEndpoint>,
    inputDevices: List<QuickInputDevice> = emptyList(),
    bluetoothManager: BluetoothManager?,
    onToggleBluetooth: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    sharedKey: String
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<QuickBtDeviceEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var busyMac by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(visible, isBtOn, audioEndpoints, inputDevices, refreshTick) {
        if (!visible) return@LaunchedEffect
        if (!isBtOn) {
            entries = emptyList()
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        entries = loadPairedBluetoothEntries(bluetoothManager, audioEndpoints, inputDevices)
        isLoading = false
    }

    GameSpaceDialog(
        visible = visible,
        overlayTag = "QuickSettingsBluetoothDialog",
        onDismiss = onDismiss,
        sharedKey = sharedKey,
        spec = DialogSpec(
            minWidth = 380.dp,
            maxWidth = 480.dp,
            cornerRadius = 28.dp,
            contentPadding = 20.dp
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isBtOn) scheme.secondaryContainer else scheme.surfaceContainerHighest,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isBtOn) Icons.Rounded.Bluetooth else Icons.Rounded.BluetoothDisabled,
                                contentDescription = null,
                                tint = if (isBtOn) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.quick_settings_bluetooth),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isBtOn) {
                        val refreshAction: () -> Unit = {
                            AudioUtil.playOk(context)
                            refreshTick++
                        }
                        IconButton(
                            onClick = refreshAction,
                            modifier = Modifier
                                .size(34.dp)
                                .gamepadFocusOutline(
                                    shape = CircleShape,
                                    register = true,
                                    horizontalNav = HorizontalNav.BLOCK_LEFT,
                                    onActivate = refreshAction
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    GameSpaceSwitch(
                        checked = isBtOn,
                        onCheckedChange = { onToggleBluetooth(it) },
                        modifier = Modifier.gamepadFocusOutline(
                            shape = CircleShape,
                            register = true,
                            horizontalNav = if (isBtOn) HorizontalNav.BLOCK_RIGHT else HorizontalNav.BLOCK_BOTH,
                            onActivate = { onToggleBluetooth(!isBtOn) }
                        )
                    )
                }
            }

            // Body
            if (!isBtOn) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.quick_settings_bt_off_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant
                    )
                }
            } else if (isLoading && entries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularWavyProgressIndicator(
                        modifier = Modifier.size(34.dp),
                        color = scheme.secondary
                    )
                }
            } else if (entries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.quick_settings_bt_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant
                    )
                }
            } else {
                val connectedList = entries.filter { it.isConnected }
                val availableList = entries.filter { !it.isConnected }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (connectedList.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.quick_settings_connected_section).uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            ),
                            color = scheme.secondary
                        )
                        connectedList.forEach { entry ->
                            BluetoothDeviceRow(
                                entry = entry,
                                isBusy = busyMac == entry.mac && entry.mac.isNotBlank(),
                                onClick = {
                                    if (busyMac != null || entry.mac.isBlank()) return@BluetoothDeviceRow
                                    AudioUtil.playCancel(context)
                                    busyMac = entry.mac
                                    scope.launch {
                                        val ok = toggleBluetoothDeviceConnection(
                                            context = context,
                                            bluetoothManager = bluetoothManager,
                                            mac = entry.mac,
                                            connect = false
                                        )
                                        if (!ok) {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                )
                                            }
                                        }
                                        delay(1000L)
                                        busyMac = null
                                        refreshTick++
                                    }
                                }
                            )
                        }
                    }

                    if (availableList.isNotEmpty()) {
                        if (connectedList.isNotEmpty()) Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.quick_settings_available_section).uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            ),
                            color = scheme.onSurfaceVariant
                        )
                        availableList.forEach { entry ->
                            BluetoothDeviceRow(
                                entry = entry,
                                isBusy = busyMac == entry.mac && entry.mac.isNotBlank(),
                                onClick = {
                                    if (busyMac != null || entry.mac.isBlank()) return@BluetoothDeviceRow
                                    AudioUtil.playOk(context)
                                    busyMac = entry.mac
                                    scope.launch {
                                        val ok = toggleBluetoothDeviceConnection(
                                            context = context,
                                            bluetoothManager = bluetoothManager,
                                            mac = entry.mac,
                                            connect = true
                                        )
                                        if (!ok) {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                )
                                            }
                                        }
                                        delay(1200L)
                                        busyMac = null
                                        refreshTick++
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val openBtSystemSettings: () -> Unit = {
                    AudioUtil.playOk(context)
                    onDismiss()
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                TextButton(
                    onClick = openBtSystemSettings,
                    modifier = Modifier.gamepadFocusOutline(
                        shape = CircleShape,
                        register = true,
                        horizontalNav = HorizontalNav.BLOCK_LEFT,
                        onActivate = openBtSystemSettings
                    )
                ) {
                    Text(stringResource(R.string.quick_settings_more_settings))
                }
                val doneAction: () -> Unit = {
                    AudioUtil.playCancel(context)
                    onDismiss()
                }
                Button(
                    onClick = doneAction,
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    modifier = Modifier.gamepadFocusOutline(
                        shape = CircleShape,
                        register = true,
                        horizontalNav = HorizontalNav.BLOCK_RIGHT,
                        onActivate = doneAction
                    )
                ) {
                    Text(stringResource(R.string.quick_settings_done))
                }
            }
        }
    }
}

@Composable
internal fun QuickSettingsRefreshRateDialog(
    visible: Boolean,
    rates: List<Int>,
    currentHz: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    sharedKey: String
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme

    GameSpaceDialog(
        visible = visible,
        overlayTag = "QuickSettingsRefreshRateDialog",
        onDismiss = onDismiss,
        sharedKey = sharedKey,
        spec = DialogSpec(
            minWidth = 380.dp,
            maxWidth = 480.dp,
            cornerRadius = 28.dp,
            contentPadding = 20.dp
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = scheme.primaryContainer,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.DisplaySettings,
                                contentDescription = null,
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.refreshrates),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rates.forEach { hz ->
                    val isSelected = hz == currentHz
                    val shape = RoundedCornerShape(16.dp)
                    val selectAction: () -> Unit = {
                        if (isSelected) {
                            AudioUtil.playCancel(context)
                            onDismiss()
                        } else {
                            onSelect(hz)
                        }
                    }
                    Surface(
                        shape = shape,
                        color = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHighest,
                        contentColor = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .gamepadFocusOutline(
                                shape = shape,
                                register = true,
                                onActivate = selectAction
                            )
                            .clip(shape)
                            .focusProperties { canFocus = false }
                            .clickable(onClick = selectAction)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.refresh_rate_format, hz.toString()),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = scheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val doneAction: () -> Unit = {
                    AudioUtil.playCancel(context)
                    onDismiss()
                }
                Button(
                    onClick = doneAction,
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    modifier = Modifier.gamepadFocusOutline(
                        shape = CircleShape,
                        register = true,
                        horizontalNav = HorizontalNav.BLOCK_RIGHT,
                        onActivate = doneAction
                    )
                ) {
                    Text(stringResource(R.string.quick_settings_done))
                }
            }
        }
    }
}

@Composable
private fun BluetoothDeviceRow(
    entry: QuickBtDeviceEntry,
    isBusy: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)

    Surface(
        shape = shape,
        color = if (entry.isConnected) scheme.secondaryContainer else scheme.surfaceContainerHighest,
        contentColor = if (entry.isConnected) scheme.onSecondaryContainer else scheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .gamepadFocusOutline(
                shape = shape,
                register = true,
                onActivate = onClick
            )
            .clip(shape)
            .focusProperties { canFocus = false }
            .clickable(enabled = !isBusy, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (entry.isConnected) Icons.Rounded.BluetoothConnected else Icons.Rounded.Bluetooth,
                contentDescription = null,
                tint = if (entry.isConnected) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when {
                        isBusy && entry.isConnected -> stringResource(R.string.quick_settings_disconnecting)
                        isBusy -> stringResource(R.string.quick_settings_connecting)
                        entry.isConnected -> stringResource(R.string.quick_settings_bt_tap_to_disconnect)
                        else -> stringResource(R.string.quick_settings_bt_tap_to_connect)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (entry.isConnected) {
                        scheme.onSecondaryContainer.copy(alpha = 0.8f)
                    } else {
                        scheme.onSurfaceVariant
                    },
                    maxLines = 1
                )
            }
            if (isBusy) {
                CircularWavyProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = scheme.secondary
                )
            } else if (entry.isConnected) {
                Surface(
                    shape = CircleShape,
                    color = scheme.secondary.copy(alpha = 0.16f),
                    modifier = Modifier.size(26.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = scheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
