package com.universal.agent.core

import org.json.JSONObject

/** Recognizes a foreground anniversary memory detail, never a claim receipt. */
object RewardMemoryCard {
    fun identity(screen:JSONObject):String? {
        if(screen.optString("package")!="com.mobile.legends") return null
        val array=screen.optJSONArray("nodes") ?: return null
        val nodes=(0 until array.length()).map {array.getJSONObject(it)}
        if(nodes.any {it.optBoolean("password") || it.optBoolean("editable")} ||
            GameInterruptionDismissal.foregroundInvitation(screen)) return null
        val labels=nodes.filterNot {it.optBoolean("focusedLocalText")}.map {it.optString("text").trim()}
        if("Rehber" !in labels || labels.count {it.matches(Regex("[0-9]+[.,][0-9]+[MK]"))}<2) return null
        return labels.singleOrNull {it.matches(Regex("No[.]?\\s*[0-9]+",RegexOption.IGNORE_CASE))}
    }
    fun foreground(screen:JSONObject)=identity(screen)!=null
}
