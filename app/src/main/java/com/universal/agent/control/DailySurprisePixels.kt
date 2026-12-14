package com.universal.agent.control

import com.universal.agent.core.RewardShopLayout
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

/** Full MLBB frames only. Derive both targets from current labels, edges and badges. */
internal object DailySurprisePixels {
    const val BANNER="shape.upper-event-banner"
    const val CHEST="shape.daily-surprise"

    fun annotate(w:Int,h:Int,pixels:IntArray,nodes:JSONArray,dailyTitles:Set<String> = setOf("gunluk surpriz","daily surprise")) {
        if(h<360 || w<h*1.5 || pixels.size!=w*h) return
        val rows=(0 until nodes.length()).map(nodes::getJSONObject).filter {
            it.optString("source")=="ocr" && !it.optBoolean("focusedLocalText") && it.has("bounds")
        }
        fun route(label:String)=rows.singleOrNull {it.optString("rewardLobbyRoute")==label}
        val shop=route("Mağaza")
        val events=route("Etkinlikler")
        fun expose(id:String,x:Int,y:Int,r:Int) {
            nodes.put(JSONObject().put("source","local-shape").put("id",id).put("attentionBadge",true)
                .put("description",if(id==BANNER) "Upper event banner" else "Daily Surprise")
                .put("bounds",JSONArray(listOf(x-r,y-r,x+r,y+r))))
        }
        if(shop!=null && events!=null) {
            val b=shop.getJSONArray("bounds")
            val gap=events.getJSONArray("bounds").getInt(1)-b.getInt(1)
            val card=upperCard(w,h,pixels,(b.getInt(0)+b.getInt(2))/2,b.getInt(1),gap) ?: return
            val marked=badge(w,h,pixels,card.right,card.top)
            events.put("upperBannerBadge",marked)
            if(marked) expose(BANNER,(card.left+card.right)/2,(card.top+card.bottom)/2,(card.bottom-card.top)/4)
            return
        }
        fun entry(vararg labels:String)=rows.singleOrNull {RewardShopLayout.label(it) in labels}
        val daily=rows.singleOrNull {RewardShopLayout.label(it) in dailyTitles} ?: return
        val total=entry("toplam oduller","total rewards") ?: return
        val premium=entry("premium tedarik","premium supply") ?: return
        fun mid(n:JSONObject,i:Int)=n.getJSONArray("bounds").let {(it.getInt(i)+it.getInt(i+2))/2}
        val x=mid(daily,0);val y=mid(daily,1)
        val gap=(mid(premium,1)-mid(total,1))/2
        if(gap !in (h*.11).toInt()..(h*.2).toInt() || abs(mid(total,1)+gap-y)>gap*.13 ||
            x !in (w*.12).toInt()..(w*.31).toInt() || y !in (h*.3).toInt()..(h*.72).toInt() ||
            listOf(total,premium).any {abs(mid(it,0)-x)>gap*.16}) return
        val cy=y-(gap*.36).roundToInt()
        val pad=(gap*.17).roundToInt()
        var gold=0
        for(py in cy-pad..cy+pad) for(px in x-pad..x+pad) {
            val p=pixels[py*w+px];val r=p shr 16 and 255;val g=p shr 8 and 255;val b=p and 255
            if(r>165 && g>130 && r>b*1.15 && g>b*1.08) gold++
        }
        if(gold<pad*pad*.36) return
        val marked=badge(w,h,pixels,x+gap/4,cy-gap/5)
        daily.put("dailySurpriseBadge",marked)
        if(marked) expose(CHEST,x,cy,pad/2)
    }

    // A compact red component near the top-right corner, never a red stripe or a text label.
    private fun badge(w:Int,h:Int,p:IntArray,cx:Int,cy:Int):Boolean {
        val radius=(h*.019).roundToInt()
        if(cx-radius<0 || cx+radius>=w || cy-radius<0 || cy+radius>=h) return false
        var l=w;var t=h;var r=0;var b=0;var count=0
        for(y in cy-radius..cy+radius) for(x in cx-radius..cx+radius) {
            val pixel=p[y*w+x];val red=pixel shr 16 and 255;val green=pixel shr 8 and 255;val blue=pixel and 255
            if(red<178 || green>=150 || red<green*1.5 || red<blue*1.25) continue
            count++;l=minOf(l,x);r=maxOf(r,x);t=minOf(t,y);b=maxOf(b,y)
        }
        val bw=r-l+1;val bh=b-t+1
        return minOf(bw,bh)>=h*.009 && maxOf(bw,bh)<=h*.024 && bw.toDouble()/bh in .72..1.38 &&
            count.toDouble()/(bw*bh) in 0.50..0.94
    }

    private data class Card(val left:Int,val top:Int,val right:Int,val bottom:Int)
    private fun upperCard(w:Int,h:Int,p:IntArray,x:Int,y:Int,gap:Int):Card? {
        if(gap !in (h*.08).toInt()..(h*.14).toInt()) return null
        val d=(h*.002).toInt().coerceAtLeast(1)
        val from=x-gap/5;val to=x+gap*7/5
        if(x-gap<=d || x+2*gap+d>=w || y-3*gap<d || y>=h-d) return null
        fun edge(a:Int,b:Int):Boolean {
            val first=p[a];val second=p[b]
            return abs((first and 255)-(second and 255))>26 ||
                abs((first shr 8 and 255)-(second shr 8 and 255))>26 ||
                abs((first shr 16 and 255)-(second shr 16 and 255))>26
        }
        val lines=mutableListOf<Int>()
        for(py in y-3*gap..y-gap/2) {
            if((from..to step 3).count {edge((py-d)*w+it,(py+d)*w+it)}>(to-from)*.27 &&
                (lines.isEmpty() || py-lines.last()>gap*.09)) lines.add(py)
        }
        // The two cards share side edges and height. Reject a lone ad or an ambiguous stack.
        val upper=lines.filter {y-it in (gap*2.25).toInt()..(gap*2.8).toInt()}.singleOrNull() ?: return null
        val bottom=lines.singleOrNull {it-upper in (gap*.62).toInt()..(gap*.85).toInt()} ?: return null
        val second=lines.singleOrNull {it-bottom in (gap*.10).toInt()..(gap*.31).toInt()} ?: return null
        val height=bottom-upper
        if(lines.none {abs(it-second-height)<gap*.08}) return null
        fun side(px:Int)=listOf(upper,second).all {top->
            (top+height/6..top+height*5/6).count {edge(it*w+px-d,it*w+px+d)}>height*.45
        }
        val left=(x-gap*3/5..x-gap/6).firstOrNull(::side) ?: return null
        val right=(x+gap*19/10 downTo x+gap*3/2).firstOrNull(::side) ?: return null
        if(right-left !in (height*2.35).toInt()..(height*3.2).toInt()) return null
        return Card(left,upper,right,bottom)
    }
}
