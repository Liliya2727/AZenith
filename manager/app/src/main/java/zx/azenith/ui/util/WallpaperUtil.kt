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

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Process
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.topjohnwu.superuser.io.SuFile
import java.io.File
import zx.azenith.ipc.AZenithIpcClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

object WallpaperCache {
    val bitmapState: MutableState<ImageBitmap?> = mutableStateOf(null)

    /**
     * Guards the expensive decode, and is only set on success. A failed decode
     * must not be cached, or the missing value sticks for the life of the process.
     */
    private var isLoaded = false

    /** Set while a load is in flight so concurrent callers await the same one. */
    private var inFlight: Deferred<ImageBitmap?>? = null

    /** Tracks the last loaded system wallpaper so changes trigger a reload on resume. */
    private var lastWallpaperId: Int = Int.MIN_VALUE
    private var lastFileSignature: String? = null
    private var lastLiveComponent: String? = null

    suspend fun init(context: Context, forceRefresh: Boolean = false) {
        if (!forceRefresh && isLoaded) return
        inFlight?.let {
            runCatching { it.await() }
            if (!forceRefresh && isLoaded) return
        }

        val appContext = context.applicationContext
        val job = scope.async {
            withContext(Dispatchers.IO) {
                decodeWallpaper(appContext)
            }
        }
        inFlight = job

        val decoded = runCatching { job.await() }.getOrNull()
        if (decoded != null) {
            bitmapState.value = decoded
            isLoaded = true
            withContext(Dispatchers.IO) {
                val liveInfo = readLiveWallpaperInfo(appContext)
                lastWallpaperId = readSystemWallpaperId(appContext)
                lastLiveComponent = liveInfo?.component?.flattenToShortString()
                lastFileSignature = readActiveFileSignature(liveInfo?.packageName)
            }
        }
        inFlight = null
    }

    /**
     * Reloads the cached wallpaper if the system wallpaper ID, active live wallpaper
     * component, or underlying wallpaper file (root or live provider) changed.
     */
    suspend fun refreshIfChanged(context: Context) {
        if (!isLoaded) {
            init(context)
            return
        }
        val appContext = context.applicationContext
        val changed = withContext(Dispatchers.IO) {
            val liveInfo = readLiveWallpaperInfo(appContext)
            val curId = readSystemWallpaperId(appContext)
            val idChanged = curId != Int.MIN_VALUE && curId != lastWallpaperId
            val curLive = liveInfo?.component?.flattenToShortString()
            val liveChanged = curLive != lastLiveComponent
            val curSig = readActiveFileSignature(liveInfo?.packageName)
            val sigChanged = curSig != null && curSig != lastFileSignature
            idChanged || liveChanged || sigChanged
        }
        if (changed) {
            init(appContext, forceRefresh = true)
        }
    }

    private fun currentUserId(): Int = Process.myUid() / 100_000

    private fun readLiveWallpaperInfo(context: Context) = runCatching {
        WallpaperManager.getInstance(context).wallpaperInfo
    }.getOrNull()

    private fun readSystemWallpaperId(context: Context): Int = runCatching {
        WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_SYSTEM)
    }.getOrDefault(Int.MIN_VALUE)

    private fun rootWallpaperPaths(): List<String> {
        val uid = currentUserId()
        val base = "/data/system/users/$uid"
        return listOf(
            "$base/wallpaper",
            "$base/wallpaper_orig",
            "$base/wallpaper_lock",
            "$base/wallpaper_lock_orig",
        )
    }

    /**
     * Candidate image paths inside the active live wallpaper engine's data directory
     * (e.g. AxionOS MagicPortrait, Pixel effects, Transsion custompictorial, etc.).
     */
    private fun providerCandidatePaths(livePkg: String?): List<String> {
        val uid = currentUserId()
        val pkgs = buildList {
            if (!livePkg.isNullOrBlank()) add(livePkg)
            if (livePkg != "com.transsion.livewallpaper.custompictorial") {
                add("com.transsion.livewallpaper.custompictorial")
            }
        }
        val names = listOf(
            "wallpaper.jpg",
            "wallpaper.png",
            "wallpaper.webp",
            "original_wallpaper.jpg",
            "original_wallpaper.png",
            "wallpaper_launcher.jpg",
            "wallpaper_keyguard.jpg",
        )
        return buildList {
            for (pkg in pkgs) {
                for (root in listOf("/data/user_de/$uid/$pkg/files", "/data/user/$uid/$pkg/files")) {
                    for (name in names) {
                        add("$root/$name")
                    }
                }
            }
        }
    }

    private fun readActiveFileSignature(livePkg: String?): String? = runCatching {
        val candidates = if (livePkg != null) {
            providerCandidatePaths(livePkg) + rootWallpaperPaths()
        } else {
            rootWallpaperPaths()
        }
        AZenithIpcClient.getWallpaperSignature(candidates.joinToString("\n"))?.let { return@runCatching it }
        for (path in candidates) {
            val file = SuFile(path)
            if (file.exists()) {
                return@runCatching "$path:${file.length()}:${file.lastModified()}"
            }
        }
        null
    }.getOrNull()

    private fun decodeDrawableToTarget(drawable: Drawable?): ImageBitmap? {
        if (drawable == null) return null
        val w = drawable.intrinsicWidth
        val h = drawable.intrinsicHeight
        if (w <= 0 || h <= 0) return null
        val ratio = w.toFloat() / h.toFloat()
        val targetHeight = 800
        val targetWidth = (targetHeight * ratio).toInt().coerceAtLeast(1)
        return drawable.toBitmap(width = targetWidth, height = targetHeight).asImageBitmap()
    }

    private fun decodeWallpaper(context: Context): ImageBitmap? {
        val wallpaperManager = WallpaperManager.getInstance(context)
        val liveInfo = runCatching { wallpaperManager.wallpaperInfo }.getOrNull()

        if (liveInfo != null) {
            // When a live wallpaper is active, WallpaperManager.drawable returns the stale
            // static wallpaper left over from before switching (or the ROM default). Prefer
            // the active live engine's stored image or its own thumbnail first.
            readProviderFiles(liveInfo.packageName)?.let { return it }
            val liveThumb = runCatching {
                decodeDrawableToTarget(liveInfo.loadThumbnail(context.packageManager))
            }.getOrNull()
            if (liveThumb != null) return liveThumb
            return decodeRootWallpaper() ?: renderWallpaperColorsFallback(wallpaperManager)
        }

        // Static wallpaper: Android 13+ throws SecurityException from WallpaperManager.drawable
        // when storage permission is unavailable, and some OEMs return invalid intrinsic bounds.
        // Catch all errors here so we always fall through cleanly to the root fallback.
        val platformBitmap = runCatching {
            decodeDrawableToTarget(wallpaperManager.drawable)
        }.getOrNull()
        if (platformBitmap != null) return platformBitmap

        return decodeRootWallpaper()
            ?: readProviderFiles(null)
            ?: renderWallpaperColorsFallback(wallpaperManager)
    }

    private fun decodeRootWallpaper(): ImageBitmap? {
        for (path in rootWallpaperPaths()) {
            val rootBitmap = readRootBitmap(path) ?: continue
            val decoded = decodeToTarget(rootBitmap) ?: continue
            return decoded
        }
        return null
    }

    private fun readProviderFiles(livePkg: String?): ImageBitmap? {
        for (path in providerCandidatePaths(livePkg)) {
            val rootBitmap = readRootBitmap(path) ?: continue
            val decoded = decodeToTarget(rootBitmap) ?: continue
            return decoded
        }
        return null
    }

    /**
     * Last-resort fallback for pure-shader live wallpapers that have neither a static
     * image file on disk nor a static thumbnail: render a smooth vertical gradient
     * from the system's extracted WallpaperColors so the header is never blank.
     */
    private fun renderWallpaperColorsFallback(wallpaperManager: WallpaperManager): ImageBitmap? = runCatching {
        val colors = wallpaperManager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            ?: return@runCatching null
        val c1 = colors.primaryColor.toArgb()
        val c2 = (colors.secondaryColor ?: colors.primaryColor).toArgb()
        val c3 = (colors.tertiaryColor ?: colors.secondaryColor ?: colors.primaryColor).toArgb()
        val bmp = Bitmap.createBitmap(384, 800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, 800f,
                intArrayOf(c1, c2, c3),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, 384f, 800f, paint)
        bmp.asImageBitmap()
    }.getOrNull()

    /** Reads one file via daemon cache copy (fallback root shell) and decodes it, bounded in size. */
    private fun readRootBitmap(path: String): Bitmap? {
        val tmpCache = File("/data/data/zx.azenith/cache/azenith_wallpaper_ipc.tmp")
        if (AZenithIpcClient.copyWallpaperToCache(path, tmpCache.absolutePath) && tmpCache.exists()) {
            return try {
                val options = BitmapFactory.Options()
                options.inJustDecodeBounds = true
                tmpCache.inputStream().use { BitmapFactory.decodeStream(it, null, options) }
                if (options.outWidth <= 0 || options.outHeight <= 0) return null
                var scale = 1
                while (options.outHeight / (scale * 2) >= 800) scale *= 2
                options.inSampleSize = scale
                options.inJustDecodeBounds = false
                tmpCache.inputStream().use { BitmapFactory.decodeStream(it, null, options) }
            } catch (_: Exception) {
                null
            } finally {
                runCatching { tmpCache.delete() }
            }
        }
        return try {
            val file = SuFile(path)
            if (!file.exists()) return null
            val options = BitmapFactory.Options()
            options.inJustDecodeBounds = true
            file.newInputStream().use { BitmapFactory.decodeStream(it, null, options) }
            if (options.outWidth <= 0 || options.outHeight <= 0) return null
            var scale = 1
            while (options.outHeight / (scale * 2) >= 800) scale *= 2
            options.inSampleSize = scale
            options.inJustDecodeBounds = false
            file.newInputStream().use { BitmapFactory.decodeStream(it, null, options) }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeToTarget(bitmap: Bitmap): ImageBitmap? {
        if (bitmap.width <= 0 || bitmap.height <= 0) return null
        val ratio = bitmap.width.toFloat() / bitmap.height.toFloat()
        val targetHeight = 800
        val targetWidth = (targetHeight * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
        return scaled.asImageBitmap()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}
