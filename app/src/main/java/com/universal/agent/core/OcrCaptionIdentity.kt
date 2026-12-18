package com.universal.agent.core

/** Read-only catalog aliasing, never action-selector or reward-state resolution. */
object OcrCaptionIdentity {
    private fun text(s:String)=java.text.Normalizer.normalize(s.lowercase(java.util.Locale.ROOT),java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"),"").replace('ı','i').replace(Regex("[^\\p{L}\\p{N}]"),"")
    fun similar(a:String,b:String):Boolean {
        val x=text(a);val y=text(b)
        if(x==y) return true
        if(minOf(x.length,y.length)<8 || Regex("\\d+").findAll(x).map {it.value}.toList()!=Regex("\\d+").findAll(y).map {it.value}.toList()) return false
        // Roman-numbered menus are genuinely distinct even when one glyph apart.
        val roman=Regex("(?:^|\\s)([ivxlcdm]+)$",RegexOption.IGNORE_CASE)
        if(roman.find(a.trim())?.groupValues?.get(1)?.lowercase()!=roman.find(b.trim())?.groupValues?.get(1)?.lowercase()) return false
        val limit=maxOf(1,minOf(x.length,y.length)/5)
        if(kotlin.math.abs(x.length-y.length)>limit) return false
        var previous=IntArray(y.length+1) {it}
        for(i in x.indices) {
            val next=IntArray(y.length+1);next[0]=i+1
            for(j in y.indices) next[j+1]=minOf(next[j]+1,previous[j+1]+1,previous[j]+if(x[i]==y[j]) 0 else 1)
            previous=next
        }
        return previous.last()<=limit
    }
}
