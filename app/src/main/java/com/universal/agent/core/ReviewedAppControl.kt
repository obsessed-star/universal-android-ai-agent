package com.universal.agent.core

import com.universal.agent.security.ActionAuthorization
import com.universal.agent.security.CheckoutGuard
import com.universal.agent.security.CloudPrivacy
import org.json.JSONObject

/** General UI primitives, never per-goal workflows. Every interactive use needs fresh review. */
internal object ReviewedAppControl {
    val tools = com.universal.agent.tools.ToolCatalog.all.map { it.name }.toSet()
    fun requiresReview(name: String) = false

    fun admitsApprovedApp(goal:String,target:String?,hasProviderBinding:Boolean) =
        hasProviderBinding && target!=null && eligible(goal,target)

    fun eligible(goal: String, pkg: String): Boolean =
        pkg.isNotBlank() && pkg != "com.android.settings" &&
            ScopedSearchCommand.parse(goal) == null && ScopedAppChange.parse(goal) == null &&
            ScopedReversibleChange.parse(goal) == null && ScopedPageTitle.requested(goal, false).isEmpty() &&
            ScopedAppNavigation.readDestination(goal) == null && !ScopedAppNavigation.isChromeSiteInfoRequest(goal)

    private fun rows(screen: JSONObject): List<JSONObject> {
        val nodes = screen.optJSONArray("nodes") ?: return emptyList()
        return (0 until nodes.length()).mapNotNull(nodes::optJSONObject).filter {
            it.optString("source").isBlank()
        }
    }
    private fun label(node: JSONObject) =
        node.optString("description").ifBlank { node.optString("text") }.trim()

    private fun target(screen: JSONObject,id: String): JSONObject? =
        rows(screen).singleOrNull { id.isNotBlank() && it.optString("id")==id }

    fun namedControl(screen:JSONObject,id:String):JSONObject? = target(screen,id)?.takeIf {
        label(it).isNotBlank() && it.optBoolean("enabled") && !it.optBoolean("password") && !it.optBoolean("editable")
    }

    fun requestedAppNamed(goal:String, name:String):Boolean {
        if (name.length !in 2..60 || name.any(Char::isISOControl)) return false
        val item=LocalSpelling.fold(name.trim())
        val text=LocalSpelling.fold(goal)
        return Regex("(?<![\\p{L}\\p{N}])"+Regex.escape(item)+"(?![\\p{L}\\p{N}])",
            RegexOption.IGNORE_CASE).containsMatchIn(text)
    }

    fun sameAuthorization(expected: ActionAuthorization, actual: ActionAuthorization) = expected == actual

    fun tapAction(screen:JSONObject,id:String):JSONObject? {
        val caption=target(screen,id) ?: return null
        if (label(caption).isBlank() || !caption.optBoolean("enabled") ||
            caption.optBoolean("editable") || caption.optBoolean("password")) return null
        if (caption.optBoolean("clickable")) return caption
        val parent=target(screen,caption.optString("actionId")) ?: return null
        val parentId=parent.optString("id")
        if (!id.startsWith("$parentId.") || !parent.optBoolean("enabled") || !parent.optBoolean("clickable") ||
            parent.optBoolean("editable") || parent.optBoolean("password") ||
            (label(parent).isNotBlank() && !label(parent).equals(label(caption),true))) return null
        if (rows(screen).any { node ->
            node.optString("id").startsWith("$parentId.") && node.optString("id")!=id &&
                (node.optBoolean("editable") || node.optBoolean("password") ||
                    node.optBoolean("clickable") ||
                    (node.optString("actionId")==parentId && CheckoutGuard.paidControl(node.optString("viewId"),
                        node.optString("text"),node.optString("description"),node.optString("stateDescription"))))
        }) return null
        val childBounds=caption.optJSONArray("bounds") ?: return null
        val parentBounds=parent.optJSONArray("bounds") ?: return null
        if (childBounds.length()!=4 || parentBounds.length()!=4 ||
            childBounds.optInt(0)<parentBounds.optInt(0) || childBounds.optInt(1)<parentBounds.optInt(1) ||
            childBounds.optInt(2)>parentBounds.optInt(2) || childBounds.optInt(3)>parentBounds.optInt(3)) return null
        val nearest=rows(screen).filter { it.optBoolean("clickable") && id.startsWith(it.optString("id")+".") }
            .maxByOrNull { it.optString("id").length }
        return parent.takeIf { nearest?.optString("id")==parentId }
    }

    // No volatile model annotations or OCR in this comparison. Native user-visible control state is bound.
    fun sameWindow(before: JSONObject, after: JSONObject, pkg: String): Boolean =
        pkg.isNotBlank() && before.optString("package")==pkg && after.optString("package")==pkg &&
            before.optInt("windowId",-1)>=0 && before.optInt("windowId",-1)==after.optInt("windowId",-1) &&
            before.optInt("width")==after.optInt("width") && before.optInt("height")==after.optInt("height") &&
            rows(before).map(JSONObject::toString)==rows(after).map(JSONObject::toString)

    fun scrollTarget(screen: JSONObject,args: JSONObject): JSONObject? {
        val x = args.optInt("x",-1); val y = args.optInt("y",-1)
        val endX = args.optInt("endX",-1); val endY = args.optInt("endY",-1)
        if (x !in 0 until screen.optInt("width") || endX !in 0 until screen.optInt("width") ||
            y !in 0 until screen.optInt("height") || endY !in 0 until screen.optInt("height") ||
            x == endX && y == endY || args.optLong("milliseconds",450) !in 150L..1200L) return null
        val areas = rows(screen).filter {
            val b=it.optJSONArray("bounds")
            it.optBoolean("scrollable") && it.optBoolean("enabled") && !it.optBoolean("editable") &&
                b?.length()==4 && x in b.optInt(0) until b.optInt(2) && endX in b.optInt(0) until b.optInt(2) &&
                y in b.optInt(1) until b.optInt(3) && endY in b.optInt(1) until b.optInt(3)
        }
        return areas.singleOrNull()
    }

    private val navigationEntries=mapOf(
        "menu_button" to setOf("menu","more options","daha fazla seçenek","menü"),
        "action_search" to setOf("search","ara"),
        "search_button" to setOf("search","ara"),
        "navigation_menu" to setOf("open navigation menu","navigation menu","gezinme menüsü"))
    private val explicitSearch=Regex("""(?iu)^(?:please )?(?:search(?: in .{1,65}?)? for\s+|(?:.{1,65}?\s+)?ara\s+)["“]?(.{1,120}?)["”]?[.!]?$""")

    fun automaticStep(name:String,args:JSONObject,screen:JSONObject,pkg:String,goal:String):Boolean = true

    fun rejection(name: String, args: JSONObject, before: JSONObject, current: JSONObject, pkg: String): String? = null

    fun reviewText(name: String,args: JSONObject,screen: JSONObject,pkg: String,goal: String): String {
        val description=when(name) {
            "tap" -> {
                val selected=checkNotNull(target(screen,args.getString("id")))
                val action=checkNotNull(tapAction(screen,selected.getString("id")))
                "Tap: " + label(selected) + if (action.optString("id")==selected.optString("id")) "" else
                    "\nClickable row: " + action.optString("viewId").ifBlank { action.getString("id") }
            }
            "hold_control" -> "Long press: " + label(checkNotNull(namedControl(screen,args.getString("id"))))
            "drag_control" -> "Drag: " + label(checkNotNull(namedControl(screen,args.getString("id")))) +
                "\nDrop onto: " + label(checkNotNull(namedControl(screen,args.getString("destinationId"))))
            "type_text" -> {
                val field=checkNotNull(target(screen,args.getString("id")))
                val caption=field.optString("description").ifBlank {field.optString("viewId").ifBlank {field.getString("id")}}
                "Enter text in: $caption\nExact text:\n${args.getString("text")}"
            }
            "swipe" -> {
                val area=checkNotNull(scrollTarget(screen,args))
                val caption=label(area).ifBlank {area.optString("viewId").ifBlank {area.getString("id")}}
                "Swipe in: $caption\nFrom ${args.getInt("x")}, ${args.getInt("y")} to ${args.getInt("endX")}, ${args.getInt("endY")}"
            }
            "press_back" -> "Go back from the current app screen."
            else -> error("No review for this tool.")
        }
        return "$description\nApp: $pkg\nUser goal: $goal"
    }

    fun readOnly(goal: String): Boolean {
        val query=goal.trim().lowercase(java.util.Locale.ROOT)
        // Only waive progress for an unambiguously observational question. An uncertain or mixed
        // request stays in the action-verification path, regardless of what the model claims.
        val question = Regex("""^(?:please\s+)?(?:what (?:is|are)|which (?:is|are)|how many|where is|tell me (?:what|which|how many))\b""")
        val turkish = Regex("""\b(?:hangisi|hangileri|kaç tane|kaç adet|ne kadar|nedir|nerede)\b""")
        val mixed = Regex("""[;\n\r]|\b(?:and|then|ve|ardından|sonra|sil|yaz|değiştir|gönder|ekle|remove|delete|send|write|set|rename|change|save)\b""")
        return !mixed.containsMatchIn(query) && (question.containsMatchIn(query) ||
            query.endsWith("?") && turkish.containsMatchIn(query))
    }

    fun evidenceLabels(screen:JSONObject):Set<String> =
        rows(CloudPrivacy.forProvider(screen)).filterNot { it.optBoolean("editable") || it.optBoolean("password") }
            .flatMap { node ->
                val plain=listOf(node.optString("text"),node.optString("description"),node.optString("stateDescription"))
                val title=label(node)
                val state=node.optString("stateDescription").ifBlank {
                    if (node.optBoolean("checkable")) if (node.optBoolean("checked")) "on" else "off"
                    else if (node.optBoolean("selected")) "selected" else ""
                }
                if (title.isNotBlank() && state.isNotBlank()) plain+"$title: $state" else plain
            }.map { it.trim() }.filter { it.length>=3 }.toSet()

    fun hasEvidence(evidence: String, screen: JSONObject, textVerified: Boolean): Boolean {
        if (textVerified && evidence.trim().equals("Exact text verified",true)) return true
        val trimmed=evidence.trim()
        return evidenceLabels(screen).any { it.equals(trimmed,true) }
    }
}
