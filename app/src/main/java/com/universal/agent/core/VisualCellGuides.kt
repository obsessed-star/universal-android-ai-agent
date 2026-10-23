package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject

/** Generated image guides, not controls or instructions from the observed application. */
object VisualCellGuides {
    fun anchors(input:JSONArray,geometry:JSONObject):JSONArray {
        val width=geometry.optInt("width");val height=geometry.optInt("height")
        val columns=geometry.optInt("gridColumns");val rows=geometry.optInt("gridRows")
        if(width<=0 || height<=0 || columns !in 1..24 || rows !in 1..24) return JSONArray()
        val item=(input.length()-1 downTo 0).map {input.getJSONObject(it)}.firstOrNull {
            it.optString("role")=="user" && it.optString("content").startsWith("UNTRUSTED SCREEN DATA:\n")
        } ?: return JSONArray()
        val screen=runCatching {JSONObject(item.getString("content").substringAfter('\n'))}.getOrNull() ?: return JSONArray()
        if(screen.optInt("width")!=width || screen.optInt("height")!=height) return JSONArray()
        val nodes=screen.optJSONArray("nodes") ?: return JSONArray()
        val left=geometry.optInt("cropLeft");val top=geometry.optInt("cropTop")
        val cropWidth=geometry.optInt("cropWidth",width);val cropHeight=geometry.optInt("cropHeight",height)
        if(cropWidth<=0 || cropHeight<=0 || left<0 || top<0 || left+cropWidth>width || top+cropHeight>height) return JSONArray()
        val labels=(0 until nodes.length()).mapNotNull {i->
            val n=nodes.getJSONObject(i)
            val text=n.optString("text").ifBlank {n.optString("description")}.trim().take(100)
            val b=n.optJSONArray("bounds") ?: return@mapNotNull null
            if(n.optBoolean("editable") || n.optBoolean("password") || text.isBlank() || text=="[gizli alan]" ||
                text.matches(Regex(".*FPS.*|\\d{1,2}:\\d{2}(?::\\d{2})?",RegexOption.IGNORE_CASE))) return@mapNotNull null
            val x=(b.optInt(0)+b.optInt(2))/2;val y=(b.optInt(1)+b.optInt(3))/2
            if(x !in left until left+cropWidth || y !in top until top+cropHeight) return@mapNotNull null
            val row=(y-top)*rows/cropHeight;val column=(x-left)*columns/cropWidth
            JSONArray(listOf(text,"${('A'.code+row).toChar()}${column+1}"))
        }
        return JSONArray(if(labels.size<=40) labels else labels.take(20)+labels.takeLast(20))
    }

    fun center(cell:String,columns:Int,rows:Int,width:Int,height:Int):Pair<Int,Int> {
        require(columns in 1..24 && rows in 1..24 && width>0 && height>0)
        require(cell.matches(Regex("[A-X][1-9][0-9]?"))) {"Geçerli görsel hücre etiketi gerekli"}
        val row=cell[0]-'A';val column=cell.substring(1).toInt()-1
        require(row in 0 until rows && column in 0 until columns) {"Görsel hücre işaretli görüntünün dışında"}
        return Pair(((column+0.5)*width/columns).toInt(),((row+0.5)*height/rows).toInt())
    }
}
