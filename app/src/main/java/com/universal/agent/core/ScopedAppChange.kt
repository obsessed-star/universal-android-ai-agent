package com.universal.agent.core

import com.universal.agent.control.UiElements
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/** Gives the screen model authority for one verb and one target, not a recorded sequence. */
internal object ScopedAppChange {
    const val MESSAGES = "com.google.android.apps.messaging"

    data class Request(val target: String)
    private val names = """([\p{L}\p{M}\p{N} .+()'’\-]{2,65}?)"""
    private val en = Regex("""(?iu)^(?:please\s+)?(?:in (?:google )?messages,?\s+block\s+$names|block\s+$names\s+in (?:google )?messages)[.!]?$""")
    private val tr = Regex("""(?iu)^(?:lütfen\s+)?(?:google\s+)?mesajlar(?:dan|da|'dan|'da|’dan|’da)?\s+(?:git\s+)?$names(?:['’](?:ni|nı|nu|nü|yi|yı|yu|yü))?\s+engelle(?:[,]?\s+(?:bana\s+)?mesaj\s+atamasın(?:\s+bana)?(?:\s+de)?)?[.!]?$""")

    private fun key(text: String) = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace('ı','i').trim()
    fun parse(command: String): Request? {
        val raw = command.trim()
        if (raw.length > 200 || raw.any(Char::isISOControl)) return null
        val name = (tr.matchEntire(raw) ?: en.matchEntire(raw))
            ?.groupValues?.drop(1)?.firstOrNull(String::isNotBlank)?.trim()?.trim(39.toChar(),'’') ?: return null
        if (Regex("""\b(?:and|then|all|everyone|or|ve|sonra|hepsini|herkesi|veya|degil|engelleme|sil|gonder|report|spam|except)\b""")
            .containsMatchIn(key(name))) return null
        return Request(name)
    }

    private val allowed = setOf("search", "search messages", "more options", "conversation details", "details",
        "block", "block number", "block sender", "unblock", "unblock number", "unblock sender",
        "ara", "mesajlarda ara", "daha fazla secenek", "ayrintilar", "engelle", "numarayi engelle",
        "gondereni engelle", "engellemeyi kaldir", "engeli kaldir")
    private val block = setOf("block", "block number", "block sender", "engelle", "numarayi engelle", "gondereni engelle")
    private val unblock = setOf("unblock", "unblock number", "unblock sender", "engellemeyi kaldir", "engeli kaldir")
    private val identityIds = setOf("conversation_name", "conversation_title", "toolbar_title", "contact_name", "conversation_name_text")

    private fun rows(screen: JSONObject): List<JSONObject> {
        if (screen.optString("package") != MESSAGES) return emptyList()
        val array = screen.optJSONArray("nodes") ?: return emptyList()
        return (0 until array.length()).mapNotNull(array::optJSONObject).filter {
            it.optString("source").isBlank() && !it.optBoolean("password")
        }
    }
    private fun label(row: JSONObject) = key(row.optString("text").ifBlank { row.optString("description") })
    private fun identity(row: JSONObject, request: Request) =
        label(row) == key(request.target) && row.optString("viewId").startsWith("$MESSAGES:id/") &&
            row.optString("viewId").substringAfterLast('/') in identityIds
    private fun selectedIdentity(row: JSONObject, request: Request) = identity(row, request) &&
        row.optString("viewId").substringAfterLast('/') in setOf("conversation_title","toolbar_title","contact_name")
    private fun reportPresent(rows: List<JSONObject>) = rows.any {
        val value = label(it)
        value.contains("report spam") || value.contains("spam bildir") || value.contains("spam olarak bildir")
    }
    private fun offered(row: JSONObject, rows: List<JSONObject>, request: Request): Boolean {
        val text = label(row)
        if (row.optBoolean("editable")) return ScopedSearchCommand.allowedField(MESSAGES,row.optString("viewId"))
        if (text in block) return rows.count { selectedIdentity(it, request) } == 1 && !reportPresent(rows)
        return text in allowed || (identity(row, request) && rows.count { identity(it, request) } == 1)
    }

    fun modelScreen(screen: JSONObject, request: Request): JSONObject {
        val nodes=rows(screen)
        val controls=JSONArray()
        for (row in nodes.filter { offered(it, nodes, request) }) {
            val safe=JSONObject()
            for (field in listOf("id","actionId","bounds","viewId","enabled","editable","clickable"))
                if (row.has(field)) safe.put(field,row.get(field))
            safe.put("text",if (row.optBoolean("editable")) "Search field"
                else if (identity(row, request)) request.target
                else row.optString("text").ifBlank { row.optString("description") })
            controls.put(safe)
        }
        return JSONObject().put("package", MESSAGES).put("nodes",controls)
    }

    fun tapRejection(id: String, before: JSONObject, after: JSONObject, request: Request): String? {
        val freshRows=rows(after)
        val oldRows=rows(before)
        val old=oldRows.singleOrNull { it.optString("id")==id && offered(it, oldRows, request) }
        val next=freshRows.singleOrNull { it.optString("id")==id && offered(it, freshRows, request) }
        if (old == null || next == null || before.optInt("windowId",-1) < 0 ||
            before.optInt("windowId",-1) != after.optInt("windowId",-1) || label(old)!=label(next) ||
            old.optString("viewId")!=next.optString("viewId") || next.optBoolean("editable"))
            return "Use only an offered control for the exact sender. Do not report spam or touch other conversations."
        val isBlock = label(next) in block
        if (isBlock) {
            fun exactControl(row: JSONObject, nodes: List<JSONObject>): Boolean {
                val actionId = row.optString("actionId").ifBlank { row.optString("id") }
                val action = nodes.singleOrNull { it.optString("id") == actionId } ?: return false
                return action.optBoolean("clickable") && label(action) in block
            }
            if (!exactControl(old, oldRows) || !exactControl(next, freshRows))
                return "Block must be the exact native action, not a label layered over a different control."
        }
        return ScopedAppNavigation.rejection("tap",JSONObject().put("id",id),before,after, approvedBlock = isBlock)
    }

    fun blocked(screen: JSONObject, request: Request): Boolean {
        val nodes=rows(screen)
        return nodes.count { selectedIdentity(it,request) } == 1 && nodes.any {
            label(it) in unblock && it.optBoolean("enabled") &&
                UiElements.find(screen.getJSONArray("nodes"),it.optString("actionId").ifBlank { it.optString("id") })?.optBoolean("clickable")==true
        }
    }
}
