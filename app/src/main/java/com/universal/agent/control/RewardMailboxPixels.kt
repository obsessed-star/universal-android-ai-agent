package com.universal.agent.control

import com.universal.agent.core.ExitConfirmationDismissal
import com.universal.agent.core.GameInterruptionDismissal
import com.universal.agent.core.OcrCaptionIdentity
import com.universal.agent.core.PromotionDismissal
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** OCR leaves the unlabeled envelope out of the lobby toolbar. Recover its observed shape. */
object RewardMailboxPixels {
    fun annotate(width:Int,height:Int,pixels:IntArray,nodes:JSONArray) {
        if(width<800 || height<360) return
        val rows=(0 until nodes.length()).map(nodes::getJSONObject)
        val roots=listOf("Mağaza","Etkinlikler")
        if(roots.any {root->rows.none {
            OcrCaptionIdentity.similar(it.optString("text"),root) &&
                (it.optJSONArray("bounds")?.optInt(2,width) ?: width)<width*.18
        }}) return
        val screen=JSONObject().put("package","com.mobile.legends").put("nodes",nodes)
        if(PromotionDismissal.announcement(nodes,width,height) || GameInterruptionDismissal.foregroundInvitation(screen) ||
            ExitConfirmationDismissal.exitPrompt(screen)) return
        val top=(height*.017).toInt(); val bottom=(height*.091).toInt()
        val left=(width*.74).toInt(); val right=(width*.96).toInt()
        fun pale(x:Int,y:Int):Boolean {
            val pixel=pixels[y*width+x]
            val r=pixel shr 16 and 255; val g=pixel shr 8 and 255; val b=pixel and 255
            return r>100 && g>162 && b>183 && b-r>12
        }
        val candidates=mutableListOf<JSONArray>()
        var column=left
        while(column<right) {
            if((top until bottom).count {pale(column,it)}<height*.007) {
                column++
                continue
            }
            val start=column
            while(column<right && (top until bottom).count {pale(column,it)}>=height*.007) column++
            val end=column-1
            val iconWidth=end-start+1
            if(iconWidth !in (height*.034).toInt()..(height*.064).toInt()) continue
            val filledRows=(top until bottom).filter {y->(start..end).count {x->pale(x,y)}>=iconWidth*.23}
            val y0=filledRows.firstOrNull() ?: continue
            val y1=filledRows.last()
            val iconHeight=y1-y0+1
            if(iconHeight !in (height*.025).toInt()..(height*.047).toInt() || iconWidth.toDouble()/iconHeight !in 1.15..1.65) continue
            fun spot(x:Double,y:Double)=pale(start+(x*(iconWidth-1)).roundToInt(),y0+(y*(iconHeight-1)).roundToInt())
            val edge=listOf(.13,.50,.87)
            if(edge.any {!spot(it,.13) || !spot(it,.94)}) continue
            if(!spot(.11,.51) || !spot(.89,.51) || spot(.43,.48) || spot(.57,.48)) continue
            if(!spot(.50,.63) || !spot(.22,.65) || !spot(.78,.65)) continue
            candidates.add(JSONArray(listOf(start,y0,end+1,y1+1)))
        }
        val observed=candidates.singleOrNull() ?: return
        nodes.put(JSONObject().put("id","shape.reward-mailbox").put("text","Posta").put("source","local-shape")
            .put("bounds",observed)
            .put("attentionBadge",RewardPixels.redBadge(width,height,pixels,observed,sidebar=false)))
    }
}
