package com.universal.agent.core

import org.json.JSONObject
import java.util.Locale

/** Dismiss recognized invitations with Android Back, never select a reply/recipient. */
class GameInterruptionDismissal {
    companion object {
        fun foregroundInvitation(screen:JSONObject):Boolean {
            val nodes=screen.optJSONArray("nodes") ?: return false
            val labels=(0 until nodes.length()).flatMap {i->nodes.getJSONObject(i).let {listOf(it.optString("text"),it.optString("description"))}}
                .map {it.trim().lowercase(Locale.ROOT).replace("\u0307","")}
            return labels.any {it in setOf("ret nedeni","reddetme nedeni","decline reason","rejection reason")} ||
                (labels.any {Regex("davet|invited|invitation").containsMatchIn(it)} &&
                    labels.any {it in setOf("reddet","decline")} && labels.any {it in setOf("kabul et","accept")})
        }
    }
    private val attempted=linkedSetOf<String>()
    fun candidate(goal:String,screen:JSONObject):Boolean {
        if(!TaskMemory.requiresRewardReceipt(goal) || attempted.size>=8) return false
        val identity=identity(screen) ?: return false
        return identity !in attempted
    }
    private fun identity(screen:JSONObject):String? {
        val nodes=screen.optJSONArray("nodes") ?: return null
        if((0 until nodes.length()).any {nodes.getJSONObject(it).optBoolean("editable") || nodes.getJSONObject(it).optBoolean("password")}) return null
        val labels=(0 until nodes.length()).flatMap {i->nodes.getJSONObject(i).let {listOf(it.optString("text"),it.optString("description"))}}
            .map {it.trim().lowercase(Locale.ROOT)}
        val kind=if(labels.any {it in setOf("ret nedeni","reddetme nedeni","decline reason","rejection reason")}) "reply" else
            if(labels.any {Regex("katılmaya davet edildin|invited you to (?:a |join|play)|invitation to (?:join|play)").containsMatchIn(it)} &&
                labels.any {it in setOf("reddet","decline")} && labels.any {it in setOf("kabul et","accept")}) "invitation" else return null
        // OCR artwork/background animation must never re-arm an ineffective Back.
        return screen.optString("package")+"/"+screen.optInt("windowId")+"/"+kind
    }
    fun markAttempt(screen:JSONObject) {identity(screen)?.let {attempted.add(it)}}
}
