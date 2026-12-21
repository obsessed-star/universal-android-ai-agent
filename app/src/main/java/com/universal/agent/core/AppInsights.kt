package com.universal.agent.core

import android.content.Context
import android.os.Build
import org.json.JSONObject

/** Fixed vocabulary only. Never persist field values, URLs, commands or model answers. */
internal enum class AppSignal(val hint: String) {
    TEXT_MATCH("Native editable field readback worked."),
    VISUAL("Screen image was useful with a sparse UI tree."),
    NATIVE("Native controls previously supported navigation."),
    SEQUENCE("A multi-tap sequence was confirmed."),
    DEVICE_READBACK("Use Android readback alongside the visible result."),
    RESEARCH("A researched alternative succeeded here. Check current technical documentation if blocked."),
    RECHECK("A second read-only inspection provided useful evidence. Avoid repeated writes.")
}

internal class AppInsights(private val context: Context) {
    private val prefs by lazy { context.getSharedPreferences("orbit_app_observations", 0) }
    private val staged = mutableMapOf<String, MutableSet<String>>()
    private val control = Regex("""(?:tap|type_text|swipe|hold_control):[a-zA-Z_][a-zA-Z0-9_]{1,63}""")
    private fun version(pkg: String) = runCatching {
        val code = context.packageManager.getPackageInfo(pkg, 0).longVersionCode
        "$pkg/$code/${Build.VERSION.SDK_INT}/${Build.VERSION.INCREMENTAL}"
    }.getOrNull()

    fun hints(pkg: String): String {
        val key = version(pkg) ?: return ""
        val data = Experience.active(prefs.getStringSet(key, emptySet()).orEmpty(),System.currentTimeMillis())
        return (AppSignal.entries.filter { it.name in data }.map { it.hint } +
            data.filter { control.matches(it) }.sorted().take(12).map { "Observed control: $it." } +
            Obstacle.entries.filter { "failed:$it" in data }.map { "Previous issue: $it. ${it.remedy}" })
            .joinToString(" ").take(600)
    }

    fun failure(pkg: String, problem: Obstacle) {
        val key = version(pkg) ?: return
        save(key, setOf("failed:$problem"), false)
    }

    fun stage(pkg: String, mission: Mission) {
        if (mission.phaseSignals.isEmpty() && mission.phaseControls.isEmpty()) return
        val key = version(pkg) ?: return
        val entries = staged.getOrPut(key) { mutableSetOf() }
        entries.addAll(mission.phaseSignals.map { it.name })
        entries.addAll(mission.phaseControls.filter { control.matches(it) }.take(12))
    }

    private fun save(key: String, values: Set<String>, success: Boolean = true) {
        val edit = prefs.edit()
        val prefix = key.substringBefore('/') + "/"
        prefs.all.keys.filter { it.startsWith(prefix) && it != key }.forEach { edit.remove(it) }
        val scored = Experience.update(prefs.getStringSet(key,emptySet()).orEmpty(),values,success,System.currentTimeMillis())
        edit.putStringSet(key,scored).apply()
    }

    fun commit() = staged.forEach { (key, values) -> save(key, values) }
}

/** Version-scoped, bounded evidence. Old unscored hints must be observed again. */
internal object Experience {
    private const val WEEK = 604800000L
    private fun read(entries: Set<String>, now: Long): Map<String,Pair<Int,Long>> = entries.mapNotNull {
        val parts = it.split('|',limit=3)
        if (parts.size != 3) return@mapNotNull null
        val time = parts[0].toLongOrNull() ?: return@mapNotNull null
        val weight = parts[1].toIntOrNull()?.coerceIn(1,5) ?: return@mapNotNull null
        if (time !in (now-8*WEEK)..now) return@mapNotNull null
        val elapsed = (now-time)/(2*WEEK)
        val remaining = weight - elapsed.toInt()
        if (remaining <= 0) null else parts[2] to (remaining to (time + elapsed*2*WEEK))
    }.toMap()

    fun active(entries: Set<String>, now: Long): Set<String> =
        read(entries,now).entries.sortedByDescending { it.value.first }.map { it.key }.toSet()

    fun update(old: Set<String>, evidence: Set<String>, success: Boolean, now: Long): Set<String> {
        val entries = read(old,now).toMutableMap()
        for ((name,value) in entries.toMap()) {
            if (name !in evidence && name.startsWith("failed:") == success) {
                entries[name] = (value.first - 1) to value.second
            }
        }
        for (name in evidence) {
            val weight = entries[name]?.first ?: 0
            entries[name] = minOf(5,weight+2) to now
        }
        return entries.filterValues { it.first > 0 }.entries
            .sortedWith(compareByDescending<Map.Entry<String,Pair<Int,Long>>> { it.value.first }
                .thenByDescending { it.value.second }).take(48)
            .map { (key,value) -> value.second.toString() + "|" + value.first + "|" + key }.toSet()
    }
}

internal object ActionFeedback {
    fun project(result: JSONObject): JSONObject {
        val out = JSONObject().put("ok", result.optBoolean("ok"))
            .put("reviewedTextVerified", result.optBoolean("reviewedTextVerified") || result.optBoolean("exactSearchVerified"))
        for (key in listOf("completed", "requested", "sequenceStopped", "screenChanged", "fieldStatus", "error")) {
            when (val value = result.opt(key)) {
                is String -> out.put(key, IndependentVerifier.clean(value, 220))
                is Number, is Boolean -> out.put(key, value)
            }
        }
        return out
    }

    fun fieldStatus(sameField: Boolean, expected: String, value: String?): String = when {
        !sameField || value == null -> "not_observable"
        value == expected -> "matched"
        value.isEmpty() -> "empty"
        else -> "mismatch"
    }
}
