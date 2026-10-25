package com.universal.agent.core

import org.json.JSONObject
import java.util.Locale

/** Cancel an explicitly observed exit confirmation; never choose Exit or a reply. */
object ExitConfirmationDismissal {
    fun candidate(screen:JSONObject):JSONObject? {
        val rows=screen.optJSONArray("nodes") ?: return null
        val nodes=(0 until rows.length()).map {rows.getJSONObject(it)}
        if(nodes.any {it.optBoolean("editable") || it.optBoolean("password")}) return null
        fun label(node:JSONObject)=listOf(node.optString("text"),node.optString("description"))
            .filter {it.isNotBlank()}.joinToString(" ").trim().lowercase(Locale.ROOT).replace("\u0307","")
        val labels=nodes.map(::label)
        // A game can open Exit behind an invitation/reply modal. Its Cancel is
        // then a background control and must remain unavailable.
        if(labels.any {Regex("ret nedeni|decline reason|rejection reason|davet edildin|invited you|invitation|gönder|\\bsend\\b").containsMatchIn(it)}) return null
        if(labels.none {it in setOf("çıkış","exit","quit")}) return null
        if(labels.none {Regex("oyundan çıkmak istediğine emin misin|are you sure.{0,30}(?:exit|quit)|(?:exit|quit).{0,30}are you sure").containsMatchIn(it)}) return null
        val cancel=nodes.singleOrNull {label(it) in setOf("iptal","cancel") && it.optBoolean("enabled",true)} ?: return null
        if(cancel.optString("id").isBlank()) return null
        val bounds=cancel.optJSONArray("bounds") ?: return null
        if(bounds.length()!=4 || bounds.optInt(2)<=bounds.optInt(0) || bounds.optInt(3)<=bounds.optInt(1)) return null
        return JSONObject().put("id",cancel.getString("id"))
    }
}
