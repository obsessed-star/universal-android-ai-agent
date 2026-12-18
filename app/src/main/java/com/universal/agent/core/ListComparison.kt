package com.universal.agent.core

import java.text.Normalizer
import java.util.Locale

/** Set comparison on literal input. No synonym guessing, executing text, or external access. */
internal object ListComparison {
    private enum class Mode { ALL, MISSING, COMMON }
    private val tr=Locale.forLanguageTag("tr")
    private val fields=mapOf(
        Mode.ALL to Regex("""(?:(?:iki )?listeleri|iki listeyi|listeyi) karsilastir|liste farkini goster"""),
        Mode.MISSING to Regex("""eksikleri (?:bul|goster)|eksik kalemleri bul"""),
        Mode.COMMON to Regex("""ortak maddeleri (?:bul|goster)|ortak olanlari goster""")
    )
    private val divider=Regex(""";|\r?\n|,(?![0-9])""")
    private val bullet=Regex("""^(?:[•\-*]|\d{1,2}[.)]) +""")
    private val whitespace=Regex("""[\p{Zs}\t]+""")
    private fun foldHeader(s:String)=LocalSpelling.fold(s.trim().lowercase(tr)).replace(whitespace," ")

    fun isRequest(input:String):Boolean {
        val header=foldHeader(input.take(100))
        return fields.values.any { pattern ->
            val m=pattern.find(header) ?: return@any false
            m.range.first==0 && (m.range.last==header.lastIndex || header[m.range.last+1] in ": ?!.\n")
        }
    }

    private fun entries(raw:String):LinkedHashMap<String,String>? {
        if(raw.trim()=="[]")return linkedMapOf()
        val values=divider.split(raw).map{it.trim()}.filter{it.isNotEmpty()}
        if(values.size !in 1..60)return null
        val entries=linkedMapOf<String,String>()
        for(entry in values){
            val shown=bullet.replaceFirst(entry,"").trim()
            if(shown.isEmpty() || shown.length>95)return null
            if(shown.any{Character.getType(it)==Character.FORMAT.toInt()})return null
            val id=Normalizer.normalize(shown,Normalizer.Form.NFC).lowercase(tr).replace(whitespace," ")
            entries.putIfAbsent(id,shown)
        }
        return entries
    }

    fun compare(input:String):String? {
        if(input.length>2350 || input.any{it.isISOControl() && it !in "\r\n\t"})return null
        val split=input.indexOf(':')
        if(split<1)return null
        val mode=fields.entries.singleOrNull{it.value.matches(foldHeader(input.substring(0,split)))}?.key ?: return null
        val halves=input.substring(split+1).split('|')
        if(halves.size!=2)return null
        val a=entries(halves[0]) ?: return null
        val b=entries(halves[1]) ?: return null
        val onlyA=a.filterKeys{it !in b}.values
        val onlyB=b.filterKeys{it !in a}.values
        val common=a.filterKeys{it in b}.values
        fun block(label:String, values:Collection<String>)=if(values.isEmpty()) "$label: None"
            else "$label:\n"+values.joinToString("\n"){"• "+it}
        return when(mode) {
            Mode.MISSING -> block("Missing from the second list",onlyA)
            Mode.COMMON -> block("In both lists",common)
            Mode.ALL -> listOf(block("Only in the first list",onlyA),block("Only in the second list",onlyB),
                block("In both lists",common)).joinToString("\n\n")
        }
    }
}
