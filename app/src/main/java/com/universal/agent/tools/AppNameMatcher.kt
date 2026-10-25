package com.universal.agent.tools

import java.text.Normalizer
import java.util.Locale

/** Discovery only: a match still requires the real package to be launched. */
object AppNameMatcher {
    private fun normalized(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace('ı', 'i')

    fun matches(query: String, label: String, packageName: String): Boolean {
        val needle = normalized(query.trim())
        if (needle.isEmpty()) return true
        val name = normalized(label)
        if (name.contains(needle) || normalized(packageName).contains(needle)) return true
        val words = Regex("[\\p{L}\\p{N}]+").findAll(name).map { it.value }.toList()
        val compact = needle.replace(Regex("[^\\p{L}\\p{N}]"), "")
        if (compact.length < 2) return false
        if (words.joinToString("").contains(compact)) return true
        // Initials must start at the first word, avoiding arbitrary internal matches.
        return words.map { it.first() }.joinToString("").startsWith(compact)
    }
}
