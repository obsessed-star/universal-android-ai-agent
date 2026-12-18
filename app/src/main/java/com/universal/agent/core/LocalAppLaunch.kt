package com.universal.agent.core

import java.text.Normalizer
import java.util.Locale

/** A single explicitly named installed app; never interprets actions inside it. */
internal object LocalAppLaunch {
    data class Target(val pkg: String, val label: String)
    sealed interface Resolution {
        data class Open(val target: Target) : Resolution
        data object Ambiguous : Resolution
        data object NotMatched : Resolution
    }

    private fun fold(value: String): String =
        Normalizer.normalize(value.lowercase(Locale.forLanguageTag("tr")), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").replace('\u0131', 'i').replace('\u2019', '\'')
            .replace(Regex("\\s+"), " ").trim()

    private val en = Regex("""^(?:please )?(?:open|launch) (.+?)(?: please)?$""")
    private val tr = Regex("""^(?:lutfen )?(.+?) (?:ac|acar misin|acabilir misin|aciver)$""")
    private val suffix = Regex("""'(?:i|yi|ini|ni|u|yu|unu|nu)$""")

    fun resolve(request: String, installed: List<Target>): Resolution = resolve(request) { installed }

    fun resolve(request: String, installed: () -> List<Target>): Resolution {
        if (request.length > 160 || request.any { it in ";,\n\r" }) return Resolution.NotMatched
        val phrase = fold(request).trimEnd('?', '!', '.').trimEnd()
        val wanted = en.matchEntire(phrase)?.groupValues?.get(1)?.let {
            setOf(it, it.removePrefix("the ").removeSuffix(" app"))
        } ?: tr.matchEntire(phrase)?.groupValues?.get(1)?.let {
            setOf(it, suffix.replace(it.removeSuffix(" uygulamasini"), ""))
        } ?: return Resolution.NotMatched
        val matches = installed().filter { fold(it.label) in wanted || fold(it.pkg) in wanted }.distinctBy(Target::pkg)
        return when (matches.size) {
            0 -> Resolution.NotMatched
            1 -> Resolution.Open(matches.single())
            else -> Resolution.Ambiguous
        }
    }
}
