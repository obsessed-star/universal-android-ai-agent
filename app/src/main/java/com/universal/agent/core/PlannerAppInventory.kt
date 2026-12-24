package com.universal.agent.core

import java.text.Normalizer
import java.util.Locale

/** Keep the bounded inventory, but include explicitly requested installed apps first. */
internal object PlannerAppInventory {
    data class App(val label: String, val packageName: String)
    private fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace('ı', 'i')

    fun forCommand(apps: List<App>, command: String, limit: Int = 45): List<String> {
        val request = norm(command)
        fun mentioned(app: App): Boolean {
            val label = norm(app.label)
            val pkg = norm(app.packageName)
            return (pkg.isNotEmpty() && request.contains(pkg)) ||
                (label.length >= 3 && request.contains(label)) ||
                (label.isNotEmpty() && Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(label) + "(?![\\p{L}\\p{N}])").containsMatchIn(request))
        }
        return apps.asSequence()
            .filter { it.label.isNotBlank() && it.packageName != "com.universal.agent" && !it.label.equals("Orbit", ignoreCase = true) && !it.label.equals("Zerage", ignoreCase = true) }
            .sortedWith(compareBy<App> { !mentioned(it) }.thenBy { norm(it.label) })
            .distinctBy { norm(it.label) }
            .take(limit)
            .map { it.label }
            .toList()
    }
}