package com.universal.agent.core

import java.text.Normalizer
import java.util.Locale

/** Return all installed launchable apps, prioritizing apps relevant to the request first. */
internal object PlannerAppInventory {
    data class App(val label: String, val packageName: String)
    private fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace('ı', 'i')
    private fun tokens(s: String): Set<String> =
        norm(s).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 }.toSet()

    fun forCommand(apps: List<App>, command: String): List<String> {
        val request = norm(command)
        val requestTokens = tokens(command)
        fun matchTier(app: App): Int {
            val label = norm(app.label)
            val pkg = norm(app.packageName)
            val exact = (pkg.isNotEmpty() && request.contains(pkg)) ||
                (label.length >= 3 && request.contains(label)) ||
                (label.isNotEmpty() && Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(label) + "(?![\\p{L}\\p{N}])").containsMatchIn(request))
            if (exact) return 0
            val appTokens = tokens(app.label) + tokens(app.packageName).filter { it.length >= 4 && it != "android" }
            val sharedToken = appTokens.any { token ->
                requestTokens.any { req -> req == token || (token.length >= 4 && req.startsWith(token)) }
            }
            return if (sharedToken) 1 else 2
        }
        return apps.asSequence()
            .filter { it.label.isNotBlank() && it.packageName != "com.universal.agent" && !it.label.equals("Orbit", ignoreCase = true) && !it.label.equals("Zerage", ignoreCase = true) }
            .sortedWith(compareBy<App> { matchTier(it) }.thenBy { norm(it.label) })
            .distinctBy { norm(it.label) }
            .map { it.label }
            .toList()
    }
}