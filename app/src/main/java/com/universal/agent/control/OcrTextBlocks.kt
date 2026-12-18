package com.universal.agent.control

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/** Preserve dense OCR paragraphs; a text block is not proof of a clickable button. */
object OcrTextBlocks {
    data class Line(val text:String,val left:Int,val top:Int,val right:Int,val bottom:Int)
    private data class Row(val line:Line,val count:Int,val firstLine:String)
    fun rows(blocks:List<List<Line>>):JSONArray {
        val standalone=Regex("(?:al|alın|topla|hepsini a[lil]|tümünü al|claim(?: all)?|collect(?: all)?|git|go|enter|görevler|tasks|tamam|ok|\\d[\\d /.,%:]*)",RegexOption.IGNORE_CASE)
        fun dense(lines:List<Line>):Boolean {
            val height=lines.map {it.bottom-it.top}.sorted().let {if(it.isEmpty()) 1 else it[it.size/2]}
            return lines.size in 2..6 && lines.sumOf {it.text.length}<180 &&
                lines.zipWithNext().all {(a,b)->abs(a.left-b.left)<=maxOf(20,height) && b.top-a.bottom in -height..(height*1.5).toInt()}
        }
        val paragraphs=blocks.map {lines->lines.filter {it.text.isNotBlank() && it.right>it.left && it.bottom>it.top}.sortedBy {it.top}.toMutableList()}
        // An OCR block can omit a detached part of its first line (for example
        // the year beside an event name). Attach only a unique adjacent fragment
        // on that same line before flattening the paragraph's text.
        for(fragmentIndex in paragraphs.indices) {
            val fragment=paragraphs[fragmentIndex].singleOrNull() ?: continue
            if(!fragment.text.any(Char::isLetter) || standalone.matches(fragment.text.trim())) continue
            val matches=paragraphs.indices.filter {index->
                val paragraph=paragraphs[index]
                if(index==fragmentIndex || !dense(paragraph)) false else {
                    val first=paragraph.first();val fh=fragment.bottom-fragment.top;val ph=first.bottom-first.top
                    val gap=if(fragment.left>=first.left) fragment.left-first.right else first.left-fragment.right
                    !standalone.matches(first.text.trim()) && maxOf(fh,ph)<=minOf(fh,ph)*1.8 &&
                        abs((fragment.top+fragment.bottom)-(first.top+first.bottom))<=maxOf(fh,ph)*.7 &&
                        gap>=-minOf(fh,ph)*.15 && gap<=maxOf(fh,ph)*1.25
                }
            }
            if(matches.size!=1) continue
            val paragraph=paragraphs[matches.single()];val first=paragraph.first()
            val text=if(fragment.left<first.left) fragment.text+" "+first.text else first.text+" "+fragment.text
            paragraph[0]=Line(text,minOf(first.left,fragment.left),minOf(first.top,fragment.top),maxOf(first.right,fragment.right),maxOf(first.bottom,fragment.bottom))
            paragraphs[fragmentIndex].clear()
        }
        val observed=paragraphs.flatMap { lines ->
            val valid=lines.filter {it.text.isNotBlank() && it.right>it.left && it.bottom>it.top}.sortedBy {it.top}
            if(dense(valid)) listOf(Row(Line(valid.joinToString(" ") {it.text.trim()},valid.minOf {it.left},valid.minOf {it.top},valid.maxOf {it.right},valid.maxOf {it.bottom}),valid.size,valid.first().text.trim()))
            else valid.map {Row(it,1,it.text.trim())}
        }.sortedWith(compareBy({it.line.top},{it.line.left})).toMutableList()
        // ML Kit sometimes splits one paragraph into several blocks. Rejoin only
        // uniquely adjacent, aligned text; retain isolated action captions/counters.
        var index=0
        while(index<observed.size) {
            val (a,count,firstLine)=observed[index];val lineHeight=(a.bottom-a.top).toDouble()/count
            val candidates=observed.indices.filter {j->
                if(j==index) false else {
                    val (b,n)=observed[j];val otherHeight=(b.bottom-b.top).toDouble()/n
                    b.top>a.top+minOf(lineHeight,otherHeight)*.5 &&
                        b.bottom>a.bottom+minOf(lineHeight,otherHeight)*.5 &&
                        b.top-a.bottom>=-minOf(lineHeight,otherHeight)*.5 && b.top-a.bottom<=minOf(lineHeight,otherHeight)*.6 &&
                        abs(a.left-b.left)<=minOf(lineHeight,otherHeight)*.65 &&
                        maxOf(lineHeight,otherHeight)<=minOf(lineHeight,otherHeight)*1.8 && count+n<=6 &&
                        a.text.length+b.text.length<180 && !standalone.matches(a.text.trim()) && !standalone.matches(b.text.trim())
                }
            }
            if(candidates.size==1) {
                val j=candidates.single();val (b,n)=observed[j]
                observed[index]=Row(Line(a.text+" "+b.text,minOf(a.left,b.left),a.top,maxOf(a.right,b.right),b.bottom),count+n,firstLine)
                observed.removeAt(j)
            } else index++
        }
        val occurrences=mutableMapOf<String,Int>()
        return JSONArray().also {rows -> observed.take(80).forEach {(line,count,firstLine)->
            val text=line.text.trim().take(200)
            val hash=Integer.toUnsignedString(text.hashCode(),16)
            val occurrence=occurrences.getOrDefault(hash,0);occurrences[hash]=occurrence+1
            val id="ocr.$hash.$occurrence"
            rows.put(JSONObject().put("id",id).put("actionId",id).put("text",text).put("description","")
                .put("source","ocr").put("viewId","").put("clickable",false).put("editable",false).put("password",false)
                .put("ocrLineCount",count).put("ocrFirstLine",firstLine.take(200))
                .put("bounds",JSONArray(listOf(line.left,line.top,line.right,line.bottom))))
        }}
    }
}
