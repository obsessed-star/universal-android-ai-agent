package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject

/** Close only a locally observed MLBB announcement, not its Go or dimmed background menus. */
object PromotionDismissal {
    fun announcement(nodes:JSONArray,width:Int,height:Int):Boolean {
        val rows=(0 until nodes.length()).map {nodes.getJSONObject(it)}
        if(width<=0 || height<=0 || rows.any {it.optBoolean("password") || it.optBoolean("editable")}) return false
        val roots=setOf("mağaza","etkinlikler")
        if(rows.count {n->n.optString("text").trim().lowercase(java.util.Locale.ROOT) in roots &&
            n.optJSONArray("bounds")?.optInt(0, width)?.let {it<width*.2}==true}<2) return false
        return rows.any {n->val b=n.optJSONArray("bounds")
            OcrCaptionIdentity.similar(n.optString("text"),"Şimdi Oyunda") && b!=null &&
                b.getInt(0)>width*.2 && b.getInt(1)>height*.4 && b.getInt(3)-b.getInt(1)>height*.07
        }
    }
    fun candidate(screen:JSONObject):JSONObject? {
        if(screen.optString("package")!="com.mobile.legends" || GameInterruptionDismissal.foregroundInvitation(screen)) return null
        val nodes=screen.optJSONArray("nodes") ?: return null
        if(!announcement(nodes,screen.optInt("width"),screen.optInt("height"))) return null
        val node=(0 until nodes.length()).map {nodes.getJSONObject(it)}.singleOrNull {
            it.optString("id")=="shape.promotion-close" && it.optString("source")=="local-shape" &&
                it.optDouble("shapeScore")>=.82 && it.optBoolean("enabled",true)
        } ?: return null
        return JSONObject().put("id",node.getString("id"))
    }
}
