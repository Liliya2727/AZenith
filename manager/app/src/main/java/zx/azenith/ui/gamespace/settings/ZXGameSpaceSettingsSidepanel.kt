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

package zx.azenith.ui.gamespace.settings

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import zx.azenith.R
import zx.azenith.ui.component.GamepadInput
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.ZenithSlider
import zx.azenith.ui.component.gamepadFocusOutline
import zx.azenith.ui.gamespace.GameSpaceInputSource
import zx.azenith.ui.gamespace.GameSpaceOverlayState
import zx.azenith.ui.gamespace.SettingsActionCard
import zx.azenith.ui.gamespace.SettingsSwitchCard
import zx.azenith.ui.sidepanel.ZXSidePanelService
import zx.azenith.ui.util.AudioUtil

private enum class SidepanelSubTab {
    Main,
    ScreenRecorder
}

@Composable
internal fun SettingsSidepanelPane(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    val screenRecSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    var currentSubTab by remember { mutableStateOf(SidepanelSubTab.Main) }
    var previousSubTab by remember { mutableStateOf(SidepanelSubTab.Main) }
    val screenRecCardRequester = remember { FocusRequester() }
    val subTabPaneRequesters = remember { SidepanelSubTab.entries.associateWith { FocusRequester() } }
    val subTabFirstRequesters = remember { SidepanelSubTab.entries.associateWith { FocusRequester() } }
    val subTabFirstAttached = remember { mutableStateMapOf<SidepanelSubTab, Boolean>() }
    var screenRecCardAttached by remember { mutableStateOf(false) }
    val subTabOverlayToken = remember { Any() }

    DisposableEffect(currentSubTab) {
        if (currentSubTab != SidepanelSubTab.Main) {
            GameSpaceOverlayState.acquire(subTabOverlayToken, "Sidepanel:$currentSubTab")
        }
        onDispose {
            GameSpaceOverlayState.release(subTabOverlayToken)
        }
    }

    LaunchedEffect(currentSubTab) {
        val useGamepad = GameSpaceInputSource.isGamepadLast ||
            GamepadInput.dpadMode ||
            GamepadInput.controllerConnected
        if (currentSubTab != SidepanelSubTab.Main) {
            if (useGamepad) {
                GamepadInput.onDpadKey()
                val targetSubTab = currentSubTab
                val firstRequester = subTabFirstRequesters.getValue(targetSubTab)
                val paneRequester = subTabPaneRequesters.getValue(targetSubTab)
                val attached = withTimeoutOrNull(600L) {
                    snapshotFlow { subTabFirstAttached[targetSubTab] == true }.first { it }
                } == true
                var seeded = false
                if (attached) {
                    seeded = runCatching { firstRequester.requestFocus() }.getOrDefault(false)
                    if (!seeded) {
                        withTimeoutOrNull(400L) {
                            while (!seeded) {
                                withFrameNanos { }
                                seeded = runCatching { firstRequester.requestFocus() }.getOrDefault(false) ||
                                    runCatching { paneRequester.requestFocus() }.getOrDefault(false)
                            }
                        }
                    }
                } else {
                    runCatching { paneRequester.requestFocus() }
                }
            }
        } else if (previousSubTab != SidepanelSubTab.Main) {
            if (useGamepad) {
                GamepadInput.onDpadKey()
                val attached = withTimeoutOrNull(600L) {
                    snapshotFlow { screenRecCardAttached }.first { it }
                } == true
                if (attached) {
                    var seeded = runCatching { screenRecCardRequester.requestFocus() }.getOrDefault(false)
                    if (!seeded) {
                        withTimeoutOrNull(400L) {
                            while (!seeded) {
                                withFrameNanos { }
                                seeded = runCatching { screenRecCardRequester.requestFocus() }.getOrDefault(false)
                            }
                        }
                    }
                }
            }
        }
        previousSubTab = currentSubTab
    }

    BackHandler(enabled = currentSubTab != SidepanelSubTab.Main) {
        AudioUtil.playCancel(context)
        currentSubTab = SidepanelSubTab.Main
    }

    var sidepanelOn by remember {
        mutableStateOf(prefs.getBoolean("gamespace_sidepanel_enabled", false))
    }
    var sidePanelSide by remember {
        mutableStateOf(prefs.getString("gamespace_sidepanel_side", "left") ?: "left")
    }
    var sidePanelSensitivity by remember {
        mutableIntStateOf(prefs.getInt("gamespace_sidepanel_sensitivity", 65).coerceIn(20, 100))
    }
    var sidePanelLength by remember {
        mutableIntStateOf(prefs.getInt("gamespace_sidepanel_length", 50).coerceIn(20, 100))
    }
    var recResolution by remember {
        mutableStateOf(prefs.getString("gs_rec_resolution", "720p") ?: "720p")
    }
    var recFps by remember {
        mutableIntStateOf(prefs.getInt("gs_rec_fps", 60).coerceIn(30, 120))
    }
    var recBitrate by remember {
        mutableIntStateOf(prefs.getInt("gs_rec_bitrate_mbps", 6).coerceIn(4, 24))
    }
    var recAudio by remember {
        mutableStateOf(prefs.getBoolean("gs_rec_audio", true))
    }
    var recFloatingIndicator by remember {
        mutableStateOf(prefs.getBoolean("gs_rec_floating_indicator", true))
    }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                "gamespace_sidepanel_enabled" -> {
                    sidepanelOn = sp.getBoolean("gamespace_sidepanel_enabled", false)
                }
                "gamespace_sidepanel_side" -> {
                    sidePanelSide = sp.getString("gamespace_sidepanel_side", "left") ?: "left"
                }
                "gamespace_sidepanel_sensitivity" -> {
                    sidePanelSensitivity = sp.getInt("gamespace_sidepanel_sensitivity", 65).coerceIn(20, 100)
                }
                "gamespace_sidepanel_length" -> {
                    sidePanelLength = sp.getInt("gamespace_sidepanel_length", 50).coerceIn(20, 100)
                }
                "gs_rec_resolution" -> {
                    recResolution = sp.getString("gs_rec_resolution", "720p") ?: "720p"
                }
                "gs_rec_fps" -> {
                    recFps = sp.getInt("gs_rec_fps", 60).coerceIn(30, 120)
                }
                "gs_rec_bitrate_mbps" -> {
                    recBitrate = sp.getInt("gs_rec_bitrate_mbps", 6).coerceIn(4, 24)
                }
                "gs_rec_audio" -> {
                    recAudio = sp.getBoolean("gs_rec_audio", true)
                }
                "gs_rec_floating_indicator" -> {
                    recFloatingIndicator = sp.getBoolean("gs_rec_floating_indicator", true)
                }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    AnimatedContent(
        targetState = currentSubTab,
        transitionSpec = {
            if (targetState != SidepanelSubTab.Main) {
                (slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn())
                    .togetherWith(slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -it / 3 } + fadeOut())
            } else {
                (slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -it / 3 } + fadeIn())
                    .togetherWith(slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it } + fadeOut())
            }
        },
        modifier = modifier.fillMaxSize(),
        label = "SidepanelSubTabTransition"
    ) { subTab ->
        DisposableEffect(subTab) {
            onDispose {
                subTabFirstAttached.remove(subTab)
                if (subTab == SidepanelSubTab.Main) {
                    screenRecCardAttached = false
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(subTabPaneRequesters.getValue(subTab))
                .focusProperties {
                    canFocus = false
                    if (subTab != currentSubTab) {
                        onEnter = { cancelFocusChange() }
                    } else if (subTab != SidepanelSubTab.Main) {
                        onExit = {
                            if (currentSubTab == subTab) {
                                cancelFocusChange()
                            }
                        }
                    }
                }
                .focusGroup()
        ) {
            when (subTab) {
                SidepanelSubTab.Main -> {
                    SidepanelMainSubPane(
                        sidepanelOn = sidepanelOn,
                        onSidepanelToggle = { checked ->
                            if (checked && !Settings.canDrawOverlays(context)) {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                runCatching { context.startActivity(intent) }
                                return@SidepanelMainSubPane
                            }
                            sidepanelOn = checked
                            prefs.edit().putBoolean("gamespace_sidepanel_enabled", checked).apply()
                            if (!checked) {
                                ZXSidePanelService.hide(context)
                            }
                        },
                        sidePanelSide = sidePanelSide,
                        sidePanelSensitivity = sidePanelSensitivity,
                        sidePanelLength = sidePanelLength,
                        onSideChanged = {
                            sidePanelSide = it
                            prefs.edit().putString("gamespace_sidepanel_side", it).apply()
                        },
                        onSensitivityCommitted = {
                            sidePanelSensitivity = it
                            prefs.edit().putInt("gamespace_sidepanel_sensitivity", it).apply()
                        },
                        onLengthCommitted = {
                            sidePanelLength = it
                            prefs.edit().putInt("gamespace_sidepanel_length", it).apply()
                        },
                        screenRecSupported = screenRecSupported,
                        recResolution = recResolution,
                        recFps = recFps,
                        recBitrate = recBitrate,
                        screenRecCardRequester = screenRecCardRequester,
                        onScreenRecCardPositioned = { screenRecCardAttached = true },
                        onOpenScreenRecorder = {
                            currentSubTab = SidepanelSubTab.ScreenRecorder
                        }
                    )
                }

                SidepanelSubTab.ScreenRecorder -> {
                    ScreenRecorderSubPane(
                        recResolution = recResolution,
                        recFps = recFps,
                        recBitrate = recBitrate,
                        recAudio = recAudio,
                        recFloatingIndicator = recFloatingIndicator,
                        onResolutionSelected = {
                            recResolution = it
                            prefs.edit().putString("gs_rec_resolution", it).apply()
                        },
                        onFpsSelected = {
                            recFps = it
                            prefs.edit().putInt("gs_rec_fps", it).apply()
                        },
                        onBitrateSelected = {
                            recBitrate = it
                            prefs.edit().putInt("gs_rec_bitrate_mbps", it).apply()
                        },
                        onAudioToggle = {
                            recAudio = it
                            prefs.edit().putBoolean("gs_rec_audio", it).apply()
                        },
                        onFloatingIndicatorToggle = {
                            recFloatingIndicator = it
                            prefs.edit().putBoolean("gs_rec_floating_indicator", it).apply()
                        },
                        firstFocusRequester = subTabFirstRequesters.getValue(SidepanelSubTab.ScreenRecorder),
                        onFirstPositioned = { subTabFirstAttached[SidepanelSubTab.ScreenRecorder] = true },
                        onBackClick = {
                            AudioUtil.playCancel(context)
                            currentSubTab = SidepanelSubTab.Main
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SidepanelMainSubPane(
    sidepanelOn: Boolean,
    onSidepanelToggle: (Boolean) -> Unit,
    sidePanelSide: String,
    sidePanelSensitivity: Int,
    sidePanelLength: Int,
    onSideChanged: (String) -> Unit,
    onSensitivityCommitted: (Int) -> Unit,
    onLengthCommitted: (Int) -> Unit,
    screenRecSupported: Boolean,
    recResolution: String,
    recFps: Int,
    recBitrate: Int,
    screenRecCardRequester: FocusRequester,
    onScreenRecCardPositioned: () -> Unit,
    onOpenScreenRecorder: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
    RegisterGamepadActions(columnScrollState = scrollState)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column {
            Text(
                text = stringResource(R.string.sidepanels_title),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface
            )
            Text(
                text = stringResource(R.string.sidepanel_settings_desc),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }

        SettingsSwitchCard(
            icon = Icons.AutoMirrored.Rounded.ViewSidebar,
            title = stringResource(R.string.sidepanel_enable_title),
            summary = stringResource(R.string.sidepanel_enable_desc),
            checked = sidepanelOn,
            onCheckedChange = onSidepanelToggle
        )

        CustomizeSidePanelSection(
            sidePanelSide = sidePanelSide,
            initialSensitivity = sidePanelSensitivity,
            initialLength = sidePanelLength,
            onSideChanged = onSideChanged,
            onSensitivityCommitted = onSensitivityCommitted,
            onLengthCommitted = onLengthCommitted
        )

        if (screenRecSupported) {
            val resLabel = when (recResolution) {
                "1080p" -> "1080p"
                "native" -> "Native"
                else -> "720p"
            }
            SettingsActionCard(
                icon = Icons.Rounded.Videocam,
                title = stringResource(R.string.sidepanel_screenrecord_title),
                summary = "$resLabel • $recFps FPS • $recBitrate Mbps",
                focusRequester = screenRecCardRequester,
                onPositioned = onScreenRecCardPositioned,
                onClick = onOpenScreenRecorder
            )
        }
    }
}

@Composable
private fun ScreenRecorderSubPane(
    recResolution: String,
    recFps: Int,
    recBitrate: Int,
    recAudio: Boolean,
    recFloatingIndicator: Boolean,
    onResolutionSelected: (String) -> Unit,
    onFpsSelected: (Int) -> Unit,
    onBitrateSelected: (Int) -> Unit,
    onAudioToggle: (Boolean) -> Unit,
    onFloatingIndicatorToggle: (Boolean) -> Unit,
    firstFocusRequester: FocusRequester,
    onFirstPositioned: () -> Unit,
    onBackClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
    RegisterGamepadActions(
        columnScrollState = scrollState,
        onBack = {
            onBackClick()
            true
        }
    )

    val resOptions = remember {
        listOf("720p" to "720p (Light)", "1080p" to "1080p (HD)", "native" to "Native")
    }
    val fpsOptions = remember { listOf(30, 60, 90, 120) }
    val bitrateOptions = remember { listOf(4, 6, 8, 12, 16, 20) }
    val resLabel = when (recResolution) {
        "1080p" -> "1080p"
        "native" -> "Native"
        else -> "720p"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SidepanelSubTabHeader(
            title = stringResource(R.string.sidepanel_screenrecord_title),
            subtitle = "$resLabel • $recFps FPS • $recBitrate Mbps",
            onBackClick = onBackClick
        )

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Resolution
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Resolution",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        resOptions.forEachIndexed { idx, (key, label) ->
                            RecPresetPill(
                                label = label,
                                selected = recResolution == key,
                                onClick = { onResolutionSelected(key) },
                                modifier = Modifier
                                    .weight(1f)
                                    .then(
                                        if (idx == 0) {
                                            Modifier
                                                .onGloballyPositioned { onFirstPositioned() }
                                                .focusRequester(firstFocusRequester)
                                        } else {
                                            Modifier
                                        }
                                    )
                            )
                        }
                    }
                }

                // Frame rate
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Frame rate",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        fpsOptions.forEach { fps ->
                            RecPresetPill(
                                label = "$fps FPS",
                                selected = recFps == fps,
                                onClick = { onFpsSelected(fps) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Video bitrate
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Video bitrate",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        bitrateOptions.forEach { mbps ->
                            RecPresetPill(
                                label = "${mbps}M",
                                selected = recBitrate == mbps,
                                onClick = { onBitrateSelected(mbps) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        SettingsSwitchCard(
            icon = Icons.Rounded.GraphicEq,
            title = "Internal audio",
            summary = "Capture game sound while speaker stays active",
            checked = recAudio,
            onCheckedChange = onAudioToggle
        )

        SettingsSwitchCard(
            icon = Icons.Rounded.PictureInPictureAlt,
            title = "Floating indicator",
            summary = "Show recording timer pill over game",
            checked = recFloatingIndicator,
            onCheckedChange = onFloatingIndicatorToggle
        )
    }
}

@Composable
private fun RecPresetPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val pillRadius by animateIntAsState(
        targetValue = if (selected) 50 else 26,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "RecPresetRadius"
    )
    val pillShape = RoundedCornerShape(percent = pillRadius)
    Surface(
        shape = pillShape,
        color = if (selected) scheme.primary else scheme.surfaceContainerHighest,
        contentColor = if (selected) scheme.onPrimary else scheme.onSurface,
        modifier = modifier
            .gamepadFocusOutline(
                shape = pillShape,
                register = true,
                onActivate = onClick
            )
            .clip(pillShape)
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SidepanelSubTabHeader(
    title: String,
    subtitle: String,
    onBackClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val backShape = CircleShape

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = backShape,
            color = scheme.surfaceContainerHigh.copy(alpha = 0.85f),
            contentColor = scheme.onSurface,
            modifier = Modifier
                .size(42.dp)
                .clip(backShape)
                .focusProperties { canFocus = false }
                .clickable(onClick = onBackClick)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun CustomizeSidePanelSection(
    sidePanelSide: String,
    initialSensitivity: Int,
    initialLength: Int,
    onSideChanged: (String) -> Unit,
    onSensitivityCommitted: (Int) -> Unit,
    onLengthCommitted: (Int) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var sliderSensitivity by remember(initialSensitivity) { mutableIntStateOf(initialSensitivity) }
    var sliderLength by remember(initialLength) { mutableIntStateOf(initialLength) }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = scheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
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
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.GridView,
                                contentDescription = null,
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.sidepanel_customize_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.sidepanel_customize_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Left Column: Pinned Edge Position
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.sidepanel_edge_position),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val sideOptions = listOf(
                            "left" to stringResource(R.string.sidepanel_side_left),
                            "right" to stringResource(R.string.sidepanel_side_right)
                        )
                        sideOptions.forEach { (sideKey, title) ->
                            val selected = sidePanelSide == sideKey
                            val cornerPercent by animateIntAsState(
                                targetValue = if (selected) 28 else 18,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioLowBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                ),
                                label = "SidePanelEdgeCorner"
                            )
                            val cardShape = RoundedCornerShape(percent = cornerPercent)
                            Surface(
                                shape = cardShape,
                                color = if (selected) scheme.primaryContainer else scheme.surfaceContainerHighest,
                                contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .gamepadFocusOutline(
                                        shape = cardShape,
                                        register = true,
                                        onActivate = { onSideChanged(sideKey) }
                                    )
                                    .clip(cardShape)
                                    .focusProperties { canFocus = false }
                                    .clickable { onSideChanged(sideKey) }
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = scheme.surfaceContainerLow,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(40.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .align(
                                                        if (sideKey == "left") Alignment.CenterStart
                                                        else Alignment.CenterEnd
                                                    )
                                                    .width(5.dp)
                                                    .height((11f + (sliderLength / 100f) * 16f).dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (selected) scheme.primary else scheme.onSurfaceVariant
                                                    )
                                            )
                                            Icon(
                                                imageVector = if (sideKey == "left") {
                                                    Icons.Rounded.ChevronRight
                                                } else {
                                                    Icons.AutoMirrored.Rounded.ArrowBack
                                                },
                                                contentDescription = null,
                                                tint = if (selected) scheme.primary else scheme.onSurfaceVariant,
                                                modifier = Modifier
                                                    .align(
                                                        if (sideKey == "left") Alignment.CenterStart
                                                        else Alignment.CenterEnd
                                                    )
                                                    .padding(
                                                        start = if (sideKey == "left") 8.dp else 0.dp,
                                                        end = if (sideKey == "right") 8.dp else 0.dp
                                                    )
                                                    .size(16.dp)
                                            )
                                        }
                                    }

                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                // Right Column: Swipe-In Sensitivity
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.sidepanel_sensitivity),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface
                        )
                        Text(
                            text = "${sliderSensitivity}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.primary
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = scheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val presets = listOf(
                                    stringResource(R.string.sidepanel_sens_less) to 35,
                                    stringResource(R.string.sidepanel_sens_balanced) to 65,
                                    stringResource(R.string.sidepanel_sens_more) to 90
                                )
                                presets.forEach { (label, targetVal) ->
                                    val selected = when (targetVal) {
                                        35 -> sliderSensitivity <= 45
                                        90 -> sliderSensitivity >= 80
                                        else -> sliderSensitivity in 46..79
                                    }
                                    val pillRadius by animateIntAsState(
                                        targetValue = if (selected) 50 else 26,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioLowBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        ),
                                        label = "SensPresetRadius"
                                    )
                                    val pillShape = RoundedCornerShape(percent = pillRadius)
                                    val selectSensPreset = {
                                        sliderSensitivity = targetVal
                                        onSensitivityCommitted(targetVal)
                                    }
                                    Surface(
                                        shape = pillShape,
                                        color = if (selected) scheme.primary else scheme.surfaceContainerLow,
                                        contentColor = if (selected) scheme.onPrimary else scheme.onSurface,
                                        modifier = Modifier
                                            .weight(1f)
                                            .gamepadFocusOutline(
                                                shape = pillShape,
                                                register = true,
                                                onActivate = selectSensPreset
                                            )
                                            .clip(pillShape)
                                            .focusProperties { canFocus = false }
                                            .clickable(onClick = selectSensPreset)
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            ZenithSlider(
                                value = sliderSensitivity.toFloat(),
                                onValueChange = { raw ->
                                    val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(20, 100)
                                    if (snapped != sliderSensitivity) {
                                        sliderSensitivity = snapped
                                    }
                                },
                                onValueChangeFinished = {
                                    onSensitivityCommitted(sliderSensitivity)
                                },
                                valueRange = 20f..100f,
                                steps = 15,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(28.dp)
                            )
                        }
                    }
                }
            }

            // Bottom Row: Edge Bar Length (Dynamically scaled to screen size)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.sidepanel_edge_length),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    Text(
                        text = "${sliderLength}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = scheme.primary
                    )
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = scheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val lengthPresets = listOf(
                                stringResource(R.string.sidepanel_length_compact) to 30,
                                stringResource(R.string.sidepanel_length_balanced) to 50,
                                stringResource(R.string.sidepanel_length_long) to 80
                            )
                            lengthPresets.forEach { (label, targetVal) ->
                                val selected = when (targetVal) {
                                    30 -> sliderLength <= 38
                                    80 -> sliderLength >= 68
                                    else -> sliderLength in 39..67
                                }
                                val pillRadius by animateIntAsState(
                                    targetValue = if (selected) 50 else 26,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioLowBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    ),
                                    label = "LengthPresetRadius"
                                )
                                val pillShape = RoundedCornerShape(percent = pillRadius)
                                val selectLengthPreset = {
                                    sliderLength = targetVal
                                    onLengthCommitted(targetVal)
                                }
                                Surface(
                                    shape = pillShape,
                                    color = if (selected) scheme.primary else scheme.surfaceContainerLow,
                                    contentColor = if (selected) scheme.onPrimary else scheme.onSurface,
                                    modifier = Modifier
                                        .weight(1f)
                                        .gamepadFocusOutline(
                                            shape = pillShape,
                                            register = true,
                                            onActivate = selectLengthPreset
                                        )
                                        .clip(pillShape)
                                        .focusProperties { canFocus = false }
                                        .clickable(onClick = selectLengthPreset)
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        ZenithSlider(
                            value = sliderLength.toFloat(),
                            onValueChange = { raw ->
                                val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(20, 100)
                                if (snapped != sliderLength) {
                                    sliderLength = snapped
                                }
                            },
                            onValueChangeFinished = {
                                onLengthCommitted(sliderLength)
                            },
                            valueRange = 20f..100f,
                            steps = 15,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp)
                        )
                    }
                }
            }
        }
    }
}
