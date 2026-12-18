package com.universal.agent.core

import java.text.Normalizer

/** Only the fallback for read-only phone facts and harmless navigation. Never used for payloads. */
internal object LocalSpelling {
    private val permitted = Regex("""[A-Za-zÇĞİÖŞÜçğıöşü ,.!?'‘’ʼ\-‐‑‒–—]+""")

    fun eligible(text: String): Boolean = permitted.matches(Normalizer.normalize(text, Normalizer.Form.NFC))

    fun fold(text: String): String = foldLetters(text).map {
        when (it) {
            '‘', '’', 'ʼ' -> '\''
            '‐', '‑', '‒', '–', '—' -> '-'
            else -> it
        }
    }.joinToString("")

    // Keep regex punctuation intact: mapping a dash within a bracket class could create a range.
    fun foldLetters(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC).map {
        when (it) {
            'ç', 'Ç' -> 'c'
            'ğ', 'Ğ' -> 'g'
            'ı', 'İ' -> 'i'
            'ö', 'Ö' -> 'o'
            'ş', 'Ş' -> 's'
            'ü', 'Ü' -> 'u'
            else -> it
        }
    }.joinToString("")
}