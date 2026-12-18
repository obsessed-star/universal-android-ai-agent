package com.universal.agent.control

import com.universal.agent.core.RewardShopLayout
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/** Resource downloads have two labeled tracks. Only expose marked items above a full bar. */
internal object RewardResourcePixels {
    private val percent=Regex("""(\d{1,3})\s*%""")
    private data class Tier(val value:Int,val x:Int,val y:Int)

    fun annotate(w:Int,h:Int,pixels:IntArray,nodes:JSONArray) {
        if(h<300 || w<h*1.5) return
        val rows=(0 until nodes.length()).map(nodes::getJSONObject).filter {
            it.optString("source")=="ocr" && it.has("bounds") && !it.optBoolean("focusedLocalText")
        }
        fun header(vararg names:String)=rows.singleOrNull {RewardShopLayout.label(it) in names}?.getJSONArray("bounds")
        val art=header("sanat kaynaklari","art resources") ?: return
        val main=header("ana kaynaklar","main resources","core resources") ?: return
        if(main.getInt(2)>=art.getInt(0) || abs(main.getInt(1)-art.getInt(1))>h*.03 ||
            rows.none {RewardShopLayout.label(it).let {s->("guncelleme" in s && "indir" in s) || ("update" in s && "download" in s)}}) return
        val left=(main.getInt(2)+art.getInt(0))/2
        val tiers=rows.mapNotNull {row->
            val value=percent.matchEntire(row.optString("text").trim())?.groupValues?.get(1)?.toInt() ?: return@mapNotNull null
            val b=row.getJSONArray("bounds")
            val x=(b.getInt(0)+b.getInt(2))/2
            if(x<=left || b.getInt(1)-art.getInt(3) !in (h*.12).toInt()..(h*.24).toInt()) return@mapNotNull null
            Tier(value,x,b.getInt(1))
        }.sortedBy {it.x}
        if(tiers.size !in 2..5 || tiers.last().value!=100 || tiers.first().value<=0 ||
            tiers.maxOf {it.y}-tiers.minOf {it.y}>h*.012 ||
            tiers.zipWithNext().any {(a,b)->a.value>=b.value || b.x-a.x !in (h*.08).toInt()..(h*.19).toInt()}) return
        val line=tiers.map {it.y}.sorted()[tiers.size/2]
        if(line<h*.2 || tiers.last().x+h*.06>=w || tiers.first().x<h*.1) return
        val track=tiers.first().x..tiers.last().x
        val filled=(line-(h*.03).toInt()..line-(h*.01).toInt()).count {y->
            track.count {x->
                val p=pixels[y*w+x];val r=p shr 16 and 255;val g=p shr 8 and 255;val b=p and 255
                r>210 && g>155 && b<160 && r>b*1.3
            }>track.count()*.94
        }
        if(filled<h*.004) return
        for(tier in tiers) {
            // Size and position come from the live row. A badge at the upper right
            // identifies a tile, while the percentage text itself is never a target.
            var l=w;var r=0;var t=h;var bottom=0;var count=0
            for(y in line-(h*.137).toInt()..line-(h*.105).toInt()) {
                for(x in tier.x..tier.x+(h*.055).toInt()) {
                    val p=pixels[y*w+x];val red=p shr 16 and 255;val green=p shr 8 and 255;val blue=p and 255
                    if(red<180 || green>=150 || red<green*1.5 || red<blue*1.25) continue
                    l=minOf(l,x);r=maxOf(r,x);t=minOf(t,y);bottom=maxOf(bottom,y);count++
                }
            }
            val size=r-l+1;val height=bottom-t+1
            if(size !in (h*.011).toInt()..(h*.024).toInt() || height !in (h*.011).toInt()..(h*.024).toInt() ||
                size.toDouble()/height !in .7..1.4 || count<size*height*.45) continue
            val x=(l+r)/2-(h*.037).toInt();val y=(t+bottom)/2+(h*.037).toInt()
            val pad=(h*.018).toInt()
            nodes.put(JSONObject().put("id","shape.resource-tier.${tier.value}").put("source","local-shape")
                .put("description","Marked resource milestone ${tier.value}%").put("rewardResourceTier",tier.value)
                .put("bounds",JSONArray(listOf(x-pad,y-pad,x+pad,y+pad))))
        }
    }
}
