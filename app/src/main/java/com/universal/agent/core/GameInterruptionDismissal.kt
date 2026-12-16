package com.universal.agent.core

import org.json.JSONObject
import java.util.Locale

/** Decline recognized match invitations; leave optional reply forms without sending text. */
class GameInterruptionDismissal {
    companion object {
        private fun fold(text:String)=text.trim().lowercase(Locale.ROOT).replace("\u0307","")
        fun leavingReplyAuthorized(goal:String):Boolean {
            val text=java.text.Normalizer.normalize(fold(goal),java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"),"")
                .replace('ı','i').replace(Regex("[^a-z0-9 ]")," ").replace(Regex("\\s+")," ")
            return Regex("\\buzgunum cikmak uzereyim hazir yanitini gonder\\b").containsMatchIn(text) &&
                !text.contains("hazir yanitini gonderme") && !text.contains("gonder dugmesine basma")
        }
        fun sendReasonTarget(screen:JSONObject):JSONObject? {
            if(screen.optString("package")!="com.mobile.legends") return null
            val nodes=screen.optJSONArray("nodes") ?: return null
            val rows=(0 until nodes.length()).map {nodes.getJSONObject(it)}
            if(rows.any {it.optBoolean("editable") || it.optBoolean("password")} ||
                rows.none {fold(it.optString("text"))=="ret nedeni"} ||
                rows.count {it.optBoolean("replyReasonCheckbox") && it.optString("source")=="local-shape" &&
                    it.optString("id")=="shape.reply-leaving-reason" && it.optString("replyReasonTone")=="selected"}!=1) return null
            return rows.singleOrNull {fold(it.optString("text"))=="gönder" && it.optBoolean("enabled",true) &&
                it.optString("id").isNotBlank() && it.optJSONArray("bounds")?.let {b->b.length()==4 && b.getInt(2)>b.getInt(0) && b.getInt(3)>b.getInt(1)}==true}
        }
        fun leavingReasonTarget(screen:JSONObject):JSONObject? {
            val rows=screen.optJSONArray("nodes")?.let {a->(0 until a.length()).map {a.getJSONObject(it)}} ?: return null
            if(rows.none {fold(it.optString("text")) in setOf("ret nedeni","reddetme nedeni","decline reason","rejection reason")}) return null
            rows.singleOrNull {it.optBoolean("replyReasonCheckbox")}?.let {checkbox->
                return checkbox.takeIf {it.optString("replyReasonTone")=="unselected"}
            }
            return rows.singleOrNull {n->
                val caption=java.text.Normalizer.normalize(fold(n.optString("text")),java.text.Normalizer.Form.NFD)
                    .replace(Regex("\\p{M}+"),"").replace('ı','i')
                caption.trimEnd('.','!')=="uzgunum, cikmak uzereyim" && n.optString("id").isNotBlank() &&
                    n.optString("source")!="ocr" && n.optBoolean("enabled",true) && !n.optBoolean("checked") && !n.optBoolean("selected") &&
                    !n.optBoolean("password") && !n.optBoolean("editable") && n.optJSONArray("bounds")!=null
            }
        }
        fun replyCloseTarget(screen:JSONObject):JSONObject? {
            val nodes=screen.optJSONArray("nodes") ?: return null
            val rows=(0 until nodes.length()).map {nodes.getJSONObject(it)}
            if(rows.any {it.optBoolean("password")}) return null
            val title=rows.singleOrNull {fold(it.optString("text")) in setOf("ret nedeni","reddetme nedeni","decline reason","rejection reason")} ?: return null
            val h=title.optJSONArray("bounds") ?: return null
            val height=h.getInt(3)-h.getInt(1);if(height<=0) return null
            return rows.singleOrNull {n->
                val b=n.optJSONArray("bounds")
                fold(n.optString("text")) in setOf("x","×","✕") && n.optBoolean("enabled",true) &&
                    !n.optBoolean("editable") && b!=null && n.optString("id").isNotBlank() &&
                    b.getInt(0)>h.getInt(2)+height && b.getInt(2)<screen.optInt("width")*.90 &&
                    kotlin.math.abs((b.getInt(1)+b.getInt(3))-(h.getInt(1)+h.getInt(3)))<=maxOf(24,height)*2 &&
                    b.getInt(2)-b.getInt(0) in 12..maxOf(12,screen.optInt("width")/25) &&
                    b.getInt(3)-b.getInt(1) in 12..maxOf(12,screen.optInt("height")/12)
            }
        }
        fun declineTarget(screen:JSONObject):JSONObject? {
            val nodes=screen.optJSONArray("nodes") ?: return null
            val rows=(0 until nodes.length()).map {nodes.getJSONObject(it)}
            if(rows.any {it.optBoolean("editable") || it.optBoolean("password")}) return null
            val labels=rows.flatMap {listOf(fold(it.optString("text")),fold(it.optString("description")))}
            if(labels.any {it in setOf("ret nedeni","reddetme nedeni","decline reason","rejection reason")} ||
                !foregroundInvitation(screen)) return null
            return rows.singleOrNull {n->
                listOf(fold(n.optString("text")),fold(n.optString("description"))).any {it in setOf("reddet","decline")} &&
                    n.optBoolean("enabled",true) && !n.optBoolean("editable") && !n.optBoolean("password") &&
                    n.optString("id").isNotBlank() && n.optJSONArray("bounds")?.let {it.length()==4 && it.getInt(2)>it.getInt(0) && it.getInt(3)>it.getInt(1)}==true
            }
        }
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
    private var attemptCount=0
    private val chosenReasons=linkedSetOf<String>()
    private fun reasonKey(screen:JSONObject)=screen.optString("package")+"/"+screen.optInt("windowId")
    fun candidate(goal:String,screen:JSONObject,resetWhenClear:Boolean=true):Boolean {
        if(!TaskMemory.requiresRewardReceipt(goal)) return false
        val identity=identity(screen) ?: run {
            if(resetWhenClear && !foregroundInvitation(screen)) {attempted.clear();chosenReasons.clear();attemptCount=0}
            return false
        }
        if(attemptCount>=8) return false
        return identity !in attempted
    }
    fun declineCandidate(goal:String,screen:JSONObject,resetWhenClear:Boolean=true):JSONObject? =
        if(candidate(goal,screen,resetWhenClear)) (declineTarget(screen) ?: leavingReasonTarget(screen)?.takeIf {reasonKey(screen) !in chosenReasons}
            ?: sendReasonTarget(screen)?.takeIf {leavingReplyAuthorized(goal)} ?: replyCloseTarget(screen))?.let {JSONObject().put("id",it.getString("id"))} else null
    private fun identity(screen:JSONObject):String? {
        val nodes=screen.optJSONArray("nodes") ?: return null
        if((0 until nodes.length()).any {nodes.getJSONObject(it).optBoolean("editable") || nodes.getJSONObject(it).optBoolean("password")}) return null
        val labels=(0 until nodes.length()).flatMap {i->nodes.getJSONObject(i).let {listOf(it.optString("text"),it.optString("description"))}}
            .map {it.trim().lowercase(Locale.ROOT)}
        val kind=if(labels.any {it in setOf("ret nedeni","reddetme nedeni","decline reason","rejection reason")}) "reply" else
            if(foregroundInvitation(screen)) "invitation" else return null
        // OCR artwork/background animation must never re-arm an ineffective Back.
        return screen.optString("package")+"/"+screen.optInt("windowId")+"/"+kind
    }
    fun markAttempt(screen:JSONObject,args:JSONObject?=null) {
        if(args!=null && leavingReasonTarget(screen)?.optString("id")==args.optString("id")) {chosenReasons.add(reasonKey(screen));return}
        identity(screen)?.let {if(attempted.add(it)) attemptCount++}
    }
}
