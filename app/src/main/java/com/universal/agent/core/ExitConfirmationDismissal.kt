package com.universal.agent.core

import org.json.JSONObject
import java.util.Locale

/** Cancel an explicitly observed exit or mobile-data video prompt. */
object ExitConfirmationDismissal {
    private fun label(node:JSONObject)=listOf(node.optString("text"),node.optString("description"))
        .filter {it.isNotBlank()}.joinToString(" ").trim().lowercase(Locale.ROOT).replace("\u0307","")

    fun mobileDataPrompt(screen:JSONObject):Boolean {
        if(screen.optString("package")!="com.mobile.legends") return false
        val rows=screen.optJSONArray("nodes") ?: return false
        val labels=(0 until rows.length()).map {label(rows.getJSONObject(it))}
        return labels.any {it.endsWith("sistem bildirimi") || it.endsWith("system notification")} &&
            labels.any {text ->
                (text.contains("videoyu") && text.contains("mobil veri") && text.contains("devam edilsin mi")) ||
                    (text.contains("video") && text.contains("mobile data") && text.contains("continue"))
            } && labels.any {it in setOf("tamam","ok","continue")}
    }

    fun exitPrompt(screen:JSONObject):Boolean {
        val rows=screen.optJSONArray("nodes") ?: return false
        val labels=(0 until rows.length()).map {label(rows.getJSONObject(it))}
        return labels.any {it in setOf("çıkış","çık","cik","exit","quit")} &&
            labels.any {Regex("oyundan [çc][ıi]kmak istedi[ğg]ine emin misin|are you sure.{0,30}(?:exit|quit)|(?:exit|quit).{0,30}are you sure")
                .containsMatchIn(it)}
    }

    fun candidate(screen:JSONObject):JSONObject? {
        val rows=screen.optJSONArray("nodes") ?: return null
        val nodes=(0 until rows.length()).map {rows.getJSONObject(it)}
        if(nodes.any {it.optBoolean("editable") || it.optBoolean("password")}) return null
        val labels=nodes.map(::label)
        // A game can open Exit behind an invitation/reply modal. Its Cancel is
        // then a background control and must remain unavailable.
        if(labels.any {Regex("ret nedeni|decline reason|rejection reason|davet edildin|invited you|invitation|gönder|\\bsend\\b").containsMatchIn(it)}) return null
        val mobileData=mobileDataPrompt(screen)
        if(!mobileData && !exitPrompt(screen)) return null
        val cancel=nodes.singleOrNull {label(it) in setOf("iptal","cancel") && it.optBoolean("enabled",true)} ?: return null
        if(cancel.optString("id").isBlank()) return null
        val bounds=cancel.optJSONArray("bounds") ?: return null
        if(bounds.length()!=4 || bounds.optInt(2)<=bounds.optInt(0) || bounds.optInt(3)<=bounds.optInt(1)) return null
        if(mobileData) {
            val width=screen.optInt("width"); val height=screen.optInt("height")
            if(width<=0 || height<=0 || bounds.optInt(0)<width*.25 ||
                bounds.optInt(2)>width*.52 || bounds.optInt(1)<height*.53 || bounds.optInt(3)>height*.87) return null
        }
        return JSONObject().put("id",cancel.getString("id"))
    }
}
