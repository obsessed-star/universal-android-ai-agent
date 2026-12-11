package com.universal.agent.control
import org.json.JSONArray
import org.json.JSONObject

/** Shape-derived close candidate beside an observed reply heading; never native state. */
object ReplyClosePixels {
    fun annotate(width:Int,height:Int,pixels:IntArray,nodes:JSONArray) {
        val rows=(0 until nodes.length()).map {nodes.getJSONObject(it)}
        val title=rows.singleOrNull {it.optString("text").trim().lowercase(java.util.Locale.ROOT) in
            setOf("ret nedeni","reddetme nedeni","decline reason","rejection reason")} ?: return
        if(rows.any {it.optBoolean("password") || it.optBoolean("editable")}) return
        val b=title.optJSONArray("bounds") ?: return
        val h=b.getInt(3)-b.getInt(1);if(h !in 12..height/5) return
        val left=(b.getInt(2)+h).coerceAtMost(width);val right=(width*.88).toInt()
        val top=(b.getInt(1)-h).coerceAtLeast(0);val bottom=(b.getInt(3)+h).coerceAtMost(height)
        if(right<=left || bottom<=top) return
        val w=right-left;val ch=bottom-top
        val crop=IntArray(w*ch) {i->pixels[(top+i/w)*width+left+i%w]}
        val icons=CloseIconDetector.find(w,ch,crop,allowWarm=true)
        if(icons.size!=1) return
        val icon=icons.single();val x=left+icon.x;val y=top+icon.y
        if(rows.any {n->n.optString("text").trim().lowercase() in setOf("x","×","✕") &&
            n.optJSONArray("bounds")?.let {q->x in q.getInt(0)-12..q.getInt(2)+12 && y in q.getInt(1)-12..q.getInt(3)+12}==true}) return
        nodes.put(JSONObject().put("id","shape.reply-close").put("text","X").put("description","Local diagonal-X shape beside reply heading")
            .put("source","local-shape").put("shapeScore",icon.score)
            .put("bounds",JSONArray(listOf(x-icon.width/2,y-icon.height/2,x+(icon.width+1)/2,y+(icon.height+1)/2))))
    }
}
