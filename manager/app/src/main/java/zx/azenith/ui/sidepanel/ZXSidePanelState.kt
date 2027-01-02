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

import zx.azenith.ui.livemonitor.SidePanelLiveMonitorState
import zx.azenith.ui.livemonitor.GLOBAL_LM_PREFIX
import zx.azenith.ui.livemonitor.loadGlobalLiveMonitorState
import zx.azenith.ui.livemonitor.normalizeLiveMonitorLayoutStyle
import zx.azenith.ui.livemonitor.saveLiveMonitorState

import android.content.SharedPreferences
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.res.stringResource
import zx.azenith.R
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import zx.azenith.ui.component.RESET_DEFAULT_MESSAGE
import zx.azenith.ui.component.RESET_DEFAULT_TITLE

data class SidePanelQuickTool(
    val id: String,
    val name: String,
    val icon: String,
    val active: Boolean
)

data class SidePanelAntiInterferenceItem(
    val id: String,
    val name: String,
    val icon: String,
    val active: Boolean
)

data class SidePanelCrosshairState(
    val enabled: Boolean = false,
    val style: String = "cross",
    val showDot: Boolean = true,
    val showCross: Boolean = true,
    val showCircle: Boolean = false,
    val showAngle: Boolean = false,
    val outline: Boolean = true,
    val colorHex: String = "#d0bcff",
    val size: Float = 28f,
    val thickness: Float = 3f,
    val gap: Float = 6f,
    val circleRadius: Float = 20f,
    val rotation: Float = 0f,
    val opacity: Int = 95
) {
    val parsedColor: Color
        get() = when (colorHex.lowercase()) {
            "#d0bcff" -> Color(0xFFD0BCFF)
            "#82d5c8" -> Color(0xFF82D5C8)
            "#ffb1c8" -> Color(0xFFFFB1C8)
            "#e9c349" -> Color(0xFFE9C349)
            "#51cf66" -> Color(0xFF51CF66)
            "#ff6b6b" -> Color(0xFFFF6B6B)
            "#ffffff" -> Color(0xFFFFFFFF)
            else -> Color(0xFFD0BCFF)
        }
}

data class SidePanelAppItem(
    val packageName: String,
    val name: String,
    val iconBitmap: ImageBitmap? = null,
    val isSystemApp: Boolean = false
)

data class SidePanelWidgetMeta(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: String,
    val category: String,
    val mergeGroup: String? = null,
    @StringRes val titleRes: Int = 0,
    @StringRes val subtitleRes: Int = 0
) {
    @Composable
    fun localizedTitle(): String = if (titleRes != 0) stringResource(titleRes) else title

    @Composable
    fun localizedSubtitle(): String = if (subtitleRes != 0) stringResource(subtitleRes) else subtitle
}

sealed interface SidePanelFeedBlock {
    val category: String

    data class Single(
        val widgetId: String,
        override val category: String
    ) : SidePanelFeedBlock

    data class Merged(
        val groupIds: List<String>,
        val mergeGroup: String,
        override val category: String
    ) : SidePanelFeedBlock
}

/** What the shared reset-confirmation modal should ask before running [onConfirm]. */
data class SidePanelNowPlayingState(
    val hasMedia: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val artwork: ImageBitmap? = null,
    val packageName: String = "",
    val listenerEnabled: Boolean = true,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val positionUpdateTimeMs: Long = 0L,
    val playbackSpeed: Float = 1f
)

enum class TouchRecPhase {
    IDLE,
    STANDBY,
    RECORDING,
    REVIEW
}

data class SidePanelTouchRecordItem(
    val id: String,
    val name: String,
    val filePath: String,
    val durationMs: Long = 0L,
    val overlayVisible: Boolean = true,
    val overlayX: Float = 0.82f,
    val overlayY: Float = 0.45f,
    val sizeDp: Int = 44,
    val opacity: Int = 85,
    val label: String = "R1",
    val speed: Float = 1.0f,
    val loopMode: Boolean = false,
    val enabledPackages: Set<String> = emptySet()
) {
    /**
     * Whether this macro trigger overlay is enabled for [packageName].
     * When a game package is active, per-app [enabledPackages] is authoritative;
     * when outside any tracked game package (e.g. force-sidepanel), falls back to [overlayVisible].
     */
    fun isEnabledForPackage(packageName: String?): Boolean {
        val pkg = packageName?.trim().orEmpty()
        return if (pkg.isNotEmpty()) pkg in enabledPackages else overlayVisible
    }

    fun withEnabledForPackage(packageName: String?, enabled: Boolean): SidePanelTouchRecordItem {
        val pkg = packageName?.trim().orEmpty()
        return if (pkg.isNotEmpty()) {
            val next = if (enabled) enabledPackages + pkg else enabledPackages - pkg
            copy(enabledPackages = next, overlayVisible = if (enabled) true else overlayVisible)
        } else {
            copy(overlayVisible = enabled)
        }
    }
}

data class ResetConfirmSpec(
    val title: String,
    val message: String,
    val confirmText: String = "Reset",
    val onConfirm: () -> Unit
)

/**
 * Edge-bar length is a 3-option setting now (Compact 30 / Balance 50 / Long 80).
 * Legacy free-slider values snap to the nearest preset using the thresholds
 * the old preset pills used for their selected state.
 */
internal fun snapSidePanelLength(value: Int): Int = when {
    value <= 38 -> 30
    value >= 68 -> 80
    else -> 50
}

@Stable
class ZXSidePanelStateHolder {
    companion object {
        val isScreenRecordSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

        val DEFAULT_ACTIVE_WIDGETS = buildList {
            add("networkClock")
            add("speedometers")
            add("fpsHeader")
            add("profileSwitch")
            add("refreshRate")
            add("nowPlaying")
            if (isScreenRecordSupported) add("screenRecord")
            add("sliders")
        }

        val DEFAULT_LIBRARY_WIDGETS = emptyList<String>()
    }

    private var boundPrefs: SharedPreferences? = null
    var currentAppPackage by mutableStateOf("default")
        private set

    var editMode by mutableStateOf(false)
    var safeInsetLeftPx by mutableIntStateOf(0)
    var safeInsetTopPx by mutableIntStateOf(0)
    var safeInsetRightPx by mutableIntStateOf(0)
    var safeInsetBottomPx by mutableIntStateOf(0)
    var activeDestination by mutableStateOf("dashboard")
    var activeSubscreen by mutableStateOf<String?>(null)
    var appsPickMode by mutableStateOf(false)
    var resetConfirm by mutableStateOf<ResetConfirmSpec?>(null)
    var activeScrollCategory by mutableStateOf("overview")
    var panelSide by mutableStateOf("left")
    var panelBarLength by mutableIntStateOf(50)
    var panelBarThickness by mutableIntStateOf(3)
    var panelOpacity by mutableIntStateOf(100)
    var panelBlur by mutableIntStateOf(0)
    var panelStyle by mutableIntStateOf(0)
    var blurSupported by mutableStateOf(false)
    var colorMode by mutableIntStateOf(3)
    var keyColor by mutableIntStateOf(0)

    var liveMonitor by mutableStateOf(SidePanelLiveMonitorState())
    val floatingHudVisible: Boolean
        get() = liveMonitor.enabled

    var brightness by mutableIntStateOf(82)
    var autoBrightness by mutableStateOf(false)
    var volume by mutableIntStateOf(68)
    var muted by mutableStateOf(false)

    var isAutoMode by mutableStateOf(true)
    var currentProfileCode by mutableStateOf("1")
    var isLiteMode by mutableStateOf(false)
    var activeProfile by mutableStateOf("performance")
    var profileSessionStartMs by mutableLongStateOf(System.currentTimeMillis())
    var profileDurationText by mutableStateOf("00:00:00")

    var fpsCap by mutableIntStateOf(120)
    var currentFps by mutableIntStateOf(60)
    var cpuLoad by mutableIntStateOf(24)
    var gpuLoad by mutableIntStateOf(18)
    var tempCelsius by mutableIntStateOf(36)
    var pingMs by mutableIntStateOf(24)
    var batteryLevel by mutableIntStateOf(100)
    var isBatteryCharging by mutableStateOf(false)
    var isWifiNetwork by mutableStateOf(true)
    var isCellularNetwork by mutableStateOf(false)
    var isBypassChargingActive by mutableStateOf(false)
    var isRootAvailable by mutableStateOf(false)

    // FPS recorder status, mirrored from the daemon's API/record_state file:
    // "idle" | "recording <csv file>".
    var recordState by mutableStateOf("idle")
    // Daemon-backed game presence for the recorder Disabled state; polled
    // from API/gameinfo only while the panel is visible (same loop that
    // mirrors recordState).
    var recordGameActive by mutableStateOf(false)
    // Outcome of the most recent finished session, for the Dashboard
    // "Recording finished" transient: "saved" | "too_short" | "incomplete".
    var recordFinishedOutcome by mutableStateOf<String?>(null)
    var recordFinishedUntilMs by mutableLongStateOf(0L)
    // Toggle callback wired by the Service to the record_cmd writer, used by
    // the Dashboard FPS recorder button.
    var onToggleRecord: (() -> Unit)? = null

    // Video screen recorder state (archdaemon-owned via API/screenrec_cmd & screenrec_state).
    var isScreenRecording by mutableStateOf(false)
    var screenRecordStartMs by mutableLongStateOf(0L)
    var screenRecSavedFeedback by mutableStateOf(false)
    var screenRecResolution by mutableStateOf("720p")
    var screenRecFps by mutableIntStateOf(60)
    var screenRecBitrateMbps by mutableIntStateOf(6)
    var screenRecAudio by mutableStateOf(true)
    var screenRecAudioMode by mutableStateOf("internal")
    var screenRecFloatingIndicator by mutableStateOf(true)
    var onToggleScreenRecord: (() -> Unit)? = null

    fun toggleScreenRecord() {
        if (!isScreenRecordSupported) return
        onToggleScreenRecord?.invoke()
    }

    fun updateScreenRecResolution(res: String) {
        screenRecResolution = res
        boundPrefs?.edit()?.putString("gs_rec_resolution", res)?.apply()
    }

    fun updateScreenRecFps(fps: Int) {
        screenRecFps = fps.coerceIn(30, 120)
        boundPrefs?.edit()?.putInt("gs_rec_fps", screenRecFps)?.apply()
    }

    fun updateScreenRecBitrateMbps(mbps: Int) {
        screenRecBitrateMbps = mbps.coerceIn(4, 24)
        boundPrefs?.edit()?.putInt("gs_rec_bitrate_mbps", screenRecBitrateMbps)?.apply()
    }

    fun updateScreenRecAudio(enabled: Boolean) {
        updateScreenRecAudioMode(if (enabled) "internal" else "none")
    }

    fun updateScreenRecAudioMode(mode: String) {
        val normalized = normalizeScreenRecAudioMode(mode)
        screenRecAudioMode = normalized
        screenRecAudio = normalized != "none"
        boundPrefs?.edit()
            ?.putString("gs_rec_audio_mode", normalized)
            ?.putBoolean("gs_rec_audio", screenRecAudio)
            ?.apply()
    }

    fun updateScreenRecFloatingIndicator(enabled: Boolean) {
        screenRecFloatingIndicator = enabled
        boundPrefs?.edit()?.putBoolean("gs_rec_floating_indicator", enabled)?.apply()
    }

    val currentProfileDisplayName: String
        get() = when (currentProfileCode) {
            "0" -> "Initializing"
            "1" -> if (isLiteMode) "Perf Lite" else "Performance"
            "2" -> "Balanced"
            "3" -> "ECO Mode"
            else -> when (activeProfile) {
                "saving" -> "ECO Mode"
                "balanced" -> "Balanced"
                else -> if (isLiteMode) "Perf Lite" else "Performance"
            }
        }

    var visualFilter by mutableStateOf("default")
    var rgbRed by mutableIntStateOf(100)
    var rgbGreen by mutableIntStateOf(100)
    var rgbBlue by mutableIntStateOf(100)
    var saturation by mutableIntStateOf(100)
    val isDisplayFilterModified: Boolean
        get() = normalizeColorFilterId(visualFilter) != "default" ||
            rgbRed != 100 || rgbGreen != 100 || rgbBlue != 100 ||
            saturation != 100
    var sharpness by mutableIntStateOf(35)
    var shadowBoost by mutableIntStateOf(20)
    var touchSampling by mutableIntStateOf(720)
    var touchSensitivity by mutableIntStateOf(7)

    var hudOffsetX by mutableFloatStateOf(-1f)
    var hudOffsetY by mutableFloatStateOf(-1f)

    // Widget Drag-and-Drop State (Edit Mode)
    var draggingWidgetId by mutableStateOf<String?>(null)
    var draggingFromLibrary by mutableStateOf(false)
    var draggingSourceIndex by mutableIntStateOf(-1)
    var dragPointerInWorkspace by mutableStateOf(Offset.Zero)
    var dragGrabOffset by mutableStateOf(Offset.Zero)
    var dropTargetIndex by mutableIntStateOf(-1)
    var isHoveringLibraryDropZone by mutableStateOf(false)

    // Landing / Dropping Widget Animation
    var droppingWidgetId by mutableStateOf<String?>(null)
    var droppingWidgetOffset by mutableStateOf(Offset.Zero)

    var isStandbySupported by mutableStateOf(false)

    val quickTools = mutableStateListOf<SidePanelQuickTool>().apply {
        add(SidePanelQuickTool(id = "screenshot", name = "Screenshot", icon = "screenshot_region", active = false))
        if (isScreenRecordSupported) {
            add(SidePanelQuickTool(id = "record", name = "Screen record", icon = "videocam", active = false))
        }
        add(SidePanelQuickTool(id = "bypass_charging", name = "Standby Charge", icon = "bolt", active = false))
        add(SidePanelQuickTool(id = "cleanup", name = "Memory cleanup", icon = "cleaning_services", active = false))
    }

    val visibleQuickTools: List<SidePanelQuickTool>
        get() = if (isStandbySupported) {
            quickTools
        } else {
            quickTools.filter { it.id != "bypass_charging" }
        }

    var isGestureLockFeatureEnabled by mutableStateOf(false)

    val antiInterference = mutableStateListOf(
        SidePanelAntiInterferenceItem(id = "dnd", name = "Do Not Disturb", icon = "do_not_disturb_on", active = false),
        SidePanelAntiInterferenceItem(id = "gesture_lock", name = "Lock Gesture", icon = "touch_app", active = false)
    )

    val visibleAntiInterference: List<SidePanelAntiInterferenceItem>
        get() = if (isGestureLockFeatureEnabled) {
            antiInterference
        } else {
            antiInterference.filter { it.id != "gesture_lock" }
        }

    val isGestureLockActive: Boolean
        get() = antiInterference.any { it.id == "gesture_lock" && it.active }

    var crosshair by mutableStateOf(SidePanelCrosshairState())
    var nowPlaying by mutableStateOf(SidePanelNowPlayingState())
    var currentRefreshRate by mutableIntStateOf(60)
    var pendingRefreshRateHz by mutableStateOf<Int?>(null)
    val isRefreshRateApplying: Boolean get() = pendingRefreshRateHz != null
    val supportedRefreshRates = mutableStateListOf<Int>()
    val touchRecords = mutableStateListOf<SidePanelTouchRecordItem>()
    var touchRecPhase by mutableStateOf(TouchRecPhase.IDLE)
    var touchRecStartMs by mutableLongStateOf(0L)
    var pendingTouchRecDurationMs by mutableLongStateOf(0L)
    var playingTouchRecordId by mutableStateOf<String?>(null)
    var playingTouchRecordStartMs by mutableLongStateOf(0L)
    var editingTouchRecordId by mutableStateOf<String?>(null)

    val installedApps = mutableStateListOf<SidePanelAppItem>()
    val quickApps = mutableStateListOf<String>()
    var defaultQuickApps: List<String> = emptyList()
    var activeGamePackage by mutableStateOf<String?>(null)
    var onQuickAppsChanged: ((List<String>) -> Unit)? = null
    var onLaunchAppRequest: ((String) -> Unit)? = null
    var onSelectProfileRequest: ((String) -> Unit)? = null
    var onToggleAutoModeRequest: ((Boolean) -> Unit)? = null
    var onBrightnessChangedRequest: ((Int) -> Unit)? = null
    var onBrightnessCommittedRequest: ((Int) -> Unit)? = null
    var onAutoBrightnessChangedRequest: ((Boolean) -> Unit)? = null
    var onVolumeChangedRequest: ((Int, Boolean) -> Unit)? = null
    var onVolumeCommittedRequest: ((Int, Boolean) -> Unit)? = null
    var onQuickToolActionRequest: ((String, Boolean) -> Unit)? = null
    var onAntiInterferenceChangedRequest: ((String, Boolean) -> Unit)? = null
    var onDisplayFilterChangedRequest: (() -> Unit)? = null
    var onMediaActionRequest: ((String) -> Unit)? = null
    var onMediaSeekRequest: ((Long) -> Unit)? = null
    var onRefreshRateSelectedRequest: ((Int) -> Unit)? = null
    var onShowToastRequest: ((String) -> Unit)? = null
    var onStartTouchRecordRequest: (() -> Unit)? = null
    var onStopTouchRecordRequest: ((Boolean) -> Unit)? = null
    var onConfirmSaveTouchRecordRequest: (() -> Unit)? = null
    var onDiscardTouchRecordRequest: (() -> Unit)? = null
    var onRetryTouchRecordRequest: (() -> Unit)? = null
    var onTogglePlayTouchRecordRequest: ((SidePanelTouchRecordItem) -> Unit)? = null
    var onTouchRecordsChanged: (() -> Unit)? = null
    var onDeleteTouchRecordRequest: ((SidePanelTouchRecordItem) -> Unit)? = null

    val activeWidgets = mutableStateListOf<String>().apply {
        addAll(DEFAULT_ACTIVE_WIDGETS)
    }

    val libraryWidgets = mutableStateListOf<String>().apply {
        addAll(DEFAULT_LIBRARY_WIDGETS)
    }

    val widgetCatalog: Map<String, SidePanelWidgetMeta> = mapOf(
        "fpsHeader" to SidePanelWidgetMeta(
            id = "fpsHeader",
            title = "FPS Record",
            subtitle = "Record gameplay FPS data",
            icon = "monitoring",
            category = "overview",
            titleRes = R.string.sidepanel_fps_record_title,
            subtitleRes = R.string.sidepanel_widget_fps_record_desc
        ),
        "speedometers" to SidePanelWidgetMeta(
            id = "speedometers",
            title = "CPU & GPU Load",
            subtitle = "Live usage gauges",
            icon = "donut_large",
            category = "overview",
            titleRes = R.string.sidepanel_widget_cpu_gpu_title,
            subtitleRes = R.string.sidepanel_widget_cpu_gpu_desc
        ),
        "profileSwitch" to SidePanelWidgetMeta(
            id = "profileSwitch",
            title = "Profile Switch",
            subtitle = "Switch power profile",
            icon = "bolt",
            category = "overview",
            titleRes = R.string.sidepanel_widget_profile_switch_title,
            subtitleRes = R.string.sidepanel_widget_profile_switch_desc
        ),
        "refreshRate" to SidePanelWidgetMeta(
            id = "refreshRate",
            title = "Refresh Rate",
            subtitle = "Quick Hz switcher",
            icon = "speed",
            category = "overview",
            titleRes = R.string.sidepanel_widget_refresh_rate_title,
            subtitleRes = R.string.sidepanel_widget_refresh_rate_desc
        ),
        "nowPlaying" to SidePanelWidgetMeta(
            id = "nowPlaying",
            title = "Now Playing",
            subtitle = "Media info & playback",
            icon = "music_note",
            category = "overview",
            titleRes = R.string.sidepanel_widget_now_playing_title,
            subtitleRes = R.string.sidepanel_widget_now_playing_desc
        ),
        "screenRecord" to SidePanelWidgetMeta(
            id = "screenRecord",
            title = "Screen Record",
            subtitle = "Record screen to MP4",
            icon = "videocam",
            category = "overview",
            titleRes = R.string.screenrec_widget_title,
            subtitleRes = R.string.sidepanel_widget_screen_record_desc
        ),
        "sliders" to SidePanelWidgetMeta(
            id = "sliders",
            title = "Brightness & Volume",
            subtitle = "Display & audio sliders",
            icon = "tune",
            category = "overview",
            titleRes = R.string.sidepanel_widget_sliders_title,
            subtitleRes = R.string.sidepanel_widget_sliders_desc
        ),
        "quickTools" to SidePanelWidgetMeta(
            id = "quickTools",
            title = "Quick Tools",
            subtitle = "Screenshot, record, bypass, clean",
            icon = "grid_view",
            category = "quickTools",
            titleRes = R.string.sidepanel_widget_quick_tools_title,
            subtitleRes = R.string.sidepanel_widget_quick_tools_desc
        ),
        "antiInterference" to SidePanelWidgetMeta(
            id = "antiInterference",
            title = "Do Not Disturb",
            subtitle = "Block calls, notifs & mistouch",
            icon = "do_not_disturb_on",
            category = "antiInterference",
            titleRes = R.string.sidepanel_widget_dnd_title,
            subtitleRes = R.string.sidepanel_widget_dnd_desc
        ),
        "liveMonitor" to SidePanelWidgetMeta(
            id = "liveMonitor",
            title = "Live Monitor",
            subtitle = "Floating telemetry layout & metrics",
            icon = "monitoring",
            category = "addons",
            titleRes = R.string.livemonitor_title,
            subtitleRes = R.string.sidepanel_widget_livemonitor_desc
        ),
        "crosshair" to SidePanelWidgetMeta(
            id = "crosshair",
            title = "Crosshair",
            subtitle = "Custom reticle style, size & color",
            icon = "my_location",
            category = "addons",
            titleRes = R.string.crosshair_title,
            subtitleRes = R.string.sidepanel_widget_crosshair_desc
        ),
        "displayTouch" to SidePanelWidgetMeta(
            id = "displayTouch",
            title = "Color Scheme",
            subtitle = "Color filters, RGB balance & tuning",
            icon = "display_settings",
            category = "addons",
            titleRes = R.string.color_scheme,
            subtitleRes = R.string.sidepanel_widget_color_desc
        ),
        "networkPing" to SidePanelWidgetMeta(
            id = "networkPing",
            title = "Network",
            subtitle = "Latency & Wi-Fi booster",
            icon = "wifi_tethering",
            category = "addons",
            titleRes = R.string.sidepanel_widget_network_title,
            subtitleRes = R.string.sidepanel_widget_network_desc
        ),
        "thermalBattery" to SidePanelWidgetMeta(
            id = "thermalBattery",
            title = "Thermal & Battery",
            subtitle = "Temperature & bypass charge",
            icon = "thermostat",
            category = "addons",
            titleRes = R.string.sidepanel_widget_thermal_title,
            subtitleRes = R.string.sidepanel_widget_thermal_desc
        ),
        "networkClock" to SidePanelWidgetMeta(
            id = "networkClock",
            title = "Status Banner",
            subtitle = "Clock, FPS, ping & battery",
            icon = "schedule",
            category = "overview",
            titleRes = R.string.sidepanel_widget_status_banner_title,
            subtitleRes = R.string.sidepanel_widget_status_banner_desc
        )
    ).filterKeys { it != "screenRecord" || isScreenRecordSupported }

    var customImageUri by mutableStateOf<String?>(null)
    var customImageScaleType by mutableIntStateOf(0)

    fun bindPreferences(prefs: SharedPreferences) {
        boundPrefs = prefs
        panelSide = prefs.getString("gamespace_sidepanel_side", "left") ?: "left"
        panelBarLength = snapSidePanelLength(prefs.getInt("gamespace_sidepanel_length", 50))
        panelBarThickness = prefs.getInt("gamespace_sidepanel_thickness", 3).coerceIn(3, 10)
        panelOpacity = prefs.getInt("gamespace_sidepanel_opacity", 100).coerceIn(55, 100)
        panelBlur = prefs.getInt("gamespace_sidepanel_blur", 0).coerceIn(0, 60)
        panelStyle = prefs.getInt("gamespace_sidepanel_style", 0).coerceIn(0, 1)
        screenRecResolution = prefs.getString("gs_rec_resolution", "720p") ?: "720p"
        screenRecFps = prefs.getInt("gs_rec_fps", 60).coerceIn(30, 120)
        screenRecBitrateMbps = prefs.getInt("gs_rec_bitrate_mbps", 6).coerceIn(4, 24)
        screenRecAudioMode = loadScreenRecAudioMode(prefs)
        screenRecAudio = screenRecAudioMode != "none"
        screenRecFloatingIndicator = prefs.getBoolean("gs_rec_floating_indicator", true)
        colorMode = prefs.getInt("color_mode", 3)
        keyColor = prefs.getInt("key_color", 0)
        customImageUri = prefs.getString("gamespace_sidepanel_image_uri", null)
        customImageScaleType = prefs.getInt("gamespace_sidepanel_image_scale", 0)
        loadWidgetLayoutPreferences()
        loadForApp(currentAppPackage)
    }

    fun updateCustomImage(uri: String?) {
        customImageUri = uri
        boundPrefs?.edit()?.putString("gamespace_sidepanel_image_uri", uri)?.apply()
    }

    fun updateCustomImageScale(scale: Int) {
        customImageScaleType = scale
        boundPrefs?.edit()?.putInt("gamespace_sidepanel_image_scale", scale)?.apply()
    }

    fun updatePanelPreference(key: String, value: Int) {
        val prefs = boundPrefs ?: return
        when (key) {
            "gamespace_sidepanel_length" -> panelBarLength = snapSidePanelLength(value)
            "gamespace_sidepanel_thickness" -> panelBarThickness = value.coerceIn(3, 10)
            "gamespace_sidepanel_opacity" -> panelOpacity = value.coerceIn(55, 100)
            "gamespace_sidepanel_blur" -> panelBlur = value.coerceIn(0, 60)
            "gamespace_sidepanel_style" -> panelStyle = value.coerceIn(0, 1)
            "color_mode" -> colorMode = value.coerceIn(3, 6)
            "key_color" -> keyColor = value
        }
        prefs.edit().putInt(key, value).apply()
    }

    fun updatePanelSide(side: String) {
        panelSide = if (side == "right") "right" else "left"
        boundPrefs?.edit()?.putString("gamespace_sidepanel_side", panelSide)?.apply()
    }

    fun loadWidgetLayoutPreferences() {
        val prefs = boundPrefs ?: return
        hudOffsetX = prefs.getFloat("gs_global_hud_offset_x", -1f)
        hudOffsetY = prefs.getFloat("gs_global_hud_offset_y", -1f)

        val savedActive = prefs.getString("gs_global_active_widgets", null)
        val savedLib = prefs.getString("gs_global_library_widgets", null)
        if (savedActive != null && savedLib != null) {
            val activeList = savedActive.split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() && widgetCatalog[it]?.category == "overview" }
                .distinct()
                .toMutableList()
            val libList = savedLib.split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() && widgetCatalog[it]?.category == "overview" && !activeList.contains(it) }
                .distinct()
                .toMutableList()

            // Ensure any newly introduced catalog widgets (such as liveMonitor) are included
            for (wId in DEFAULT_ACTIVE_WIDGETS) {
                if (!activeList.contains(wId) && !libList.contains(wId)) {
                    val defaultIdx = DEFAULT_ACTIVE_WIDGETS.indexOf(wId).coerceIn(0, activeList.size)
                    activeList.add(defaultIdx, wId)
                }
            }
            for (wId in DEFAULT_LIBRARY_WIDGETS) {
                if (!activeList.contains(wId) && !libList.contains(wId)) {
                    libList.add(wId)
                }
            }

            activeWidgets.clear()
            activeWidgets.addAll(activeList)
            libraryWidgets.clear()
            libraryWidgets.addAll(libList)
        }
    }

    fun saveWidgetLayoutPreferences() {
        val prefs = boundPrefs ?: return
        prefs.edit()
            .putString("gs_global_active_widgets", activeWidgets.joinToString(","))
            .putString("gs_global_library_widgets", libraryWidgets.joinToString(","))
            .putFloat("gs_global_hud_offset_x", hudOffsetX)
            .putFloat("gs_global_hud_offset_y", hudOffsetY)
            .apply()
    }

    fun loadForApp(packageName: String, applyDisplay: Boolean = true) {
        val pkgKey = packageName.trim().ifEmpty { "default" }
        currentAppPackage = pkgKey
        val prefs = boundPrefs ?: return
        val p = "gs_app_${pkgKey}_"

        crosshair = SidePanelCrosshairState(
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

        liveMonitor = loadGlobalLiveMonitorState(prefs)

        visualFilter = normalizeColorFilterId(prefs.getString("${p}disp_filter", "default"))
        rgbRed = prefs.getInt("${p}disp_r", 100).coerceIn(0, 200)
        rgbGreen = prefs.getInt("${p}disp_g", 100).coerceIn(0, 200)
        rgbBlue = prefs.getInt("${p}disp_b", 100).coerceIn(0, 200)
        saturation = prefs.getInt("${p}disp_sat", 100).coerceIn(0, 200)

        for (i in antiInterference.indices) {
            val item = antiInterference[i]
            if (item.id == "dnd" || item.id == "gesture_lock") continue
            val defaultActive = false
            val savedActive = prefs.getBoolean("${p}anti_${item.id}", defaultActive)
            antiInterference[i] = item.copy(active = savedActive)
        }

        for (i in quickTools.indices) {
            val tool = quickTools[i]
            if (tool.id != "cleanup") {
                val savedActive = prefs.getBoolean("${p}tool_${tool.id}", false)
                quickTools[i] = tool.copy(active = savedActive)
            }
        }
        if (applyDisplay) {
            onDisplayFilterChangedRequest?.invoke()
        }
    }

    fun saveCurrentAppPreferences() {
        val prefs = boundPrefs ?: return
        val pkgKey = currentAppPackage.ifEmpty { "default" }
        val p = "gs_app_${pkgKey}_"
        val editor = prefs.edit()

        editor.putBoolean("${p}ch_enabled", crosshair.enabled)
        editor.putString("${p}ch_style", crosshair.style)
        editor.putBoolean("${p}ch_dot", crosshair.showDot)
        editor.putBoolean("${p}ch_cross", crosshair.showCross)
        editor.putBoolean("${p}ch_circle", crosshair.showCircle)
        editor.putBoolean("${p}ch_angle", crosshair.showAngle)
        editor.putBoolean("${p}ch_outline", crosshair.outline)
        editor.putString("${p}ch_color", crosshair.colorHex)
        editor.putFloat("${p}ch_size", crosshair.size)
        editor.putFloat("${p}ch_thick", crosshair.thickness)
        editor.putFloat("${p}ch_gap", crosshair.gap)

        saveLiveMonitorState(editor, GLOBAL_LM_PREFIX, liveMonitor)

        editor.putString("${p}disp_filter", normalizeColorFilterId(visualFilter))
        editor.putInt("${p}disp_r", rgbRed)
        editor.putInt("${p}disp_g", rgbGreen)
        editor.putInt("${p}disp_b", rgbBlue)
        editor.putInt("${p}disp_sat", saturation)
        editor.remove("${p}disp_con")

        for (item in antiInterference) {
            if (item.id == "dnd" || item.id == "gesture_lock") continue
            editor.putBoolean("${p}anti_${item.id}", item.active)
        }
        for (tool in quickTools) {
            if (tool.id != "cleanup") {
                editor.putBoolean("${p}tool_${tool.id}", tool.active)
            }
        }
        editor.apply()
    }

    var stringResolver: ((Int) -> String)? = null

    fun showToast(message: String, iconName: String = "check_circle") {
        onShowToastRequest?.invoke(message)
    }

    fun showToastRes(@StringRes resId: Int, fallback: String, iconName: String = "check_circle") {
        showToast(stringResolver?.invoke(resId) ?: fallback, iconName)
    }

    fun buildFeedBlocks(): List<SidePanelFeedBlock> {
        val blocks = mutableListOf<SidePanelFeedBlock>()
        var i = 0
        while (i < activeWidgets.size) {
            val wId = activeWidgets[i]
            val meta = widgetCatalog[wId]
            if (meta == null) {
                i++
                continue
            }
            val mg = meta.mergeGroup
            if (mg != null) {
                val groupIds = mutableListOf(wId)
                var j = i + 1
                while (j < activeWidgets.size) {
                    val nextId = activeWidgets[j]
                    val nextMeta = widgetCatalog[nextId]
                    if (nextMeta != null && nextMeta.mergeGroup == mg) {
                        groupIds.add(nextId)
                        j++
                    } else {
                        break
                    }
                }
                if (groupIds.size > 1) {
                    blocks.add(
                        SidePanelFeedBlock.Merged(
                            groupIds = groupIds,
                            mergeGroup = mg,
                            category = meta.category
                        )
                    )
                } else {
                    blocks.add(
                        SidePanelFeedBlock.Single(
                            widgetId = wId,
                            category = meta.category
                        )
                    )
                }
                i = j
            } else {
                blocks.add(
                    SidePanelFeedBlock.Single(
                        widgetId = wId,
                        category = meta.category
                    )
                )
                i++
            }
        }
        return blocks
    }

    fun requestResetConfirm(
        title: String = RESET_DEFAULT_TITLE,
        message: String = RESET_DEFAULT_MESSAGE,
        onConfirm: () -> Unit
    ) {
        resetConfirm = ResetConfirmSpec(title, message, onConfirm = onConfirm)
    }

    fun dismissResetConfirm() {
        resetConfirm = null
    }

    fun toggleEditMode(force: Boolean? = null) {
        if (activeSubscreen != null) {
            activeSubscreen = null
        }
        cancelWidgetDrag()
        val next = force ?: !editMode
        editMode = next
    }

    fun openSubscreen(subscreenName: String) {
        if (editMode) {
            cancelWidgetDrag()
            editMode = false
        }
        appsPickMode = false
        resetConfirm = null
        activeSubscreen = subscreenName
    }

    fun closeSubscreen() {
        appsPickMode = false
        resetConfirm = null
        activeSubscreen = null
    }

    fun resetCurrentSubscreen() {
        when (activeSubscreen) {
            "crosshair" -> {
                crosshair = SidePanelCrosshairState()
                saveCurrentAppPreferences()
                showToastRes(R.string.sidepanel_toast_crosshair_reset, "Crosshair settings reset", "restart_alt")
            }
            "liveMonitor" -> {
                liveMonitor = SidePanelLiveMonitorState()
                saveCurrentAppPreferences()
                showToastRes(R.string.sidepanel_toast_livemonitor_reset, "Live Monitor settings reset", "restart_alt")
            }
            "display" -> {
                visualFilter = "default"
                rgbRed = 100
                rgbGreen = 100
                rgbBlue = 100
                saturation = 100
                sharpness = 35
                shadowBoost = 20
                touchSampling = 720
                touchSensitivity = 7
                saveCurrentAppPreferences()
                onDisplayFilterChangedRequest?.invoke()
                showToastRes(R.string.sidepanel_toast_display_reset, "Display & RGB balance reset", "restart_alt")
            }
            "appsManager" -> {
                quickApps.clear()
                quickApps.addAll(defaultQuickApps)
                onQuickAppsChanged?.invoke(quickApps.toList())
                showToastRes(R.string.sidepanel_toast_shortcuts_reset, "App shortcuts reset", "restart_alt")
            }
        }
    }

    fun startWidgetDrag(
        widgetId: String,
        fromLibrary: Boolean,
        sourceIndex: Int,
        initialPointerInWorkspace: Offset,
        grabOffset: Offset
    ) {
        draggingWidgetId = widgetId
        draggingFromLibrary = fromLibrary
        draggingSourceIndex = sourceIndex
        dragPointerInWorkspace = initialPointerInWorkspace
        dragGrabOffset = grabOffset
        dropTargetIndex = if (fromLibrary) 0 else sourceIndex.coerceIn(0, activeWidgets.size.coerceAtLeast(1) - 1)
        isHoveringLibraryDropZone = false
    }

    fun updateWidgetDrag(
        pointerInWorkspace: Offset,
        targetIndex: Int,
        hoveringLibrary: Boolean
    ) {
        if (draggingWidgetId == null) return
        dragPointerInWorkspace = pointerInWorkspace
        isHoveringLibraryDropZone = hoveringLibrary
        if (!hoveringLibrary && targetIndex >= 0) {
            val maxIdx = if (draggingFromLibrary) activeWidgets.size else (activeWidgets.size - 1).coerceAtLeast(0)
            dropTargetIndex = targetIndex.coerceIn(0, maxIdx)
        }
    }

    fun commitWidgetDrag() {
        val wId = draggingWidgetId ?: return
        val fromLib = draggingFromLibrary
        val srcIdx = draggingSourceIndex
        val dstIdx = dropTargetIndex
        val hoverLib = isHoveringLibraryDropZone
        val finalOffset = dragPointerInWorkspace - dragGrabOffset

        draggingWidgetId = null
        draggingFromLibrary = false
        draggingSourceIndex = -1
        dropTargetIndex = -1
        isHoveringLibraryDropZone = false

        val title = widgetCatalog[wId]?.title ?: wId
        if (fromLib) {
            if (!hoverLib) {
                libraryWidgets.remove(wId)
                if (!activeWidgets.contains(wId)) {
                    val insertIdx = dstIdx.coerceIn(0, activeWidgets.size)
                    activeWidgets.add(insertIdx, wId)
                    saveWidgetLayoutPreferences()
                    droppingWidgetId = wId
                    droppingWidgetOffset = finalOffset
                }
            }
        } else {
            if (hoverLib) {
                removeWidgetToLibrary(wId)
            } else if (srcIdx in activeWidgets.indices && dstIdx in activeWidgets.indices) {
                if (srcIdx != dstIdx) {
                    moveActiveWidget(srcIdx, dstIdx)
                }
                droppingWidgetId = wId
                droppingWidgetOffset = finalOffset
            }
        }
    }

    fun cancelWidgetDrag() {
        draggingWidgetId = null
        draggingFromLibrary = false
        draggingSourceIndex = -1
        dropTargetIndex = -1
        isHoveringLibraryDropZone = false
    }

    fun removeWidgetToLibrary(widgetId: String) {
        if (activeWidgets.remove(widgetId)) {
            if (!libraryWidgets.contains(widgetId)) {
                libraryWidgets.add(0, widgetId)
            }
            saveWidgetLayoutPreferences()
        }
    }

    fun addWidgetFromLibrary(widgetId: String, atIndex: Int = 0) {
        if (libraryWidgets.remove(widgetId)) {
            if (!activeWidgets.contains(widgetId)) {
                val idx = atIndex.coerceIn(0, activeWidgets.size)
                activeWidgets.add(idx, widgetId)
            }
            saveWidgetLayoutPreferences()
        }
    }

    fun moveActiveWidget(fromIndex: Int, toIndex: Int) {
        if (fromIndex in activeWidgets.indices && toIndex in activeWidgets.indices && fromIndex != toIndex) {
            val item = activeWidgets.removeAt(fromIndex)
            activeWidgets.add(toIndex, item)
            saveWidgetLayoutPreferences()
        }
    }

    fun resetDefaultWidgets() {
        activeWidgets.clear()
        activeWidgets.addAll(DEFAULT_ACTIVE_WIDGETS)
        libraryWidgets.clear()
        libraryWidgets.addAll(DEFAULT_LIBRARY_WIDGETS)
        saveWidgetLayoutPreferences()
    }

    fun toggleAutoMode() {
        val nextAuto = !isAutoMode
        isAutoMode = nextAuto
        onToggleAutoModeRequest?.invoke(nextAuto)
    }

    fun updateTouchRecord(updated: SidePanelTouchRecordItem) {
        val idx = touchRecords.indexOfFirst { it.id == updated.id }
        if (idx != -1) {
            touchRecords[idx] = updated
            onTouchRecordsChanged?.invoke()
        }
    }

    fun deleteTouchRecord(id: String) {
        val idx = touchRecords.indexOfFirst { it.id == id }
        if (idx != -1) {
            val removed = touchRecords.removeAt(idx)
            if (editingTouchRecordId == id) editingTouchRecordId = null
            onDeleteTouchRecordRequest?.invoke(removed)
            onTouchRecordsChanged?.invoke()
        }
    }

    fun selectRefreshRate(hz: Int) {
        if (pendingRefreshRateHz != null) return
        if (kotlin.math.abs(hz - currentRefreshRate) <= 2) return
        pendingRefreshRateHz = hz
        onRefreshRateSelectedRequest?.invoke(hz)
    }

    fun selectPerformanceProfile(profileId: String) {
        val code = when (profileId) {
            "saving" -> "3"
            "balanced" -> "2"
            else -> "1"
        }
        if (isAutoMode && isRootAvailable) {
            showToastRes(
                R.string.sidepanel_toast_auto_mode_active,
                "Auto Mode is active — tap Auto Mode chip to switch manually",
                "auto_fix_high"
            )
            return
        }
        activeProfile = profileId
        currentProfileCode = code
        profileSessionStartMs = System.currentTimeMillis()
        profileDurationText = "00:00:00"
        onSelectProfileRequest?.invoke(code)
    }

    fun nudgeGaugeLoad(target: String) {
        // No-op: live load is already visible on the gauge.
    }

    private var unmutedVolumeCache = 40

    fun updateHorizontalBrightness(value: Int) {
        val clamped = value.coerceIn(5, 100)
        brightness = clamped
        if (autoBrightness) {
            autoBrightness = false
            onAutoBrightnessChangedRequest?.invoke(false)
        }
        onBrightnessChangedRequest?.invoke(clamped)
    }

    fun commitHorizontalBrightness(value: Int) {
        val clamped = value.coerceIn(5, 100)
        brightness = clamped
        onBrightnessCommittedRequest?.invoke(clamped)
    }

    fun toggleAutoBrightness() {
        val next = !autoBrightness
        autoBrightness = next
        onAutoBrightnessChangedRequest?.invoke(next)
    }

    fun updateHorizontalVolume(value: Int) {
        val clamped = value.coerceIn(0, 100)
        volume = clamped
        muted = clamped == 0
        if (!muted) unmutedVolumeCache = clamped
        onVolumeChangedRequest?.invoke(clamped, muted)
    }

    fun commitHorizontalVolume(value: Int) {
        val clamped = value.coerceIn(0, 100)
        volume = clamped
        muted = clamped == 0
        if (!muted) unmutedVolumeCache = clamped
        onVolumeCommittedRequest?.invoke(clamped, muted)
    }

    fun toggleMuteAudio() {
        muted = !muted
        if (muted) {
            if (volume > 0) unmutedVolumeCache = volume
            onVolumeChangedRequest?.invoke(0, true)
            onVolumeCommittedRequest?.invoke(0, true)
        } else {
            val restored = if (volume > 0) volume else unmutedVolumeCache.coerceIn(10, 100)
            volume = restored
            onVolumeChangedRequest?.invoke(restored, false)
            onVolumeCommittedRequest?.invoke(restored, false)
        }
    }

    fun setQuickToolActive(toolId: String, active: Boolean) {
        val idx = quickTools.indexOfFirst { it.id == toolId }
        if (idx != -1 && quickTools[idx].active != active) {
            quickTools[idx] = quickTools[idx].copy(active = active)
        }
    }

    fun triggerQuickTool(toolId: String) {
        val idx = quickTools.indexOfFirst { it.id == toolId }
        if (idx == -1) return
        val tool = quickTools[idx]
        when (toolId) {
            "cleanup", "screenshot" -> {
                onQuickToolActionRequest?.invoke(toolId, true)
                return
            }
            "record" -> {
                onQuickToolActionRequest?.invoke(toolId, !tool.active)
                return
            }
            else -> {
                val updated = tool.copy(active = !tool.active)
                quickTools[idx] = updated
                saveCurrentAppPreferences()
                onQuickToolActionRequest?.invoke(toolId, updated.active)
            }
        }
    }

    fun setAntiInterferenceActive(id: String, active: Boolean) {
        val idx = antiInterference.indexOfFirst { it.id == id }
        if (idx == -1) return
        val item = antiInterference[idx]
        if (item.active != active) {
            antiInterference[idx] = item.copy(active = active)
        }
    }

    fun syncSystemDndState(active: Boolean) {
        setAntiInterferenceActive("dnd", active)
    }

    fun toggleAntiInterference(id: String) {
        val idx = antiInterference.indexOfFirst { it.id == id }
        if (idx == -1) return
        val item = antiInterference[idx]
        val updated = item.copy(active = !item.active)
        antiInterference[idx] = updated
        if (id != "dnd" && id != "gesture_lock") {
            saveCurrentAppPreferences()
        }
        onAntiInterferenceChangedRequest?.invoke(id, updated.active)
    }

    fun toggleCrosshairQuick() {
        crosshair = crosshair.copy(enabled = !crosshair.enabled)
        saveCurrentAppPreferences()
    }

    fun toggleCrosshairOutline() {
        crosshair = crosshair.copy(outline = !crosshair.outline)
        saveCurrentAppPreferences()
    }

    fun toggleCrosshairLayer(layerKey: String) {
        crosshair = when (layerKey) {
            "showDot" -> crosshair.copy(showDot = !crosshair.showDot, enabled = true)
            "showCross" -> crosshair.copy(showCross = !crosshair.showCross, enabled = true)
            "showCircle" -> crosshair.copy(showCircle = !crosshair.showCircle, enabled = true)
            "showAngle" -> crosshair.copy(showAngle = !crosshair.showAngle, enabled = true)
            else -> crosshair
        }
        saveCurrentAppPreferences()
    }

    fun setCrosshairStyle(styleName: String) {
        crosshair = when (styleName) {
            "dot" -> crosshair.copy(
                style = styleName,
                enabled = true,
                showDot = true,
                showCross = false,
                showCircle = false,
                showAngle = false
            )
            "cross" -> crosshair.copy(
                style = styleName,
                enabled = true,
                showDot = true,
                showCross = true,
                showCircle = false,
                showAngle = false
            )
            "circle" -> crosshair.copy(
                style = styleName,
                enabled = true,
                showDot = true,
                showCross = false,
                showCircle = true,
                showAngle = false
            )
            "chevron" -> crosshair.copy(
                style = styleName,
                enabled = true,
                showDot = true,
                showCross = false,
                showCircle = false,
                showAngle = true
            )
            else -> crosshair
        }
        saveCurrentAppPreferences()
    }

    fun setCrosshairColor(hex: String) {
        crosshair = crosshair.copy(colorHex = hex, enabled = true)
        saveCurrentAppPreferences()
    }

    fun updateCrosshairThickness(value: Float) {
        val snapped = (Math.round(value * 2f) / 2f).coerceIn(1f, 8f)
        crosshair = crosshair.copy(thickness = snapped)
        saveCurrentAppPreferences()
    }

    fun updateCrosshairSize(value: Float) {
        crosshair = crosshair.copy(size = value.coerceIn(8f, 56f))
        saveCurrentAppPreferences()
    }

    fun updateCrosshairGap(value: Float) {
        crosshair = crosshair.copy(gap = value.coerceIn(0f, 28f))
        saveCurrentAppPreferences()
    }

    fun toggleFloatingHud() {
        liveMonitor = liveMonitor.copy(enabled = !liveMonitor.enabled, showFps = true)
        saveCurrentAppPreferences()
    }

    fun setLiveMonitorLayoutStyle(styleName: String) {
        liveMonitor = liveMonitor.copy(
            layoutStyle = normalizeLiveMonitorLayoutStyle(styleName),
            showFps = true
        )
        saveCurrentAppPreferences()
    }

    fun toggleLiveMonitorMetric(metricKey: String) {
        val cur = liveMonitor
        val updated = when (metricKey) {
            "cpu" -> cur.copy(showCpu = !cur.showCpu)
            "gpu" -> cur.copy(showGpu = !cur.showGpu)
            "temp" -> cur.copy(showTemp = !cur.showTemp)
            "ping" -> cur.copy(showPing = !cur.showPing)
            "battery" -> cur.copy(showBattery = !cur.showBattery)
            "profile" -> cur.copy(showProfile = !cur.showProfile)
            else -> cur
        }.copy(showFps = true)
        liveMonitor = updated
        saveCurrentAppPreferences()
    }

    fun updateLiveMonitorOpacity(opacityPct: Int, persist: Boolean = true) {
        liveMonitor = liveMonitor.copy(opacity = opacityPct.coerceIn(40, 100))
        if (persist) saveCurrentAppPreferences()
    }

    fun updateLiveMonitorScale(scalePct: Int, persist: Boolean = true) {
        liveMonitor = liveMonitor.copy(scalePercent = scalePct.coerceIn(75, 140))
        if (persist) saveCurrentAppPreferences()
    }

    fun persistLiveMonitorPreferences() {
        saveCurrentAppPreferences()
    }

    fun updateLiveMonitorTempSource(source: String) {
        liveMonitor = if (source == "off") {
            liveMonitor.copy(showTemp = false, showFps = true)
        } else {
            liveMonitor.copy(tempSource = source, showTemp = true, showFps = true)
        }
        saveCurrentAppPreferences()
    }

    fun selectVisualFilter(filterId: String) {
        val normalized = normalizeColorFilterId(filterId)
        visualFilter = normalized
        when (normalized) {
            "default" -> {
                rgbRed = 100; rgbGreen = 100; rgbBlue = 100; saturation = 100
            }
            "vivid" -> {
                rgbRed = 100; rgbGreen = 100; rgbBlue = 100; saturation = 125
            }
            "warm" -> {
                rgbRed = 105; rgbGreen = 100; rgbBlue = 95; saturation = 110
            }
            "cool" -> {
                rgbRed = 95; rgbGreen = 95; rgbBlue = 105; saturation = 100
            }
            "amoled" -> {
                rgbRed = 102; rgbGreen = 102; rgbBlue = 102; saturation = 115
            }
        }
        saveCurrentAppPreferences()
        onDisplayFilterChangedRequest?.invoke()
    }

    private fun syncVisualFilterFromSliders() {
        visualFilter = when {
            rgbRed == 100 && rgbGreen == 100 && rgbBlue == 100 && saturation == 100 -> "default"
            rgbRed == 100 && rgbGreen == 100 && rgbBlue == 100 && saturation == 125 -> "vivid"
            rgbRed == 105 && rgbGreen == 100 && rgbBlue == 95 && saturation == 110 -> "warm"
            rgbRed == 95 && rgbGreen == 95 && rgbBlue == 105 && saturation == 100 -> "cool"
            rgbRed == 102 && rgbGreen == 102 && rgbBlue == 102 && saturation == 115 -> "amoled"
            else -> "custom"
        }
    }

    fun updateRgbRedChannel(value: Int) {
        rgbRed = value.coerceIn(0, 200)
        syncVisualFilterFromSliders()
        saveCurrentAppPreferences()
        onDisplayFilterChangedRequest?.invoke()
    }

    fun updateRgbGreenChannel(value: Int) {
        rgbGreen = value.coerceIn(0, 200)
        syncVisualFilterFromSliders()
        saveCurrentAppPreferences()
        onDisplayFilterChangedRequest?.invoke()
    }

    fun updateRgbBlueChannel(value: Int) {
        rgbBlue = value.coerceIn(0, 200)
        syncVisualFilterFromSliders()
        saveCurrentAppPreferences()
        onDisplayFilterChangedRequest?.invoke()
    }

    fun updateDisplaySaturation(value: Int) {
        saturation = value.coerceIn(0, 200)
        syncVisualFilterFromSliders()
        saveCurrentAppPreferences()
        onDisplayFilterChangedRequest?.invoke()
    }

    fun launchQuickApp(packageName: String) {
        onLaunchAppRequest?.invoke(packageName)
    }

    fun toggleQuickApp(packageName: String) {
        if (quickApps.contains(packageName)) {
            quickApps.remove(packageName)
        } else {
            quickApps.add(packageName)
        }
        onQuickAppsChanged?.invoke(quickApps.toList())
    }
}

fun normalizeScreenRecAudioMode(raw: String?): String = when (raw?.lowercase()) {
    "none", "off", "0" -> "none"
    "mic", "2" -> "mic"
    "both", "internal_mic", "3" -> "both"
    else -> "internal"
}

fun loadScreenRecAudioMode(prefs: SharedPreferences): String {
    val stored = prefs.getString("gs_rec_audio_mode", null)
    if (!stored.isNullOrBlank()) {
        return normalizeScreenRecAudioMode(stored)
    }
    return if (prefs.getBoolean("gs_rec_audio", true)) "internal" else "none"
}
