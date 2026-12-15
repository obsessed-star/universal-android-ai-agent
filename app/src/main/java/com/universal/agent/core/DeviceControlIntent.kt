package com.universal.agent.core

import java.text.Normalizer
import java.util.Locale

/** Resolve a whole, typed command to a known target and operation. No device or network access here. */
internal object DeviceControlIntent {
    private enum class Target { BRIGHTNESS, MEDIA, RINGER }
    private enum class Change { INCREASE, MAXIMUM }
    private data class Intent(val target: Target, val change: Change)

    private val turkish = Locale.forLanguageTag("tr")
    private val marks = Regex("\\p{M}+")
    private val spaces = Regex("\\s+")
    private val targets = buildMap {
        for (root in listOf("parlaklik", "parlakligi", "parlakligini", "parlaklik seviyesini")) {
            put(root, Target.BRIGHTNESS)
            put("ekran $root", Target.BRIGHTNESS)
        }
        for (root in listOf("ses", "sesi", "sesini", "medya ses", "medya sesi", "medya sesini", "muzik sesi", "muzik sesini"))
            put(root, Target.MEDIA)
        for (root in listOf("zil ses", "zil sesi", "zil sesini")) put(root, Target.RINGER)
    }
    private val brighter = Regex("""(?:ekrani|telefonun ekranini) (?:biraz |bir tik )?(?:daha )?(?:aydinlik|parlak) (?:yap|yapar misin|yapabilir misin)""")
    private val changes = buildMap {
        for (modifier in listOf("", "biraz ", "bir kademe ", "bir tik ", "bir seviye ")) {
            for (verb in listOf("artir", "arttir", "yukselt", "ac", "artirir", "arttirir", "yukseltir",
                "acar", "artirabilir", "arttirabilir", "yukseltebilir", "acabilir")) put(modifier + verb, Change.INCREASE)
        }
        for (phrase in listOf("fulle", "ful yap", "full yap", "ful ac", "full ac", "son ses yap",
            "sonuna kadar ac", "sonuna kadar yukselt", "dibine kadar ac", "en sona getir",
            "en yuksege al", "en yuksege getir", "en yuksege cikar", "en yuksek seviyeye getir",
            "maksimuma al", "maksimuma getir", "maksimuma cikar", "yuzde yuz yap", "%100 yap"))
            put(phrase, Change.MAXIMUM)
    }

    private fun normalize(input: String): String {
        var text = Normalizer.normalize(input, Normalizer.Form.NFC).lowercase(turkish)
        text = Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").replace('ı', 'i')
        text = text.trim().trimEnd('?', '!', '.').trim().replace(spaces, " ")
        repeat(3) {
            text = text.removePrefix("lutfen ").removePrefix("bana ")
                .removePrefix("telefonun ").removePrefix("telefonumun ")
                .removeSuffix(" lutfen").removeSuffix(" misin")
        }
        return text
    }

    fun resolve(input: String): LocalAction? {
        if (input.length > 120 || input.any { it.isISOControl() }) return null
        val text = normalize(input)
        if (brighter.matches(text) || brighter.matches("$text misin")) return LocalAction.BRIGHTNESS_UP
        val matches = buildSet {
            for ((noun, target) in targets) {
                val verb = when {
                    text.startsWith("$noun ") -> text.removePrefix("$noun ")
                    text.endsWith(" $noun") -> text.removeSuffix(" $noun")
                    else -> continue
                }
                val change = changes[verb] ?: continue
                // "Ekranı aç" and "parlaklığı aç" are not verified brightness adjustments.
                if (target == Target.BRIGHTNESS && (verb.endsWith("ac") || verb.endsWith("acar") ||
                        verb.endsWith("acabilir"))) continue
                add(Intent(target, change))
            }
        }
        val intent = matches.singleOrNull() ?: return null
        return when (intent.target) {
            Target.BRIGHTNESS -> if (intent.change == Change.INCREASE) LocalAction.BRIGHTNESS_UP else null
            Target.MEDIA -> if (intent.change == Change.MAXIMUM) LocalAction.MEDIA_MAX else LocalAction.MEDIA_UP
            Target.RINGER -> if (intent.change == Change.MAXIMUM) LocalAction.RING_MAX else LocalAction.RING_UP
        }
    }
}
