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

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package zx.azenith.ui.gamespace.settings

import androidx.compose.ui.res.pluralStringResource
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SwapVerticalCircle
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import zx.azenith.R
import zx.azenith.ui.component.DialogSpec
import zx.azenith.ui.component.GamepadInput
import zx.azenith.ui.component.ZenithSlider
import zx.azenith.ui.component.gamepadFocusOutline
import zx.azenith.ui.gamespace.GameSpaceDialog
import zx.azenith.ui.gamespace.GameSpaceInputSource
import zx.azenith.ui.gamespace.GameSpaceOverlayState
import zx.azenith.ui.gamespace.LocalGameSpaceSnackbarHostState
import zx.azenith.ui.gamespace.SettingsActionCard
import zx.azenith.ui.gamespace.SettingsSwitchCard
import zx.azenith.ui.util.AudioUtil
import zx.azenith.ui.util.BgmManager
import zx.azenith.ui.util.BgmTrack
import zx.azenith.ui.util.SoundEffectsState
import zx.azenith.ui.util.setCancelSoundEnabled
import zx.azenith.ui.util.setNoticeSoundEnabled
import zx.azenith.ui.util.setScrollSoundEnabled
import zx.azenith.ui.util.setSoundEffectsVolume
import zx.azenith.ui.util.setTapSoundEnabled
import zx.azenith.ui.viewmodel.SettingsViewModel

internal enum class AudioSubTab {
    Main,
    AdvancedSoundEffects,
    AdvancedBgm
}

private val blockLargeCorner = 22.dp
private val blockSmallCorner = 4.dp

private val blockTopShape = RoundedCornerShape(
    topStart = blockLargeCorner,
    topEnd = blockLargeCorner,
    bottomStart = blockSmallCorner,
    bottomEnd = blockSmallCorner
)
private val blockMiddleShape = RoundedCornerShape(blockSmallCorner)
private val blockBottomShape = RoundedCornerShape(
    topStart = blockSmallCorner,
    topEnd = blockSmallCorner,
    bottomStart = blockLargeCorner,
    bottomEnd = blockLargeCorner
)
private val blockSingleShape = RoundedCornerShape(blockLargeCorner)

@Composable
internal fun ZXGameSpaceSettingsAudio(
    settingsViewModel: SettingsViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    SettingsAudioPane(
        settingsViewModel = settingsViewModel,
        modifier = modifier
    )
}

@Composable
internal fun SettingsAudioPane(
    settingsViewModel: SettingsViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uiState by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme

    var currentSubTab by remember { mutableStateOf(AudioSubTab.Main) }
    var previousSubTab by remember { mutableStateOf(AudioSubTab.Main) }
    val sfxCardRequester = remember { FocusRequester() }
    val bgmCardRequester = remember { FocusRequester() }
    val subTabCardAttached = remember { mutableStateMapOf<AudioSubTab, Boolean>() }
    val subTabPaneRequesters = remember { AudioSubTab.entries.associateWith { FocusRequester() } }
    val subTabFirstRequesters = remember { AudioSubTab.entries.associateWith { FocusRequester() } }
    val subTabFirstAttached = remember { mutableStateMapOf<AudioSubTab, Boolean>() }
    val subTabOverlayToken = remember { Any() }

    DisposableEffect(currentSubTab) {
        if (currentSubTab != AudioSubTab.Main) {
            GameSpaceOverlayState.acquire(subTabOverlayToken, "Audio:$currentSubTab")
        }
        onDispose {
            GameSpaceOverlayState.release(subTabOverlayToken)
        }
    }

    LaunchedEffect(currentSubTab) {
        val useGamepad = GameSpaceInputSource.isGamepadLast ||
            GamepadInput.dpadMode ||
            GamepadInput.controllerConnected
        if (currentSubTab != AudioSubTab.Main) {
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
                    seeded = runCatching { paneRequester.requestFocus() }.getOrDefault(false)
                }
                Log.d("PAD", "gs audio subTab=$targetSubTab attached=$attached seeded=$seeded")
            }
        } else if (previousSubTab != AudioSubTab.Main) {
            val fromSubTab = previousSubTab
            if (useGamepad) {
                GamepadInput.onDpadKey()
                val originRequester = if (fromSubTab == AudioSubTab.AdvancedSoundEffects) {
                    sfxCardRequester
                } else {
                    bgmCardRequester
                }
                val attached = withTimeoutOrNull(600L) {
                    snapshotFlow { subTabCardAttached[fromSubTab] == true }.first { it }
                } == true
                var restored = false
                if (attached) {
                    restored = runCatching { originRequester.requestFocus() }.getOrDefault(false)
                    if (!restored) {
                        withTimeoutOrNull(400L) {
                            while (!restored) {
                                withFrameNanos { }
                                restored = runCatching { originRequester.requestFocus() }.getOrDefault(false)
                            }
                        }
                    }
                }
                Log.d("PAD", "gs audio restoreOrigin from=$fromSubTab attached=$attached restored=$restored")
            }
        }
        previousSubTab = currentSubTab
    }

    BackHandler(enabled = currentSubTab != AudioSubTab.Main) {
        AudioUtil.playCancel(context)
        currentSubTab = AudioSubTab.Main
    }

    val bgmEnabled by BgmManager.isEnabled.collectAsStateWithLifecycle()
    val bgmVolume by BgmManager.volume.collectAsStateWithLifecycle()
    val playlist by BgmManager.playlist.collectAsStateWithLifecycle()
    val currentTrack by BgmManager.currentTrack.collectAsStateWithLifecycle()
    val isPlaying by BgmManager.isPlaying.collectAsStateWithLifecycle()
    val nowPlayingEnabled by BgmManager.isNowPlayingEnabled.collectAsStateWithLifecycle()
    val isShuffleEnabled by BgmManager.isShuffleEnabled.collectAsStateWithLifecycle()
    val stagedTracks by BgmManager.stagedTracks.collectAsStateWithLifecycle()
    val playbackPositionMs by BgmManager.playbackPositionMs.collectAsStateWithLifecycle()
    val currentAlbumArt by BgmManager.currentAlbumArt.collectAsStateWithLifecycle()

    var isImportingMusic by remember { mutableStateOf(false) }
    val snackbarHostState = LocalGameSpaceSnackbarHostState.current

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            isImportingMusic = true
            scope.launch {
                try {
                    val count = BgmManager.addTracksFromUris(context, uris)
                    if (count > 0) {
                        val message = context.getString(R.string.bgm_added_tracks, count)
                        if (snackbarHostState != null) {
                            snackbarHostState.showSnackbar(message)
                        } else {
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        }
                    }
                } finally {
                    isImportingMusic = false
                }
            }
        }
    }

    val mainScrollState = rememberScrollState()
    AnimatedContent(
        targetState = currentSubTab,
        transitionSpec = {
            if (targetState != AudioSubTab.Main) {
                (slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn())
                    .togetherWith(slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -it / 3 } + fadeOut())
            } else {
                (slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -it / 3 } + fadeIn())
                    .togetherWith(slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it } + fadeOut())
            }
        },
        modifier = modifier.fillMaxSize(),
        label = "AudioSubTabTransition"
    ) { subTab ->
        DisposableEffect(subTab) {
            onDispose {
                subTabFirstAttached.remove(subTab)
                if (subTab == AudioSubTab.Main) {
                    subTabCardAttached.clear()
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
                    } else if (subTab != AudioSubTab.Main) {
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
                AudioSubTab.Main -> {
                    AudioMainSubPane(
                        scrollState = mainScrollState,
                        soundEffectsEnabled = uiState.soundEffects,
                        onSoundEffectsToggle = { settingsViewModel.setSoundEffects(it) },
                        bgmEnabled = bgmEnabled,
                        onBgmToggle = { BgmManager.setEnabled(context, it) },
                        bgmVolume = bgmVolume,
                        currentTrack = currentTrack,
                        currentAlbumArt = currentAlbumArt,
                        playbackPositionMs = playbackPositionMs,
                        isPlaying = isPlaying,
                        playlistSize = playlist.size,
                        sfxCardRequester = sfxCardRequester,
                        bgmCardRequester = bgmCardRequester,
                        onCardPositioned = { cardTab -> subTabCardAttached[cardTab] = true },
                        onOpenAdvancedSfx = {
                            AudioUtil.playOk(context)
                            currentSubTab = AudioSubTab.AdvancedSoundEffects
                        },
                        onOpenAdvancedBgm = {
                            AudioUtil.playOk(context)
                            currentSubTab = AudioSubTab.AdvancedBgm
                        }
                    )
                }
                AudioSubTab.AdvancedSoundEffects -> {
                    AudioAdvancedSoundEffectsSubPane(
                        firstFocusRequester = subTabFirstRequesters.getValue(AudioSubTab.AdvancedSoundEffects),
                        onFirstPositioned = { subTabFirstAttached[AudioSubTab.AdvancedSoundEffects] = true },
                        onBackClick = {
                            AudioUtil.playCancel(context)
                            currentSubTab = AudioSubTab.Main
                        }
                    )
                }
                AudioSubTab.AdvancedBgm -> {
                    AudioAdvancedBgmSubPane(
                        nowPlayingEnabled = nowPlayingEnabled,
                        onNowPlayingToggle = { BgmManager.setNowPlayingEnabled(context, it) },
                        bgmVolume = bgmVolume,
                        stagedTracks = stagedTracks,
                        playlist = playlist,
                        currentTrack = currentTrack,
                        isPlaying = isPlaying,
                        isShuffleEnabled = isShuffleEnabled,
                        firstFocusRequester = subTabFirstRequesters.getValue(AudioSubTab.AdvancedBgm),
                        onFirstPositioned = { subTabFirstAttached[AudioSubTab.AdvancedBgm] = true },
                        onAddMusicClick = {
                            audioPickerLauncher.launch(arrayOf("audio/*", "application/ogg"))
                        },
                        onBackClick = {
                            AudioUtil.playCancel(context)
                            currentSubTab = AudioSubTab.Main
                        }
                    )
                }
            }
        }
    }

    GameSpaceDialog(
        visible = isImportingMusic,
        overlayTag = "AudioImportingDialog",
        onDismiss = {},
        playDismissSfx = false,
        spec = DialogSpec(
            minWidth = 320.dp,
            maxWidth = 440.dp,
            cornerRadius = 24.dp,
            contentPadding = 20.dp,
            dismissible = false
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            CircularWavyProgressIndicator(
                modifier = Modifier.size(36.dp),
                color = scheme.primary
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.bgm_importing_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface
                )
                Text(
                    text = stringResource(R.string.bgm_importing_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AudioMainSubPane(
    soundEffectsEnabled: Boolean,
    onSoundEffectsToggle: (Boolean) -> Unit,
    bgmEnabled: Boolean,
    onBgmToggle: (Boolean) -> Unit,
    bgmVolume: Int,
    currentTrack: BgmTrack?,
    currentAlbumArt: Bitmap?,
    playbackPositionMs: Long,
    isPlaying: Boolean,
    playlistSize: Int,
    sfxCardRequester: FocusRequester,
    bgmCardRequester: FocusRequester,
    onCardPositioned: (AudioSubTab) -> Unit,
    onOpenAdvancedSfx: () -> Unit,
    onOpenAdvancedBgm: () -> Unit,
    scrollState: ScrollState = rememberScrollState()
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    zx.azenith.ui.component.RegisterGamepadActions(columnScrollState = scrollState)

    var sfxVolume by remember { mutableIntStateOf(SoundEffectsState.volume.intValue) }

    val sfxBottomCorner by animateDpAsState(
        targetValue = if (soundEffectsEnabled) blockSmallCorner else blockLargeCorner,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "SfxBottomCorner"
    )
    val sfxCardShape = RoundedCornerShape(
        topStart = blockLargeCorner,
        topEnd = blockLargeCorner,
        bottomStart = sfxBottomCorner,
        bottomEnd = sfxBottomCorner
    )

    val bgmBottomCorner by animateDpAsState(
        targetValue = if (bgmEnabled) blockSmallCorner else blockLargeCorner,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "BgmBottomCorner"
    )
    val bgmCardShape = RoundedCornerShape(
        topStart = blockLargeCorner,
        topEnd = blockLargeCorner,
        bottomStart = bgmBottomCorner,
        bottomEnd = bgmBottomCorner
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            Text(
                text = stringResource(R.string.section_audio),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface
            )
            Text(
                text = stringResource(R.string.gamespace_audio_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }

        // --- 1. Sound Effects Section ---
        Text(
            text = stringResource(R.string.sound_effects).uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            ),
            color = scheme.primary,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(blockLargeCorner)),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            SettingsSwitchCard(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                title = stringResource(R.string.sound_effects),
                summary = stringResource(R.string.sound_effects_desc),
                checked = soundEffectsEnabled,
                onCheckedChange = onSoundEffectsToggle,
                shape = sfxCardShape
            )

            AnimatedVisibility(
                visible = soundEffectsEnabled,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    VolumeSliderCard(
                        title = stringResource(R.string.sound_effects_volume),
                        description = stringResource(R.string.sound_effects_volume_desc),
                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                        volume = sfxVolume,
                        onVolumeChange = {
                            sfxVolume = it
                            setSoundEffectsVolume(context, it)
                        },
                        onVolumeChangeFinished = {
                            setSoundEffectsVolume(context, it)
                            AudioUtil.playOk(context)
                        },
                        shape = blockMiddleShape
                    )

                    SettingsActionCard(
                        icon = Icons.Rounded.Tune,
                        title = stringResource(R.string.sound_effects_advanced),
                        summary = stringResource(R.string.sound_effects_advanced_desc),
                        onClick = onOpenAdvancedSfx,
                        focusRequester = sfxCardRequester,
                        onPositioned = { onCardPositioned(AudioSubTab.AdvancedSoundEffects) },
                        shape = blockBottomShape
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // --- 2. Background Music Section ---
        Text(
            text = stringResource(R.string.bgm_title).uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            ),
            color = scheme.primary,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(blockLargeCorner)),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            SettingsSwitchCard(
                icon = Icons.Rounded.MusicNote,
                title = stringResource(R.string.bgm_title),
                summary = stringResource(R.string.bgm_desc),
                checked = bgmEnabled,
                onCheckedChange = onBgmToggle,
                shape = bgmCardShape
            )

            AnimatedVisibility(
                visible = bgmEnabled,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (currentTrack != null) {
                        AudioMiniPlayerBar(
                            currentTrack = currentTrack,
                            currentAlbumArt = currentAlbumArt,
                            playbackPositionMs = playbackPositionMs,
                            isPlaying = isPlaying,
                            playlistSize = playlistSize,
                            onPrevClick = {
                                AudioUtil.playOk(context)
                                BgmManager.playPreviousOrRestart(context)
                            },
                            onTogglePlayClick = {
                                AudioUtil.playOk(context)
                                BgmManager.togglePlayPause(context)
                            },
                            onNextClick = {
                                AudioUtil.playOk(context)
                                BgmManager.playNext(context)
                            },
                            shape = blockMiddleShape
                        )
                    }

                    VolumeSliderCard(
                        title = stringResource(R.string.bgm_volume),
                        description = stringResource(R.string.bgm_volume_desc),
                        icon = Icons.Rounded.GraphicEq,
                        volume = bgmVolume,
                        onVolumeChange = {
                            BgmManager.setVolume(context, it)
                        },
                        onVolumeChangeFinished = {
                            BgmManager.setVolume(context, it)
                        },
                        shape = blockMiddleShape
                    )

                    SettingsActionCard(
                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                        title = stringResource(R.string.bgm_advanced),
                        summary = stringResource(R.string.bgm_advanced_desc),
                        onClick = onOpenAdvancedBgm,
                        focusRequester = bgmCardRequester,
                        onPositioned = { onCardPositioned(AudioSubTab.AdvancedBgm) },
                        shape = blockBottomShape
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioAdvancedSoundEffectsSubPane(
    firstFocusRequester: FocusRequester,
    onFirstPositioned: () -> Unit,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
    zx.azenith.ui.component.RegisterGamepadActions(columnScrollState = scrollState)

    var sfxVolume by remember { mutableIntStateOf(SoundEffectsState.volume.intValue) }
    var tapSoundEnabled by remember { mutableStateOf(SoundEffectsState.tapEnabled.value) }
    var scrollSoundEnabled by remember { mutableStateOf(SoundEffectsState.scrollEnabled.value) }
    var cancelSoundEnabled by remember { mutableStateOf(SoundEffectsState.cancelEnabled.value) }
    var noticeSoundEnabled by remember { mutableStateOf(SoundEffectsState.noticeEnabled.value) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AudioSubTabHeader(
            title = stringResource(R.string.sound_effects_advanced),
            subtitle = stringResource(R.string.gamespace_sfx_subtitle),
            onBackClick = onBackClick
        )

        VolumeSliderCard(
            title = stringResource(R.string.sound_effects_volume),
            description = stringResource(R.string.sound_effects_volume_desc),
            icon = Icons.AutoMirrored.Rounded.VolumeUp,
            volume = sfxVolume,
            onVolumeChange = {
                sfxVolume = it
                setSoundEffectsVolume(context, it)
            },
            onVolumeChangeFinished = {
                setSoundEffectsVolume(context, it)
                AudioUtil.playOk(context)
            },
            sliderFocusRequester = firstFocusRequester,
            onSliderPositioned = onFirstPositioned,
            shape = blockSingleShape
        )

        Text(
            text = stringResource(R.string.gamespace_interaction_sounds),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            ),
            color = scheme.primary,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(blockLargeCorner)),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            SettingsSwitchCard(
                icon = Icons.Rounded.TouchApp,
                title = stringResource(R.string.sound_effects_tap),
                summary = stringResource(R.string.sound_effects_tap_desc),
                checked = tapSoundEnabled,
                onCheckedChange = {
                    tapSoundEnabled = it
                    setTapSoundEnabled(context, it)
                    if (it) AudioUtil.playOk(context)
                },
                shape = blockTopShape
            )
            SettingsSwitchCard(
                icon = Icons.Rounded.SwapVerticalCircle,
                title = stringResource(R.string.sound_effects_scroll),
                summary = stringResource(R.string.sound_effects_scroll_desc),
                checked = scrollSoundEnabled,
                onCheckedChange = {
                    scrollSoundEnabled = it
                    setScrollSoundEnabled(context, it)
                    if (it) AudioUtil.playScroll(context)
                },
                shape = blockMiddleShape
            )
            SettingsSwitchCard(
                icon = Icons.Rounded.Cancel,
                title = stringResource(R.string.sound_effects_cancel),
                summary = stringResource(R.string.sound_effects_cancel_desc),
                checked = cancelSoundEnabled,
                onCheckedChange = {
                    cancelSoundEnabled = it
                    setCancelSoundEnabled(context, it)
                    if (it) AudioUtil.playCancel(context)
                },
                shape = blockMiddleShape
            )
            SettingsSwitchCard(
                icon = Icons.Rounded.Notifications,
                title = stringResource(R.string.sound_effects_notice),
                summary = stringResource(R.string.sound_effects_notice_desc),
                checked = noticeSoundEnabled,
                onCheckedChange = {
                    noticeSoundEnabled = it
                    setNoticeSoundEnabled(context, it)
                    if (it) AudioUtil.playNotice(context)
                },
                shape = blockBottomShape
            )
        }
    }
}

@Composable
private fun AudioAdvancedBgmSubPane(
    nowPlayingEnabled: Boolean,
    onNowPlayingToggle: (Boolean) -> Unit,
    bgmVolume: Int,
    stagedTracks: List<BgmTrack>,
    playlist: List<BgmTrack>,
    currentTrack: BgmTrack?,
    isPlaying: Boolean,
    isShuffleEnabled: Boolean,
    firstFocusRequester: FocusRequester,
    onFirstPositioned: () -> Unit,
    onAddMusicClick: () -> Unit,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
    zx.azenith.ui.component.RegisterGamepadActions(columnScrollState = scrollState)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AudioSubTabHeader(
            title = stringResource(R.string.bgm_advanced),
            subtitle = stringResource(R.string.gamespace_bgm_subtitle),
            onBackClick = onBackClick
        )

        VolumeSliderCard(
            title = stringResource(R.string.bgm_volume),
            description = stringResource(R.string.bgm_volume_desc),
            icon = Icons.Rounded.GraphicEq,
            volume = bgmVolume,
            onVolumeChange = {
                BgmManager.setVolume(context, it)
            },
            onVolumeChangeFinished = {
                BgmManager.setVolume(context, it)
            },
            sliderFocusRequester = firstFocusRequester,
            onSliderPositioned = onFirstPositioned,
            shape = blockSingleShape
        )

        SettingsSwitchCard(
            icon = Icons.Rounded.GraphicEq,
            title = stringResource(R.string.bgm_now_playing_title),
            summary = stringResource(R.string.bgm_now_playing_desc),
            checked = nowPlayingEnabled,
            onCheckedChange = onNowPlayingToggle
        )

        BgmPlaylistStagingSection(
            stagedTracks = stagedTracks,
            playlist = playlist,
            currentTrack = currentTrack,
            isPlaying = isPlaying,
            isShuffleEnabled = isShuffleEnabled,
            onAddMusicClick = onAddMusicClick
        )

        if (playlist.size > 1 || playlist.any { !it.isDefault } || stagedTracks.isNotEmpty()) {
            val resetBtnShape = RoundedCornerShape(14.dp)
            val resetPlaylistAction = {
                AudioUtil.playOk(context)
                BgmManager.resetPlaylistToDefault(context)
            }
            Surface(
                shape = resetBtnShape,
                color = scheme.surfaceContainerHigh.copy(alpha = 0.85f),
                contentColor = scheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .gamepadFocusOutline(
                        shape = resetBtnShape,
                        register = true,
                        onActivate = resetPlaylistAction
                    )
                    .clip(resetBtnShape)
                    .focusProperties { canFocus = false }
                    .clickable(onClick = resetPlaylistAction)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.bgm_reset_playlist),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioSubTabHeader(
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
                    contentDescription = stringResource(R.string.cd_back),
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
private fun VolumeSliderCard(
    title: String,
    description: String,
    icon: ImageVector,
    volume: Int,
    onVolumeChange: (Int) -> Unit,
    onVolumeChangeFinished: (Int) -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    sliderFocusRequester: FocusRequester? = null,
    onSliderPositioned: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    var sliderVolume by remember(volume) { mutableIntStateOf(volume) }

    Surface(
        shape = shape,
        color = scheme.surfaceContainerHigh.copy(alpha = 0.85f),
        contentColor = scheme.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = scheme.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface
                        )
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = "$sliderVolume%",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = scheme.primary
                )
            }

            ZenithSlider(
                value = sliderVolume.toFloat(),
                onValueChange = { raw ->
                    val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(0, 100)
                    if (snapped != sliderVolume) {
                        sliderVolume = snapped
                        onVolumeChange(snapped)
                    }
                },
                onValueChangeFinished = {
                    onVolumeChangeFinished(sliderVolume)
                },
                valueRange = 0f..100f,
                steps = 19,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .then(if (onSliderPositioned != null) Modifier.onGloballyPositioned { onSliderPositioned() } else Modifier)
                    .then(if (sliderFocusRequester != null) Modifier.focusRequester(sliderFocusRequester) else Modifier)
            )
        }
    }
}

@Composable
private fun AudioMiniPlayerBar(
    currentTrack: BgmTrack,
    currentAlbumArt: Bitmap?,
    playbackPositionMs: Long,
    isPlaying: Boolean,
    playlistSize: Int,
    onPrevClick: () -> Unit,
    onTogglePlayClick: () -> Unit,
    onNextClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp)
) {
    val scheme = MaterialTheme.colorScheme

    Surface(
        shape = shape,
        color = scheme.surfaceContainerHigh.copy(alpha = 0.85f),
        contentColor = scheme.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val albumArt = currentAlbumArt
            val jacketShape = RoundedCornerShape(10.dp)
            Surface(
                shape = jacketShape,
                color = if (currentTrack.isDefault) scheme.tertiaryContainer else scheme.primaryContainer,
                modifier = Modifier
                    .size(38.dp)
                    .clip(jacketShape)
            ) {
                if (albumArt != null) {
                    Image(
                        bitmap = albumArt.asImageBitmap(),
                        contentDescription = currentTrack.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (currentTrack.isDefault) Icons.Rounded.AutoAwesome else Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = if (currentTrack.isDefault) scheme.onTertiaryContainer else scheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            val displayTitle = currentTrack.title
            val displayArtist = currentTrack.displayArtist

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = "—",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.5f)
                )
                Text(
                    text = displayArtist,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }

            val currentPosFormatted = BgmManager.formatTimeMs(playbackPositionMs)
            val totalDurMs = currentTrack.durationMs
            val totalDurFormatted = if (totalDurMs > 0) {
                BgmManager.formatTimeMs(totalDurMs)
            } else {
                currentTrack.formattedDuration.ifEmpty { "0:00" }
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = scheme.surfaceContainerHighest.copy(alpha = 0.55f)
            ) {
                Text(
                    text = "$currentPosFormatted / $totalDurFormatted",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (playlistSize > 1) {
                    val prevShape = CircleShape
                    Surface(
                        shape = prevShape,
                        color = Color.Transparent,
                        contentColor = scheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(32.dp)
                            .gamepadFocusOutline(
                                shape = prevShape,
                                register = true,
                                onActivate = onPrevClick
                            )
                            .clip(prevShape)
                            .focusProperties { canFocus = false }
                            .clickable(onClick = onPrevClick)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = stringResource(R.string.prev),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                val playShape = CircleShape
                Surface(
                    shape = playShape,
                    color = scheme.primary,
                    contentColor = scheme.onPrimary,
                    modifier = Modifier
                        .size(34.dp)
                        .gamepadFocusOutline(
                            shape = playShape,
                            register = true,
                            onActivate = onTogglePlayClick
                        )
                        .clip(playShape)
                        .focusProperties { canFocus = false }
                        .clickable(onClick = onTogglePlayClick)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (playlistSize > 1) {
                    val nextShape = CircleShape
                    Surface(
                        shape = nextShape,
                        color = Color.Transparent,
                        contentColor = scheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(32.dp)
                            .gamepadFocusOutline(
                                shape = nextShape,
                                register = true,
                                onActivate = onNextClick
                            )
                            .clip(nextShape)
                            .focusProperties { canFocus = false }
                            .clickable(onClick = onNextClick)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = stringResource(R.string.next),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BgmPlaylistStagingSection(
    stagedTracks: List<BgmTrack>,
    playlist: List<BgmTrack>,
    currentTrack: BgmTrack?,
    isPlaying: Boolean,
    isShuffleEnabled: Boolean,
    onAddMusicClick: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme

    var stagingExpanded by remember { mutableStateOf(false) }
    var playlistExpanded by remember { mutableStateOf(false) }
    val stagingScrollState = rememberScrollState()
    val playlistScrollState = rememberScrollState()

    var isInitialComposition by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        isInitialComposition = false
    }
    var exitingPlaylistTrackIds by remember { mutableStateOf(setOf<String>()) }
    var exitingStagedTrackIds by remember { mutableStateOf(setOf<String>()) }

    val springBouncyFloat = spring<Float>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
    val springBouncyOffset = spring<IntOffset>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
    val springBouncySize = spring<IntSize>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val totalWidth = maxWidth
        val gap = 14.dp
        val isStacked = stagedTracks.isNotEmpty() && totalWidth < 820.dp
        val halfWidth = if (totalWidth > gap) (totalWidth - gap) / 2 else totalWidth

        // A Row can't hold two fillMaxWidth children, so the stacked case needs a Column parent.
        val stagingCard: @Composable (Modifier) -> Unit = { cardModifier ->
            Row(verticalAlignment = Alignment.Top) {
                AnimatedVisibility(
                    visible = stagedTracks.isNotEmpty(),
                    enter = slideInHorizontally(
                        animationSpec = springBouncyOffset,
                        initialOffsetX = { -it }
                    ) + expandHorizontally(
                        animationSpec = springBouncySize,
                        expandFrom = Alignment.Start
                    ) + fadeIn(animationSpec = springBouncyFloat),
                    exit = slideOutHorizontally(
                        animationSpec = springBouncyOffset,
                        targetOffsetX = { -it }
                    ) + shrinkHorizontally(
                        animationSpec = springBouncySize,
                        shrinkTowards = Alignment.Start
                    ) + fadeOut(animationSpec = springBouncyFloat)
                ) {
                    val stagingCardShape = RoundedCornerShape(18.dp)
                    Surface(
                        shape = stagingCardShape,
                        color = scheme.surfaceContainerHigh.copy(alpha = 0.85f),
                        contentColor = scheme.onSurface,
                        modifier = cardModifier
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(16.dp)
                                .animateContentSize(animationSpec = springBouncySize),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = scheme.tertiaryContainer,
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.Inventory2,
                                                contentDescription = null,
                                                tint = scheme.onTertiaryContainer,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.bgm_staging_area_title),
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = scheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = pluralStringResource(R.plurals.gamespace_unplaced_tracks, stagedTracks.size, stagedTracks.size),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = scheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (stagedTracks.isNotEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = scheme.tertiaryContainer,
                                            contentColor = scheme.onTertiaryContainer
                                        ) {
                                            Text(
                                                text = "${stagedTracks.size}",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val restoreAllShape = RoundedCornerShape(12.dp)
                                    val restoreAllAction = {
                                        AudioUtil.playOk(context)
                                        val allStaged = stagedTracks.toList()
                                        allStaged.forEach { track ->
                                            BgmManager.restoreFromStaging(context, track.id)
                                        }
                                        if (playlist.size + allStaged.size >= 3) {
                                            playlistExpanded = true
                                        }
                                    }
                                    Surface(
                                        shape = restoreAllShape,
                                        color = scheme.tertiaryContainer,
                                        contentColor = scheme.onTertiaryContainer,
                                        modifier = Modifier
                                            .weight(1f)
                                            .gamepadFocusOutline(
                                                shape = restoreAllShape,
                                                register = true,
                                                onActivate = restoreAllAction
                                            )
                                            .clip(restoreAllShape)
                                            .focusProperties { canFocus = false }
                                            .clickable(onClick = restoreAllAction)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = stringResource(R.string.bgm_restore_all),
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = stringResource(R.string.bgm_restore_all),
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                maxLines = 1
                                            )
                                        }
                                    }

                                    val clearAllShape = RoundedCornerShape(12.dp)
                                    val clearAllAction = {
                                        val toDelete = stagedTracks.toList()
                                        toDelete.forEach { track ->
                                            BgmManager.deletePermanently(context, track.id)
                                        }
                                    }
                                    Surface(
                                        shape = clearAllShape,
                                        color = scheme.surfaceContainerHighest,
                                        contentColor = scheme.error.copy(alpha = 0.85f),
                                        modifier = Modifier
                                            .weight(1f)
                                            .gamepadFocusOutline(
                                                shape = clearAllShape,
                                                register = true,
                                                onActivate = clearAllAction
                                            )
                                            .clip(clearAllShape)
                                            .focusProperties { canFocus = false }
                                            .clickable(onClick = clearAllAction)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = stringResource(R.string.bgm_clear_all),
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = stringResource(R.string.bgm_clear_all),
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(
                                color = scheme.outlineVariant.copy(alpha = 0.4f),
                                thickness = 1.dp
                            )

                            val visibleStaged = if (stagingExpanded) stagedTracks else stagedTracks.take(3)
                            val isStagingScrollable = stagingExpanded && stagedTracks.size > 5

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (isStagingScrollable) {
                                            Modifier
                                                .heightIn(max = 312.dp)
                                                .verticalScroll(stagingScrollState)
                                        } else {
                                            Modifier
                                        }
                                    ),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                visibleStaged.forEach { track ->
                                    key(track.id) {
                                        val isExiting = track.id in exitingStagedTrackIds
                                        AnimatedVisibility(
                                            visible = !isExiting,
                                            enter = if (isInitialComposition) EnterTransition.None else {
                                                slideInHorizontally(
                                                    animationSpec = springBouncyOffset,
                                                    initialOffsetX = { it }
                                                ) + expandVertically(
                                                    animationSpec = springBouncySize
                                                ) + fadeIn(animationSpec = springBouncyFloat)
                                            },
                                            exit = slideOutHorizontally(
                                                animationSpec = springBouncyOffset,
                                                targetOffsetX = { it }
                                            ) + shrinkVertically(
                                                animationSpec = springBouncySize
                                            ) + fadeOut(animationSpec = springBouncyFloat)
                                        ) {
                                            val trackItemShape = RoundedCornerShape(12.dp)
                                            val trackBgColor = if (track.isDefault) {
                                                scheme.tertiaryContainer.copy(alpha = 0.45f)
                                            } else {
                                                scheme.surfaceContainerHighest.copy(alpha = 0.6f)
                                            }
                                            val trackContentColor = scheme.onSurface
                                            val trackMutedColor = if (track.isDefault) {
                                                scheme.onSurface.copy(alpha = 0.85f)
                                            } else {
                                                scheme.onSurfaceVariant.copy(alpha = 0.8f)
                                            }

                                            Surface(
                                                shape = trackItemShape,
                                                color = trackBgColor,
                                                contentColor = trackContentColor,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(trackItemShape)
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier.size(24.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = if (track.isDefault) Icons.Rounded.AutoAwesome else Icons.Rounded.MusicNote,
                                                            contentDescription = null,
                                                            tint = if (track.isDefault) scheme.tertiary else scheme.onSurfaceVariant.copy(alpha = 0.5f),
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }

                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = track.title,
                                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                                fontWeight = FontWeight.Medium
                                                            ),
                                                            color = scheme.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        if (track.isDefault) {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.AutoAwesome,
                                                                    contentDescription = null,
                                                                    tint = trackMutedColor,
                                                                    modifier = Modifier.size(11.dp)
                                                                )
                                                                Text(
                                                                    text = stringResource(R.string.bgm_default_track_badge),
                                                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                                                    color = trackMutedColor,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                    modifier = Modifier.weight(1f, fill = false)
                                                                )
                                                            }
                                                        } else {
                                                            val subtitle = track.artist ?: track.fileName
                                                            Text(
                                                                text = subtitle,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = scheme.onSurfaceVariant.copy(alpha = 0.75f),
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }

                                                    if (track.formattedDuration.isNotEmpty()) {
                                                        Text(
                                                            text = track.formattedDuration,
                                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                                            color = trackMutedColor
                                                        )
                                                    }

                                                    val restoreShape = CircleShape
                                                    val restoreTrackAction: () -> Unit = {
                                                        if (!isExiting) {
                                                            scope.launch {
                                                                AudioUtil.playOk(context)
                                                                exitingStagedTrackIds = exitingStagedTrackIds + track.id
                                                                delay(320)
                                                                BgmManager.restoreFromStaging(context, track.id)
                                                                exitingStagedTrackIds = exitingStagedTrackIds - track.id
                                                                if (playlist.size >= 3) {
                                                                    playlistExpanded = true
                                                                }
                                                            }
                                                        }
                                                    }
                                                    Surface(
                                                        shape = restoreShape,
                                                        color = scheme.primaryContainer,
                                                        contentColor = scheme.onPrimaryContainer,
                                                        modifier = Modifier
                                                            .size(32.dp)
                                                            .gamepadFocusOutline(
                                                                shape = restoreShape,
                                                                register = true,
                                                                onActivate = restoreTrackAction
                                                            )
                                                            .clip(restoreShape)
                                                            .focusProperties { canFocus = false }
                                                            .clickable(enabled = !isExiting, onClick = restoreTrackAction)
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Add,
                                                                contentDescription = stringResource(R.string.bgm_restore_track),
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                        }
                                                    }

                                                    if (!track.isDefault) {
                                                        val deleteShape = CircleShape
                                                        val deleteTrackAction: () -> Unit = {
                                                            if (!isExiting) {
                                                                scope.launch {
                                                                    exitingStagedTrackIds = exitingStagedTrackIds + track.id
                                                                    delay(320)
                                                                    BgmManager.deletePermanently(context, track.id)
                                                                    exitingStagedTrackIds = exitingStagedTrackIds - track.id
                                                                }
                                                            }
                                                        }
                                                        Surface(
                                                            shape = deleteShape,
                                                            color = Color.Transparent,
                                                            contentColor = scheme.error.copy(alpha = 0.8f),
                                                            modifier = Modifier
                                                                .size(32.dp)
                                                                .gamepadFocusOutline(
                                                                    shape = deleteShape,
                                                                    register = true,
                                                                    onActivate = deleteTrackAction
                                                                )
                                                                .clip(deleteShape)
                                                                .focusProperties { canFocus = false }
                                                                .clickable(enabled = !isExiting, onClick = deleteTrackAction)
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                                    contentDescription = stringResource(R.string.bgm_delete_permanent),
                                                                    modifier = Modifier.size(18.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (stagedTracks.size > 3) {
                                val showMoreShape = RoundedCornerShape(10.dp)
                                Surface(
                                    shape = showMoreShape,
                                    color = scheme.surfaceContainerHighest.copy(alpha = 0.5f),
                                    contentColor = scheme.primary,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .gamepadFocusOutline(
                                            shape = showMoreShape,
                                            register = true,
                                            onActivate = { stagingExpanded = !stagingExpanded }
                                        )
                                        .clip(showMoreShape)
                                        .focusProperties { canFocus = false }
                                        .clickable {
                                            stagingExpanded = !stagingExpanded
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(if (stagingExpanded) R.string.bgm_show_less else R.string.bgm_show_more),
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            imageVector = if (stagingExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val playlistCard: @Composable (Modifier) -> Unit = { cardModifier ->
            val playlistCardShape = RoundedCornerShape(18.dp)
            Surface(
                shape = playlistCardShape,
                color = scheme.surfaceContainerHigh.copy(alpha = 0.85f),
                contentColor = scheme.onSurface,
                modifier = cardModifier
            ) {
                Column(
                    modifier = Modifier
                        .padding(16.dp)
                        .animateContentSize(animationSpec = springBouncySize),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = scheme.primaryContainer,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                        contentDescription = null,
                                        tint = scheme.onPrimaryContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.bgm_playlist_title),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = when {
                                        playlist.isEmpty() -> "No active tracks"
                                        playlist.size <= 1 -> "Single track looping"
                                        isShuffleEnabled -> "${playlist.size} tracks • Shuffle mode"
                                        else -> "${playlist.size} tracks • Sequential loop"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (playlist.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = scheme.primaryContainer,
                                    contentColor = scheme.onPrimaryContainer
                                ) {
                                    Text(
                                        text = "${playlist.size}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val shuffleBtnShape = RoundedCornerShape(12.dp)
                            Surface(
                                shape = shuffleBtnShape,
                                color = if (isShuffleEnabled) scheme.primaryContainer else scheme.surfaceContainerHighest,
                                contentColor = if (isShuffleEnabled) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .gamepadFocusOutline(
                                        shape = shuffleBtnShape,
                                        register = true,
                                        onActivate = { BgmManager.toggleShuffle(context) }
                                    )
                                    .clip(shuffleBtnShape)
                                    .focusProperties { canFocus = false }
                                    .clickable {
                                        BgmManager.toggleShuffle(context)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Shuffle,
                                        contentDescription = stringResource(R.string.bgm_shuffle),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.bgm_shuffle),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1
                                    )
                                }
                            }

                            val addBtnShape = RoundedCornerShape(12.dp)
                            Surface(
                                shape = addBtnShape,
                                color = scheme.primary,
                                contentColor = scheme.onPrimary,
                                modifier = Modifier
                                    .weight(1f)
                                    .gamepadFocusOutline(
                                        shape = addBtnShape,
                                        register = true,
                                        onActivate = onAddMusicClick
                                    )
                                    .clip(addBtnShape)
                                    .focusProperties { canFocus = false }
                                    .clickable(onClick = onAddMusicClick)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.bgm_add_track),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        color = scheme.outlineVariant.copy(alpha = 0.4f),
                        thickness = 1.dp
                    )

                    if (playlist.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp, horizontal = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = scheme.surfaceContainerHighest.copy(alpha = 0.6f),
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                        contentDescription = null,
                                        tint = scheme.onSurfaceVariant.copy(alpha = 0.5f),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.gamespace_playlist_empty),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.gamespace_playlist_empty_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant.copy(alpha = 0.75f),
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        val visiblePlaylist = if (playlistExpanded) playlist else playlist.take(3)
                        val isPlaylistScrollable = playlistExpanded && playlist.size > 5

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (isPlaylistScrollable) {
                                        Modifier
                                            .heightIn(max = 312.dp)
                                            .verticalScroll(playlistScrollState)
                                    } else {
                                        Modifier
                                    }
                                ),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            visiblePlaylist.forEach { track ->
                                key(track.id) {
                                    val isExiting = track.id in exitingPlaylistTrackIds
                                    AnimatedVisibility(
                                        visible = !isExiting,
                                        enter = if (isInitialComposition) EnterTransition.None else {
                                            slideInHorizontally(
                                                animationSpec = springBouncyOffset,
                                                initialOffsetX = { -it }
                                            ) + expandVertically(
                                                animationSpec = springBouncySize
                                            ) + fadeIn(animationSpec = springBouncyFloat)
                                        },
                                        exit = slideOutHorizontally(
                                            animationSpec = springBouncyOffset,
                                            targetOffsetX = { -it }
                                        ) + shrinkVertically(
                                            animationSpec = springBouncySize
                                        ) + fadeOut(animationSpec = springBouncyFloat)
                                    ) {
                                        val isActive = track.id == currentTrack?.id
                                        val trackItemShape = RoundedCornerShape(12.dp)
                                        val realIndex = playlist.indexOfFirst { it.id == track.id }
                                        val trackBgColor = when {
                                            isActive -> scheme.secondaryContainer
                                            track.isDefault -> scheme.tertiaryContainer.copy(alpha = 0.45f)
                                            else -> scheme.surfaceContainerHighest.copy(alpha = 0.6f)
                                        }
                                        val trackContentColor = if (isActive) scheme.onSecondaryContainer else scheme.onSurface
                                        val trackControlTint = when {
                                            isActive -> scheme.onSecondaryContainer
                                            track.isDefault -> scheme.onSurface
                                            else -> scheme.onSurfaceVariant
                                        }

                                        Surface(
                                            shape = trackItemShape,
                                            color = trackBgColor,
                                            contentColor = trackContentColor,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .gamepadFocusOutline(
                                                    shape = trackItemShape,
                                                    register = true,
                                                    onActivate = {
                                                        if (!isExiting) {
                                                            BgmManager.selectTrack(context, track)
                                                        }
                                                    }
                                                )
                                                .clip(trackItemShape)
                                                .focusProperties { canFocus = false }
                                                .clickable(enabled = !isExiting) {
                                                    BgmManager.selectTrack(context, track)
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier.size(24.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (isActive && isPlaying) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.GraphicEq,
                                                            contentDescription = stringResource(R.string.bgm_playing),
                                                            tint = scheme.primary,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    } else if (isActive) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.PlayArrow,
                                                            contentDescription = stringResource(R.string.bgm_stopped),
                                                            tint = scheme.primary,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    } else if (track.isDefault) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.AutoAwesome,
                                                            contentDescription = null,
                                                            tint = scheme.tertiary,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    } else {
                                                        Icon(
                                                            imageVector = Icons.Rounded.MusicNote,
                                                            contentDescription = null,
                                                            tint = scheme.onSurfaceVariant.copy(alpha = 0.5f),
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }

                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = track.title,
                                                        style = MaterialTheme.typography.bodyMedium.copy(
                                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
                                                        ),
                                                        color = if (isActive) scheme.onSecondaryContainer else scheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (track.isDefault) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.AutoAwesome,
                                                                contentDescription = null,
                                                                tint = trackControlTint.copy(alpha = 0.85f),
                                                                modifier = Modifier.size(11.dp)
                                                            )
                                                            Text(
                                                                text = stringResource(R.string.bgm_default_track_badge),
                                                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                                                color = trackControlTint.copy(alpha = 0.85f),
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f, fill = false)
                                                            )
                                                        }
                                                    } else {
                                                        val subtitle = track.artist ?: track.fileName
                                                        Text(
                                                            text = subtitle,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = if (isActive) scheme.onSecondaryContainer.copy(alpha = 0.75f) else scheme.onSurfaceVariant.copy(alpha = 0.75f),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }

                                                if (track.formattedDuration.isNotEmpty()) {
                                                    Text(
                                                        text = track.formattedDuration,
                                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                                        color = trackControlTint.copy(alpha = 0.85f)
                                                    )
                                                }

                                                if (playlist.size > 1 && realIndex in playlist.indices && !isExiting) {
                                                    if (realIndex > 0) {
                                                        val moveUpAction = {
                                                            BgmManager.moveTrack(context, realIndex, realIndex - 1)
                                                        }
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = Color.Transparent,
                                                            modifier = Modifier
                                                                .size(28.dp)
                                                                .gamepadFocusOutline(
                                                                    shape = CircleShape,
                                                                    register = true,
                                                                    onActivate = moveUpAction
                                                                )
                                                                .clip(CircleShape)
                                                                .focusProperties { canFocus = false }
                                                                .clickable(onClick = moveUpAction)
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.KeyboardArrowUp,
                                                                    contentDescription = stringResource(R.string.bgm_move_up),
                                                                    tint = trackControlTint,
                                                                    modifier = Modifier.size(18.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                    if (realIndex < playlist.lastIndex) {
                                                        val moveDownAction = {
                                                            BgmManager.moveTrack(context, realIndex, realIndex + 1)
                                                        }
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = Color.Transparent,
                                                            modifier = Modifier
                                                                .size(28.dp)
                                                                .gamepadFocusOutline(
                                                                    shape = CircleShape,
                                                                    register = true,
                                                                    onActivate = moveDownAction
                                                                )
                                                                .clip(CircleShape)
                                                                .focusProperties { canFocus = false }
                                                                .clickable(onClick = moveDownAction)
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                                                    contentDescription = stringResource(R.string.bgm_move_down),
                                                                    tint = trackControlTint,
                                                                    modifier = Modifier.size(18.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }

                                                val deleteShape = CircleShape
                                                val removeTrackAction: () -> Unit = {
                                                    if (!isExiting) {
                                                        scope.launch {
                                                            exitingPlaylistTrackIds = exitingPlaylistTrackIds + track.id
                                                            delay(320)
                                                            BgmManager.removeTrack(context, track.id)
                                                            exitingPlaylistTrackIds = exitingPlaylistTrackIds - track.id
                                                        }
                                                    }
                                                }
                                                Surface(
                                                    shape = deleteShape,
                                                    color = Color.Transparent,
                                                    contentColor = trackControlTint.copy(alpha = 0.9f),
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .gamepadFocusOutline(
                                                            shape = deleteShape,
                                                            register = true,
                                                            onActivate = removeTrackAction
                                                        )
                                                        .clip(deleteShape)
                                                        .focusProperties { canFocus = false }
                                                        .clickable(enabled = !isExiting, onClick = removeTrackAction)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.RemoveCircleOutline,
                                                            contentDescription = stringResource(R.string.bgm_unstage_track),
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (playlist.size > 3) {
                            val showMoreShape = RoundedCornerShape(10.dp)
                            Surface(
                                shape = showMoreShape,
                                color = scheme.surfaceContainerHighest.copy(alpha = 0.5f),
                                contentColor = scheme.primary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .gamepadFocusOutline(
                                        shape = showMoreShape,
                                        register = true,
                                        onActivate = { playlistExpanded = !playlistExpanded }
                                    )
                                    .clip(showMoreShape)
                                    .focusProperties { canFocus = false }
                                    .clickable {
                                        playlistExpanded = !playlistExpanded
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(if (playlistExpanded) R.string.bgm_show_less else R.string.bgm_show_more),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = if (playlistExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isStacked) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(gap)
            ) {
                stagingCard(Modifier.fillMaxWidth())
                playlistCard(Modifier.fillMaxWidth())
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                stagingCard(Modifier.padding(end = gap).width(halfWidth))
                playlistCard(Modifier.weight(1f))
            }
        }
    }
}
