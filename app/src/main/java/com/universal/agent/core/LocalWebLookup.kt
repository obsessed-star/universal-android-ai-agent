package com.universal.agent.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

internal object LocalWebLookup {
    data class WebResult(
        val query: String,
        val content: String,
        val sourceUrl: String
    )

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private const val USER_AGENT = "Orbit/0.2.17 (Android)"
    private val SCRIPT_STYLE_REGEX = Regex("""(?is)<(?:script|style)[^>]*>.*?</(?:script|style)>""")
    private val TAG_REGEX = Regex("""<[^>]+>""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val DDG_TITLE_REGEX = Regex("""(?is)class=["'][^"']*result__a[^"']*["'][^>]*>(.*?)</a>""")
    private val DDG_SNIPPET_REGEX = Regex("""(?is)class=["'][^"']*result__snippet[^"']*["'][^>]*>(.*?)</(?:a|div|span)>""")
    private val TURKISH_HINT_REGEX = Regex("""(?i)[çğıöşü]|\b(?:turkiye|turkiyenin|baskent|baskenti|nufus|nufusu|nedir|neresi|kac|hangi|istanbul|ankara|izmir)\b""")

    fun stripHtml(html: String): String {
        val withoutBlocks = SCRIPT_STYLE_REGEX.replace(html, " ")
        val withoutTags = TAG_REGEX.replace(withoutBlocks, " ")
        val decoded = withoutTags
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
        return WHITESPACE_REGEX.replace(decoded, " ").trim()
    }

    fun parseDuckDuckGoSnippets(html: String, maxItems: Int = 4): List<String> {
        val titles = DDG_TITLE_REGEX.findAll(html).map { stripHtml(it.groupValues[1]) }.toList()
        val snippets = DDG_SNIPPET_REGEX.findAll(html).map { stripHtml(it.groupValues[1]) }.toList()
        val count = minOf(maxItems, maxOf(titles.size, snippets.size))
        val out = mutableListOf<String>()
        for (i in 0 until count) {
            val t = titles.getOrNull(i).orEmpty()
            val s = snippets.getOrNull(i).orEmpty()
            val combined = when {
                t.isNotBlank() && s.isNotBlank() -> "$t: $s"
                s.isNotBlank() -> s
                t.isNotBlank() -> t
                else -> ""
            }
            if (combined.isNotBlank()) out.add(combined)
        }
        return out
    }

    fun parseWikipediaSearchTitle(json: String): String? = runCatching {
        val arr = JSONObject(json).optJSONObject("query")?.optJSONArray("search") ?: return null
        if (arr.length() == 0) return null
        arr.getJSONObject(0).optString("title").takeIf { it.isNotBlank() }
    }.getOrNull()

    fun parseWikipediaExtract(json: String): String? = runCatching {
        val pages = JSONObject(json).optJSONObject("query")?.optJSONObject("pages") ?: return null
        val keys = pages.keys()
        while (keys.hasNext()) {
            val page = pages.optJSONObject(keys.next()) ?: continue
            val extract = page.optString("extract").trim()
            if (extract.isNotBlank()) return@runCatching WHITESPACE_REGEX.replace(extract, " ").trim()
        }
        null
    }.getOrNull()

    fun shellSingleQuote(value: String): String =
        "'" + value.replace("'", "'\\''") + "'"

    internal fun formatMultiQueryResults(
        results: List<Pair<String, List<String>>>,
        maxTotalChars: Int = 2_400
    ): String {
        val seen = LinkedHashSet<String>()
        val out = StringBuilder()
        for ((query, snippets) in results) {
            val fresh = snippets
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .filter { seen.add(it.lowercase(Locale.ROOT)) }
            if (fresh.isEmpty()) continue
            val section = buildString {
                append("[Query: ").append(query.trim()).append("]\n")
                for (line in fresh) {
                    append("- ").append(line).append('\n')
                }
            }
            if (out.isNotEmpty() && out.length + section.length > maxTotalChars) break
            out.append(section)
        }
        return out.toString().trim().take(maxTotalChars)
    }

    suspend fun lookupMultiple(
        queries: List<String>,
        maxSnippetsPerQuery: Int = 4,
        maxTotalChars: Int = 2_400
    ): String = coroutineScope {
        val cleanQueries = queries.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(3)
        if (cleanQueries.isEmpty()) return@coroutineScope ""
        val fetched = cleanQueries.map { q ->
            async(Dispatchers.IO) {
                val content = runCatching { lookup(q).content }.getOrNull().orEmpty()
                val lines = content.lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .take(maxSnippetsPerQuery)
                    .toList()
                q to lines
            }
        }.awaitAll()
        formatMultiQueryResults(fetched, maxTotalChars = maxTotalChars)
    }

    private fun fetchString(url: String): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "tr-TR,tr;q=0.9,en-US;q=0.8,en;q=0.7")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            resp.body?.string()
        }
    }.getOrNull()

    private fun lookupWikipedia(lang: String, query: String): WebResult? {
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val searchUrl = "https://$lang.wikipedia.org/w/api.php?action=query&list=search&srlimit=1&format=json&srsearch=$encodedQuery"
        val searchJson = fetchString(searchUrl) ?: return null
        val title = parseWikipediaSearchTitle(searchJson) ?: return null
        val encodedTitle = URLEncoder.encode(title, "UTF-8")
        val extractUrl = "https://$lang.wikipedia.org/w/api.php?action=query&prop=extracts&exintro=1&explaintext=1&redirects=1&format=json&titles=$encodedTitle"
        val extractJson = fetchString(extractUrl) ?: return null
        val extract = parseWikipediaExtract(extractJson)?.take(2_000) ?: return null
        val pageUrl = "https://$lang.wikipedia.org/wiki/${title.replace(' ', '_')}"
        return WebResult(
            query = query,
            content = "$title — $extract".take(2_000),
            sourceUrl = pageUrl
        )
    }

    suspend fun lookup(query: String): WebResult = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        require(trimmed.isNotBlank()) { "Web query must not be blank." }
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            val body = fetchString(trimmed)
                ?: throw IllegalStateException("Could not fetch URL: $trimmed")
            val text = stripHtml(body).take(2_000)
            require(text.isNotBlank()) { "Empty web page content: $trimmed" }
            return@withContext WebResult(trimmed, text, trimmed)
        }

        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val ddgUrl = "https://html.duckduckgo.com/html/?q=$encoded"
        val ddgHtml = fetchString(ddgUrl)
        val snippets = ddgHtml?.let { parseDuckDuckGoSnippets(it, maxItems = 4) }.orEmpty()
        val combined = snippets.joinToString("\n").take(2_000)
        if (combined.length >= 80) {
            return@withContext WebResult(trimmed, combined, ddgUrl)
        }

        val preferTr = TURKISH_HINT_REGEX.containsMatchIn(trimmed.lowercase(Locale.ROOT))
        val langs = if (preferTr) listOf("tr", "en") else listOf("en", "tr")
        for (lang in langs) {
            lookupWikipedia(lang, trimmed)?.let { return@withContext it }
        }
        if (combined.isNotBlank()) {
            return@withContext WebResult(trimmed, combined, ddgUrl)
        }
        throw IllegalStateException("No web results found for: $trimmed")
    }
}
