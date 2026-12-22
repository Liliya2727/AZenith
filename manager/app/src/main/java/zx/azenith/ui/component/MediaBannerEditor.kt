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

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package zx.azenith.ui.component

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import zx.azenith.R
import zx.azenith.ui.theme.azShape
import zx.azenith.ui.theme.currentPersonalization
import zx.azenith.ui.util.BannerMediaKind
import zx.azenith.ui.util.MediaBannerProcessor
import zx.azenith.ui.util.MediaBannerTransform
import zx.azenith.ui.util.MediaProbeInfo
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val FIXED_BANNER_ASPECT_RATIO = 20f / 9f

@Composable
fun MediaBannerEditorDialog(
    sourceUri: Uri,
    cropAspectRatio: Float = FIXED_BANNER_ASPECT_RATIO,
    maxVideoDurationMs: Long = MediaBannerProcessor.MAX_VIDEO_DURATION_MS,
    onDismiss: () -> Unit,
    onSaved: (savedUri: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme

    var probeInfo by remember(sourceUri) { mutableStateOf<MediaProbeInfo?>(null) }

    var scale by remember(sourceUri) { mutableFloatStateOf(1f) }
    var offsetXNorm by remember(sourceUri) { mutableFloatStateOf(0f) }
    var offsetYNorm by remember(sourceUri) { mutableFloatStateOf(0f) }
    var rotationDeg by remember(sourceUri) { mutableIntStateOf(0) }
    var flipX by remember(sourceUri) { mutableStateOf(false) }
    var flipY by remember(sourceUri) { mutableStateOf(false) }

    var trimStartMs by remember(sourceUri) { mutableLongStateOf(0L) }
    var trimEndMs by remember(sourceUri) { mutableLongStateOf(0L) }
    val playheadMsState = remember(sourceUri) { mutableLongStateOf(0L) }
    var isPlaying by remember(sourceUri) { mutableStateOf(true) }
    var isTrimDragging by remember(sourceUri) { mutableStateOf(false) }
    var seekRequestMs by remember(sourceUri) { mutableStateOf<Long?>(null) }
    var thumbnails by remember(sourceUri) { mutableStateOf<List<Bitmap>>(emptyList()) }

    var cropBoxSize by remember { mutableStateOf(IntSize.Zero) }
    var isExporting by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(sourceUri) {
        val info = MediaBannerProcessor.probeMedia(context, sourceUri)
        probeInfo = info
        if (info.kind == BannerMediaKind.VIDEO && info.durationMs > 0L) {
            trimStartMs = 0L
            trimEndMs = min(info.durationMs, maxVideoDurationMs)
            playheadMsState.longValue = 0L
            // Let MediaPlayer claim hardware decoder slots first for snappy preview startup.
            delay(250L)
            thumbnails = MediaBannerProcessor.extractVideoThumbnails(
                context = context,
                uri = sourceUri,
                durationMs = info.durationMs,
                count = 6
            )
        }
    }

    DisposableEffect(sourceUri) {
        onDispose {
            thumbnails.forEach { bmp ->
                if (!bmp.isRecycled) bmp.recycle()
            }
            thumbnails = emptyList()
        }
    }

    fun clampOffsets(
        rawX: Float,
        rawY: Float,
        targetScale: Float = scale,
        targetRot: Int = rotationDeg
    ): Pair<Float, Float> {
        val info = probeInfo
        val cw = cropBoxSize.width.toFloat()
        val ch = cropBoxSize.height.toFloat()
        if (info == null || cw <= 0f || ch <= 0f) {
            return rawX.coerceIn(-2f, 2f) to rawY.coerceIn(-2f, 2f)
        }
        val rot = ((targetRot % 360) + 360) % 360
        val effW = if (rot % 180 == 0) info.width.toFloat() else info.height.toFloat()
        val effH = if (rot % 180 == 0) info.height.toFloat() else info.width.toFloat()
        val baseScale = max(cw / effW, ch / effH)
        val dispW = effW * baseScale * targetScale
        val dispH = effH * baseScale * targetScale
        val maxOffXNorm = max(0f, (dispW - cw) / (2f * cw))
        val maxOffYNorm = max(0f, (dispH - ch) / (2f * ch))
        return rawX.coerceIn(-maxOffXNorm, maxOffXNorm) to rawY.coerceIn(-maxOffYNorm, maxOffYNorm)
    }

    // Re-clamp offsets whenever rotation, zoom, or viewport size changes.
    LaunchedEffect(rotationDeg, scale, cropBoxSize, probeInfo) {
        val (cx, cy) = clampOffsets(offsetXNorm, offsetYNorm)
        offsetXNorm = cx
        offsetYNorm = cy
    }

    val currentTransform = MediaBannerTransform(
        scale = scale,
        offsetXNorm = offsetXNorm,
        offsetYNorm = offsetYNorm,
        rotationDeg = rotationDeg,
        flipX = flipX,
        flipY = flipY
    )

    fun resetEdits() {
        scale = 1f
        offsetXNorm = 0f
        offsetYNorm = 0f
        rotationDeg = 0
        flipX = false
        flipY = false
        val dur = probeInfo?.durationMs ?: 0L
        if (probeInfo?.kind == BannerMediaKind.VIDEO && dur > 0L) {
            trimStartMs = 0L
            trimEndMs = min(dur, maxVideoDurationMs)
            seekRequestMs = 0L
        }
    }

    fun applyEdits() {
        if (isExporting) return
        val info = probeInfo ?: return
        isExporting = true
        errorText = null
        scope.launch {
            val savedUri = when (info.kind) {
                BannerMediaKind.IMAGE -> MediaBannerProcessor.exportCroppedImage(
                    context = context,
                    sourceUri = sourceUri,
                    cropAspectRatio = cropAspectRatio,
                    transform = currentTransform
                )
                BannerMediaKind.GIF -> MediaBannerProcessor.exportGif(
                    context = context,
                    sourceUri = sourceUri,
                    transform = currentTransform
                )
                BannerMediaKind.VIDEO -> MediaBannerProcessor.exportVideo(
                    context = context,
                    sourceUri = sourceUri,
                    totalDurationMs = info.durationMs,
                    trimStartMs = trimStartMs,
                    trimEndMs = trimEndMs,
                    transform = currentTransform
                )
            }
            isExporting = false
            if (savedUri != null) {
                onSaved(savedUri)
            } else {
                errorText = context.getString(R.string.media_editor_export_failed)
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isExporting) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = !isExporting,
            dismissOnClickOutside = false
        )
    ) {
        val dialogView = LocalView.current
        val isDarkTheme = scheme.surface.luminance() < 0.5f
        SideEffect {
            val dialogWindow = (dialogView.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            WindowCompat.setDecorFitsSystemWindows(dialogWindow, false)
            dialogWindow.setDimAmount(0f)
            @Suppress("DEPRECATION")
            dialogWindow.statusBarColor = android.graphics.Color.TRANSPARENT
            @Suppress("DEPRECATION")
            dialogWindow.navigationBarColor = android.graphics.Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                @Suppress("DEPRECATION")
                dialogWindow.isStatusBarContrastEnforced = false
                dialogWindow.isNavigationBarContrastEnforced = false
            }
            val controller = WindowInsetsControllerCompat(dialogWindow, dialogView)
            controller.isAppearanceLightStatusBars = !isDarkTheme
            controller.isAppearanceLightNavigationBars = !isDarkTheme
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = scheme.surface
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize()
            ) {
                val isLandscape = maxWidth > maxHeight
                val isVideo = probeInfo?.kind == BannerMediaKind.VIDEO
                val titleText = stringResource(R.string.media_editor_title)

                if (isLandscape) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .systemBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Left: Interactive Crop Stage
                        Box(
                            modifier = Modifier
                                .weight(1.35f)
                                .fillMaxHeight()
                                .clip(azShape(24.dp))
                                .background(Color.Black.copy(alpha = 0.88f)),
                            contentAlignment = Alignment.Center
                        ) {
                            EditorCropStage(
                                sourceUri = sourceUri,
                                probeInfo = probeInfo,
                                aspectRatio = cropAspectRatio,
                                transform = currentTransform,
                                trimStartMs = trimStartMs,
                                trimEndMs = trimEndMs,
                                isPlaying = isPlaying && !isTrimDragging,
                                seekRequestMs = seekRequestMs,
                                onSeekHandled = { seekRequestMs = null },
                                onPlayheadChanged = { playheadMsState.longValue = it },
                                onCropBoxSized = { cropBoxSize = it },
                                onTransformGesture = { pan, zoom ->
                                    val newScale = (scale * zoom).coerceIn(1f, 5f)
                                    val cw = cropBoxSize.width.toFloat().coerceAtLeast(1f)
                                    val ch = cropBoxSize.height.toFloat().coerceAtLeast(1f)
                                    val (nx, ny) = clampOffsets(
                                        rawX = offsetXNorm + pan.x / cw,
                                        rawY = offsetYNorm + pan.y / ch,
                                        targetScale = newScale
                                    )
                                    scale = newScale
                                    offsetXNorm = nx
                                    offsetYNorm = ny
                                }
                            )
                        }

                        // Right: Header + Trim + Controls
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = azShape(24.dp),
                            color = scheme.surfaceContainerLow
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                EditorHeaderRow(
                                    title = titleText,
                                    isExporting = isExporting,
                                    onCancel = onDismiss,
                                    onApply = ::applyEdits
                                )

                                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.4f))

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    errorText?.let { err ->
                                        Text(
                                            text = err,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = scheme.error
                                        )
                                    }

                                    if (isVideo && (probeInfo?.durationMs ?: 0L) > 0L) {
                                        VideoTrimSection(
                                            durationMs = probeInfo?.durationMs ?: 0L,
                                            maxDurationMs = maxVideoDurationMs,
                                            trimStartMs = trimStartMs,
                                            trimEndMs = trimEndMs,
                                            playheadMsProvider = { playheadMsState.longValue },
                                            isPlaying = isPlaying,
                                            thumbnails = thumbnails,
                                            onTogglePlay = { isPlaying = !isPlaying },
                                            onDragStateChanged = { isTrimDragging = it },
                                            onTrimChanged = { newStart, newEnd, seekTo ->
                                                trimStartMs = newStart
                                                trimEndMs = newEnd
                                                if (seekTo != null) {
                                                    seekRequestMs = seekTo
                                                }
                                            }
                                        )
                                    }

                                    EditorControlsSection(
                                        scale = scale,
                                        flipX = flipX,
                                        flipY = flipY,
                                        onRotate = { rotationDeg = (rotationDeg + 90) % 360 },
                                        onFlipH = { flipX = !flipX },
                                        onFlipV = { flipY = !flipY },
                                        onReset = ::resetEdits,
                                        onZoomChange = { newScale ->
                                            val clampedScale = newScale.coerceIn(1f, 5f)
                                            val (nx, ny) = clampOffsets(offsetXNorm, offsetYNorm, targetScale = clampedScale)
                                            scale = clampedScale
                                            offsetXNorm = nx
                                            offsetYNorm = ny
                                        }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Portrait layout: TopAppBar matches subscreen/pager TopAppBar exactly
                    Column(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        EditorTopAppBar(
                            title = titleText,
                            isExporting = isExporting,
                            onCancel = onDismiss,
                            onApply = ::applyEdits
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .clip(azShape(24.dp))
                                    .background(Color.Black.copy(alpha = 0.88f)),
                                contentAlignment = Alignment.Center
                            ) {
                                EditorCropStage(
                                    sourceUri = sourceUri,
                                    probeInfo = probeInfo,
                                    aspectRatio = cropAspectRatio,
                                    transform = currentTransform,
                                    trimStartMs = trimStartMs,
                                    trimEndMs = trimEndMs,
                                    isPlaying = isPlaying && !isTrimDragging,
                                    seekRequestMs = seekRequestMs,
                                    onSeekHandled = { seekRequestMs = null },
                                    onPlayheadChanged = { playheadMsState.longValue = it },
                                    onCropBoxSized = { cropBoxSize = it },
                                    onTransformGesture = { pan, zoom ->
                                        val newScale = (scale * zoom).coerceIn(1f, 5f)
                                        val cw = cropBoxSize.width.toFloat().coerceAtLeast(1f)
                                        val ch = cropBoxSize.height.toFloat().coerceAtLeast(1f)
                                        val (nx, ny) = clampOffsets(
                                            rawX = offsetXNorm + pan.x / cw,
                                            rawY = offsetYNorm + pan.y / ch,
                                            targetScale = newScale
                                        )
                                        scale = newScale
                                        offsetXNorm = nx
                                        offsetYNorm = ny
                                    }
                                )
                            }

                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = azShape(24.dp),
                                color = scheme.surfaceContainerLow
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    errorText?.let { err ->
                                        Text(
                                            text = err,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = scheme.error
                                        )
                                    }

                                    if (isVideo && (probeInfo?.durationMs ?: 0L) > 0L) {
                                        VideoTrimSection(
                                            durationMs = probeInfo?.durationMs ?: 0L,
                                            maxDurationMs = maxVideoDurationMs,
                                            trimStartMs = trimStartMs,
                                            trimEndMs = trimEndMs,
                                            playheadMsProvider = { playheadMsState.longValue },
                                            isPlaying = isPlaying,
                                            thumbnails = thumbnails,
                                            onTogglePlay = { isPlaying = !isPlaying },
                                            onDragStateChanged = { isTrimDragging = it },
                                            onTrimChanged = { newStart, newEnd, seekTo ->
                                                trimStartMs = newStart
                                                trimEndMs = newEnd
                                                if (seekTo != null) {
                                                    seekRequestMs = seekTo
                                                }
                                            }
                                        )
                                    }

                                    EditorControlsSection(
                                        scale = scale,
                                        flipX = flipX,
                                        flipY = flipY,
                                        onRotate = { rotationDeg = (rotationDeg + 90) % 360 },
                                        onFlipH = { flipX = !flipX },
                                        onFlipV = { flipY = !flipY },
                                        onReset = ::resetEdits,
                                        onZoomChange = { newScale ->
                                            val clampedScale = newScale.coerceIn(1f, 5f)
                                            val (nx, ny) = clampOffsets(offsetXNorm, offsetYNorm, targetScale = clampedScale)
                                            scale = clampedScale
                                            offsetXNorm = nx
                                            offsetYNorm = ny
                                        }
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

@Composable
private fun EditorTopAppBar(
    title: String,
    isExporting: Boolean,
    onCancel: () -> Unit,
    onApply: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
    ) {
        TopAppBar(
            title = {
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            navigationIcon = {
                IconButton(
                    onClick = onCancel,
                    enabled = !isExporting
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = null)
                }
            },
            actions = {
                Button(
                    onClick = onApply,
                    enabled = !isExporting,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    modifier = Modifier.padding(end = 12.dp)
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = scheme.onPrimary
                        )
                    } else {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.media_editor_apply))
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent
            ),
            windowInsets = WindowInsets(0, 0, 0, 0)
        )
    }
}

@Composable
private fun EditorHeaderRow(
    title: String,
    isExporting: Boolean,
    onCancel: () -> Unit,
    onApply: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f)
        ) {
            IconButton(
                onClick = onCancel,
                enabled = !isExporting
            ) {
                Icon(Icons.Rounded.Close, contentDescription = null)
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Button(
            onClick = onApply,
            enabled = !isExporting,
            shape = RoundedCornerShape(50),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
        ) {
            if (isExporting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = scheme.onPrimary
                )
            } else {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.media_editor_apply))
        }
    }
}

@Composable
private fun EditorCropStage(
    sourceUri: Uri,
    probeInfo: MediaProbeInfo?,
    aspectRatio: Float,
    transform: MediaBannerTransform,
    trimStartMs: Long,
    trimEndMs: Long,
    isPlaying: Boolean,
    seekRequestMs: Long?,
    onSeekHandled: () -> Unit,
    onPlayheadChanged: (Long) -> Unit,
    onCropBoxSized: (IntSize) -> Unit,
    onTransformGesture: (pan: Offset, zoom: Float) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current

    if (probeInfo == null) {
        CircularWavyProgressIndicator(
            modifier = Modifier.size(44.dp),
            color = scheme.primary
        )
        return
    }

    val density = LocalDensity.current
    val currentOnGesture by rememberUpdatedState(onTransformGesture)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(sourceUri, aspectRatio) {
                detectTransformGestures { _, pan, zoom, _ ->
                    currentOnGesture(pan, zoom)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val stagePad = 16.dp
        val availW = (maxWidth - stagePad * 2).coerceAtLeast(1.dp)
        val availH = (maxHeight - stagePad * 2).coerceAtLeast(1.dp)
        val availRatio = if (availH > 0.dp) availW / availH else 1f
        val (boxW, boxH) = if (availRatio > aspectRatio) {
            (availH * aspectRatio) to availH
        } else {
            availW to (availW / aspectRatio)
        }

        val cropWPx = with(density) { boxW.toPx() }.coerceAtLeast(1f)
        val cropHPx = with(density) { boxH.toPx() }.coerceAtLeast(1f)

        LaunchedEffect(cropWPx, cropHPx) {
            onCropBoxSized(IntSize(cropWPx.toInt(), cropHPx.toInt()))
        }

        // Layer 1: Full-stage unclipped media preview (visible outside the 2:1 crop box)
        when (probeInfo.kind) {
            BannerMediaKind.VIDEO -> {
                EditorVideoPreview(
                    sourceUri = sourceUri,
                    transform = transform,
                    cropWidthPx = cropWPx,
                    cropHeightPx = cropHPx,
                    trimStartMs = trimStartMs,
                    trimEndMs = trimEndMs,
                    isPlaying = isPlaying,
                    seekRequestMs = seekRequestMs,
                    onSeekHandled = onSeekHandled,
                    onPlayheadChanged = onPlayheadChanged
                )
            }
            BannerMediaKind.IMAGE, BannerMediaKind.GIF -> {
                val imageLoader = remember {
                    ImageLoader.Builder(context)
                        .components {
                            if (Build.VERSION.SDK_INT >= 28) {
                                add(ImageDecoderDecoder.Factory())
                            } else {
                                add(GifDecoder.Factory())
                            }
                        }
                        .build()
                }
                val rot = ((transform.rotationDeg % 360) + 360) % 360
                val effW = if (rot % 180 == 0) probeInfo.width.toFloat() else probeInfo.height.toFloat()
                val effH = if (rot % 180 == 0) probeInfo.height.toFloat() else probeInfo.width.toFloat()
                val baseScale = max(cropWPx / effW.coerceAtLeast(1f), cropHPx / effH.coerceAtLeast(1f))
                val imgBaseW = with(density) { (probeInfo.width * baseScale).toDp() }
                val imgBaseH = with(density) { (probeInfo.height * baseScale).toDp() }

                AsyncImage(
                    model = sourceUri,
                    imageLoader = imageLoader,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .requiredSize(imgBaseW, imgBaseH)
                        .graphicsLayer {
                            val s = transform.scale.coerceIn(1f, 5f)
                            scaleX = s * if (transform.flipX) -1f else 1f
                            scaleY = s * if (transform.flipY) -1f else 1f
                            rotationZ = transform.rotationDeg.toFloat()
                            translationX = transform.offsetXNorm * cropWPx
                            translationY = transform.offsetYNorm * cropHPx
                        }
                )
            }
        }

        // Layer 2: Dimmed scrim outside the 2:1 crop frame + rule-of-thirds grid + rounded border.
        // Uses drawWithCache so Path.combine is only recomputed when stage/crop dimensions change.
        val cornerMultiplier = currentPersonalization().cornerMultiplier
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val left = (size.width - cropWPx) / 2f
                    val top = (size.height - cropHPx) / 2f
                    val right = left + cropWPx
                    val bottom = top + cropHPx
                    val cornerPx = (16.dp * cornerMultiplier).toPx()

                    val outerPath = Path().apply {
                        addRect(Rect(0f, 0f, size.width, size.height))
                    }
                    val holePath = Path().apply {
                        addRoundRect(
                            RoundRect(
                                left = left,
                                top = top,
                                right = right,
                                bottom = bottom,
                                cornerRadius = CornerRadius(cornerPx, cornerPx)
                            )
                        )
                    }
                    val scrimPath = Path.combine(PathOperation.Difference, outerPath, holePath)
                    val gridColor = Color.White.copy(alpha = 0.28f)
                    val gridStroke = 1.dp.toPx()
                    val borderStroke = Stroke(width = 2.dp.toPx())
                    val borderColor = scheme.primary

                    onDrawBehind {
                        drawPath(scrimPath, color = Color.Black.copy(alpha = 0.62f))
                        drawLine(gridColor, Offset(left + cropWPx / 3f, top), Offset(left + cropWPx / 3f, bottom), gridStroke)
                        drawLine(gridColor, Offset(left + 2f * cropWPx / 3f, top), Offset(left + 2f * cropWPx / 3f, bottom), gridStroke)
                        drawLine(gridColor, Offset(left, top + cropHPx / 3f), Offset(right, top + cropHPx / 3f), gridStroke)
                        drawLine(gridColor, Offset(left, top + 2f * cropHPx / 3f), Offset(right, top + 2f * cropHPx / 3f), gridStroke)
                        drawRoundRect(
                            color = borderColor,
                            topLeft = Offset(left, top),
                            size = Size(cropWPx, cropHPx),
                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                            style = borderStroke
                        )
                    }
                }
        )
    }
}

@Composable
private fun EditorVideoPreview(
    sourceUri: Uri,
    transform: MediaBannerTransform,
    cropWidthPx: Float,
    cropHeightPx: Float,
    trimStartMs: Long,
    trimEndMs: Long,
    isPlaying: Boolean,
    seekRequestMs: Long?,
    onSeekHandled: () -> Unit,
    onPlayheadChanged: (Long) -> Unit
) {
    var player by remember(sourceUri) { mutableStateOf<MediaPlayer?>(null) }
    var videoDims by remember(sourceUri) { mutableStateOf(0 to 0) }
    var isPrepared by remember(sourceUri) { mutableStateOf(false) }

    val latestTransform by rememberUpdatedState(transform)
    val latestCropW by rememberUpdatedState(cropWidthPx)
    val latestCropH by rememberUpdatedState(cropHeightPx)
    val latestTrimStart by rememberUpdatedState(trimStartMs)
    val latestTrimEnd by rememberUpdatedState(trimEndMs)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestOnPlayhead by rememberUpdatedState(onPlayheadChanged)

    LaunchedEffect(player, isPrepared, isPlaying) {
        val mp = player ?: return@LaunchedEffect
        if (!isPrepared) return@LaunchedEffect
        try {
            if (isPlaying && !mp.isPlaying) {
                mp.start()
            } else if (!isPlaying && mp.isPlaying) {
                mp.pause()
            }
        } catch (_: Exception) {
        }
    }

    LaunchedEffect(player, isPrepared, seekRequestMs) {
        val target = seekRequestMs ?: return@LaunchedEffect
        val mp = player ?: return@LaunchedEffect
        if (!isPrepared) return@LaunchedEffect
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                mp.seekTo(target, MediaPlayer.SEEK_CLOSEST_SYNC)
            } else {
                mp.seekTo(target.toInt())
            }
            latestOnPlayhead(target)
        } catch (_: Exception) {
        }
        onSeekHandled()
    }

    LaunchedEffect(player, isPrepared) {
        val mp = player ?: return@LaunchedEffect
        if (!isPrepared) return@LaunchedEffect
        while (isActive) {
            try {
                if (latestIsPlaying && mp.isPlaying) {
                    val pos = mp.currentPosition.toLong()
                    latestOnPlayhead(pos)
                    val end = latestTrimEnd
                    val start = latestTrimStart
                    if (end > start && pos >= end) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            mp.seekTo(start, MediaPlayer.SEEK_CLOSEST_SYNC)
                        } else {
                            mp.seekTo(start.toInt())
                        }
                    }
                }
            } catch (_: Exception) {
                break
            }
            delay(80L)
        }
    }

    AndroidView(
        factory = { ctx ->
            val textureView = TextureView(ctx)
            textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                var mp: MediaPlayer? = null

                override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                    val surface = Surface(st)
                    mp = MediaPlayer().apply {
                        try {
                            setDataSource(ctx, sourceUri)
                            setSurface(surface)
                            isLooping = true
                            setVolume(0f, 0f)
                            setOnVideoSizeChangedListener { _, vw, vh ->
                                videoDims = vw to vh
                                if (textureView.width > 0 && textureView.height > 0 && vw > 0 && vh > 0) {
                                    textureView.setTransform(
                                        MediaBannerProcessor.buildTextureViewMatrix(
                                            viewWidth = textureView.width.toFloat(),
                                            viewHeight = textureView.height.toFloat(),
                                            videoWidth = vw.toFloat(),
                                            videoHeight = vh.toFloat(),
                                            transform = latestTransform,
                                            cropWidth = latestCropW,
                                            cropHeight = latestCropH
                                        )
                                    )
                                }
                            }
                            setOnPreparedListener { prepared ->
                                isPrepared = true
                                player = prepared
                                if (latestTrimStart > 0L) {
                                    try {
                                        prepared.seekTo(latestTrimStart.toInt())
                                    } catch (_: Exception) {
                                    }
                                }
                                if (latestIsPlaying) {
                                    prepared.start()
                                }
                            }
                            prepareAsync()
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }

                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                    val (vw, vh) = videoDims
                    if (width > 0 && height > 0 && vw > 0 && vh > 0) {
                        textureView.setTransform(
                            MediaBannerProcessor.buildTextureViewMatrix(
                                viewWidth = width.toFloat(),
                                viewHeight = height.toFloat(),
                                videoWidth = vw.toFloat(),
                                videoHeight = vh.toFloat(),
                                transform = latestTransform,
                                cropWidth = latestCropW,
                                cropHeight = latestCropH
                            )
                        )
                    }
                }

                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                    isPrepared = false
                    player = null
                    try {
                        mp?.release()
                    } catch (_: Exception) {
                    }
                    mp = null
                    return true
                }

                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
            }
            textureView
        },
        update = { textureView ->
            val (vw, vh) = videoDims
            if (textureView.width > 0 && textureView.height > 0 && vw > 0 && vh > 0) {
                textureView.setTransform(
                    MediaBannerProcessor.buildTextureViewMatrix(
                        viewWidth = textureView.width.toFloat(),
                        viewHeight = textureView.height.toFloat(),
                        videoWidth = vw.toFloat(),
                        videoHeight = vh.toFloat(),
                        transform = transform,
                        cropWidth = cropWidthPx,
                        cropHeight = cropHeightPx
                    )
                )
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun VideoTrimSection(
    durationMs: Long,
    maxDurationMs: Long,
    trimStartMs: Long,
    trimEndMs: Long,
    playheadMsProvider: () -> Long,
    isPlaying: Boolean,
    thumbnails: List<Bitmap>,
    onTogglePlay: () -> Unit,
    onDragStateChanged: (Boolean) -> Unit,
    onTrimChanged: (startMs: Long, endMs: Long, seekToMs: Long?) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val minDurMs = min(MediaBannerProcessor.MIN_VIDEO_DURATION_MS, durationMs)
    val effectiveMaxDurMs = min(maxDurationMs, durationMs)
    val selectedDurMs = (trimEndMs - trimStartMs).coerceAtLeast(0L)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalIconButton(
                    onClick = onTogglePlay,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.media_editor_trim),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface
                    )
                    Text(
                        text = "${formatDurationMs(trimStartMs)} – ${formatDurationMs(trimEndMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(50),
                color = scheme.primaryContainer
            ) {
                Text(
                    text = "${formatSecondsShort(selectedDurMs)} / ${stringResource(R.string.media_editor_max_duration, (maxDurationMs / 1000L).toInt())}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        // Interactive dual-handle trim bar with thumbnails
        val latestStart by rememberUpdatedState(trimStartMs)
        val latestEnd by rememberUpdatedState(trimEndMs)
        val latestOnTrim by rememberUpdatedState(onTrimChanged)
        val latestOnDragState by rememberUpdatedState(onDragStateChanged)
        var trackWidthPx by remember { mutableFloatStateOf(1f) }
        val handleTouchPx = with(LocalDensity.current) { 26.dp.toPx() }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(azShape(12.dp))
                .background(scheme.surfaceContainerHighest)
                .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(durationMs, effectiveMaxDurMs) {
                    var dragMode = 0 // 1 = left handle, 2 = right handle, 3 = move window
                    var lastSeekWallMs = 0L
                    var lastPreviewTargetMs = 0L
                    detectDragGestures(
                        onDragStart = { downOffset ->
                            latestOnDragState(true)
                            lastSeekWallMs = 0L
                            val startX = (latestStart.toFloat() / durationMs) * trackWidthPx
                            val endX = (latestEnd.toFloat() / durationMs) * trackWidthPx
                            val distStart = abs(downOffset.x - startX)
                            val distEnd = abs(downOffset.x - endX)
                            dragMode = when {
                                distStart <= handleTouchPx && distStart <= distEnd -> 1
                                distEnd <= handleTouchPx -> 2
                                downOffset.x in startX..endX -> 3
                                distStart < distEnd -> 1
                                else -> 2
                            }
                        },
                        onDragEnd = {
                            latestOnTrim(latestStart, latestEnd, lastPreviewTargetMs.coerceIn(latestStart, latestEnd))
                            latestOnDragState(false)
                        },
                        onDragCancel = {
                            latestOnDragState(false)
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val deltaMs = ((dragAmount.x / trackWidthPx) * durationMs).toLong()
                            if (deltaMs == 0L) return@detectDragGestures
                            var s = latestStart
                            var e = latestEnd
                            val now = System.currentTimeMillis()
                            val allowSeek = (now - lastSeekWallMs) >= 110L
                            when (dragMode) {
                                1 -> {
                                    s = (s + deltaMs).coerceIn(0L, (e - minDurMs).coerceAtLeast(0L))
                                    if (e - s > effectiveMaxDurMs) {
                                        e = (s + effectiveMaxDurMs).coerceAtMost(durationMs)
                                    }
                                    lastPreviewTargetMs = s
                                    if (allowSeek) lastSeekWallMs = now
                                    latestOnTrim(s, e, if (allowSeek) s else null)
                                }
                                2 -> {
                                    e = (e + deltaMs).coerceIn((s + minDurMs).coerceAtMost(durationMs), durationMs)
                                    if (e - s > effectiveMaxDurMs) {
                                        s = (e - effectiveMaxDurMs).coerceAtLeast(0L)
                                    }
                                    val target = (e - 200L).coerceAtLeast(s)
                                    lastPreviewTargetMs = target
                                    if (allowSeek) lastSeekWallMs = now
                                    latestOnTrim(s, e, if (allowSeek) target else null)
                                }
                                3 -> {
                                    val span = (e - s).coerceIn(minDurMs, effectiveMaxDurMs)
                                    val newS = (s + deltaMs).coerceIn(0L, (durationMs - span).coerceAtLeast(0L))
                                    val newE = newS + span
                                    lastPreviewTargetMs = newS
                                    if (allowSeek) lastSeekWallMs = now
                                    latestOnTrim(newS, newE, if (allowSeek) newS else null)
                                }
                            }
                        }
                    )
                }
        ) {
            if (thumbnails.isNotEmpty()) {
                Row(modifier = Modifier.fillMaxSize()) {
                    thumbnails.forEach { bmp ->
                        if (!bmp.isRecycled) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                }
            }

            // Dimmed outside regions + active selection border + handles + playhead.
            // Reading playheadMsProvider() inside Canvas avoids recomposing the editor during playback.
            val startFrac = (trimStartMs.toFloat() / durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
            val endFrac = (trimEndMs.toFloat() / durationMs.coerceAtLeast(1L)).coerceIn(startFrac, 1f)

            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val sx = startFrac * w
                val ex = endFrac * w
                val playFrac = (playheadMsProvider().toFloat() / durationMs.coerceAtLeast(1L)).coerceIn(startFrac, endFrac)
                val px = playFrac * w

                // Dimmed excluded regions
                if (sx > 0f) {
                    drawRect(
                        color = Color.Black.copy(alpha = 0.62f),
                        topLeft = Offset.Zero,
                        size = androidx.compose.ui.geometry.Size(sx, h)
                    )
                }
                if (ex < w) {
                    drawRect(
                        color = Color.Black.copy(alpha = 0.62f),
                        topLeft = Offset(ex, 0f),
                        size = androidx.compose.ui.geometry.Size(w - ex, h)
                    )
                }

                // Top & bottom border of active window
                val borderStroke = 3.dp.toPx()
                drawLine(scheme.primary, Offset(sx, borderStroke / 2f), Offset(ex, borderStroke / 2f), borderStroke)
                drawLine(scheme.primary, Offset(sx, h - borderStroke / 2f), Offset(ex, h - borderStroke / 2f), borderStroke)

                // Left & right handles
                val handleW = 10.dp.toPx()
                drawRect(
                    color = scheme.primary,
                    topLeft = Offset((sx - handleW / 2f).coerceIn(0f, w - handleW), 0f),
                    size = androidx.compose.ui.geometry.Size(handleW, h)
                )
                drawRect(
                    color = scheme.primary,
                    topLeft = Offset((ex - handleW / 2f).coerceIn(0f, w - handleW), 0f),
                    size = androidx.compose.ui.geometry.Size(handleW, h)
                )

                // Playhead indicator
                drawLine(
                    color = Color.White,
                    start = Offset(px, 0f),
                    end = Offset(px, h),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }
    }
}

@Composable
private fun EditorControlsSection(
    scale: Float,
    flipX: Boolean,
    flipY: Boolean,
    onRotate: () -> Unit,
    onFlipH: () -> Unit,
    onFlipV: () -> Unit,
    onReset: () -> Unit,
    onZoomChange: (Float) -> Unit
) {
    val scheme = MaterialTheme.colorScheme

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Transform buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            EditorActionPill(
                icon = Icons.AutoMirrored.Rounded.RotateRight,
                label = stringResource(R.string.media_editor_rotate),
                active = false,
                onClick = onRotate,
                modifier = Modifier.weight(1f)
            )
            EditorActionPill(
                icon = Icons.Rounded.Flip,
                label = stringResource(R.string.media_editor_flip_h),
                active = flipX,
                onClick = onFlipH,
                modifier = Modifier.weight(1f)
            )
            EditorActionPill(
                icon = Icons.Rounded.SwapVert,
                label = stringResource(R.string.media_editor_flip_v),
                active = flipY,
                onClick = onFlipV,
                modifier = Modifier.weight(1f)
            )
            EditorActionPill(
                icon = Icons.Rounded.Refresh,
                label = stringResource(R.string.media_editor_reset),
                active = false,
                onClick = onReset,
                modifier = Modifier.weight(1f)
            )
        }

        // Precision Zoom Slider
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.media_editor_zoom),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant
            )
            val zoomSliderState = rememberSliderState(
                value = scale,
                trackRange = 1f..5f
            )
            LaunchedEffect(scale) {
                if (zoomSliderState.value != scale) zoomSliderState.value = scale
            }
            Slider(
                state = zoomSliderState,
                onValueChange = {
                    zoomSliderState.value = it
                    onZoomChange(it)
                },
                modifier = Modifier.weight(1f)
            )
            Text(
                text = String.format(Locale.US, "%.1fx", scale),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface
            )
        }
    }
}

@Composable
private fun EditorActionPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val container = if (active) scheme.primaryContainer else scheme.surfaceContainerHigh
    val content = if (active) scheme.onPrimaryContainer else scheme.onSurface
    val pillShape = azShape(14.dp)
    Surface(
        modifier = modifier
            .clip(pillShape)
            .clickable(onClick = onClick),
        shape = pillShape,
        color = container,
        border = if (active) BorderStroke(1.dp, scheme.primary.copy(alpha = 0.5f)) else null
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = content,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

private fun formatSecondsShort(ms: Long): String {
    val sec = ms / 1000f
    return String.format(Locale.US, "%.1fs", sec)
}
