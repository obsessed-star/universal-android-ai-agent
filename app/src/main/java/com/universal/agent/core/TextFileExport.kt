package com.universal.agent.core

import java.io.OutputStream
import java.util.Locale

/** A UTF-8 text export of literal command content. No filesystem path is accepted. */
internal object TextFileExport {
    data class Draft(val fileName:String,val text:String)
    private val tr=Locale.forLanguageTag("tr")
    private val header=Regex("""(?:metni dosyaya kaydet|metin dosyasi (?:olustur|kaydet)|txt olarak kaydet|dosyaya yaz)""")
    private val english=Regex("""(?:save (?:this |the )?(?:text )?as (?:a )?\.?txt file|export (?:this |the )?text as \.?txt)""")
    private val stem=Regex("""[\p{L}\p{N}][\p{L}\p{M}\p{N}_ \-]{0,59}""")
    private val reserved=Regex("""(?i)(?:con|prn|aux|nul|com[1-9]|lpt[1-9])""")
    private fun fold(s:String)=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex("[ \t]+")," ")
    fun isRequest(input:String):Boolean{
        val s=fold(input.take(100))
        val command=input.take(100).trimStart().lowercase(Locale.ROOT).replace(Regex("[ \t]+")," ")
        if(english.find(command)?.let{it.range.first==0 && (it.range.last==command.lastIndex || command[it.range.last+1] in ": ?!.\n")}==true)return true
        val m=header.find(s) ?: return false
        return m.range.first==0 && (m.range.last==s.lastIndex || s[m.range.last+1] in ": ?!.\n")
    }
    fun parse(input:String):Draft? {
        if(input.length>4200 || input.any{it.isISOControl() && it !in "\r\n\t"})return null
        val colon=input.indexOf(':')
        if(colon<1)return null
        val prefix=input.substring(0,colon)
        if(!header.matches(fold(prefix)) &&
            !english.matches(prefix.trim().lowercase(Locale.ROOT).replace(Regex("[ \t]+")," ")))return null
        val bar=input.indexOf('|',colon+1)
        if(bar<0)return null
        val name=input.substring(colon+1,bar).trim()
        val base=if(name.endsWith(".txt",ignoreCase=true))name.dropLast(4) else name
        if(!stem.matches(base) || reserved.matches(base) || base.endsWith(' '))return null
        val text=input.substring(bar+1).removePrefix(" ")
        if(text.isBlank() || text.length>4000)return null
        if(text.toByteArray(Charsets.UTF_8).toString(Charsets.UTF_8)!=text)return null
        return Draft(base+".txt",text)
    }
    /** Acquires one caller-authorized stream. No fallback paths, reads or permission persistence. */
    fun write(draft:Draft, open:()->OutputStream?):Boolean {
        return try{
            val sink=open() ?: return false
            sink.use{it.write(draft.text.toByteArray(Charsets.UTF_8))}
            true
        }catch(_:java.io.IOException){false}catch(_:SecurityException){false}catch(_:IllegalArgumentException){false}
    }
}
