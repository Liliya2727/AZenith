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
import android.os.Build
import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import zx.azenith.R

private const val MIN_FUZZY_LEN = 5

private val GENERIC_SOC_TOKENS = setOf(
    "unknown", "default", "generic", "soc",
    "qcom", "qualcomm", "snapdragon",
    "mediatek", "mt", "mtk", "dimensity", "helio",
    "exynos", "samsung",
    "kirin", "hisilicon",
    "unisoc", "spreadtrum", "sprd", "sc", "ums",
    "tensor", "google",
    "rockchip", "rk3",
    "allwinner", "sun50",
    "broadcom", "bcm",
    "intel", "amd"
)

private val SOC_BOILERPLATE_PREFIX = Regex(
    "^(?:qualcomm\\s+technologies,?\\s+inc\\.?|qualcomm\\s+inc\\.?|qualcomm|mediatek|samsung|hisilicon|unisoc|google)\\s*[-:,]?\\s*",
    RegexOption.IGNORE_CASE
)

private val SOC_TOKEN_REGEX = Regex(
    "\\b(?:SM|SDM|MSM|APQ|QCM|QCS|SG|MT|S5E|EXYNOS|KIRIN|UMS|SC|RK|GS)\\d+[A-Za-z0-9/_-]*",
    RegexOption.IGNORE_CASE
)

private val BASE_ALNUM_PATTERN = Regex("^([A-Za-z]+\\d+)")
private val MULTI_SPACE_REGEX = Regex("\\s+")

private data class ChipResolution(
    val displayName: String?,
    val fallbackCode: String,
    val fromSocJson: Boolean
)

@Volatile
private var cachedChipResolution: ChipResolution? = null

private fun readSysFile(path: String): String {
    return try {
        File(path).readText().trim()
    } catch (_: Exception) {
        ""
    }
}

private fun readCpuInfoHardware(): String {
    return try {
        File("/proc/cpuinfo").useLines { lines ->
            lines.firstOrNull { line ->
                line.startsWith("Hardware", ignoreCase = true) && line.contains(':')
            }?.substringAfter(':')?.trim().orEmpty()
        }
    } catch (_: Exception) {
        ""
    }
}

private fun isUsableSocCode(code: String): Boolean {
    val trimmed = code.trim()
    if (trimmed.isEmpty() || trimmed.equals(Build.UNKNOWN, ignoreCase = true)) return false
    if (trimmed.startsWith("jep106:", ignoreCase = true)) return false
    if (trimmed.length <= 3 && trimmed.all { it.isDigit() }) return false
    if (trimmed.lowercase() in GENERIC_SOC_TOKENS) return false
    return true
}

private fun extractChipVariants(code: String): List<String> {
    val seeds = linkedSetOf<String>()
    val trimmed = code.trim()
    if (trimmed.isNotEmpty()) seeds.add(trimmed)

    val strippedPrefix = SOC_BOILERPLATE_PREFIX.replace(trimmed, "").trim()
    if (strippedPrefix.isNotEmpty() && strippedPrefix != trimmed) {
        seeds.add(strippedPrefix)
    }

    SOC_TOKEN_REGEX.findAll(trimmed).forEach { match ->
        val token = match.value.trim()
        if (token.isNotEmpty()) seeds.add(token)
    }

    val variants = linkedSetOf<String>()
    for (seed in seeds) {
        if (isUsableSocCode(seed)) variants.add(seed)

        val beforeSlash = seed.substringBefore("/").trim()
        if (beforeSlash != seed && isUsableSocCode(beforeSlash)) variants.add(beforeSlash)

        val beforeUnderscore = beforeSlash.substringBefore("_").trim()
        if (beforeUnderscore != beforeSlash && isUsableSocCode(beforeUnderscore)) variants.add(beforeUnderscore)

        val beforeDash = beforeUnderscore.substringBefore("-").trim()
        if (beforeDash != beforeUnderscore && isUsableSocCode(beforeDash)) variants.add(beforeDash)

        BASE_ALNUM_PATTERN.find(beforeDash)?.groupValues?.get(1)?.let { base ->
            if (isUsableSocCode(base)) variants.add(base)
        }
    }

    return variants.toList()
}

private fun resolveChipInfo(context: Context): ChipResolution {
    cachedChipResolution?.let { return it }

    val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Build.SOC_MODEL.trim()
    } else ""

    val rawCodes = listOf(
        socModel,
        PropertyUtils.get("ro.soc.model").trim(),
        PropertyUtils.get("ro.vendor.soc.model.external_name").trim(),
        PropertyUtils.get("ro.vendor.soc.model.part_name").trim(),
        PropertyUtils.get("ro.vendor.soc.model").trim(),
        PropertyUtils.get("ro.vendor.qti.soc_model").trim(),
        PropertyUtils.get("ro.vendor.qti.soc_name").trim(),
        PropertyUtils.get("ro.hardware.chipname").trim(),
        PropertyUtils.get("ro.chipname").trim(),
        PropertyUtils.get("ro.board.platform").trim(),
        readSysFile("/sys/devices/soc0/machine"),
        readCpuInfoHardware(),
        Build.HARDWARE.trim(),
        Build.BOARD.trim(),
        PropertyUtils.get("ro.product.board").trim(),
        PropertyUtils.get("ro.mediatek.platform").trim()
    ).filter { isUsableSocCode(it) }.distinctBy { it.lowercase() }

    if (rawCodes.isEmpty()) {
        return ChipResolution(displayName = null, fallbackCode = "SoC", fromSocJson = false)
            .also { cachedChipResolution = it }
    }

    val resolved = try {
        val jsonString = context.assets.open("socs.json").bufferedReader().use { it.readText() }
        val jsonObject = JSONObject(jsonString)

        val entries = mutableListOf<Pair<String, String>>()
        val keysIterator = jsonObject.keys()
        while (keysIterator.hasNext()) {
            val rawKey = keysIterator.next()
            val trimmedKey = rawKey.trim()
            if (trimmedKey.isNotEmpty() && extractSocName(jsonObject, rawKey) != null) {
                entries.add(trimmedKey to rawKey)
            }
        }

        fun lookup(codes: List<String>): String? {
            for (code in codes) {
                findExactMatch(entries, code)?.let { return extractSocName(jsonObject, it) }
            }
            for (code in codes) {
                findNormalizedMatch(entries, code)?.let { return extractSocName(jsonObject, it) }
            }
            for (code in codes) {
                findBestFuzzyMatch(entries, code)?.let { return extractSocName(jsonObject, it) }
            }
            return null
        }

        val rawLower = rawCodes.map { it.lowercase() }.toSet()
        val strippedCodes = rawCodes
            .flatMap { extractChipVariants(it) }
            .filter { it.lowercase() !in rawLower }
            .distinctBy { it.lowercase() }

        val matchedName = lookup(rawCodes) ?: lookup(strippedCodes)
        if (matchedName != null) {
            ChipResolution(displayName = matchedName, fallbackCode = rawCodes.first(), fromSocJson = true)
        } else {
            ChipResolution(displayName = null, fallbackCode = rawCodes.first(), fromSocJson = false)
        }
    } catch (e: Exception) {
        e.printStackTrace()
        ChipResolution(displayName = null, fallbackCode = rawCodes.first(), fromSocJson = false)
    }

    cachedChipResolution = resolved
    return resolved
}

fun getCachedChipsetName(): String? = cachedChipResolution?.displayName

fun getChipsetName(context: Context): String {
    val info = resolveChipInfo(context)
    return info.displayName ?: fallbackLabel(context, info.fallbackCode)
}

fun getChipsetVendor(context: Context): String {
    val info = resolveChipInfo(context)

    if (info.fromSocJson && info.displayName != null) {
        val name = info.displayName.lowercase()
        return when {
            "mediatek" in name -> "mediatek"
            "qualcomm" in name || "snapdragon" in name -> "qualcomm"
            else -> "unknown"
        }
    }

    val socMfg        = PropertyUtils.get("ro.soc.manufacturer").lowercase()
    val socModel      = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else PropertyUtils.get("ro.soc.model")).lowercase()
    val boardPlatform = PropertyUtils.get("ro.board.platform").lowercase()
    val chipname      = PropertyUtils.get("ro.hardware.chipname").lowercase()
    val mtPlatform    = PropertyUtils.get("ro.mediatek.platform").lowercase()
    val qtiSocName    = PropertyUtils.get("ro.vendor.qti.soc_name").lowercase()
    val socFamily     = readSysFile("/sys/devices/soc0/family").lowercase()
    val hardware      = Build.HARDWARE.lowercase()

    return when {
        "mediatek" in socMfg           ||
        socModel.startsWith("mt")      ||
        boardPlatform.startsWith("mt") ||
        chipname.startsWith("mt")      ||
        hardware.startsWith("mt")      ||
        mtPlatform.isNotEmpty()            -> "mediatek"

        "qualcomm" in socMfg           ||
        "snapdragon" in socFamily      ||
        qtiSocName.isNotEmpty()        ||
        hardware == "qcom"             ||
        socModel.startsWith("sm")      ||
        socModel.startsWith("sdm")     ||
        socModel.startsWith("msm")     ||
        socModel.startsWith("qcm")     ||
        socModel.startsWith("qcs")     ||
        boardPlatform.startsWith("sm") ||
        boardPlatform.startsWith("sdm")||
        boardPlatform.startsWith("msm")    -> "qualcomm"

        else -> "unknown"
    }
}

private fun fallbackLabel(context: Context, code: String) =
    context.getString(R.string.str_unknown_soc, code)

private fun normalize(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

private fun findExactMatch(entries: List<Pair<String, String>>, searchKey: String): String? {
    val lower = searchKey.trim().lowercase()
    return entries.firstOrNull { it.first.lowercase() == lower }?.second
}

private fun findNormalizedMatch(entries: List<Pair<String, String>>, searchKey: String): String? {
    val norm = normalize(searchKey)
    if (norm.isEmpty()) return null
    return entries.firstOrNull { normalize(it.first) == norm }?.second
}

private fun findBestFuzzyMatch(entries: List<Pair<String, String>>, searchKey: String): String? {
    val normSearch = normalize(searchKey)
    if (normSearch.length < MIN_FUZZY_LEN || normSearch in GENERIC_SOC_TOKENS) return null

    var bestRawKey: String? = null
    var bestScore = -1

    for ((trimmedKey, rawKey) in entries) {
        val normKey = normalize(trimmedKey)
        if (normKey.length < MIN_FUZZY_LEN || normKey in GENERIC_SOC_TOKENS) continue

        val isPrefixMatch = normKey.startsWith(normSearch) || normSearch.startsWith(normKey)
        if (!isPrefixMatch) continue

        val shorter = if (normKey.length <= normSearch.length) normKey else normSearch
        val longer = if (normKey.length <= normSearch.length) normSearch else normKey
        if (longer.length > shorter.length &&
            shorter.last().isDigit() &&
            longer[shorter.length].isDigit()
        ) {
            continue
        }

        val score = shorter.length - abs(normKey.length - normSearch.length)
        if (score > bestScore) {
            bestScore = score
            bestRawKey = rawKey
        }
    }

    return bestRawKey
}

private fun cleanSocText(raw: String): String =
    raw.replace("®", "")
        .replace("™", "")
        .replace(MULTI_SPACE_REGEX, " ")
        .trim()

private fun extractSocName(json: JSONObject, key: String): String? {
    val socObj = json.optJSONObject(key) ?: return null
    val rawVendor = cleanSocText(socObj.optString("VENDOR", ""))
    val vendor = if (rawVendor.equals("Mediatek", ignoreCase = true)) "MediaTek" else rawVendor
    val name = cleanSocText(socObj.optString("NAME", ""))

    if (name.isEmpty()) return null

    return when {
        vendor.isNotEmpty() && !name.contains(vendor, ignoreCase = true) -> "$vendor $name"
        else -> name
    }
}
