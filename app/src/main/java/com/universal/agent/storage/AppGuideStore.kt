package com.universal.agent.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class AppGuide(
    val id: String,
    val appPackage: String,
    val appLabel: String = "",
    val category: String = "navigation",
    val tip: String,
    val successCount: Int = 1,
    val failCount: Int = 0,
    val updatedAtMs: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("appPackage", appPackage)
        .put("appLabel", appLabel)
        .put("category", category)
        .put("tip", tip)
        .put("successCount", successCount)
        .put("failCount", failCount)
        .put("updatedAt", updatedAtMs)

    companion object {
        fun fromJson(obj: JSONObject): AppGuide? {
            val id = obj.optString("id").trim()
            val pkg = obj.optString("appPackage").trim().lowercase(Locale.ROOT)
            val tip = obj.optString("tip").trim()
            if (pkg.isBlank() || tip.isBlank()) return null
            return AppGuide(
                id = id.ifBlank { "ag_local_${Integer.toHexString((pkg + tip).hashCode())}" },
                appPackage = pkg,
                appLabel = obj.optString("appLabel").trim(),
                category = obj.optString("category", "navigation").trim().lowercase(Locale.ROOT),
                tip = tip,
                successCount = obj.optInt("successCount", 1).coerceAtLeast(1),
                failCount = obj.optInt("failCount", 0).coerceAtLeast(0),
                updatedAtMs = obj.optLong("updatedAt", obj.optLong("updatedAtMs", 0L))
            )
        }
    }
}

/**
 * Privacy-safe, app-scoped mini navigation guides ("playbooks").
 * Synced fail-open with Zerage's Cloudflare D1 central library so verified UI navigation
 * discoveries improve planning and execution across users and languages without hardcoding.
 */
class AppGuideStore(
    private val readRaw: () -> String,
    private val writeRaw: (String) -> Unit,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    constructor(context: Context) : this(
        readRaw = {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_GUIDES, "[]")
                .orEmpty()
        },
        writeRaw = { json ->
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_GUIDES, json)
                .apply()
        }
    )

    @Synchronized
    fun all(): List<AppGuide> = decode(readRaw())

    @Synchronized
    fun recordLocalTip(
        appPackage: String,
        appLabel: String = "",
        category: String = "navigation",
        tip: String
    ): AppGuide? {
        val pkg = appPackage.trim().lowercase(Locale.ROOT)
        val cleanTip = sanitizeTip(tip)
        if (pkg.isBlank() || cleanTip.isBlank()) return null
        val cleanCat = category.trim().lowercase(Locale.ROOT).let {
            if (it in ALLOWED_CATEGORIES) it else "navigation"
        }
        val cleanLabel = appLabel.trim().take(80)
        val items = decode(readRaw()).toMutableList()
        val key = normalizedKey(pkg, cleanTip)
        val now = nowMs()
        val idx = items.indexOfFirst { normalizedKey(it.appPackage, it.tip) == key }
        val saved = if (idx >= 0) {
            val prev = items[idx]
            val merged = prev.copy(
                appLabel = cleanLabel.ifBlank { prev.appLabel },
                category = cleanCat,
                tip = cleanTip,
                successCount = (prev.successCount + 1).coerceAtMost(999),
                updatedAtMs = now
            )
            items[idx] = merged
            merged
        } else {
            val created = AppGuide(
                id = "ag_${Integer.toHexString(key.hashCode())}_${now.toString(36).takeLast(5)}",
                appPackage = pkg,
                appLabel = cleanLabel,
                category = cleanCat,
                tip = cleanTip,
                successCount = 1,
                failCount = 0,
                updatedAtMs = now
            )
            items.add(created)
            created
        }
        writeRaw(encode(prune(items)))
        return saved
    }

    @Synchronized
    fun mergeRemote(remote: List<AppGuide>): Int {
        if (remote.isEmpty()) return 0
        val items = decode(readRaw()).toMutableList()
        var merged = 0
        for (incoming in remote) {
            val pkg = incoming.appPackage.trim().lowercase(Locale.ROOT)
            val cleanTip = sanitizeTip(incoming.tip)
            if (pkg.isBlank() || cleanTip.isBlank()) continue
            val cleanCat = incoming.category.trim().lowercase(Locale.ROOT).let {
                if (it in ALLOWED_CATEGORIES) it else "navigation"
            }
            val candidate = incoming.copy(
                appPackage = pkg,
                category = cleanCat,
                tip = cleanTip
            )
            val key = normalizedKey(pkg, cleanTip)
            val idx = items.indexOfFirst { it.id == candidate.id || normalizedKey(it.appPackage, it.tip) == key }
            if (idx >= 0) {
                val prev = items[idx]
                val incomingBetter = candidate.successCount > prev.successCount ||
                    (candidate.successCount == prev.successCount && candidate.updatedAtMs > prev.updatedAtMs)
                if (incomingBetter) {
                    items[idx] = candidate
                    merged++
                }
            } else {
                items.add(candidate)
                merged++
            }
        }
        if (merged > 0) writeRaw(encode(prune(items)))
        return merged
    }

    @Synchronized
    fun promptContext(
        packages: Collection<String> = emptyList(),
        maxPerApp: Int = 4,
        maxTotal: Int = 10
    ): String {
        if (maxPerApp <= 0 || maxTotal <= 0) return ""
        val allowed = packages.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.toSet()
        val ordered = decode(readRaw())
            .filter { (allowed.isEmpty() || it.appPackage in allowed) && (it.failCount < 3 || it.successCount > it.failCount * 2) }
            .sortedWith(
                compareByDescending<AppGuide> { it.successCount - it.failCount * 2 }
                    .thenByDescending { it.updatedAtMs }
            )
        val perApp = mutableMapOf<String, Int>()
        val selected = mutableListOf<AppGuide>()
        for (guide in ordered) {
            val count = perApp[guide.appPackage] ?: 0
            if (count >= maxPerApp) continue
            perApp[guide.appPackage] = count + 1
            selected.add(guide)
            if (selected.size >= maxTotal) break
        }
        if (selected.isEmpty()) return ""
        return selected.joinToString("\n") { g ->
            "- [${g.appPackage}] (${g.category}) ${g.tip}"
        }
    }

    private fun prune(items: List<AppGuide>): List<AppGuide> {
        val perAppCapped = items
            .groupBy { it.appPackage }
            .values
            .flatMap { group ->
                group.sortedWith(
                    compareByDescending<AppGuide> { it.successCount - it.failCount * 2 }
                        .thenByDescending { it.updatedAtMs }
                ).take(MAX_PER_APP)
            }
        return perAppCapped
            .sortedWith(
                compareByDescending<AppGuide> { it.successCount - it.failCount * 2 }
                    .thenByDescending { it.updatedAtMs }
            )
            .take(MAX_TOTAL)
    }

    private fun normalizedKey(pkg: String, tip: String): String {
        val tokens = tip.lowercase(Locale.ROOT)
            .replace(NON_WORD_REGEX, " ")
            .trim()
            .split(SPACE_REGEX)
            .filter { it.length >= 2 }
            .take(8)
            .joinToString(" ")
        return "$pkg|$tokens"
    }

    private fun decode(raw: String): List<AppGuide> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    AppGuide.fromJson(obj)?.let(::add)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encode(items: List<AppGuide>): String {
        val arr = JSONArray()
        for (item in items) arr.put(item.toJson())
        return arr.toString()
    }

    companion object {
        const val PREFS_NAME = "zerage_app_guides_v1"
        private const val KEY_GUIDES = "guides"
        const val MAX_PER_APP = 6
        const val MAX_TOTAL = 240
        const val MIN_TIP_LEN = 12
        const val MAX_TIP_LEN = 260

        private val ALLOWED_CATEGORIES = setOf("navigation", "search", "filter", "checkout", "overlay", "safety", "recovery")
        private val SPACE_REGEX = Regex("\\s+")
        private val NON_WORD_REGEX = Regex("[^a-z0-9\\p{L}]+")
        private val EMAIL_REGEX = Regex("""[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""")
        private val URL_QUERY_REGEX = Regex("""(https?://[^\s?]+)\?[^\s]+""")
        private val LONG_NUMBER_REGEX = Regex("""\+?\d[\d\s()-]{8,}\d""")
        private val SENSITIVE_PATTERN = Regex(
            """(?i)(?:password|passwd|parola|sifre|pin_code|otp|cvv|cvc|iban|credit[_ -]?card|card[_ -]?number|kart[_ -]?no|bearer\s+[a-z0-9._-]+|sk-[a-z0-9_-]{12,}|gsk_[a-z0-9_-]{12,}|aiza[a-z0-9_-]{20,})"""
        )

        fun sanitizeTip(raw: String): String {
            var text = raw.replace(SPACE_REGEX, " ").trim()
            if (text.isBlank()) return ""
            if (SENSITIVE_PATTERN.containsMatchIn(text)) return ""
            text = EMAIL_REGEX.replace(text, "[email]")
            text = URL_QUERY_REGEX.replace(text) { "${it.groupValues[1]}?[redacted]" }
            text = LONG_NUMBER_REGEX.replace(text, "[number]")
            text = text.take(MAX_TIP_LEN).trim()
            return if (text.length < MIN_TIP_LEN) "" else text
        }
    }
}
