package com.universal.agent.core

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** URLs and access times come from the HTTP reader, not from model output or page text. */
internal data class PageProof(val url: String, val text: String, val accessed: ZonedDateTime) {
    val site get() = url.toHttpUrlOrNull()?.topPrivateDomain() ?: url.toHttpUrlOrNull()?.host
    fun receipt() = "Source: $url\nRetrieved: $accessed (not publication time)\n$text"

    fun datedToday(): Boolean {
        val day = accessed.toLocalDate()
        return listOf(Locale.ENGLISH,Locale.forLanguageTag("tr")).any { locale ->
            listOf("yyyy-MM-dd","dd.MM.yyyy","d.M.yyyy","dd/MM/yyyy","d/M/yyyy","d MMMM yyyy","MMM d, yyyy","MMMM d, yyyy").any {
                val date = day.format(DateTimeFormatter.ofPattern(it,locale))
                Regex("(?<!\\d)" + Regex.escape(date) + "(?!\\d)", RegexOption.IGNORE_CASE).containsMatchIn(text)
            }
        }
    }
}

internal object SourceEvidence {
    fun compare(pages: List<PageProof>): List<PageProof> {
        val candidates = pages.filter { LocalWebLookup.publicPage(it.url) && it.text.any(Char::isDigit) && it.datedToday() }
            .distinctBy { it.site }.distinctBy { it.text.trim() }
        check(candidates.size >= 2) {
            "No two distinct current dated pages. Search alternative direct public sources. Do not substitute snippets or the device date."
        }
        return candidates.take(2)
    }

    fun cite(content: String, name: String, pages: List<PageProof>): String {
        if (pages.isEmpty() || name.substringAfterLast('.').lowercase() !in setOf("txt","md")) return content
        return content.trimEnd() + "\n\n" + pages.distinctBy { it.url }.joinToString("\n") {
            "[${it.accessed.toOffsetDateTime()}] ${it.url}"
        }
    }
}
