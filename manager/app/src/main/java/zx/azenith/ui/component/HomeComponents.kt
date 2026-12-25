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

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package zx.azenith.ui.component


import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.system.Os
import android.util.LruCache
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColor
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import zx.azenith.R
import zx.azenith.ui.gamespace.BentoShapes
import zx.azenith.ui.gamespace.MorphBadge
import zx.azenith.ui.gamespace.springPressBounce
import zx.azenith.ui.util.MediaBannerProcessor
import zx.azenith.ui.util.MediaBannerTransform
import zx.azenith.ui.util.getAppVersion
import zx.azenith.ui.util.getBannerGradientAlpha
import zx.azenith.ui.util.getCachedChipsetName
import zx.azenith.ui.util.getCachedDeviceName
import zx.azenith.ui.util.getChipsetName
import zx.azenith.ui.util.getHeaderImage
import zx.azenith.ui.util.getMediaTransform
import zx.azenith.ui.util.getRealDeviceName
import zx.azenith.ui.util.getSELinuxStatus
import zx.azenith.ui.theme.currentPersonalization


private data class CachedVideoBannerFrame(
    val bitmap: ImageBitmap,
    val isPreTransformed: Boolean,
    val positionMs: Long
)

private object VideoBannerFrameCache {
    private val memory = LruCache<String, CachedVideoBannerFrame>(6)

    fun get(key: String): CachedVideoBannerFrame? = synchronized(memory) { memory.get(key) }

    fun put(key: String, frame: CachedVideoBannerFrame) {
        synchronized(memory) { memory.put(key, frame) }
    }

    fun diskFile(context: android.content.Context, key: String): File {
        val hash = key.hashCode().toUInt().toString(16)
        return File(context.cacheDir, "video_banner_poster_$hash.jpg")
    }
}

@Composable
private fun TransformedVideoPoster(
    frame: CachedVideoBannerFrame,
    transform: MediaBannerTransform,
    modifier: Modifier = Modifier
) {
    if (frame.isPreTransformed || transform.isIdentity) {
        Image(
            bitmap = frame.bitmap,
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Crop
        )
        return
    }

    val density = LocalDensity.current
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val mw = frame.bitmap.width.toFloat()
    val mh = frame.bitmap.height.toFloat()
    val hasDims = boxSize.width > 0 && boxSize.height > 0 && mw > 0f && mh > 0f
    val rot = ((transform.rotationDeg % 360) + 360) % 360
    val s = transform.scale.coerceIn(1f, 5f)

    val imageModifier = if (hasDims) {
        val bw = boxSize.width.toFloat()
        val bh = boxSize.height.toFloat()
        val effW = if (rot % 180 == 0) mw else mh
        val effH = if (rot % 180 == 0) mh else mw
        val baseScale = maxOf(bw / effW, bh / effH)
        val imgBaseW = with(density) { (mw * baseScale).toDp() }
        val imgBaseH = with(density) { (mh * baseScale).toDp() }
        val maxOffX = maxOf(0f, (effW * baseScale * s - bw) / 2f)
        val maxOffY = maxOf(0f, (effH * baseScale * s - bh) / 2f)
        val tx = (transform.offsetXNorm * bw).coerceIn(-maxOffX, maxOffX)
        val ty = (transform.offsetYNorm * bh).coerceIn(-maxOffY, maxOffY)

        Modifier
            .requiredSize(imgBaseW, imgBaseH)
            .graphicsLayer {
                scaleX = s * if (transform.flipX) -1f else 1f
                scaleY = s * if (transform.flipY) -1f else 1f
                rotationZ = rot.toFloat()
                translationX = tx
                translationY = ty
            }
    } else {
        Modifier.fillMaxSize()
    }

    Box(
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { boxSize = it },
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = frame.bitmap,
            contentDescription = null,
            modifier = imageModifier,
            contentScale = ContentScale.FillBounds
        )
    }
}

@Composable
fun MediaBannerRenderer(
    uriString: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    if (uriString == null) {
        Image(
            painter = painterResource(id = R.drawable.banner_bg),
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Crop
        )
        return
    }

    val uri = Uri.parse(uriString)
    val mimeType = remember(uriString) {
        val extension = MimeTypeMap.getFileExtensionFromUrl(uriString)
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) 
            ?: context.contentResolver.getType(uri) ?: ""
    }

    val isVideo = mimeType.startsWith("video/")
    val transform = remember(uriString) { context.getMediaTransform(uriString) }

    if (isVideo) {
        val cacheKey = remember(uriString, transform) {
            "$uriString|${transform.scale}|${transform.offsetXNorm}|${transform.offsetYNorm}|" +
                "${transform.rotationDeg}|${transform.flipX}|${transform.flipY}|" +
                "${transform.trimStartMs}|${transform.trimEndMs}"
        }
        key(cacheKey) {
            var isVideoReady by remember { mutableStateOf(false) }
            var activePlayer by remember { mutableStateOf<MediaPlayer?>(null) }
            var posterFrame by remember { mutableStateOf(VideoBannerFrameCache.get(cacheKey)) }

            val trimStartMs = transform.trimStartMs.coerceAtLeast(0L)
            val trimEndMs = transform.trimEndMs
            val resumePosMs = remember {
                val saved = VideoBannerFrameCache.get(cacheKey)?.positionMs ?: 0L
                if (trimEndMs > trimStartMs) {
                    saved.coerceIn(trimStartMs, (trimEndMs - 200L).coerceAtLeast(trimStartMs))
                } else {
                    saved.coerceAtLeast(trimStartMs)
                }
            }

            // Populate first-frame poster from disk cache or MediaMetadataRetriever once per video
            LaunchedEffect(cacheKey) {
                if (posterFrame != null) return@LaunchedEffect
                val extracted = withContext(Dispatchers.IO) {
                    val file = VideoBannerFrameCache.diskFile(context, cacheKey)
                    val diskBmp = if (file.exists()) {
                        runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
                    } else null
                    val rawBmp = diskBmp ?: runCatching {
                        val retriever = MediaMetadataRetriever()
                        try {
                            retriever.setDataSource(context, uri)
                            val timeUs = trimStartMs * 1000L
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                                retriever.getScaledFrameAtTime(
                                    timeUs,
                                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                    720,
                                    720
                                )
                            } else {
                                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            }
                        } finally {
                            runCatching { retriever.release() }
                        }
                    }.getOrNull()?.also { bmp ->
                        runCatching {
                            FileOutputStream(file).use { out ->
                                bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
                            }
                        }
                    }
                    rawBmp?.let {
                        CachedVideoBannerFrame(
                            bitmap = it.asImageBitmap(),
                            isPreTransformed = false,
                            positionMs = trimStartMs
                        )
                    }
                }
                if (extracted != null) {
                    if (VideoBannerFrameCache.get(cacheKey) == null) {
                        VideoBannerFrameCache.put(cacheKey, extracted)
                    }
                    if (posterFrame == null) {
                        posterFrame = extracted
                    }
                }
            }

            val videoAlpha by animateFloatAsState(
                targetValue = if (isVideoReady) 1f else 0f,
                animationSpec = tween(if (posterFrame != null) 150 else 280),
                label = "videoFade"
            )

            // Fallback loop guard when a video was saved with playback trim bounds
            // (e.g. if lossless muxer trim could not handle an uncommon container).
            LaunchedEffect(activePlayer, trimStartMs, trimEndMs) {
                val player = activePlayer ?: return@LaunchedEffect
                if (trimEndMs > trimStartMs) {
                    while (isActive) {
                        try {
                            if (player.isPlaying) {
                                val pos = player.currentPosition.toLong()
                                if (pos >= trimEndMs || pos < trimStartMs - 250L) {
                                    player.seekTo(trimStartMs.toInt())
                                }
                            }
                        } catch (_: Exception) {
                            break
                        }
                        delay(100L)
                    }
                }
            }

            Box(modifier = modifier.clipToBounds()) {
                val currentPoster = posterFrame
                if (currentPoster != null && videoAlpha < 0.99f) {
                    TransformedVideoPoster(
                        frame = currentPoster,
                        transform = transform,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (!isVideoReady) {
                    CircularWavyProgressIndicator(
                        modifier = Modifier
                            .size(40.dp)
                            .align(Alignment.Center),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                AndroidView(
                    factory = { ctx ->
                        val textureView = TextureView(ctx)
                        var knownVideoW = 0
                        var knownVideoH = 0

                        fun applyVideoMatrix(viewW: Int, viewH: Int) {
                            if (viewW <= 0 || viewH <= 0 || knownVideoW <= 0 || knownVideoH <= 0) return
                            val matrix = MediaBannerProcessor.buildTextureViewMatrix(
                                viewWidth = viewW.toFloat(),
                                viewHeight = viewH.toFloat(),
                                videoWidth = knownVideoW.toFloat(),
                                videoHeight = knownVideoH.toFloat(),
                                transform = transform
                            )
                            textureView.setTransform(matrix)
                        }

                        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            var mediaPlayer: MediaPlayer? = null
                            var renderSurface: Surface? = null

                            override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                                val surface = Surface(surfaceTexture)
                                renderSurface = surface
                                mediaPlayer = MediaPlayer().apply {
                                    try {
                                        setDataSource(ctx, uri)
                                        setSurface(surface)
                                        isLooping = true
                                        setVolume(0f, 0f)

                                        setOnInfoListener { _, what, _ ->
                                            if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                                                isVideoReady = true
                                                true
                                            } else {
                                                false
                                            }
                                        }

                                        setOnVideoSizeChangedListener { _, videoWidth, videoHeight ->
                                            knownVideoW = videoWidth
                                            knownVideoH = videoHeight
                                            applyVideoMatrix(textureView.width, textureView.height)
                                        }

                                        setOnPreparedListener { mp ->
                                            if (resumePosMs > 0L) {
                                                try {
                                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                                        mp.seekTo(resumePosMs, MediaPlayer.SEEK_CLOSEST_SYNC)
                                                    } else {
                                                        mp.seekTo(resumePosMs.toInt())
                                                    }
                                                } catch (_: Exception) {
                                                }
                                            }
                                            mp.start()
                                            activePlayer = mp
                                        }

                                        prepareAsync()
                                    } catch (e: Exception) {
                                        e.printStackTrace()
                                    }
                                }
                            }

                            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                                applyVideoMatrix(width, height)
                            }

                            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                                val mp = mediaPlayer
                                if (isVideoReady && textureView.width > 0 && textureView.height > 0) {
                                    val posMs = runCatching { mp?.currentPosition?.toLong() ?: resumePosMs }
                                        .getOrDefault(resumePosMs)
                                    val maxEdge = maxOf(textureView.width, textureView.height).toFloat()
                                    val scale = (540f / maxEdge).coerceAtMost(1f)
                                    val capW = (textureView.width * scale).toInt().coerceAtLeast(1)
                                    val capH = (textureView.height * scale).toInt().coerceAtLeast(1)
                                    runCatching { textureView.getBitmap(capW, capH) }.getOrNull()?.let { snap ->
                                        VideoBannerFrameCache.put(
                                            cacheKey,
                                            CachedVideoBannerFrame(
                                                bitmap = snap.asImageBitmap(),
                                                isPreTransformed = true,
                                                positionMs = posMs
                                            )
                                        )
                                    }
                                }
                                activePlayer = null
                                try {
                                    mp?.release()
                                } catch (_: Exception) {
                                }
                                mediaPlayer = null
                                try {
                                    renderSurface?.release()
                                } catch (_: Exception) {
                                }
                                renderSurface = null
                                return true
                            }

                            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
                        }

                        textureView
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(videoAlpha)
                )
            }
        }
    } else {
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

        val imageRequest = remember(uriString) {
            ImageRequest.Builder(context)
                .data(uri)
                .size(1920, 1920)
                .scale(Scale.FIT)
                .precision(Precision.INEXACT)
                .build()
        }

        if (transform.isIdentity) {
            AsyncImage(
                model = imageRequest,
                imageLoader = imageLoader,
                contentDescription = null,
                modifier = modifier,
                contentScale = ContentScale.Crop
            )
        } else {
            val density = LocalDensity.current
            var boxSize by remember { mutableStateOf(IntSize.Zero) }
            var mediaDims by remember(uriString) { mutableStateOf(0f to 0f) }

            val hasDims = boxSize.width > 0 && boxSize.height > 0 && mediaDims.first > 0f && mediaDims.second > 0f
            val rot = ((transform.rotationDeg % 360) + 360) % 360
            val s = transform.scale.coerceIn(1f, 5f)

            val imageModifier = if (hasDims) {
                val bw = boxSize.width.toFloat()
                val bh = boxSize.height.toFloat()
                val mw = mediaDims.first
                val mh = mediaDims.second
                val effW = if (rot % 180 == 0) mw else mh
                val effH = if (rot % 180 == 0) mh else mw
                val baseScale = maxOf(bw / effW, bh / effH)
                val imgBaseW = with(density) { (mw * baseScale).toDp() }
                val imgBaseH = with(density) { (mh * baseScale).toDp() }
                val maxOffX = maxOf(0f, (effW * baseScale * s - bw) / 2f)
                val maxOffY = maxOf(0f, (effH * baseScale * s - bh) / 2f)
                val tx = (transform.offsetXNorm * bw).coerceIn(-maxOffX, maxOffX)
                val ty = (transform.offsetYNorm * bh).coerceIn(-maxOffY, maxOffY)

                Modifier
                    .requiredSize(imgBaseW, imgBaseH)
                    .graphicsLayer {
                        scaleX = s * if (transform.flipX) -1f else 1f
                        scaleY = s * if (transform.flipY) -1f else 1f
                        rotationZ = rot.toFloat()
                        translationX = tx
                        translationY = ty
                    }
            } else {
                Modifier.fillMaxSize()
            }

            Box(
                modifier = modifier
                    .clipToBounds()
                    .onSizeChanged { boxSize = it },
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = imageRequest,
                    imageLoader = imageLoader,
                    contentDescription = null,
                    contentScale = if (hasDims) ContentScale.FillBounds else ContentScale.Crop,
                    onSuccess = { state ->
                        val intrinsic = state.painter.intrinsicSize
                        if (intrinsic.width.isFinite() && intrinsic.height.isFinite() &&
                            intrinsic.width > 0f && intrinsic.height > 0f
                        ) {
                            mediaDims = intrinsic.width to intrinsic.height
                        }
                    },
                    modifier = imageModifier
                )
            }
        }
    }
}




@Composable
fun HomeTopAppBar(scrollBehavior: TopAppBarScrollBehavior, onRebootClick: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .gamepadNotFocusable()
            .appBarFade(colorScheme.surface, scrollBehavior.state.overlappedFraction)
            .statusBarsPadding()
    ) {
        LargeFlexibleTopAppBar(
            navigationIcon = {
                Box(
                    modifier = Modifier
                        .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(colorScheme.surfaceVariant)
                ) {
                    Image(
                        painter = painterResource(R.drawable.avatar),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            },
            title = { Text(text = stringResource(R.string.app_name), fontWeight = FontWeight.Bold) },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
            ),
            actions = {
                GamepadActionBadge(topAction = true) {
                    IconButton(
                        onClick = onRebootClick,
                        modifier = Modifier.focusProperties { canFocus = false }
                    ) {
                        Icon(imageVector = Icons.Filled.PowerSettingsNew, contentDescription = stringResource(R.string.reboot))
                    }
                }
            },
            scrollBehavior = scrollBehavior,
            windowInsets = WindowInsets(0, 0, 0, 0)
        )
    }
}

@Composable
fun BannerCard(
    status: String,
    pid: String,
    isBannerEnabled: Boolean,
    isBlurEnabled: Boolean = false,
    modifier: Modifier = Modifier,
    clickable: Boolean = true,
    tone: BannerTone = BannerTone.Neutral,
    shape: androidx.compose.ui.graphics.Shape = currentPersonalization().bannerCorner(),
    trailingPill: (@Composable (HazeState) -> Unit)? = null,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val customBannerUri = remember { context.getHeaderImage() }
    val gradientAlpha = remember { context.getBannerGradientAlpha() }
    
    val bannerHazeState = remember { HazeState() }
    // The banner's own dial, not a fraction of its height: the 20:9 image
    // layout is taller than the 100dp status row, and a height fraction made
    // the default corner grow with it while the cards stayed at 26dp.
    val bannerShape = shape

    val statusBgColor = when (tone) {
        BannerTone.Good -> colorScheme.primaryContainer
        BannerTone.Bad -> colorScheme.errorContainer
        BannerTone.Neutral -> if (isBannerEnabled) colorScheme.surfaceContainerHighest else colorScheme.surfaceContainerLow
    }

    val statusTextColor = when (tone) {
        BannerTone.Good -> colorScheme.onPrimaryContainer
        BannerTone.Bad -> colorScheme.onErrorContainer
        BannerTone.Neutral -> colorScheme.onSurfaceVariant
    }

    if (isBannerEnabled) {
        Card(
            modifier = modifier.clip(bannerShape)
                    .then(if (clickable) Modifier.clickable { onClick() } else Modifier),
            shape = bannerShape,
            colors = CardDefaults.cardColors(containerColor = Color.Transparent)
        ) {
            Box(
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .then(if (isBlurEnabled) Modifier.hazeSource(state = bannerHazeState) else Modifier)
                ) {
                    MediaBannerRenderer(
                        uriString = customBannerUri,
                        modifier = Modifier.fillMaxSize()
                    )
                
                    Box(
                        modifier = Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, colorScheme.surfaceContainerLow.copy(alpha = gradientAlpha))
                            )
                        )
                    )
                }

                val cardFrostedTint = colorScheme.surfaceContainerLow.copy(alpha = 0.40f)
                val frostedStatusTint = when (tone) {
                    BannerTone.Bad -> colorScheme.errorContainer.copy(alpha = 0.48f)
                    else -> cardFrostedTint
                }
                val bannerStatusTextColor = if (isBlurEnabled) {
                    when (tone) {
                        BannerTone.Bad -> colorScheme.onErrorContainer
                        else -> colorScheme.onSurface
                    }
                } else {
                    statusTextColor
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 24.dp, bottom = 20.dp)
                        .animateContentSize(animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow)), 
                    horizontalAlignment = Alignment.Start
                ) {
                    Surface(
                        color = if (isBlurEnabled) Color.Transparent else statusBgColor,
                        shape = CircleShape,
                        modifier = if (isBlurEnabled) {
                            Modifier.bannerFrostedGlass(
                                hazeState = bannerHazeState,
                                tintColor = frostedStatusTint
                            )
                        } else {
                            Modifier.clip(CircleShape)
                        }
                    ) {
                        AnimatedContent(
                            targetState = status,
                            transitionSpec = {
                                fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(200))
                            },
                            label = "BannerStatusTextAnim"
                        ) { targetStatus ->
                            Text(
                                text = targetStatus, 
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp), 
                                fontWeight = FontWeight.Bold,
                                color = bannerStatusTextColor
                            )
                        }
                    }


                    if (pid.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(if (isBlurEnabled) 6.dp else 4.dp))
                        Surface(
                            color = if (isBlurEnabled) Color.Transparent else colorScheme.primaryContainer,
                            shape = CircleShape,
                            modifier = if (isBlurEnabled) {
                                Modifier.bannerFrostedGlass(
                                    hazeState = bannerHazeState,
                                    tintColor = cardFrostedTint
                                )
                            } else {
                                Modifier.clip(CircleShape)
                            }
                        ) {
                            AnimatedContent(
                                targetState = pid,
                                transitionSpec = {
                                    fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(200))
                                },
                                label = "BannerPidAnim"
                            ) { targetPid ->
                                Text(
                                    text = stringResource(R.string.pid_format, targetPid),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold, 
                                    color = if (isBlurEnabled) colorScheme.onSurface.copy(alpha = 0.88f) else colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }

                if (trailingPill != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 24.dp, bottom = 20.dp)
                    ) {
                        trailingPill(bannerHazeState)
                    }
                }
            }
        }
    } else {

        // The banner carries its own corner control, so the widget ramp does not
        // touch it. Using the same dial in both layouts keeps the corner steady
        // when the banner image is toggled on or off.
        Surface(
            modifier = modifier
                .clip(bannerShape)
                .then(if (clickable) Modifier.clickable { onClick() } else Modifier)
                .animateContentSize(animationSpec = spring()),
            color = statusBgColor,
            shape = bannerShape
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically, 
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                AnimatedContent(
                    targetState = tone,
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) },
                    label = "BannerIconAnim"
                ) { targetTone ->
                    Icon(
                        imageVector = when (targetTone) {
                            BannerTone.Good -> Icons.Outlined.CheckCircle
                            BannerTone.Bad -> Icons.Rounded.ErrorOutline
                            BannerTone.Neutral -> Icons.Rounded.HourglassEmpty
                        },
                        contentDescription = null,
                        tint = statusTextColor,
                        modifier = Modifier.size(42.dp)
                    )
                }
                
                Box(modifier = Modifier.height(42.dp).width(1.5.dp).background(statusTextColor.copy(alpha = 0.3f)))
                
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.Start
                ) {
                    AnimatedContent(
                        targetState = status,
                        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) },
                        label = "BannerStatusAnimNoImage"
                    ) { targetStatus ->
                        Text(text = targetStatus, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = statusTextColor)
                    }

                    if (pid.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        AnimatedContent(
                            targetState = pid,
                            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) },
                            label = "BannerPidAnimNoImage"
                        ) { targetPid ->
                            Text(
                                text = stringResource(R.string.pid_format, targetPid),
                                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium,
                                color = statusTextColor.copy(alpha = 0.8f)
                            )
                        }
                    }
                }

                if (trailingPill != null) {
                    trailingPill(bannerHazeState)
                }
            }
        }
    }
}


/** Status semantics for [InfoTile]; Neutral keeps the pre-existing highlight behaviour. */
enum class InfoTileTone { Neutral, Good, Bad }

/**
 * Frosted glass treatment for pills floating over the banner media: live backdrop
 * blur, card-colored translucent tint for theme-matched contrast across bright or
 * dark artwork, and a subtle top specular sheen.
 */
fun Modifier.bannerFrostedGlass(
    hazeState: HazeState,
    tintColor: Color,
    shape: Shape = CircleShape
): Modifier = this
    .clip(shape)
    .hazeBlur(
        input = HazeInput.Sources(hazeState),
        style = HazeBlurStyle {
            blurRadius(20.dp)
        }
    )
    .background(tintColor, shape)
    .background(
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.10f),
            0.5f to Color.White.copy(alpha = 0.02f),
            1f to Color.Transparent
        ),
        shape
    )

/** Banner status semantics: Good reads as alive, Bad as a failure, Neutral as work in progress. */
enum class BannerTone { Neutral, Good, Bad }

/**
 * Granted is deliberately off-scheme: a fixed green reads as "authorised"
 * regardless of which seed colour the user picked, which a tonal role cannot.
 */
private val RootGrantedLight = Color(0xFF2F6440)
private val RootGrantedLightContainer = Color(0xFFD1ECD6)
private val RootGrantedOnContainerLight = Color(0xFF163822)
private val RootGrantedDark = Color(0xFF9AD0A6)
private val RootGrantedDarkContainer = Color(0xFF284632)
private val RootGrantedOnContainerDark = Color(0xFFB9E6C2)

data class GrantedPalette(val container: Color, val onContainer: Color, val label: Color)

@Composable
private fun grantedPalette(): GrantedPalette {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return if (dark) {
        GrantedPalette(RootGrantedDarkContainer, RootGrantedOnContainerDark, RootGrantedDark)
    } else {
        GrantedPalette(RootGrantedLightContainer, RootGrantedOnContainerLight, RootGrantedLight)
    }
}

@Composable
fun InfoTile(
    modifier: Modifier, 
    icon: ImageVector, 
    label: String, 
    value: String, 
    highlight: Boolean,
    showArrow: Boolean = false, 
    isLoading: Boolean = false,
    tone: InfoTileTone = InfoTileTone.Neutral,
    iconOverride: ImageVector? = null,
    horizontalNav: HorizontalNav = HorizontalNav.BLOCK_BOTH,
    expandIconBox: Boolean = false,
    bentoProfileValue: String? = null,
    isManualMode: Boolean? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val granted = grantedPalette()

    val cardBgColor = colorScheme.surfaceContainerLow

    // One spring drives every colour, so the container, icon and value label
    // cross-fade as a single change instead of three staggered tweens.
    val toneTransition = updateTransition(targetState = tone, label = "tileTone")
    val iconBoxBgColor by toneTransition.animateColor(label = "iconBoxBg") { target ->
        when {
            target == InfoTileTone.Good -> granted.container
            target == InfoTileTone.Bad -> colorScheme.errorContainer
            highlight -> colorScheme.primaryContainer
            else -> colorScheme.surfaceContainerHighest
        }
    }

    val iconColor by toneTransition.animateColor(label = "iconColor") { target ->
        when {
            target == InfoTileTone.Good -> granted.onContainer
            target == InfoTileTone.Bad -> colorScheme.onErrorContainer
            highlight -> colorScheme.onPrimaryContainer
            else -> colorScheme.onSurfaceVariant
        }
    }

    val valueColor by toneTransition.animateColor(label = "valueColor") { target ->
        when {
            target == InfoTileTone.Good -> granted.label
            target == InfoTileTone.Bad -> colorScheme.error
            else -> colorScheme.onSurfaceVariant
        }
    }

    val pers = currentPersonalization()
    val cardShape = pers.widgetCorner(26.dp)
    val useBento = bentoProfileValue != null
    val interactionSource = remember { MutableInteractionSource() }
    val isTouchPressed by interactionSource.collectIsPressedAsState()
    var isFocused by remember { mutableStateOf(false) }
    val isGamepadHolding = isFocused && onLongClick != null && GamepadShortcuts.isConfirmHolding
    val bentoPress by animateFloatAsState(
        targetValue = if (isTouchPressed || isGamepadHolding) 1f else 0f,
        animationSpec = motion.fastSpatialSpec(),
        label = "InfoTileBentoPress"
    )

    // Thin progress bar along the bottom edge of the icon box while holding.
    val holdProgress = remember { Animatable(0f) }
    val isHoldingNow = (isTouchPressed || isGamepadHolding) && onLongClick != null
    LaunchedEffect(isHoldingNow) {
        if (isHoldingNow) {
            holdProgress.snapTo(0f)
            holdProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 420, easing = LinearEasing)
            )
        } else {
            holdProgress.animateTo(0f, animationSpec = tween(durationMillis = 140))
        }
    }

    Surface(
        modifier = modifier
            .then(
                if (useBento) {
                    Modifier.graphicsLayer {
                        val s = 1f - 0.04f * bentoPress
                        scaleX = s
                        scaleY = s
                    }
                } else if (onLongClick != null) {
                    Modifier.springPressBounce(pressedScale = 0.96f)
                } else {
                    Modifier
                }
            )
            .clip(cardShape)
            .onFocusChanged { isFocused = it.isFocused }
            .gamepadFocusOutline(
                shape = cardShape,
                onActivate = onClick,
                onHoldActivate = onLongClick,
                register = true,
                horizontalNav = horizontalNav
            )
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(
                        interactionSource = interactionSource,
                        indication = ripple(),
                        onClick = onClick,
                        onLongClick = onLongClick
                    )
                } else {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = ripple(),
                        onClick = onClick
                    )
                }
            ),
        color = cardBgColor,
        shape = cardShape
    ) {
        Column(
            modifier = Modifier
                .then(if (expandIconBox) Modifier.fillMaxHeight() else Modifier)
                .padding(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (expandIconBox) Modifier.weight(1f).heightIn(min = 82.dp)
                        else Modifier.height(82.dp)
                    )
                    .clip(pers.widgetCorner(18.dp, 82.dp))
                    .background(iconBoxBgColor),
                contentAlignment = Alignment.Center
            ) {
                if (useBento) {
                    val (bentoShape, bentoIcon) = when (bentoProfileValue) {
                        "1" -> BentoShapes.SoftBurst to Icons.Rounded.OfflineBolt
                        "3" -> BentoShapes.Clover4 to Icons.Rounded.EnergySavingsLeaf
                        else -> BentoShapes.Cookie9 to Icons.Rounded.Water
                    }
                    MorphBadge(
                        shape = bentoShape,
                        color = colorScheme.primary,
                        size = 44.dp,
                        pressedShape = BentoShapes.Sunny,
                        engaged = { bentoPress },
                        spin = 25f,
                        spinTrigger = isManualMode
                    ) {
                        AnimatedContent(
                            targetState = if (isLoading) null else bentoIcon,
                            transitionSpec = {
                                (fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.4f))
                                    .togetherWith(fadeOut(motion.defaultEffectsSpec()) + scaleOut(motion.defaultSpatialSpec(), targetScale = 0.4f))
                            },
                            label = "TileBentoBadgeContent"
                        ) { glyph ->
                            if (glyph == null) {
                                LoadingIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = colorScheme.onPrimary
                                )
                            } else {
                                Icon(
                                    imageVector = glyph,
                                    contentDescription = null,
                                    tint = colorScheme.onPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                } else {
                    AnimatedContent(
                        targetState = isLoading,
                        transitionSpec = {
                            fadeIn(animationSpec = tween(160)) togetherWith fadeOut(animationSpec = tween(120))
                        },
                        label = "TileIconLoadingAnim"
                    ) { loading ->
                        if (loading) {
                            ContainedLoadingIndicator(modifier = Modifier.size(28.dp))
                        } else {
                            AnimatedContent(
                                targetState = iconOverride ?: icon,
                                transitionSpec = {
                                    (fadeIn(animationSpec = tween(260)) +
                                            scaleIn(initialScale = 0.7f, animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessMedium
                                            )))
                                        .togetherWith(
                                            fadeOut(animationSpec = tween(120)) +
                                                    scaleOut(targetScale = 1.25f, animationSpec = tween(120))
                                        )
                                },
                                label = "TileIconSwap"
                            ) { targetIcon ->
                                Icon(
                                    imageVector = targetIcon,
                                    contentDescription = null,
                                    tint = iconColor,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }
                    }
                }

                if (isManualMode != null) {
                    HomeModeTag(
                        isManualMode = isManualMode,
                        tint = iconColor.copy(alpha = 0.78f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                    )
                }

                // Strip-3 indicator at bottom-end when Manual mode can open the profile dialog.
                androidx.compose.animation.AnimatedVisibility(
                    visible = isManualMode == true,
                    enter = fadeIn(motion.defaultEffectsSpec()),
                    exit = fadeOut(motion.defaultEffectsSpec()),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = iconColor.copy(alpha = 0.6f)
                    )
                }

                // Thin progress strip along the bottom edge while holding.
                if (onLongClick != null && holdProgress.value > 0.01f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(holdProgress.value.coerceIn(0f, 1f))
                            .height(2.5.dp)
                            .background(colorScheme.primary.copy(alpha = 0.75f))
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            
            Column(
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                Text(
                    text = label, 
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                
                BlurCrossfadeText(
                    text = value,
                    style = MaterialTheme.typography.bodySmall,
                    color = valueColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun HomeModeTag(
    isManualMode: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val motion = MaterialTheme.motionScheme
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = if (isManualMode) Icons.Rounded.Tune else Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(12.dp)
        )
        AnimatedContent(
            targetState = if (isManualMode) "M" else "A",
            transitionSpec = {
                (slideInVertically(motion.defaultSpatialSpec()) { it / 2 } + fadeIn(motion.defaultEffectsSpec()))
                    .togetherWith(slideOutVertically(motion.defaultSpatialSpec()) { -it / 2 } + fadeOut(motion.defaultEffectsSpec()))
            },
            label = "HomeModeTagLabel"
        ) { text ->
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = tint,
                maxLines = 1
            )
        }
    }
}

@Composable
fun DeviceInfoCard() {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    var isExpanded by remember { mutableStateOf(false) }
    
    val uname = remember { Os.uname() }
    val kernelVer = remember { uname.release }
    var selinux by remember { mutableStateOf("") }
    val appVer = remember { getAppVersion(context) }
    var chipsetName by remember { mutableStateOf(getCachedChipsetName().orEmpty()) }

    var realDeviceName by remember { mutableStateOf(getCachedDeviceName() ?: "${Build.MANUFACTURER} ${Build.MODEL}") }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            selinux = getSELinuxStatus(context)
            chipsetName = getChipsetName(context)
            realDeviceName = getRealDeviceName(context)
        }
    }

    val rotationAngle by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "expandArrowRotation"
    )

    val shape = currentPersonalization().widgetCorner(26.dp)
    Surface(
        shape = shape,
        color = colorScheme.surfaceContainerLow,
        modifier = Modifier.gamepadFocusOutline(shape = shape, onActivate = { isExpanded = !isExpanded }, register = true),
        onClick = { isExpanded = !isExpanded }
    ) {
        Column(
            modifier = Modifier
                .padding(vertical = 16.dp)
                .animateContentSize(animationSpec = spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow))
        ) {

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp), 
                verticalAlignment = Alignment.CenterVertically
            ) {
                SmallLeadingIcon(Icons.Outlined.Info)
                Spacer(Modifier.width(16.dp))
                Text(
                    text = stringResource(R.string.device_info), 
                    modifier = Modifier.weight(1f), 
                    style = MaterialTheme.typography.titleMedium, 
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    imageVector = Icons.Rounded.ExpandMore, 
                    contentDescription = null,
                    modifier = Modifier.graphicsLayer { 
                        rotationZ = rotationAngle
                    }
                )
            }

            Spacer(Modifier.height(12.dp))


            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp) 
            ) {

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp) 
                ) {
                    DeviceInfoGridItem(
                        modifier = Modifier.weight(1f),
                        title = stringResource(R.string.kernel_version), 
                        value = kernelVer
                    )
                    DeviceInfoGridItem(
                        modifier = Modifier.weight(1f),
                        title = stringResource(R.string.device_name), 
                        value = realDeviceName
                    )
                }


                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DeviceInfoGridItem(
                        modifier = Modifier.weight(1f),
                        title = stringResource(R.string.str_chipset), 
                        value = chipsetName
                    )
                    DeviceInfoGridItem(
                        modifier = Modifier.weight(1f),
                        title = stringResource(R.string.azenith_version), 
                        value = appVer
                    )
                }

                if (isExpanded) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {

                        

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DeviceInfoGridItem(
                                modifier = Modifier.weight(1f),
                                title = stringResource(R.string.fingerprint), 
                                value = Build.FINGERPRINT
                            )
                            DeviceInfoGridItem(
                                modifier = Modifier.weight(1f),
                                title = stringResource(R.string.selinux_status), 
                                value = selinux
                            )
                        }


                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DeviceInfoGridItem(
                                modifier = Modifier.weight(1f),
                                title = stringResource(R.string.instruction_sets), 
                                value = Build.SUPPORTED_ABIS.joinToString(", ")
                            )
                            DeviceInfoGridItem(
                                modifier = Modifier.weight(1f),
                                title = stringResource(R.string.android_version), 
                                value = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
                            )
                        }
                    }
                }
            }
        }
    }
}


@Composable
fun DeviceInfoGridItem(modifier: Modifier = Modifier, title: String, value: String) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(


        modifier = modifier.height(86.dp),
        color = colorScheme.surfaceVariant.copy(alpha = 0.5f), 
        shape = currentPersonalization().widgetCorner(18.dp, 86.dp)
    ) {
        Column(
            modifier = Modifier
                .padding(12.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.Top,
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = title, 
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            
            Spacer(modifier = Modifier.height(4.dp))
            

            Box(
                modifier = Modifier.weight(1f), 
                contentAlignment = Alignment.TopStart
            ) {
                Text(
                    text = value, 
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold, 
                    color = colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified

                )
            }
        }
    }
}



@Composable
fun LinkCard(icon: ImageVector, titleRes: Int, descRes: Int, onClick: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    val shape = currentPersonalization().widgetCorner(26.dp)
    
    Surface(
        shape = shape, 
        color = colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .gamepadFocusOutline(shape = shape, onActivate = onClick, register = true)
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {

            SmallLeadingIcon(icon)
            
            Spacer(modifier = Modifier.width(16.dp))
            

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = stringResource(titleRes), 
                    style = MaterialTheme.typography.titleMedium, 
                    fontWeight = FontWeight.SemiBold, 
                    color = colorScheme.onSurface
                )
                
                Spacer(modifier = Modifier.height(4.dp))
                
                Text(
                    text = stringResource(descRes), 
                    style = MaterialTheme.typography.bodyMedium, 
                    color = colorScheme.onSurfaceVariant
                )
            }
            
            Spacer(modifier = Modifier.width(12.dp))
            

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = stringResource(R.string.cd_open_link),
                modifier = Modifier.size(22.dp),
                tint = colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun RebootBottomSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    onReboot: (String) -> Unit,
    externalHideRequest: Boolean = false,
    onExternalHideConsumed: () -> Unit = {},
) {

    val context = LocalContext.current
    val pm = context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager?
    
    @Suppress("DEPRECATION")
    val isUserspaceSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && pm?.isRebootingUserspaceSupported == true

    val options = buildList<Triple<String, String, ImageVector>> {
        add(Triple(stringResource(R.string.reboot), "", Icons.Outlined.Refresh))
        if (isUserspaceSupported) add(Triple(stringResource(R.string.reboot_userspace), "userspace", Icons.Outlined.RestartAlt))
        // add(Triple(stringResource(R.string.reboot_soft), "soft_reboot", Icons.Outlined.Refresh))
        add(Triple(stringResource(R.string.reboot_recovery), "recovery", Icons.Outlined.SystemUpdate))
        add(Triple(stringResource(R.string.reboot_bootloader), "bootloader", Icons.Outlined.Memory))
        add(Triple(stringResource(R.string.reboot_download), "download", Icons.Outlined.Download))
        add(Triple(stringResource(R.string.reboot_edl), "edl", Icons.Outlined.DeveloperMode))
    }

    AZenithSheet(
        show = show,
        onDismiss = onDismiss,
        title = stringResource(R.string.reboot),
        style = SheetRowStyle.Action,
        items = options.map { (label, _, icon) ->
            SheetItem(label = label, icon = icon)
        },
        onItemClick = { index ->
            val reason = options.getOrNull(index)?.second ?: return@AZenithSheet
            onReboot(reason)
        },
        externalHideRequest = externalHideRequest,
        onExternalHideConsumed = onExternalHideConsumed,
    )
}

@Composable
fun RunningGameCard(
    pkgName: String,
    startTimeStr: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val pm = context.packageManager
    val density = LocalDensity.current
    

    val isNoApp = pkgName == "(null)" || pkgName.equals("null", ignoreCase = true) || pkgName.isEmpty()
    

    val appInfo = remember(pkgName, isNoApp) {
        if (isNoApp) null else try { pm.getApplicationInfo(pkgName, 0) } catch (e: Exception) { null }
    }
    val appName = remember(appInfo, isNoApp) {
        if (isNoApp) context.getString(R.string.str_performance_profile) else appInfo?.loadLabel(pm)?.toString() ?: pkgName
    }


    var appIconBitmap by remember(pkgName) { 
        mutableStateOf(if (isNoApp) null else AppIconCache.get(pkgName)) 
    }
    
    val targetSizePx = remember(density) { 
        with(density) { 54.dp.roundToPx() } 
    }

    LaunchedEffect(pkgName, isNoApp) {
        if (!isNoApp && appIconBitmap == null && appInfo != null) {
            try {
                appIconBitmap = AppIconCache.loadIcon(pm, appInfo, targetSizePx)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }



    val cardShape = currentPersonalization().widgetCorner(26.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .then(

                if (!isNoApp) {
                    Modifier.clickable {
                        val intent = pm.getLaunchIntentForPackage(pkgName)
                        if (intent != null) {
                            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        }
                    }
                } else Modifier
            ),
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = cardShape
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            
            Box(
                modifier = Modifier.size(64.dp),
                contentAlignment = Alignment.Center
            ) {
                if (!isNoApp) {

                    CircularWavyProgressIndicator(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    

                    Crossfade(
                        targetState = appIconBitmap,
                        animationSpec = tween(durationMillis = 200),
                        label = "GameIconFade"
                    ) { icon ->
                        if (icon == null) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.1f))
                            )
                        } else {
                            Image(
                                bitmap = icon,
                                contentDescription = appName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                            )
                        }
                    }
                } else {
                    ContainedLoadingIndicator()
                    
                }
            }
            
            Spacer(Modifier.width(12.dp))
            

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = appName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Timer,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                    Spacer(Modifier.width(6.dp))
                    ElapsedTimeText(startTimeStr = startTimeStr)
                }
            }
            

            if (!isNoApp) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.1f),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.cd_return),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ElapsedTimeText(startTimeStr: String) {
    var elapsedTime by remember { mutableStateOf("00:00:00") }
    
    LaunchedEffect(startTimeStr) {
        val sdf = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
        val startParsed = try { sdf.parse(startTimeStr) } catch(e: Exception) { null }
        
        if (startParsed != null) {
            while (isActive) {
                val now = java.util.Calendar.getInstance()
                val start = java.util.Calendar.getInstance().apply {
                    time = startParsed
                    set(java.util.Calendar.YEAR, now.get(java.util.Calendar.YEAR))
                    set(java.util.Calendar.MONTH, now.get(java.util.Calendar.MONTH))
                    set(java.util.Calendar.DAY_OF_MONTH, now.get(java.util.Calendar.DAY_OF_MONTH))
                }
                
                var diff = now.timeInMillis - start.timeInMillis
                if (diff < 0) diff += 24 * 60 * 60 * 1000
                
                val h = diff / 3600000
                val m = (diff / 60000) % 60
                val s = (diff / 1000) % 60
                
                val next = String.format("%02d:%02d:%02d", h, m, s)
                if (next != elapsedTime) elapsedTime = next
                kotlinx.coroutines.delay(1000)
            }
        } else {
            elapsedTime = "--:--:--"
        }
    }

    Text(
        text = stringResource(R.string.str_elapsed_time_elapsedtime, elapsedTime),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
    )
}
