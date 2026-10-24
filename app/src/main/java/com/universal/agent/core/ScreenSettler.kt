package com.universal.agent.core

import org.json.JSONObject

/** Read immediately; only a device-changing action needs a bounded transition/stability check. */
object ScreenSettler {
    suspend fun await(previous:JSONObject?,read:suspend ()->JSONObject,pause:suspend (Long)->Unit,clock:()->Long):JSONObject {
        val started=clock()
        suspend fun fresh():JSONObject {
            val deadline=clock()+3000
            while(true) {
                try { return read() }
                catch(e:ScreenUnavailableException) {
                    if(clock()>=deadline) throw e
                    pause(80)
                }
            }
        }
        var last=fresh()
        if(previous==null) return last
        val baseline=ScreenConsistency.signature(previous)
        var signature=ScreenConsistency.signature(last)
        var changed=signature!=baseline
        while(clock()-started<1200) {
            pause(80)
            val current=fresh()
            val next=ScreenConsistency.signature(current)
            changed=changed || next!=baseline
            val nodes=current.optJSONArray("nodes")
            val hasContent=nodes!=null && (0 until nodes.length()).any {
                nodes.getJSONObject(it).let {n->n.optString("text").isNotBlank() || n.optString("description").isNotBlank() || n.optBoolean("clickable")}
            }
            val loading=nodes!=null && (0 until nodes.length()).any {
                Regex("^(loading|please wait|yükleniyor|lütfen bekleyin)[. …!]*$",RegexOption.IGNORE_CASE)
                    .matches(nodes.getJSONObject(it).optString("text").trim())
            }
            // An unchanged old screen is not evidence that a tap's transition has finished.
            if(hasContent && !loading && next==signature && (changed || clock()-started>=600)) return current
            last=current;signature=next
        }
        return last
    }
}
