package com.universal.agent.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

internal object LocalWebLookup {
    data class WebResult(
        val query: String,
        val content: String,
        val sourceUrl: String, val links: List<String> = emptyList()
    ) {
        fun withSources(): String {
            if (links.none { it.isNotBlank() }) return "Source: $sourceUrl\n$content"
            return content.lines().mapIndexed { i, line ->
                val source = links.getOrNull(i)?.takeIf { it.isNotBlank() } ?: sourceUrl
                "Source: $source\n$line"
            }.joinToString("\n")
        }
    }

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    // Search results are untrusted. Read only public HTTPS text, with no user
    // credentials, redirects, cookies, scripts, downloads or local DNS destinations.
    internal fun publicPage(url: String): Boolean {
        val target = url.toHttpUrlOrNull() ?: return false
        return target.isHttps && target.port == 443 && target.username.isEmpty() &&
            target.password.isEmpty() && target.query == null && target.fragment == null &&
            '.' in target.host && target.host.last().isLetter() && !target.host.endsWith(".local")
    }

    private val reader by lazy {
        client.newBuilder().followRedirects(false).followSslRedirects(false)
            .proxy(java.net.Proxy.NO_PROXY)
            .dns(object : okhttp3.Dns {
                override fun lookup(hostname: String): List<java.net.InetAddress> {
                    val addresses = okhttp3.Dns.SYSTEM.lookup(hostname).filter { ip ->
                        val a = ip.address
                        val first = a[0].toInt() and 255
                        val second = a[1].toInt() and 255
                        !ip.isAnyLocalAddress && !ip.isLoopbackAddress && !ip.isLinkLocalAddress &&
                            !ip.isSiteLocalAddress && !ip.isMulticastAddress &&
                            (if (a.size == 16) first in 32..63
                             else first in 1..223 && !(first == 100 && second in 64..127) &&
                                !(first == 198 && second in 18..19))
                    }
                    if (addresses.isEmpty()) throw java.net.UnknownHostException("No public address")
                    return addresses
                }
            }).callTimeout(7,TimeUnit.SECONDS).build()
    }

    internal fun excerpt(html: String, query: String): String {
        val text = stripHtml(html).take(60000)
        val terms = LocalSpelling.fold(query).lowercase(Locale.ROOT)
            .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 }.distinct()
        val portions = text.chunked(600)
        val relevant = portions.indices.sortedByDescending { i ->
            val part = LocalSpelling.fold(portions[i]).lowercase(Locale.ROOT)
            2 * terms.count { it in part } + if (part.any(Char::isDigit)) 1 else 0
        }.take(4).sorted()
        return relevant.joinToString(" … ") { portions[it] }
    }

    suspend fun datedPages(result: WebResult): List<PageProof> = coroutineScope {
        val links = result.links.filter(::publicPage).distinctBy { it.toHttpUrlOrNull()?.host }.take(4)
        val pages = links.map { url -> async(Dispatchers.IO) {
            try {
                fetchString(url,reader)?.let { html ->
                    PageProof(url,excerpt(html,result.query),java.time.ZonedDateTime.now())
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (_: Exception) { null }
        } }.awaitAll().filterNotNull()
        SourceEvidence.compare(pages)
    }

    suspend fun evidence(result: WebResult): String = coroutineScope {
        val pages = result.links.filter(::publicPage).distinctBy { it.toHttpUrlOrNull()?.host }.take(2)
        if (pages.isEmpty()) return@coroutineScope result.withSources()
        val details = pages.map { url -> async(Dispatchers.IO) {
            try {
                fetchString(url,reader)?.let { excerpt(it,result.query) }?.takeIf(String::isNotBlank)
                    ?.let { "Source: $url\n$it" }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (_: Exception) { null }
        } }.awaitAll().filterNotNull()
        (details + result.withSources()).joinToString("\n").take(5000)
    }

    private const val USER_AGENT = "Orbit/0.2.17 (Android)"
    private val SCRIPT_STYLE_REGEX = Regex("""(?is)<(?:script|style|nav|header|footer|aside)[^>]*>.*?</(?:script|style|nav|header|footer|aside)>""")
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
        maxTotalChars: Int = 2_400,
        sources: MutableList<String>? = null
    ): String = coroutineScope {
        val cleanQueries = queries.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(3)
        if (cleanQueries.isEmpty()) return@coroutineScope ""
        val fetched = cleanQueries.map { q ->
            async(Dispatchers.IO) {
                val result = try { lookup(q) }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { null }
                val content = result?.content.orEmpty()
                val lines = content.lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .take(maxSnippetsPerQuery)
                    .toList()
                Triple(q, lines, result?.let { it.links.ifEmpty { listOf(it.sourceUrl) } }.orEmpty())
            }
        }.awaitAll()
        val annotated = fetched.map { (query, lines, links) ->
            query to lines.mapIndexed { i, line ->
                val link = links.getOrNull(i) ?: links.singleOrNull()
                if (link.isNullOrBlank() || sources == null) line else {
                    if (link !in sources) sources.add(link)
                    "[${sources.indexOf(link) + 1}] $line"
                }
            }
        }
        formatMultiQueryResults(annotated, maxTotalChars = maxTotalChars)
    }

    private suspend fun fetchString(url: String, transport: OkHttpClient = client): String? {
        val req = Request.Builder().url(url).header("User-Agent", USER_AGENT)
            .header("Accept-Language", "tr-TR,tr;q=0.9,en-US;q=0.8,en;q=0.7").get().build()
        return suspendCancellableCoroutine { cont ->
            val call = transport.newCall(req)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                    if (cont.isActive) cont.resume(null)
                }
                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    val text = runCatching {
                        response.use {
                            val body = it.body
                            when {
                                !it.isSuccessful || body == null -> null
                                transport !== reader -> body.string()
                                body.contentType()?.type != "text" || it.header("Content-Disposition") != null -> null
                                else -> it.peekBody(512L * 1024).string()
                            }
                        }
                    }.getOrNull()
                    if (cont.isActive) cont.resume(text)
                }
            })
        }
    }

    private suspend fun lookupWikipedia(lang: String, query: String): WebResult? {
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

    internal fun resultLinks(html: String): List<String> {
        val anchors = Regex("""(?i)<a\b[^>]*\bresult__a\b[^>]*>""")
        return anchors.findAll(html).take(4).map { anchor ->
            val href = Regex("""(?i)href=["']([^'"]+)""").find(anchor.value)?.groupValues?.get(1).orEmpty()
            val url = if ("uddg=" in href) runCatching {
                java.net.URLDecoder.decode(href.substringAfter("uddg=").substringBefore('&'), "UTF-8")
            }.getOrDefault("") else href
            url.substringBefore('?').substringBefore('#').takeIf {
                it.startsWith("https://") || it.startsWith("http://")
            }.orEmpty()
        }.toList()
    }

    suspend fun lookup(query: String): WebResult = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        require(trimmed.isNotBlank()) { "Web query must not be blank." }
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            require(publicPage(trimmed)) { "Use a public HTTPS page without credentials or query parameters." }
            val body = fetchString(trimmed,reader)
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
            return@withContext WebResult(trimmed, combined, ddgUrl, resultLinks(ddgHtml.orEmpty()))
        }

        val preferTr = TURKISH_HINT_REGEX.containsMatchIn(trimmed.lowercase(Locale.ROOT))
        val langs = if (preferTr) listOf("tr", "en") else listOf("en", "tr")
        for (lang in langs) {
            lookupWikipedia(lang, trimmed)?.let { return@withContext it }
        }
        if (combined.isNotBlank()) {
            return@withContext WebResult(trimmed, combined, ddgUrl, resultLinks(ddgHtml.orEmpty()))
        }
        throw IllegalStateException("No web results found for: $trimmed")
    }
}
