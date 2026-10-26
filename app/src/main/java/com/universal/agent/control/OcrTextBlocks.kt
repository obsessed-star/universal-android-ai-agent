package com.universal.agent.control

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/** Preserve dense OCR paragraphs; a text block is not proof of a clickable button. */
object OcrTextBlocks {
    data class Line(val text:String,val left:Int,val top:Int,val right:Int,val bottom:Int)
    fun rows(blocks:List<List<Line>>):JSONArray {
        val observed=blocks.flatMap { lines ->
            val valid=lines.filter {it.text.isNotBlank() && it.right>it.left && it.bottom>it.top}.sortedBy {it.top}
            val height=valid.map {it.bottom-it.top}.sorted().let {if(it.isEmpty()) 1 else it[it.size/2]}
            val dense=valid.size in 2..6 && valid.sumOf {it.text.length}<180 &&
                valid.zipWithNext().all {(a,b)-> abs(a.left-b.left)<=maxOf(20,height) && b.top-a.bottom in -height..(height*1.5).toInt()}
            if(dense) listOf(Pair(Line(valid.joinToString(" ") {it.text.trim()},valid.minOf {it.left},valid.minOf {it.top},valid.maxOf {it.right},valid.maxOf {it.bottom}),valid.size))
            else valid.map {Pair(it,1)}
        }.sortedWith(compareBy({it.first.top},{it.first.left})).toMutableList()
        // ML Kit sometimes splits one paragraph into several blocks. Rejoin only
        // uniquely adjacent, aligned text; retain isolated action captions/counters.
        val standalone=Regex("(?:al|alın|topla|hepsini a[lil]|tümünü al|claim(?: all)?|collect(?: all)?|git|go|enter|görevler|tasks|tamam|ok|\\d[\\d /.,%:]*)",RegexOption.IGNORE_CASE)
        var index=0
        while(index<observed.size) {
            val (a,count)=observed[index];val lineHeight=(a.bottom-a.top).toDouble()/count
            val candidates=observed.indices.filter {j->
                if(j==index) false else {
                    val (b,n)=observed[j];val otherHeight=(b.bottom-b.top).toDouble()/n
                    b.top>=a.bottom && b.top-a.bottom<=minOf(lineHeight,otherHeight)*.6 &&
                        abs(a.left-b.left)<=minOf(lineHeight,otherHeight)*.65 &&
                        maxOf(lineHeight,otherHeight)<=minOf(lineHeight,otherHeight)*1.55 && count+n<=6 &&
                        a.text.length+b.text.length<180 && !standalone.matches(a.text.trim()) && !standalone.matches(b.text.trim())
                }
            }
            if(candidates.size==1) {
                val j=candidates.single();val (b,n)=observed[j]
                observed[index]=Pair(Line(a.text+" "+b.text,minOf(a.left,b.left),a.top,maxOf(a.right,b.right),b.bottom),count+n)
                observed.removeAt(j)
            } else index++
        }
        val occurrences=mutableMapOf<String,Int>()
        return JSONArray().also {rows -> observed.take(80).forEach {(line,count)->
            val text=line.text.trim().take(200)
            val hash=Integer.toUnsignedString(text.hashCode(),16)
            val occurrence=occurrences.getOrDefault(hash,0);occurrences[hash]=occurrence+1
            val id="ocr.$hash.$occurrence"
            rows.put(JSONObject().put("id",id).put("actionId",id).put("text",text).put("description","")
                .put("source","ocr").put("viewId","").put("clickable",false).put("editable",false).put("password",false)
                .put("ocrLineCount",count).put("bounds",JSONArray(listOf(line.left,line.top,line.right,line.bottom))))
        }}
    }
}
