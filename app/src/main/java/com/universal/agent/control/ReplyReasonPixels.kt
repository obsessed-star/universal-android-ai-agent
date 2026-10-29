package com.universal.agent.control

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/** Observe the aligned checkbox column, rather than treating its caption as a button. */
object ReplyReasonPixels {
    private fun fold(s:String)=java.text.Normalizer.normalize(s.lowercase(java.util.Locale.ROOT),java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"),"").replace('ı','i').trim().trimEnd('.')
    private val captions=listOf("bekle, ben davet edeyim","1 dakikaya geliyorum","uzgunum, su anda musait degilim","uzgunum, cikmak uzereyim")
    private data class Box(val l:Int,val t:Int,val r:Int,val b:Int,val selected:Boolean) {val x get()=(l+r)/2}
    fun annotate(w:Int,h:Int,pixels:IntArray,nodes:JSONArray) {
        val rows=(0 until nodes.length()).map {nodes.getJSONObject(it)}
        if(rows.any {it.optBoolean("editable") || it.optBoolean("password")}) return
        rows.singleOrNull {fold(it.optString("text"))=="ret nedeni"}?.optJSONArray("bounds") ?: return
        val labels=captions.map {caption->rows.singleOrNull {fold(it.optString("text"))==caption} ?: return}
        if(labels.any {it.optJSONArray("bounds")==null}) return
        // Heading OCR height fluctuates while the checkbox column is stationary.
        val size=labels.map {it.getJSONArray("bounds").let {b->b.getInt(3)-b.getInt(1)}}.sorted()[labels.size/2]
        if(size !in 12..h/8) return
        val left=labels.minOf {it.getJSONArray("bounds").getInt(0)}
        val boxes=labels.map {label->
            val b=label.getJSONArray("bounds");val cy=(b.getInt(1)+b.getInt(3))/2
            find(w,h,pixels,(left-size*8).coerceAtLeast(0),(left-size*1.5).toInt(),cy,size) ?: return
        }
        if(boxes.maxOf {it.x}-boxes.minOf {it.x}>size*.35) return
        val box=boxes.last()
        nodes.put(JSONObject().put("id","shape.reply-leaving-reason").put("source","local-shape")
            .put("text",labels.last().getString("text")).put("replyReasonCheckbox",true)
            .put("replyReasonTone",if(box.selected) "selected" else "unselected")
            .put("bounds",JSONArray(listOf(box.l,box.t,box.r+1,box.b+1))))
    }
    private fun find(w:Int,h:Int,pixels:IntArray,left:Int,right:Int,cy:Int,size:Int):Box? {
        val top=(cy-size).coerceAtLeast(0);val bottom=(cy+size).coerceAtMost(h)
        if(right<=left || right+5>=w || bottom<=top) return null
        val rw=right-left;val rh=bottom-top
        val found=mutableListOf<Box>()
        for(selected in listOf(false,true)) {
            val mask=BooleanArray(rw*rh) {i->
                val y=top+i/rw;val p=pixels[y*w+left+i%rw];val ref=pixels[y*w+right+5]
                val r=(p ushr 16) and 255;val g=(p ushr 8) and 255;val b=p and 255
                if(selected) r>=65 && g>=140 && b>=170 && b>r*1.2 else
                    r<45 && b<145 && ((ref ushr 8) and 255)-g>=8 && (ref and 255)-b>=12
            }
            // The dark check splits its diamond into disconnected pieces in the
            // upper rows. Require the entire narrow row crop to form one compact
            // box; four independently observed rows must then share the column.
            val points=mask.indices.filter {mask[it]}
            if(points.isEmpty()) continue
            val l=points.minOf {it%rw};val r=points.maxOf {it%rw}
            val t=points.minOf {it/rw};val b=points.maxOf {it/rw}
            val bw=r-l+1;val bh=b-t+1;val fill=points.size.toDouble()/(bw*bh)
            if(bw in size..size*2 && bh>=size*.75 && bh<=size*2 && bw.toDouble()/bh in .7..1.9 &&
                abs(top+(t+b)/2-cy)<size*.65 && fill in (if(selected) .12 else .22).. .85)
                found.add(Box(left+l,top+t,left+r,top+b,selected))
        }
        return found.singleOrNull()
    }
}
