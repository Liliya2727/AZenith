/*
 * Copyright (C) 2026-2027 Rapli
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

package zx.azenith.ui.util


import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.ktx.themeColorOrNull
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import zx.azenith.R


private const val PREFS_NAME = "settings"
private const val KEY_HEADER_IMAGE = "header_image_uri"
const val KEY_SIDEPANEL_BANNER_IMAGE = "sidepanel_banner_image_uri"
private const val KEY_GAMESPACE_HOME_WALLPAPER = "gamespace_home_wallpaper_uri"
private const val KEY_ENABLE_BANNER = "enable_banner_image"
private const val KEY_BANNER_GRADIENT_ALPHA = "banner_gradient_alpha"
private const val KEY_MEDIA_TRANSFORM_PREFIX = "media_transform_"
private const val KEY_BANNER_SEED_PREFIX = "banner_seed_"
private const val KEY_DEFAULT_BANNER_SEED = "banner_seed_default_v1"

private fun bannerSeedKey(uriString: String?): String {
    if (uriString.isNullOrBlank()) return KEY_DEFAULT_BANNER_SEED
    val fileName = Uri.parse(uriString).lastPathSegment?.takeIf { it.isNotBlank() }
        ?: uriString.hashCode().toString()
    return KEY_BANNER_SEED_PREFIX + fileName
}

fun Context.getCachedBannerSeedColor(uriString: String?): Color? {
    val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val key = bannerSeedKey(uriString)
    return if (prefs.contains(key)) Color(prefs.getInt(key, 0)) else null
}

/**
 * Resolves the dominant Material You seed [Color] for [uriString] (or the default
 * `R.drawable.banner_bg` when null) using `material-kolor`'s [themeColorOrNull].
 *
 * For video and GIF banners, the initial frame is extracted once and saved on disk by
 * [MediaBannerProcessor.extractAndSavePaletteFrame], and the resulting seed colour is
 * cached in SharedPreferences so subsequent compositions are instant.
 */
suspend fun Context.resolveBannerSeedColor(uriString: String?): Color? = withContext(Dispatchers.IO) {
    getCachedBannerSeedColor(uriString)?.let { return@withContext it }

    val bitmap: Bitmap? = try {
        if (uriString.isNullOrBlank()) {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = 8
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeResource(resources, R.drawable.banner_bg, opts)
        } else {
            val frameFile = MediaBannerProcessor.paletteFrameFile(this@resolveBannerSeedColor, uriString)
            if (frameFile.exists() && frameFile.length() > 0L) {
                BitmapFactory.decodeFile(frameFile.absolutePath)
            } else {
                val transform = getMediaTransform(uriString)
                MediaBannerProcessor.extractAndSavePaletteFrame(
                    context = this@resolveBannerSeedColor,
                    targetUriString = uriString,
                    trimStartMs = transform.trimStartMs
                )
            }
        }
    } catch (_: Exception) {
        null
    }

    val seedColor = bitmap?.let { bmp ->
        try {
            bmp.asImageBitmap().themeColorOrNull()
        } catch (_: Exception) {
            null
        } finally {
            bmp.recycle()
        }
    }

    if (seedColor != null) {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(bannerSeedKey(uriString), seedColor.toArgb())
            .apply()
    }
    seedColor
}

private fun mediaTransformKey(uriString: String): String {
    val fileName = Uri.parse(uriString).lastPathSegment?.takeIf { it.isNotBlank() }
        ?: uriString.hashCode().toString()
    return KEY_MEDIA_TRANSFORM_PREFIX + fileName
}

fun Context.saveMediaTransform(uriString: String, transform: MediaBannerTransform) {
    val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val key = mediaTransformKey(uriString)
    if (transform.isIdentity) {
        prefs.edit().remove(key).apply()
    } else {
        prefs.edit().putString(key, transform.serialize()).apply()
    }
}

fun Context.getMediaTransform(uriString: String?): MediaBannerTransform {
    if (uriString.isNullOrBlank()) return MediaBannerTransform()
    val raw = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(mediaTransformKey(uriString), null)
    return MediaBannerTransform.deserialize(raw) ?: MediaBannerTransform()
}

fun Context.clearMediaTransform(uriString: String?) {
    if (uriString.isNullOrBlank()) return
    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .remove(mediaTransformKey(uriString))
        .apply()
}

fun Context.saveMediaDirectly(sourceUri: Uri, extension: String): String? {
    return try {
        val bannerDir = File(filesDir, "banners")
        if (!bannerDir.exists()) bannerDir.mkdirs()

        val destFile = File(bannerDir, "banner_${System.currentTimeMillis()}.$extension")
        
        contentResolver.openInputStream(sourceUri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output)
            }
        }
        Uri.fromFile(destFile).toString()
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}

private fun Context.deleteOldBannerFile(uriString: String?, excludingKey: String? = null) {
    if (uriString.isNullOrEmpty()) return
    try {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val isStillReferenced = prefs.all.entries.any { (k, v) ->
            if (excludingKey != null && k == excludingKey) false
            else v == uriString
        }
        if (isStillReferenced) return

        val uri = Uri.parse(uriString)
        val path = uri.path ?: uriString 
        val file = File(path)
        
        if (file.exists() && file.absolutePath.startsWith(filesDir.absolutePath)) {
            file.delete()
        }
        val paletteFile = MediaBannerProcessor.paletteFrameFile(this, uriString)
        if (paletteFile.exists()) {
            paletteFile.delete()
        }
        prefs.edit().remove(bannerSeedKey(uriString)).apply()
        clearMediaTransform(uriString)
    } catch (e: Exception) {
        e.printStackTrace()
    }
}


fun Context.getHeaderImage(): String? {
    return getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_HEADER_IMAGE, null)
}

fun Context.saveHeaderImage(uri: String) {
    val oldUri = getHeaderImage()
    
    if (oldUri != null && oldUri != uri) {
        deleteOldBannerFile(oldUri, excludingKey = KEY_HEADER_IMAGE)
    }

    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_HEADER_IMAGE, uri)
        .apply()
}

fun Context.clearHeaderImage() {
    val oldUri = getHeaderImage()
    
    deleteOldBannerFile(oldUri, excludingKey = KEY_HEADER_IMAGE)

    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .remove(KEY_HEADER_IMAGE)
        .apply()
}

fun Context.getSidepanelBannerImage(): String? {
    return getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_SIDEPANEL_BANNER_IMAGE, null)
}

fun Context.saveSidepanelBannerImage(uri: String) {
    val oldUri = getSidepanelBannerImage()
    if (oldUri != null && oldUri != uri) {
        deleteOldBannerFile(oldUri, excludingKey = KEY_SIDEPANEL_BANNER_IMAGE)
    }
    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_SIDEPANEL_BANNER_IMAGE, uri)
        .apply()
}

fun Context.clearSidepanelBannerImage() {
    val oldUri = getSidepanelBannerImage()
    deleteOldBannerFile(oldUri, excludingKey = KEY_SIDEPANEL_BANNER_IMAGE)
    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .remove(KEY_SIDEPANEL_BANNER_IMAGE)
        .apply()
}

fun Context.getGameSpaceHomeWallpaper(): String? {
    return getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_GAMESPACE_HOME_WALLPAPER, null)
}

fun Context.saveGameSpaceHomeWallpaper(uri: String) {
    val oldUri = getGameSpaceHomeWallpaper()
    if (oldUri != null && oldUri != uri) {
        deleteOldBannerFile(oldUri, excludingKey = KEY_GAMESPACE_HOME_WALLPAPER)
    }
    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_GAMESPACE_HOME_WALLPAPER, uri)
        .apply()
}

fun Context.clearGameSpaceHomeWallpaper() {
    val oldUri = getGameSpaceHomeWallpaper()
    deleteOldBannerFile(oldUri, excludingKey = KEY_GAMESPACE_HOME_WALLPAPER)
    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .remove(KEY_GAMESPACE_HOME_WALLPAPER)
        .apply()
}

fun Context.isBannerImageEnabled(): Boolean {
    return getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(KEY_ENABLE_BANNER, true)
}

fun Context.setBannerImageEnabled(enabled: Boolean) {
    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putBoolean(KEY_ENABLE_BANNER, enabled)
        .apply()
}

fun Context.getBannerGradientAlpha(): Float {
    return getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getFloat(KEY_BANNER_GRADIENT_ALPHA, 0.5f)
}

fun Context.setBannerGradientAlpha(alpha: Float) {
    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putFloat(KEY_BANNER_GRADIENT_ALPHA, alpha)
        .apply()
}

fun Context.getGlobalGameWallpaperMode(): String {
    return getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString("gamespace_global_game_wallpaper_mode", "custom") ?: "custom"
}

fun Context.setGlobalGameWallpaperMode(mode: String) {
    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString("gamespace_global_game_wallpaper_mode", mode)
        .apply()
}

fun Context.resolveGlobalGameWallpaperMode(packages: List<String>): String {
    val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    if (packages.isEmpty()) {
        return prefs.getString("gamespace_global_game_wallpaper_mode", "custom") ?: "custom"
    }
    val hasCustomUri = packages.any { pkg ->
        !prefs.getString("game_wallpaper_uri_$pkg", null).isNullOrEmpty()
    }
    val explicitModes = packages.mapNotNull { pkg ->
        prefs.getString("game_wallpaper_mode_$pkg", null)
    }
    if (hasCustomUri || explicitModes.any { it == "custom" }) {
        return "custom"
    }
    if (explicitModes.size == packages.size) {
        val first = explicitModes.first()
        if (explicitModes.all { it == first }) {
            return first
        }
        return "custom"
    }
    val stored = prefs.getString("gamespace_global_game_wallpaper_mode", null)
    return stored ?: "custom"
}

fun Context.getGameWallpaperMode(packageName: String): String {
    val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val explicit = prefs.getString("game_wallpaper_mode_$packageName", null)
    if (explicit != null) return explicit
    val hasUri = !prefs.getString("game_wallpaper_uri_$packageName", null).isNullOrEmpty()
    if (hasUri) return "custom"
    val globalMode = prefs.getString("gamespace_global_game_wallpaper_mode", "default") ?: "default"
    return if (globalMode == "follow_home") "follow_home" else "default"
}

fun Context.setGameWallpaperMode(packageName: String, mode: String) {
    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString("game_wallpaper_mode_$packageName", mode)
        .putString("gamespace_global_game_wallpaper_mode", "custom")
        .apply()
}

fun Context.batchSetGameWallpaperMode(packages: List<String>, mode: String) {
    val editor = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
    packages.forEach { pkg ->
        editor.putString("game_wallpaper_mode_$pkg", mode)
        if (mode == "default") {
            val oldUri = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString("game_wallpaper_uri_$pkg", null)
            editor.remove("game_wallpaper_uri_$pkg")
            if (oldUri != null) {
                deleteOldBannerFile(oldUri, excludingKey = "game_wallpaper_uri_$pkg")
            }
        }
    }
    editor.putString("gamespace_global_game_wallpaper_mode", mode)
    editor.apply()
}

fun Context.batchSetGameWallpaper(packages: List<String>, uri: String) {
    val editor = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
    packages.forEach { pkg ->
        editor.putString("game_wallpaper_mode_$pkg", "custom")
        editor.putString("game_wallpaper_uri_$pkg", uri)
        editor.putBoolean("game_wallpaper_enabled_$pkg", true)
    }
    editor.putString("gamespace_global_game_wallpaper_mode", "custom")
    editor.apply()
}

fun Context.batchResetGameWallpapers(packages: List<String>) {
    val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val editor = prefs.edit()
    packages.forEach { pkg ->
        val oldUri = prefs.getString("game_wallpaper_uri_$pkg", null)
        editor.remove("game_wallpaper_mode_$pkg")
        editor.remove("game_wallpaper_uri_$pkg")
        editor.remove("game_wallpaper_enabled_$pkg")
        editor.remove("game_wallpaper_dim_$pkg")
        editor.remove("game_wallpaper_blur_$pkg")
        if (oldUri != null) {
            deleteOldBannerFile(oldUri, excludingKey = "game_wallpaper_uri_$pkg")
        }
    }
    editor.putString("gamespace_global_game_wallpaper_mode", "default")
    editor.apply()
}

fun Context.getGameWallpaperUri(packageName: String): String? {
    return getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString("game_wallpaper_uri_$packageName", null)
}

fun Context.setGameWallpaperUri(packageName: String, uri: String?) {
    val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val oldUri = prefs.getString("game_wallpaper_uri_$packageName", null)
    if (oldUri != null && oldUri != uri) {
        deleteOldBannerFile(oldUri, excludingKey = "game_wallpaper_uri_$packageName")
    }
    val editor = prefs.edit()
    if (uri != null) {
        editor.putString("game_wallpaper_uri_$packageName", uri)
        editor.putString("game_wallpaper_mode_$packageName", "custom")
        editor.putString("gamespace_global_game_wallpaper_mode", "custom")
    } else {
        editor.remove("game_wallpaper_uri_$packageName")
    }
    editor.apply()
}

fun Context.getGameWallpaperDim(packageName: String): Int {
    return getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getInt("game_wallpaper_dim_$packageName", -1)
}

fun Context.setGameWallpaperDim(packageName: String, dim: Int) {
    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putInt("game_wallpaper_dim_$packageName", dim)
        .apply()
}

fun Context.getGameWallpaperBlur(packageName: String): Int {
    return getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getInt("game_wallpaper_blur_$packageName", 0)
}

fun Context.setGameWallpaperBlur(packageName: String, blur: Int) {
    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putInt("game_wallpaper_blur_$packageName", blur)
        .apply()
}

fun Context.isGameWallpaperEnabled(packageName: String): Boolean {
    return getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean("game_wallpaper_enabled_$packageName", true)
}

fun Context.setGameWallpaperEnabled(packageName: String, enabled: Boolean) {
    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putBoolean("game_wallpaper_enabled_$packageName", enabled)
        .apply()
}

fun Context.getHomeWallpaperBlur(): Int {
    return getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getInt("gamespace_wallpaper_blur", 0)
}

fun Context.setHomeWallpaperBlur(blur: Int) {
    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putInt("gamespace_wallpaper_blur", blur)
        .apply()
}

fun Context.isHomeWallpaperEnabled(): Boolean {
    val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getBoolean("gamespace_wallpaper_enabled", true)
}

fun Context.setHomeWallpaperEnabled(enabled: Boolean) {
    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putBoolean("gamespace_wallpaper_enabled", enabled)
        .apply()
}
