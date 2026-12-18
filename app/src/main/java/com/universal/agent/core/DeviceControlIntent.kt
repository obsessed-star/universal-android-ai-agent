package com.universal.agent.core

import java.text.Normalizer
import java.util.Locale

/** Resolve a whole, typed command to a known target and operation. No device or network access here. */
internal object DeviceControlIntent {
    private enum class Target { BRIGHTNESS, MEDIA, RINGER }
    private enum class Change { INCREASE, DECREASE, MAXIMUM }
    private data class Intent(val target: Target, val change: Change)

    private val turkish = Locale.forLanguageTag("tr")
    private val marks = Regex("\\p{M}+")
    private val spaces = Regex("\\s+")
    private val targets = buildMap {
        for (root in listOf("parlaklik", "parlakligi", "parlakligini", "parlaklik seviyesini")) {
            put(root, Target.BRIGHTNESS)
            put("ekran $root", Target.BRIGHTNESS)
        }
        for (root in listOf("ses", "sesi", "sesini", "medya ses", "medya sesi", "medya sesini", "muzik sesi", "muzik sesini", "video sesi", "video sesini", "videonun sesi", "videonun sesini", "calan muzigin sesi", "calan muzigin sesini"))
            put(root, Target.MEDIA)
        for (root in listOf("zil ses", "zil sesi", "zil sesini")) put(root, Target.RINGER)
    }
    private val brighter = Regex("""(?:ekrani|telefonun ekranini) (?:biraz |bir tik )?(?:daha )?(?:aydinlik|parlak) (?:yap|yapar misin|yapabilir misin)""")
    private val mediaDownEnglish = Regex("""(?:please )?(?:turn down|lower|decrease) (?:the )?(?:media|music|video) volume(?: (?:by )?one step)?""")
    private val brighterEnglish = Regex("""(?:please )?make (?:the )?screen (?:a little |slightly )?brighter""")
    private val changes = buildMap {
        for (modifier in listOf("", "biraz ", "bir kademe ", "bir tik ", "bir seviye ")) {
            for (verb in listOf("artir", "arttir", "yukselt", "ac", "artirir", "arttirir", "yukseltir",
                "acar", "artirabilir", "arttirabilir", "yukseltebilir", "acabilir")) put(modifier + verb, Change.INCREASE)
        }
        for(modifier in listOf("","bir kademe ","bir tik ","biraz ")){
            for(verb in listOf("kis","kisar","kisabilir","azalt","azaltir","azaltabilir","indir","indirir"))
                put(modifier+verb,Change.DECREASE)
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
        if (mediaDownEnglish.matches(text)) return LocalAction.MEDIA_DOWN
        if (brighterEnglish.matches(text) || brighter.matches(text) || brighter.matches("$text misin")) return LocalAction.BRIGHTNESS_UP
        if (text in setOf("full brightness", "max brightness", "maximum brightness", "set brightness to 100%", "set screen brightness to 100%")) return LocalAction.BRIGHTNESS_MAX
        if (text in setOf("minimum brightness", "min brightness", "lowest brightness", "set brightness to minimum", "parlakligi en aza indir", "ekran parlakligini en aza indir", "parlakligi minimuma al", "parlakligi en dusuge getir")) return LocalAction.BRIGHTNESS_MIN
        val matches = buildSet {
            for ((noun, target) in targets) {
                val verb = when {
                    text.startsWith("$noun ") -> text.removePrefix("$noun ")
                    text.endsWith(" $noun") -> text.removeSuffix(" $noun")
                    else -> continue
                }
                val change = changes[verb] ?: continue
                if(change==Change.DECREASE && noun in setOf("ses","sesi","sesini"))continue
                // "Ekranı aç" and "parlaklığı aç" are not verified brightness adjustments.
                if (target == Target.BRIGHTNESS && change != Change.MAXIMUM && (verb.endsWith("ac") || verb.endsWith("acar") ||
                        verb.endsWith("acabilir"))) continue
                add(Intent(target, change))
            }
        }
        val intent = matches.singleOrNull() ?: return null
        return when (intent.target) {
            Target.BRIGHTNESS -> when (intent.change) {
                Change.INCREASE -> LocalAction.BRIGHTNESS_UP
                Change.MAXIMUM -> LocalAction.BRIGHTNESS_MAX
                Change.DECREASE -> null
            }
            Target.MEDIA -> when(intent.change){
                Change.INCREASE -> LocalAction.MEDIA_UP
                Change.DECREASE -> LocalAction.MEDIA_DOWN
                Change.MAXIMUM -> LocalAction.MEDIA_MAX
            }
            Target.RINGER -> when(intent.change){
                Change.INCREASE -> LocalAction.RING_UP
                Change.MAXIMUM -> LocalAction.RING_MAX
                Change.DECREASE -> null
            }
        }
    }
}
