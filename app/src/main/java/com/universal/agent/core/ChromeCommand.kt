package com.universal.agent.core

import com.universal.agent.core.ChromeTask.Action
import com.universal.agent.core.ChromeTask.Request
import java.net.URI
import java.net.URLDecoder
import java.util.Locale
import org.json.JSONObject

/** Extract the argument only from an explicit user command. Preserve path and query case. */
internal object ChromeCommand {
    private val tr = Locale.forLanguageTag("tr")
    private const val browser = """(?:(?:google )?chrome['’]?da|tarayıcıda)"""
    private val down = Regex("""$browser (?:(?:bu )?sayfayı )?aşağı kaydır|scroll down in chrome""")
    private val up = Regex("""$browser (?:(?:bu )?sayfayı )?yukarı kaydır|scroll up in chrome""")
    private val back = Regex("""$browser (?:önceki sayfaya dön|geri (?:dön|git))|go back in chrome""")
    private val find = Regex("""$browser (?:bu )?sayfada (.+?)(?: kelimesini| sözcüğünü)? (?:bul|ara)""")
    private val search = Regex("""(?:$browser|internet['’]?te|web['’]?de|google['’]?da) (.+?) (?:ara|araması yap)""")
    private val mhrs = Regex("""(?:$browser )?mhrs(?:['’]?nin)? (?:ana sayfasını|web sitesini|sitesini) aç""")
    private val explicitFind = Regex("""(?:chrome['’]?da )?(?:şu|bu|açık) (?:chrome )?sayfa(?:da|daki) (.+?) (?:kelimesini|sözcüğünü|yazan yeri)(?: chrome['’]?un sayfada bul özelliğiyle)? (?:bul|ara|göster|git|kelimesine git)""")
    private val findGo = Regex("""$browser (?:şu |bu )?sayfadaki (.+?) kelimesine git""")
    private val searchTail = Regex("""(.+?) (?:chrome['’]?da|chrome ile) (?:bul|ara|arat|arama yap)""")
    private val searchQuestion = Regex("""(.+?)(?: ne zaman çalışıyor| çalışma saatleri ne), chrome['’]?da (?:ara|arama yap)""")
    private val publicMhrsNavigation = Regex("""mhrs['’]?nin ana sayfasına chrome['’]?dan git|chrome ile mhrs['’]?nin web sayfasını aç""")
    private val url = Regex("""(?:$browser )?(https://\S+) (?:aç|adresine git)""")
    private val controls = Regex("""[\p{Cc}\p{Cf}]""")
    private val compound = Regex("""\b(?:sonra|ardından|(?:aç|ara|git|bul|kaydır) ve)\b""")
    private val mhrsHosts = setOf("www.mhrs.gov.tr", "mhrs.gov.tr")

    fun request(command: String): Request? {
        if (controls.containsMatchIn(command)) return null
        ChromeTask.parse(command)?.let { return Request(it) }
        val original = command.trim().trimEnd('.', '!', '?').trimEnd().replace(Regex(" +")," ")
        val folded = original.lowercase(tr)
        // No guessing offsets after a length-changing Unicode case fold.
        if (folded.length != original.length || compound.containsMatchIn(folded)) return null
        fun argument(regex: Regex) = regex.matchEntire(folded)?.groups?.get(1)?.range?.let { original.substring(it) }
        return when {
            down.matches(folded) -> Request(Action.SCROLL_DOWN)
            up.matches(folded) -> Request(Action.SCROLL_UP)
            back.matches(folded) -> Request(Action.BACK)
            mhrs.matches(folded) || publicMhrsNavigation.matches(folded) -> Request(Action.URL, "https://www.mhrs.gov.tr/")
            else -> (argument(find) ?: argument(findGo) ?: argument(explicitFind))?.let { Request(Action.FIND,it) }
                ?: argument(url)?.let { Request(Action.URL,it) }
                ?: argument(searchQuestion)?.let { Request(Action.SEARCH,"$it çalışma saatleri") }
                ?: (argument(search) ?: argument(searchTail))?.takeUnless { it.startsWith("sayfada ",true) || it.startsWith("bu sayfada ",true) }
                    ?.let { Request(Action.SEARCH,it) }
        }?.takeIf(::valid)
    }

    fun valid(request: Request): Boolean {
        val value = request.value
        if (controls.containsMatchIn(value)) return false
        return when (request.action) {
            Action.URL -> value.length <= 320 && publicHttps(value) != null
            Action.FIND, Action.SEARCH -> value.isNotBlank() && value.length <= 160 && !value.contains("://")
            else -> value.isEmpty()
        }
    }

    private fun publicHttps(value: String): URI? {
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (!uri.scheme.equals("https",true) || uri.rawUserInfo != null || uri.port != -1 || uri.rawFragment != null) return null
        if (!host.substringAfterLast('.', "").matches(Regex("[a-z]{2,}")) || host.endsWith(".local") ||
            host.endsWith(".localhost") || host.endsWith(".internal") || host.split('.').any { it.startsWith("xn--") }) return null
        return uri
    }

    fun matchCount(label: String): Int? {
        val result = Regex("""(\d+)\s*(?:/|of)\s*(\d+)""").matchEntire(label.trim()) ?: return null
        val current = result.groupValues[1].toIntOrNull() ?: return null
        return result.groupValues[2].toIntOrNull()?.takeIf { current <= it }
    }

    fun moved(before: List<JSONObject>, after: List<JSONObject>, down: Boolean, height: Int): Boolean {
        // Compare unique visible page labels. Ignore browser toolbar motion and timers.
        fun anchors(list: List<JSONObject>) = list.filter {
            it.optString("viewId").isEmpty() && !it.optBoolean("editable") && it.has("bounds") &&
                it.optString("text").isNotBlank()
        }.groupBy { it.optString("text") }.filterValues { it.size == 1 }.mapValues {
            it.value.single().getJSONArray("bounds").getInt(1)
        }
        val start = anchors(before)
        val end = anchors(after)
        return start.any { (label, y) ->
            val newY = end[label] ?: return@any false
            (if (down) y - newY else newY - y) > height / 9
        }
    }

    // Match the provider's actual search endpoint. A q= parameter on a random page proves nothing.
    private fun searchKey(uri: URI): String? {
        val path = uri.rawPath.ifEmpty { "/" }
        return when (uri.host.lowercase(Locale.ROOT).removePrefix("www.")) {
            "google.com", "google.com.tr", "bing.com", "search.brave.com", "ecosia.org" -> "q".takeIf { path == "/search" }
            "duckduckgo.com" -> "q".takeIf { path == "/" }
            "yandex.com", "yandex.com.tr", "yandex.ru" -> "text".takeIf { path == "/search/" || path == "/search" }
            "search.yahoo.com" -> "p".takeIf { path == "/search" }
            else -> null
        }
    }

    /** Compare the unfocused Chrome toolbar locally. Never persist or send its contents. */
    fun destinationMatches(request: Request, displayed: String): Boolean {
        val uri = publicHttps(if (displayed.contains("://")) displayed else "https://$displayed") ?: return false
        if (request.action == Action.SEARCH) {
            val key = searchKey(uri) ?: return false
            val value = uri.rawQuery.orEmpty().split('&').singleOrNull { it.substringBefore('=') == key } ?: return false
            return runCatching { URLDecoder.decode(value.substringAfter('=',""),"UTF-8") }.getOrNull() == request.value
        }
        if (request.action != Action.URL) return false
        val expected = publicHttps(request.value) ?: return false
        if (request.value == "https://www.mhrs.gov.tr/") {
            return uri.host.lowercase(Locale.ROOT) in mhrsHosts && uri.rawQuery == null &&
                uri.rawPath in setOf("", "/", "/index.html")
        }
        return uri.host.equals(expected.host,true) && uri.rawPath.ifEmpty { "/" } == expected.rawPath.ifEmpty { "/" } &&
            uri.rawQuery == expected.rawQuery
    }

    private val blocked = Regex("""(?i)^(?:net::|ERR_|DNS_PROBE_|Bu siteye ulaşılamıyor|Bu sayfa çalışmıyor|Bağlantınız gizli değil|Gizlilik hatası|İnternet yok|This site can.t be reached|Your connection is not private|No internet|Privacy error|I.m not a robot|Ben robot değilim)""")

    /** An echoed search term is common in the omnibox. Require independent result-page evidence. */
    fun pageMatches(request: Request, bar: String, nodes: List<JSONObject>): Boolean {
        val content = nodes.filter { it.optString("viewId").isEmpty() && !it.optBoolean("editable") &&
            !it.optBoolean("password") && it.optString("source").isEmpty() }
        val labels = content.flatMap { listOf(it.optString("text").trim(), it.optString("description").trim()) }
            .filter { it.isNotEmpty() }.toSet()
        if (labels.isEmpty() || labels.any(blocked::containsMatchIn)) return false
        if (request.action == Action.URL) {
            return destinationMatches(request, bar) && (request.value != "https://www.mhrs.gov.tr/" ||
                labels.any { it.equals("Randevu Al", true) || it.contains("Merkezi Hekim Randevu Sistemi", true) ||
                    it.equals("MerkeziHekimRandevuSistemi", true) })
        }
        if (request.action != Action.SEARCH) return false
        val titleMatches = listOf("Google'da Ara", "Google Arama", "Google Search", "Bing", "Bing Search")
            .any { "${request.value} - $it" in labels }
        val results = labels.any { it in setOf("Search results", "Arama sonuçları", "Arama Sonuçları") } ||
            (labels.any { it == "Tümü" || it == "All" } && labels.any { it == "Görseller" || it == "Images" })
        return (destinationMatches(request, bar) || bar == request.value) && (titleMatches || results)
    }
}
