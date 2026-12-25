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
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import java.io.FileOutputStream
import java.util.zip.GZIPInputStream

private val OEM_MARKET_NAME_PROPS = listOf(
    "ro.product.marketname",
    "ro.product.odm.marketname",
    "ro.product.vendor.marketname",
    "ro.product.system.marketname",
    "ro.vendor.oplus.market.name",
    "ro.oppo.market.name",
    "ro.vivo.market.name",
    "ro.config.marketing_name",
    "ro.product.vendor.tran.device.name.default",
    "ro.product.odm.tran.device.name.default"
)

private val DEVICE_MULTI_SPACE_REGEX = Regex("\\s+")

@Volatile
private var cachedDeviceName: String? = null

fun getCachedDeviceName(): String? = cachedDeviceName

private fun formatManufacturer(mfg: String): String {
    val trimmed = mfg.trim()
    if (trimmed.isEmpty() || trimmed.equals(Build.UNKNOWN, ignoreCase = true)) return ""
    return if (trimmed == trimmed.lowercase()) {
        trimmed.replaceFirstChar { it.uppercase() }
    } else {
        trimmed
    }
}

private fun readOemMarketName(): String {
    for (prop in OEM_MARKET_NAME_PROPS) {
        val value = PropertyUtils.get(prop).trim()
        if (value.isNotEmpty() && !value.equals(Build.UNKNOWN, ignoreCase = true)) {
            return value
        }
    }
    return ""
}

private fun attachManufacturerIfNeeded(rawName: String, displayMfg: String, brand: String): String {
    val cleaned = rawName.replace(DEVICE_MULTI_SPACE_REGEX, " ").trim()
    if (cleaned.isEmpty()) return ""
    val hasMfg = displayMfg.isNotEmpty() && cleaned.contains(displayMfg, ignoreCase = true)
    val hasBrand = brand.isNotEmpty() &&
        !brand.equals(Build.UNKNOWN, ignoreCase = true) &&
        cleaned.contains(brand, ignoreCase = true)

    return if (hasMfg || hasBrand || displayMfg.isEmpty()) {
        cleaned
    } else {
        "$displayMfg $cleaned"
    }
}

private fun formatWithCodename(baseName: String, device: String): String {
    var cleanFinal = baseName.replace(DEVICE_MULTI_SPACE_REGEX, " ").trim()
    if (device.isEmpty() || device.equals(Build.UNKNOWN, ignoreCase = true)) {
        return cleanFinal
    }

    cleanFinal = cleanFinal.replace("($device)", "", ignoreCase = true).trim()
    cleanFinal = cleanFinal.replace("$device $device", device, ignoreCase = true).trim()
    cleanFinal = cleanFinal.replace(DEVICE_MULTI_SPACE_REGEX, " ").trim()

    return if (cleanFinal.contains(device, ignoreCase = true)) {
        cleanFinal
    } else {
        "$cleanFinal ($device)"
    }
}

fun getRealDeviceName(context: Context): String {
    cachedDeviceName?.let { return it }

    val mfg = Build.MANUFACTURER.trim()
    val brand = Build.BRAND.trim()
    val model = Build.MODEL.trim()
    val device = Build.DEVICE.trim()
    val displayMfg = formatManufacturer(mfg)

    val defaultName = attachManufacturerIfNeeded(model, displayMfg, brand).ifEmpty {
        displayMfg.ifEmpty { Build.UNKNOWN }
    }

    val cleanModel = if (mfg.isNotEmpty()) {
        model.replace(mfg, "", ignoreCase = true).trim(' ', '-', '_')
    } else {
        model
    }
    val cleanDevice = if (mfg.isNotEmpty()) {
        device.replace(mfg, "", ignoreCase = true).trim(' ', '-', '_')
    } else {
        device
    }

    val dbName = "devices.db"
    val dbFile = context.getDatabasePath(dbName)

    if (!dbFile.exists()) {
        try {
            dbFile.parentFile?.mkdirs()
            GZIPInputStream(context.assets.open("$dbName.gz")).use { input ->
                FileOutputStream(dbFile).use { output ->
                    input.copyTo(output)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    var marketingName = ""
    if (dbFile.exists()) {
        var db: SQLiteDatabase? = null
        try {
            db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)

            val query = """
                SELECT name
                FROM devices
                WHERE name IS NOT NULL AND TRIM(name) != ''
                  AND (
                    (model = ? COLLATE NOCASE AND device = ? COLLATE NOCASE)
                    OR model = ? COLLATE NOCASE
                    OR model = ? COLLATE NOCASE
                    OR device = ? COLLATE NOCASE
                    OR device = ? COLLATE NOCASE
                  )
                ORDER BY CASE
                  WHEN model = ? COLLATE NOCASE AND device = ? COLLATE NOCASE THEN 1
                  WHEN model = ? COLLATE NOCASE THEN 2
                  WHEN model = ? COLLATE NOCASE THEN 3
                  WHEN device = ? COLLATE NOCASE THEN 4
                  ELSE 5
                END
                LIMIT 1
            """.trimIndent()

            val args = arrayOf(
                model, device,
                model, cleanModel,
                device, cleanDevice,
                model, device,
                model, cleanModel,
                device
            )

            db.rawQuery(query, args).use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameFromDb = cursor.getString(0)?.trim().orEmpty()
                    if (nameFromDb.isNotEmpty()) {
                        marketingName = attachManufacturerIfNeeded(nameFromDb, displayMfg, brand)
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            db?.close()
        }
    }

    if (marketingName.isEmpty()) {
        val oemMarketName = readOemMarketName()
        if (oemMarketName.isNotEmpty()) {
            marketingName = attachManufacturerIfNeeded(oemMarketName, displayMfg, brand)
        }
    }

    val finalName = formatWithCodename(marketingName.ifEmpty { defaultName }, device)
    cachedDeviceName = finalName
    return finalName
}
