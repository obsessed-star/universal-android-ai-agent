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
    private val url = Regex("""(?:$browser )?(https://\S+) (?:aç|adresine git)""")
    private val controls = Regex("""[\p{Cc}\p{Cf}]""")
    private val compound = Regex("""\b(?:sonra|ardından|(?:aç|ara|git|bul|kaydır) ve)\b""")
    private val queryKey = setOf("q","query","p","text")

    fun request(command: String): Request? {
        if (controls.containsMatchIn(command)) return null
        ChromeTask.parse(command)?.let { return Request(it) }
        val original = command.trim().replace(Regex(" +")," ")
        val folded = original.lowercase(tr)
        // No guessing offsets after a length-changing Unicode case fold.
        if (folded.length != original.length || compound.containsMatchIn(folded)) return null
        fun argument(regex: Regex) = regex.matchEntire(folded)?.groups?.get(1)?.range?.let { original.substring(it) }
        return when {
            down.matches(folded) -> Request(Action.SCROLL_DOWN)
            up.matches(folded) -> Request(Action.SCROLL_UP)
            back.matches(folded) -> Request(Action.BACK)
            mhrs.matches(folded) -> Request(Action.URL, "https://www.mhrs.gov.tr/")
            else -> argument(find)?.let { Request(Action.FIND,it) }
                ?: argument(url)?.let { Request(Action.URL,it) }
                ?: argument(search)?.takeUnless { it.startsWith("sayfada ",true) || it.startsWith("bu sayfada ",true) }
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

    /** Compare the Chrome toolbar value locally. Never persist or send its contents. */
    fun destinationMatches(request: Request, displayed: String): Boolean {
        val uri = publicHttps(if (displayed.contains("://")) displayed else "https://$displayed") ?: return false
        if (request.action == Action.SEARCH) {
            return uri.rawQuery.orEmpty().split('&').any {
                it.substringBefore('=') in queryKey && runCatching {
                    URLDecoder.decode(it.substringAfter('=',""),"UTF-8")
                }.getOrNull() == request.value
            }
        }
        if (request.action != Action.URL) return false
        val expected = publicHttps(request.value) ?: return false
        return uri.host.equals(expected.host,true) && uri.rawPath.ifEmpty { "/" } == expected.rawPath.ifEmpty { "/" } &&
            uri.rawQuery == expected.rawQuery
    }
}
