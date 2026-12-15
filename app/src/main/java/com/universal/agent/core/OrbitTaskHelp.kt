package com.universal.agent.core

import java.util.Locale

/** Recognize a how-to question without ever turning it into a phone action. */
internal object OrbitTaskHelp {
    private val question = Regex("""\b(?:nas[ıi]l|nereden|nereye|neye basacağ[ıi]m[ıi](?: anlat| söyle)?|tarif et|ad[ıi]m ad[ıi]m anlat|(?:yapacağ[ıi]m[ıi]|alacağ[ıi]m[ıi]|açacağ[ıi]m[ıi]|basacağ[ıi]m[ıi]) (?:anlat|söyle))\b""")
    private val context = Regex("""\b(?:sonra|ardından)\b""")
    fun forCommand(input: String): GroqIntent? {
        if (input.length > 240 || LightPlan.isFormatted(input)) return null
        val s = input.lowercase(Locale.forLanguageTag("tr"))
        if (!question.containsMatchIn(s) || context.containsMatchIn(s)) return null
        return when {
            "mhrs" in s && "randevu" in s -> GroqIntent.HELP_MHRS
            ("tahlil" in s || "e-nabız" in s) && ("sonuc" in s || "sonuç" in s) -> GroqIntent.HELP_LAB
            "whatsapp" in s && ("görüntülü" in s || "goruntulu" in s) -> GroqIntent.HELP_WHATSAPP
            ("zil" in s || "çalma sesi" in s) && ("ses" in s) -> GroqIntent.HELP_RING
            else -> null
        }
    }
}
