package com.universal.agent.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class MistakeLesson(
    val id: String,
    val appPackage: String,
    val obstacle: String,
    val mistake: String,
    val lesson: String,
    val hits: Int = 1,
    val verifiedFixes: Int = 0,
    val updatedAtMs: Long = 0L
)

/**
 * Privacy-safe, app-scoped mistake & learned-lesson memory.
 * Stores concise UI failure patterns and verified recovery rules so Zerage avoids
 * repeating the same mistake on future runs without hardcoding app-specific heuristics.
 */
class MistakeLessonStore(
    private val readRaw: () -> String,
    private val writeRaw: (String) -> Unit,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    constructor(context: Context) : this(
        readRaw = {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_LESSONS, "[]")
                .orEmpty()
        },
        writeRaw = { json ->
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LESSONS, json)
                .apply()
        }
    )

    @Synchronized
    fun all(): List<MistakeLesson> = decode(readRaw())

    @Synchronized
    fun recordMistake(
        appPackage: String,
        obstacle: String,
        mistake: String,
        lesson: String = ""
    ): MistakeLesson? {
        val pkg = appPackage.trim().lowercase(Locale.ROOT)
        val obs = obstacle.trim().uppercase(Locale.ROOT).ifBlank { "STRATEGY" }
        val cleanMistake = sanitize(mistake, MAX_TEXT_LEN)
        val cleanLesson = sanitize(lesson, MAX_TEXT_LEN)
        if (pkg.isBlank() || cleanMistake.isBlank()) return null

        val items = decode(readRaw()).toMutableList()
        val normKey = normalizedKey(pkg, obs, cleanMistake)
        val now = nowMs()
        val idx = items.indexOfFirst { normalizedKey(it.appPackage, it.obstacle, it.mistake) == normKey }
        val saved = if (idx >= 0) {
            val prev = items[idx]
            val merged = prev.copy(
                lesson = cleanLesson.ifBlank { prev.lesson },
                hits = (prev.hits + 1).coerceAtMost(999),
                updatedAtMs = now
            )
            items[idx] = merged
            merged
        } else {
            val created = MistakeLesson(
                id = "ml_${Integer.toHexString(normKey.hashCode())}_${now.toString(36).takeLast(5)}",
                appPackage = pkg,
                obstacle = obs,
                mistake = cleanMistake,
                lesson = cleanLesson,
                hits = 1,
                verifiedFixes = 0,
                updatedAtMs = now
            )
            items.add(created)
            created
        }

        writeRaw(encode(prune(items)))
        return saved
    }

    @Synchronized
    fun recordRecovery(
        appPackage: String,
        obstacle: String,
        recoveryLesson: String
    ): MistakeLesson? {
        val pkg = appPackage.trim().lowercase(Locale.ROOT)
        if (pkg.isBlank()) return null
        val obs = obstacle.trim().uppercase(Locale.ROOT)
        val cleanLesson = sanitize(recoveryLesson, MAX_TEXT_LEN)
        val items = decode(readRaw()).toMutableList()
        if (items.isEmpty()) return null

        val now = nowMs()
        val targetIdx = items
            .withIndex()
            .filter { it.value.appPackage == pkg && (obs.isBlank() || it.value.obstacle == obs) }
            .maxByOrNull { it.value.updatedAtMs }
            ?.index
            ?: items
                .withIndex()
                .filter { it.value.appPackage == pkg }
                .maxByOrNull { it.value.updatedAtMs }
                ?.index
            ?: return null

        val prev = items[targetIdx]
        val updated = prev.copy(
            lesson = cleanLesson.ifBlank { prev.lesson },
            verifiedFixes = (prev.verifiedFixes + 1).coerceAtMost(999),
            updatedAtMs = now
        )
        items[targetIdx] = updated
        writeRaw(encode(prune(items)))
        return updated
    }

    @Synchronized
    fun promptContext(packages: Collection<String> = emptyList(), maxEntries: Int = 6): String {
        if (maxEntries <= 0) return ""
        val allowed = packages.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.toSet()
        val selected = decode(readRaw())
            .filter { allowed.isEmpty() || it.appPackage in allowed }
            .sortedWith(
                compareByDescending<MistakeLesson> { it.verifiedFixes }
                    .thenByDescending { it.hits }
                    .thenByDescending { it.updatedAtMs }
            )
            .take(maxEntries)
        if (selected.isEmpty()) return ""
        return selected.joinToString("\n") { entry ->
            buildString {
                append("- [").append(entry.appPackage).append("] Mistake (")
                append(entry.obstacle).append("): ").append(entry.mistake)
                if (entry.lesson.isNotBlank()) {
                    append(" -> Lesson: ").append(entry.lesson)
                }
                if (entry.verifiedFixes > 0) {
                    append(" [verified fix]")
                }
            }
        }
    }

    private fun prune(items: List<MistakeLesson>): List<MistakeLesson> {
        val perAppCapped = items
            .groupBy { it.appPackage }
            .values
            .flatMap { group ->
                group.sortedWith(
                    compareByDescending<MistakeLesson> { it.verifiedFixes }
                        .thenByDescending { it.updatedAtMs }
                ).take(MAX_PER_APP)
            }
        return perAppCapped
            .sortedWith(
                compareByDescending<MistakeLesson> { it.verifiedFixes }
                    .thenByDescending { it.updatedAtMs }
            )
            .take(MAX_TOTAL)
    }

    private fun normalizedKey(pkg: String, obstacle: String, mistake: String): String {
        val tokens = mistake.lowercase(Locale.ROOT)
            .replace(NON_WORD_REGEX, " ")
            .trim()
            .split(SPACE_REGEX)
            .filter { it.isNotBlank() }
            .take(8)
            .joinToString(" ")
        return "$pkg|$obstacle|$tokens"
    }

    private fun decode(raw: String): List<MistakeLesson> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val pkg = obj.optString("appPackage").trim().lowercase(Locale.ROOT)
                    val mistake = obj.optString("mistake").trim()
                    if (pkg.isBlank() || mistake.isBlank()) continue
                    add(
                        MistakeLesson(
                            id = obj.optString("id"),
                            appPackage = pkg,
                            obstacle = obj.optString("obstacle", "STRATEGY").trim().uppercase(Locale.ROOT),
                            mistake = mistake,
                            lesson = obj.optString("lesson").trim(),
                            hits = obj.optInt("hits", 1).coerceAtLeast(1),
                            verifiedFixes = obj.optInt("verifiedFixes", 0).coerceAtLeast(0),
                            updatedAtMs = obj.optLong("updatedAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encode(items: List<MistakeLesson>): String {
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("appPackage", item.appPackage)
                    .put("obstacle", item.obstacle)
                    .put("mistake", item.mistake)
                    .put("lesson", item.lesson)
                    .put("hits", item.hits)
                    .put("verifiedFixes", item.verifiedFixes)
                    .put("updatedAtMs", item.updatedAtMs)
            )
        }
        return arr.toString()
    }

    companion object {
        const val PREFS_NAME = "zerage_mistake_lessons_v1"
        const val KEY_LESSONS = "lessons_json"
        const val MAX_PER_APP = 6
        const val MAX_TOTAL = 40
        const val MAX_TEXT_LEN = 180

        private val EMAIL_REGEX = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
        private val URL_QUERY_REGEX = Regex("""(https?://[^\s?]+)\?[^\s]*""", RegexOption.IGNORE_CASE)
        private val LONG_DIGITS_REGEX = Regex("""\b(?:\d[\s\-]?){8,}\d\b""")
        private val SECRET_KV_REGEX = Regex(
            """(?i)\b(token|password|passwd|secret|api[_\-]?key|otp|pin|auth|bearer)\s*[:=]\s*[^\s,;]+"""
        )
        private val NON_WORD_REGEX = Regex("""[^\p{L}\p{N}]+""")
        private val SPACE_REGEX = Regex("""\s+""")

        fun sanitize(raw: String, maxLen: Int = MAX_TEXT_LEN): String {
            val cleaned = raw
                .replace(SECRET_KV_REGEX) { "${it.groupValues[1]}=[redacted]" }
                .replace(EMAIL_REGEX, "[email]")
                .replace(URL_QUERY_REGEX) { "${it.groupValues[1]}?[redacted]" }
                .replace(LONG_DIGITS_REGEX, "[number]")
                .replace(SPACE_REGEX, " ")
                .trim()
            return if (cleaned.length > maxLen) cleaned.take(maxLen).trimEnd() else cleaned
        }
    }
}
