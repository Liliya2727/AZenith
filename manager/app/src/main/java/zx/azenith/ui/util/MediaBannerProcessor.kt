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

package zx.azenith.ui.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Non-destructive transform & optional trim metadata for animated banners (GIF / Video).
 * Offsets are normalized fractions of the crop viewport width/height so framing stays
 * consistent across different container sizes and densities.
 */
data class MediaBannerTransform(
    val scale: Float = 1f,
    val offsetXNorm: Float = 0f,
    val offsetYNorm: Float = 0f,
    val rotationDeg: Int = 0,
    val flipX: Boolean = false,
    val flipY: Boolean = false,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L
) {
    val isIdentity: Boolean
        get() = scale == 1f &&
            offsetXNorm == 0f &&
            offsetYNorm == 0f &&
            rotationDeg % 360 == 0 &&
            !flipX &&
            !flipY &&
            trimStartMs <= 0L &&
            trimEndMs <= 0L

    fun serialize(): String =
        "$scale|$offsetXNorm|$offsetYNorm|$rotationDeg|${if (flipX) 1 else 0}|${if (flipY) 1 else 0}|$trimStartMs|$trimEndMs"

    companion object {
        fun deserialize(raw: String?): MediaBannerTransform? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split("|")
            if (parts.size < 6) return null
            return try {
                MediaBannerTransform(
                    scale = parts[0].toFloat().coerceIn(1f, 5f),
                    offsetXNorm = parts[1].toFloat().coerceIn(-3f, 3f),
                    offsetYNorm = parts[2].toFloat().coerceIn(-3f, 3f),
                    rotationDeg = ((parts[3].toInt() % 360) + 360) % 360,
                    flipX = parts[4] == "1",
                    flipY = parts[5] == "1",
                    trimStartMs = parts.getOrNull(6)?.toLongOrNull() ?: 0L,
                    trimEndMs = parts.getOrNull(7)?.toLongOrNull() ?: 0L
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

enum class BannerMediaKind {
    IMAGE,
    GIF,
    VIDEO
}

data class MediaProbeInfo(
    val kind: BannerMediaKind,
    val width: Int,
    val height: Int,
    val durationMs: Long
)

object MediaBannerProcessor {

    const val MAX_VIDEO_DURATION_MS: Long = 30_000L
    const val MIN_VIDEO_DURATION_MS: Long = 1_000L
    private const val MAX_OUTPUT_EDGE_PX = 1920
    private const val PALETTE_FRAME_EDGE_PX = 128

    fun paletteFrameFile(context: Context, uriString: String): File {
        val bannerDir = File(context.filesDir, "banners").apply { if (!exists()) mkdirs() }
        val safeName = Uri.parse(uriString).lastPathSegment
            ?.replace(Regex("[^A-Za-z0-9._-]"), "_")
            ?.takeIf { it.isNotBlank() }
            ?: uriString.hashCode().toUInt().toString(16)
        return File(bannerDir, "palette_$safeName.jpg")
    }

    /**
     * Extracts a downsampled 128px initial frame for [targetUriString] (frame 0 for Photo/GIF,
     * or the frame at [trimStartMs] for Video), persists it to [paletteFrameFile] so palette
     * extraction never has to re-open a video extractor, and returns the decoded [Bitmap].
     */
    fun extractAndSavePaletteFrame(
        context: Context,
        targetUriString: String,
        sourceBitmap: Bitmap? = null,
        trimStartMs: Long = 0L
    ): Bitmap? {
        val outFile = paletteFrameFile(context, targetUriString)
        return try {
            val rawFrame: Bitmap? = when {
                sourceBitmap != null && !sourceBitmap.isRecycled -> {
                    scaleDownBitmap(sourceBitmap, PALETTE_FRAME_EDGE_PX, recycleInput = false)
                }
                else -> {
                    val uri = Uri.parse(targetUriString)
                    when (detectMediaKind(context, uri)) {
                        BannerMediaKind.VIDEO -> extractVideoFrameAt(context, uri, trimStartMs)
                        BannerMediaKind.IMAGE, BannerMediaKind.GIF ->
                            decodeOrientedBitmap(context, uri, PALETTE_FRAME_EDGE_PX)
                    }
                }
            }
            if (rawFrame != null) {
                FileOutputStream(outFile).use { out ->
                    rawFrame.compress(Bitmap.CompressFormat.JPEG, 85, out)
                }
            }
            rawFrame
        } catch (_: Exception) {
            null
        }
    }

    private fun extractVideoFrameAt(context: Context, uri: Uri, timeMs: Long): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val timeUs = timeMs.coerceAtLeast(0L) * 1000L
            val scaled = try {
                retriever.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    PALETTE_FRAME_EDGE_PX,
                    PALETTE_FRAME_EDGE_PX
                )
            } catch (_: Throwable) {
                null
            }
            if (scaled != null) {
                scaled
            } else {
                val full = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L)
                full?.let { scaleDownBitmap(it, PALETTE_FRAME_EDGE_PX, recycleInput = true) }
            }
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun scaleDownBitmap(src: Bitmap, maxEdge: Int, recycleInput: Boolean): Bitmap {
        val w = src.width
        val h = src.height
        val longest = max(w, h)
        if (longest <= maxEdge || w <= 0 || h <= 0) {
            return if (recycleInput) src else src.copy(Bitmap.Config.ARGB_8888, false)
        }
        val scale = maxEdge.toFloat() / longest.toFloat()
        val dstW = (w * scale).roundToInt().coerceAtLeast(1)
        val dstH = (h * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(src, dstW, dstH, true)
        if (recycleInput && scaled !== src) {
            src.recycle()
        }
        return scaled
    }

    fun detectMediaKind(context: Context, uri: Uri): BannerMediaKind {
        val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()
        if (mime.startsWith("video/")) return BannerMediaKind.VIDEO
        if (mime == "image/gif") return BannerMediaKind.GIF
        val path = uri.toString().lowercase()
        if (path.endsWith(".mp4") || path.endsWith(".mkv") || path.endsWith(".webm") || path.endsWith(".mov")) {
            return BannerMediaKind.VIDEO
        }
        if (path.endsWith(".gif")) return BannerMediaKind.GIF
        return BannerMediaKind.IMAGE
    }

    suspend fun probeMedia(context: Context, uri: Uri): MediaProbeInfo = withContext(Dispatchers.IO) {
        val kind = detectMediaKind(context, uri)
        when (kind) {
            BannerMediaKind.VIDEO -> {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0L
                    val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                        ?.toIntOrNull() ?: 1920
                    val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                        ?.toIntOrNull() ?: 1080
                    val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                        ?.toIntOrNull() ?: 0
                    val (w, h) = if (rot % 180 != 0) rawH to rawW else rawW to rawH
                    MediaProbeInfo(kind, max(1, w), max(1, h), max(0L, duration))
                } catch (_: Exception) {
                    MediaProbeInfo(kind, 1920, 1080, 0L)
                } finally {
                    try {
                        retriever.release()
                    } catch (_: Exception) {
                    }
                }
            }
            BannerMediaKind.IMAGE, BannerMediaKind.GIF -> {
                var w = 1920
                var h = 1080
                try {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, opts)
                    }
                    if (opts.outWidth > 0 && opts.outHeight > 0) {
                        w = opts.outWidth
                        h = opts.outHeight
                    }
                    if (kind == BannerMediaKind.IMAGE) {
                        val exifRot = readExifRotation(context, uri)
                        if (exifRot % 180 != 0) {
                            val tmp = w
                            w = h
                            h = tmp
                        }
                    }
                } catch (_: Exception) {
                }
                MediaProbeInfo(kind, max(1, w), max(1, h), 0L)
            }
        }
    }

    suspend fun extractVideoThumbnails(
        context: Context,
        uri: Uri,
        durationMs: Long,
        count: Int = 6
    ): List<Bitmap> = withContext(Dispatchers.IO) {
        if (durationMs <= 0L || count <= 0) return@withContext emptyList()
        val retriever = MediaMetadataRetriever()
        val thumbs = mutableListOf<Bitmap>()
        try {
            retriever.setDataSource(context, uri)
            val stepUs = (durationMs * 1000L) / count
            for (i in 0 until count) {
                val timeUs = (i * stepUs + stepUs / 2L).coerceIn(0L, durationMs * 1000L)
                val frame = try {
                    retriever.getScaledFrameAtTime(
                        timeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        120,
                        68
                    )
                } catch (_: Throwable) {
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
                if (frame != null) {
                    thumbs.add(frame)
                }
            }
        } catch (_: Exception) {
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
        thumbs
    }

    /**
     * Computes a [Matrix] for [android.view.TextureView.setTransform] that applies base
     * ContentScale.Crop relative to [cropWidth]x[cropHeight] (defaults to the full view),
     * plus user zoom, 90-degree rotation, flip, and clamped normalized pan.
     */
    fun buildTextureViewMatrix(
        viewWidth: Float,
        viewHeight: Float,
        videoWidth: Float,
        videoHeight: Float,
        transform: MediaBannerTransform,
        cropWidth: Float = viewWidth,
        cropHeight: Float = viewHeight
    ): Matrix {
        val matrix = Matrix()
        if (viewWidth <= 0f || viewHeight <= 0f || videoWidth <= 0f || videoHeight <= 0f || cropWidth <= 0f || cropHeight <= 0f) {
            return matrix
        }
        val rot = ((transform.rotationDeg % 360) + 360) % 360
        val effW = if (rot % 180 == 0) videoWidth else videoHeight
        val effH = if (rot % 180 == 0) videoHeight else videoWidth

        val baseScale = max(cropWidth / effW, cropHeight / effH)
        val userScale = transform.scale.coerceIn(1f, 5f)
        val totalScale = baseScale * userScale

        val dispW = effW * totalScale
        val dispH = effH * totalScale
        val maxOffX = max(0f, (dispW - cropWidth) / 2f)
        val maxOffY = max(0f, (dispH - cropHeight) / 2f)
        val tx = (transform.offsetXNorm * cropWidth).coerceIn(-maxOffX, maxOffX)
        val ty = (transform.offsetYNorm * cropHeight).coerceIn(-maxOffY, maxOffY)

        val cx = viewWidth / 2f
        val cy = viewHeight / 2f

        matrix.postTranslate(-cx, -cy)
        matrix.postScale(videoWidth / viewWidth, videoHeight / viewHeight)
        matrix.postScale(
            totalScale * if (transform.flipX) -1f else 1f,
            totalScale * if (transform.flipY) -1f else 1f
        )
        if (rot != 0) {
            matrix.postRotate(rot.toFloat())
        }
        matrix.postTranslate(cx + tx, cy + ty)
        return matrix
    }

    /**
     * Exports a static image with crop aspect ratio, zoom, pan, rotation, and flip baked
     * into a JPEG file inside `files/banners/`.
     */
    suspend fun exportCroppedImage(
        context: Context,
        sourceUri: Uri,
        cropAspectRatio: Float,
        transform: MediaBannerTransform
    ): String? = withContext(Dispatchers.IO) {
        var sourceBitmap: Bitmap? = null
        var outputBitmap: Bitmap? = null
        try {
            sourceBitmap = decodeOrientedBitmap(context, sourceUri, MAX_OUTPUT_EDGE_PX * 2)
                ?: return@withContext null

            val safeAspect = cropAspectRatio.coerceIn(0.4f, 4f)
            val outW: Int
            val outH: Int
            if (safeAspect >= 1f) {
                outW = MAX_OUTPUT_EDGE_PX
                outH = (MAX_OUTPUT_EDGE_PX / safeAspect).roundToInt().coerceAtLeast(1)
            } else {
                outH = MAX_OUTPUT_EDGE_PX
                outW = (MAX_OUTPUT_EDGE_PX * safeAspect).roundToInt().coerceAtLeast(1)
            }

            outputBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(outputBitmap)

            val bmpW = sourceBitmap.width.toFloat()
            val bmpH = sourceBitmap.height.toFloat()
            val rot = ((transform.rotationDeg % 360) + 360) % 360
            val effW = if (rot % 180 == 0) bmpW else bmpH
            val effH = if (rot % 180 == 0) bmpH else bmpW

            val baseScale = max(outW.toFloat() / effW, outH.toFloat() / effH)
            val totalScale = baseScale * transform.scale.coerceIn(1f, 5f)
            val dispW = effW * totalScale
            val dispH = effH * totalScale
            val maxOffX = max(0f, (dispW - outW) / 2f)
            val maxOffY = max(0f, (dispH - outH) / 2f)
            val tx = (transform.offsetXNorm * outW).coerceIn(-maxOffX, maxOffX)
            val ty = (transform.offsetYNorm * outH).coerceIn(-maxOffY, maxOffY)

            val matrix = Matrix().apply {
                postTranslate(-bmpW / 2f, -bmpH / 2f)
                postScale(
                    totalScale * if (transform.flipX) -1f else 1f,
                    totalScale * if (transform.flipY) -1f else 1f
                )
                if (rot != 0) postRotate(rot.toFloat())
                postTranslate(outW / 2f + tx, outH / 2f + ty)
            }

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(sourceBitmap, matrix, paint)

            val bannerDir = File(context.filesDir, "banners").apply { if (!exists()) mkdirs() }
            val destFile = File(bannerDir, "banner_${System.currentTimeMillis()}.jpg")
            FileOutputStream(destFile).use { out ->
                outputBitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            val savedUri = Uri.fromFile(destFile).toString()
            extractAndSavePaletteFrame(context, savedUri, sourceBitmap = outputBitmap)?.recycle()
            savedUri
        } catch (e: Exception) {
            e.printStackTrace()
            null
        } finally {
            outputBitmap?.recycle()
            sourceBitmap?.recycle()
        }
    }

    /**
     * Exports a GIF by copying the original file and saving non-destructive framing metadata.
     */
    suspend fun exportGif(
        context: Context,
        sourceUri: Uri,
        transform: MediaBannerTransform
    ): String? = withContext(Dispatchers.IO) {
        val savedUri = context.saveMediaDirectly(sourceUri, "gif") ?: return@withContext null
        val cleanTransform = transform.copy(trimStartMs = 0L, trimEndMs = 0L)
        if (!cleanTransform.isIdentity) {
            context.saveMediaTransform(savedUri, cleanTransform)
        }
        extractAndSavePaletteFrame(context, savedUri)?.recycle()
        savedUri
    }

    /**
     * Exports a video banner:
     * - If trimmed (subset of duration), attempts fast lossless keyframe trim via [MediaExtractor] + [MediaMuxer].
     * - If muxer fails on an unusual codec/container, falls back to copying the file and storing
     *   `trimStartMs`/`trimEndMs` in [MediaBannerTransform] so playback still loops the chosen segment.
     * - Always saves non-destructive framing transform (zoom/pan/rotate/flip) for the output URI.
     */
    suspend fun exportVideo(
        context: Context,
        sourceUri: Uri,
        totalDurationMs: Long,
        trimStartMs: Long,
        trimEndMs: Long,
        transform: MediaBannerTransform
    ): String? = withContext(Dispatchers.IO) {
        val clampedStart = trimStartMs.coerceAtLeast(0L)
        val clampedEnd = if (trimEndMs > clampedStart) {
            min(trimEndMs, clampedStart + MAX_VIDEO_DURATION_MS)
        } else {
            min(totalDurationMs, clampedStart + MAX_VIDEO_DURATION_MS)
        }
        val needsTrim = totalDurationMs > 0L && (clampedStart > 250L || (totalDurationMs - clampedEnd) > 250L)

        val bannerDir = File(context.filesDir, "banners").apply { if (!exists()) mkdirs() }
        val destFile = File(bannerDir, "banner_${System.currentTimeMillis()}.mp4")

        var trimmedOnDisk = false
        if (needsTrim) {
            trimmedOnDisk = trimVideoWithMuxer(context, sourceUri, destFile, clampedStart, clampedEnd)
            if (!trimmedOnDisk && destFile.exists()) {
                destFile.delete()
            }
        }

        val savedUriString = if (trimmedOnDisk && destFile.exists() && destFile.length() > 0L) {
            Uri.fromFile(destFile).toString()
        } else {
            context.saveMediaDirectly(sourceUri, "mp4") ?: return@withContext null
        }

        val finalTransform = transform.copy(
            trimStartMs = if (trimmedOnDisk) 0L else clampedStart,
            trimEndMs = if (trimmedOnDisk) 0L else clampedEnd
        )
        if (!finalTransform.isIdentity) {
            context.saveMediaTransform(savedUriString, finalTransform)
        }
        extractAndSavePaletteFrame(
            context = context,
            targetUriString = savedUriString,
            trimStartMs = finalTransform.trimStartMs
        )?.recycle()
        savedUriString
    }

    private fun trimVideoWithMuxer(
        context: Context,
        sourceUri: Uri,
        destFile: File,
        startMs: Long,
        endMs: Long
    ): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        return try {
            extractor.setDataSource(context, sourceUri, null)
            val trackCount = extractor.trackCount
            var videoTrackIndex = -1
            for (i in 0 until trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    videoTrackIndex = i
                    break
                }
            }
            if (videoTrackIndex < 0) return false

            val videoFormat = extractor.getTrackFormat(videoTrackIndex)
            muxer = MediaMuxer(destFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, sourceUri)
                val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull()
                if (rot != null && rot % 90 == 0) {
                    muxer.setOrientationHint(((rot % 360) + 360) % 360)
                }
            } catch (_: Exception) {
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }

            // Banners play muted, so muxing only the video track keeps output smaller and avoids
            // audio codec incompatibilities in MP4 muxing.
            extractor.selectTrack(videoTrackIndex)
            val dstTrack = muxer.addTrack(videoFormat)
            val maxBufSize = if (videoFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                videoFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(256 * 1024)
            } else {
                1024 * 1024
            }
            val buffer = ByteBuffer.allocate(maxBufSize)
            val bufferInfo = MediaCodec.BufferInfo()

            val startUs = startMs * 1000L
            val endUs = endMs * 1000L

            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            muxer.start()
            muxerStarted = true

            var firstSampleTimeUs = -1L
            var samplesWritten = 0
            while (true) {
                bufferInfo.offset = 0
                bufferInfo.size = extractor.readSampleData(buffer, 0)
                if (bufferInfo.size < 0) break

                val sampleTimeUs = extractor.sampleTime
                if (sampleTimeUs < 0L) break
                if (endUs > 0L && sampleTimeUs > endUs) break

                if (firstSampleTimeUs < 0L) {
                    firstSampleTimeUs = sampleTimeUs
                }
                bufferInfo.presentationTimeUs = (sampleTimeUs - firstSampleTimeUs).coerceAtLeast(0L)
                bufferInfo.flags = extractor.sampleFlags
                muxer.writeSampleData(dstTrack, buffer, bufferInfo)
                samplesWritten++
                extractor.advance()
            }
            samplesWritten > 0
        } catch (e: Exception) {
            e.printStackTrace()
            false
        } finally {
            try {
                if (muxerStarted) muxer?.stop()
            } catch (_: Exception) {
            }
            try {
                muxer?.release()
            } catch (_: Exception) {
            }
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun readExifRotation(context: Context, uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        } catch (_: Exception) {
            0
        }
    }

    private fun decodeOrientedBitmap(context: Context, uri: Uri, maxEdge: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var sampleSize = 1
        while (max(rawW / sampleSize, rawH / sampleSize) > maxEdge) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val exifRot = readExifRotation(context, uri)
        if (exifRot == 0) return decoded

        val rotMatrix = Matrix().apply { postRotate(exifRot.toFloat()) }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, rotMatrix, true)
        if (rotated !== decoded) {
            decoded.recycle()
        }
        return rotated
    }
}
