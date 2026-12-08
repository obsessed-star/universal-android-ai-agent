package com.universal.agent.core

import java.text.Normalizer
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** Close only a locally observed MLBB announcement, not its Go or dimmed background menus. */
object PromotionDismissal {
    private val promotionalCaption=Regex(
        """\b(?:sinematik\s+tanitimi|resmi\s+fragman|canli\s+yayin\s+zamani|canli\s+yayini\s+program\s+listesi|cinematic\s+(?:trailer|teaser)|official\s+trailer|livestream\s+schedule)\b"""
    )
    private fun isPromotionCaption(text:String):Boolean {
        if(OcrCaptionIdentity.similar(text,"Şimdi Oyunda")) return true
        val folded=Normalizer.normalize(text.lowercase(Locale.ROOT),Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"),"").replace('ı','i')
        return promotionalCaption.containsMatchIn(folded)
    }

    fun announcement(nodes:JSONArray,width:Int,height:Int):Boolean {
        val rows=(0 until nodes.length()).map {nodes.getJSONObject(it)}
        if(width<=0 || height<=0 || rows.any {it.optBoolean("password") || it.optBoolean("editable")}) return false
        val roots=setOf("mağaza","etkinlikler")
        if(rows.count {n->n.optString("text").trim().lowercase(java.util.Locale.ROOT) in roots &&
            n.optJSONArray("bounds")?.optInt(0, width)?.let {it<width*.2}==true}<2) return false
        return rows.any {n->val b=n.optJSONArray("bounds")
            isPromotionCaption(n.optString("text")) && b!=null &&
                b.getInt(0)>width*.2 && b.getInt(2)<width*.9 &&
                b.getInt(1)>height*.08 && b.getInt(3)-b.getInt(1)>height*.02
        }
    }
    fun headline(screen:JSONObject):String {
        val nodes=screen.optJSONArray("nodes") ?: return ""
        val w=screen.optInt("width");val h=screen.optInt("height")
        return (0 until nodes.length()).map {nodes.getJSONObject(it)}.filter {n->
            val b=n.optJSONArray("bounds")
            val text=n.optString("text")
            b!=null && !n.optBoolean("focusedLocalText") && !n.optBoolean("password") && !n.optBoolean("editable") &&
                b.getInt(0)>w*.2 && b.getInt(1)>h*.1 && b.getInt(1)<h*.9 && b.getInt(3)-b.getInt(1)>h*.03 &&
                text.count {it.isLetter()}>=8 && !isPromotionCaption(text)
        }.sortedByDescending {it.getJSONArray("bounds").getInt(3)-it.getJSONArray("bounds").getInt(1)}
            .firstOrNull()?.optString("text").orEmpty().trim().take(180)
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
