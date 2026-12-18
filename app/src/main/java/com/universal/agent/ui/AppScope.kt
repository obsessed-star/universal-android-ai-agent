package com.universal.agent.ui

import com.universal.agent.core.ChromeTask
import com.universal.agent.security.CloudPrivacy
import java.text.Normalizer
import java.util.Locale

/** Suggest a scope from installed launchable apps. Resolution does not authorize a cloud call. */
internal object AppScope {
    data class Target(val pkg: String, val label: String)
    sealed interface Resolution {
        data class Clear(val target: Target) : Resolution
        data class Choose(val candidates: List<Target>, val unavailable: List<String> = emptyList()) : Resolution
        data class Unavailable(val labels: List<String>) : Resolution
    }
    private data class Hit(val target: Target, val start: Int, val end: Int)
    private val tr = Locale.forLanguageTag("tr")
    private val marks = Regex("\\p{M}+")
    private val spaces = Regex("\\s+")
    private val aliases = mapOf(
        "com.google.android.youtube" to setOf("youtube"),
        "com.google.android.apps.photos" to setOf("google photos"),
        "com.android.vending" to setOf("google play","play store"),
        "com.google.android.apps.youtube.music" to setOf("youtube music", "youtube muzik"),
        "com.spotify.music" to setOf("spotify"),
        "com.whatsapp" to setOf("whatsapp", "whats app"),
        "com.whatsapp.w4b" to setOf("whatsapp business"),
        "com.android.chrome" to setOf("chrome", "google chrome"),
        "zte.com.cn.filer" to setOf("file manager", "my files", "dosya yoneticisi"),
        "com.android.camera" to setOf("camera"),
        "com.google.android.calendar" to setOf("google calendar", "google takvim"),
        "com.google.android.apps.maps" to setOf("google maps", "google haritalar"),
        "org.mozilla.firefox" to setOf("firefox"),
        "com.microsoft.emmx" to setOf("microsoft edge", "edge"),
        "com.mobile.legends" to setOf("mobile legends", "mlbb")
    )

    private fun normalized(text: String) = Normalizer.normalize(text.lowercase(tr), Normalizer.Form.NFD)
        .replace(marks, "").replace('ı', 'i').replace('’', '\'').trim().replace(spaces, " ")

    fun resolve(command: String, installed: List<Target>, hint: com.universal.agent.core.GroqAppHint? = null): Resolution {
        val text = normalized(command)
        val apps = installed.distinctBy(Target::pkg)
        val available = apps.filterNot { CloudPrivacy.blockedPackage(it.pkg) }
        val namedRead=com.universal.agent.core.ScopedAppNavigation.readDestination(command)
        if(namedRead!=null) {
            val expected=com.universal.agent.core.ScopedAppNavigation.targetPackage(namedRead)
            available.singleOrNull { it.pkg==expected }?.let { return Resolution.Clear(it) }
        }
        val mentionedApps = apps + (aliases.keys - apps.map(Target::pkg).toSet()).map { pkg ->
            Target(pkg, aliases.getValue(pkg).first())
        }
        val hits = mentionedApps.flatMap { app ->
            (aliases[app.pkg].orEmpty() + normalized(app.label)).filter { it.length >= 2 }.flatMap { name ->
                val mention = Regex("""(?<![\p{L}\p{N}])""" +
                    Regex.escape(name) + """(?=(?:'?(?:da|de|ta|te|dan|den|tan|ten|ya|ye|yi|yu|ni|nu|yla|yle|u|i))?(?![\p{L}\p{N}]))""")
                mention.findAll(text).map { Hit(app, it.range.first, it.range.last) }.toList()
            }
        }
        // A YouTube mention wholly inside "YouTube Music" is not a second target.
        val candidates = hits.filter { h -> hits.none { other ->
            other.start <= h.start && other.end >= h.end && (other.start < h.start || other.end > h.end)
        } }.map(Hit::target).distinctBy(Target::pkg)
        val allowed = candidates.mapNotNull { candidate -> available.firstOrNull { it.pkg == candidate.pkg } }
        val unavailable = (candidates - allowed.toSet()).map(Target::label)
        if (allowed.size == 1 && unavailable.isEmpty()) return Resolution.Clear(allowed.single())
        if (allowed.isNotEmpty()) return Resolution.Choose(allowed, unavailable)
        if (unavailable.isNotEmpty()) return Resolution.Unavailable(unavailable)
        if (BrowserSuggestion.matches(command)) {
            available.singleOrNull { it.pkg == ChromeTask.PACKAGE }?.let { return Resolution.Clear(it) }
        }
        val suggested = available.filter { it.pkg in (hint ?: com.universal.agent.core.GroqAppHint.infer(command))?.packages.orEmpty() }
        if (suggested.size == 1) return Resolution.Clear(suggested.single())
        if (suggested.size > 1) return Resolution.Choose(suggested)
        return Resolution.Choose(emptyList())
    }
}
