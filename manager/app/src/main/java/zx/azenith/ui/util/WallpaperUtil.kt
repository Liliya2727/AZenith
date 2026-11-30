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
import android.os.Process
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.topjohnwu.superuser.io.SuFile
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
    private var lastRootSignature: String? = null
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
                lastWallpaperId = readSystemWallpaperId(appContext)
                lastRootSignature = readRootWallpaperSignature()
                lastLiveComponent = readLiveWallpaperComponent(appContext)
            }
        }
        inFlight = null
    }

    /**
     * Reloads the cached wallpaper if the system wallpaper ID, active live wallpaper
     * component, or underlying root wallpaper file changed since the last decode.
     */
    suspend fun refreshIfChanged(context: Context) {
        if (!isLoaded) {
            init(context)
            return
        }
        val appContext = context.applicationContext
        val changed = withContext(Dispatchers.IO) {
            val curId = readSystemWallpaperId(appContext)
            val idChanged = curId != Int.MIN_VALUE && curId != lastWallpaperId
            val curSig = readRootWallpaperSignature()
            val sigChanged = curSig != null && curSig != lastRootSignature
            val curLive = readLiveWallpaperComponent(appContext)
            val liveChanged = curLive != lastLiveComponent
            idChanged || sigChanged || liveChanged
        }
        if (changed) {
            init(appContext, forceRefresh = true)
        }
    }

    private fun currentUserId(): Int = Process.myUid() / 100_000

    private fun readSystemWallpaperId(context: Context): Int = runCatching {
        WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_SYSTEM)
    }.getOrDefault(Int.MIN_VALUE)

    private fun readLiveWallpaperComponent(context: Context): String? = runCatching {
        WallpaperManager.getInstance(context).wallpaperInfo?.component?.flattenToShortString()
    }.getOrNull()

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

    private fun readRootWallpaperSignature(): String? = runCatching {
        for (path in rootWallpaperPaths()) {
            val file = SuFile(path)
            if (file.exists()) {
                return@runCatching "$path:${file.length()}:${file.lastModified()}"
            }
        }
        null
    }.getOrNull()

    private fun decodeDrawableToTarget(drawable: android.graphics.drawable.Drawable?): ImageBitmap? {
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
            // the live engine's current bitmap or its own thumbnail first.
            readProviderFiles()?.let { return it }
            val liveThumb = runCatching {
                decodeDrawableToTarget(liveInfo.loadThumbnail(context.packageManager))
            }.getOrNull()
            if (liveThumb != null) return liveThumb
            return decodeRootWallpaper()
        }

        // Static wallpaper: Android 13+ throws SecurityException from WallpaperManager.drawable
        // when storage permission is unavailable, and some OEMs return invalid intrinsic bounds.
        // Catch all errors here so we always fall through cleanly to the root fallback.
        val platformBitmap = runCatching {
            decodeDrawableToTarget(wallpaperManager.drawable)
        }.getOrNull()
        if (platformBitmap != null) return platformBitmap

        return decodeRootWallpaper() ?: readProviderFiles()
    }

    private fun decodeRootWallpaper(): ImageBitmap? {
        for (path in rootWallpaperPaths()) {
            val rootBitmap = readRootBitmap(path) ?: continue
            val decoded = decodeToTarget(rootBitmap) ?: continue
            return decoded
        }
        return null
    }

    private fun readProviderFiles(): ImageBitmap? {
        val uid = currentUserId()
        val dir = "/data/user_de/$uid/com.transsion.livewallpaper.custompictorial/files"
        val providerFiles = listOf(
            "$dir/wallpaper_launcher.jpg",
            "$dir/wallpaper_keyguard.jpg",
        )
        for (path in providerFiles) {
            val rootBitmap = readRootBitmap(path) ?: continue
            val decoded = decodeToTarget(rootBitmap) ?: continue
            return decoded
        }
        return null
    }

    /** Reads one file through the root shell and decodes it, bounded in size. */
    private fun readRootBitmap(path: String): Bitmap? {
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
