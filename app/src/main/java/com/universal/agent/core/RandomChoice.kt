package com.universal.agent.core

import java.text.Normalizer
import java.util.Locale
import kotlin.random.Random

/** Offline choices for informal use. Runs only when a submitted request is evaluated. */
internal object RandomChoice {
    private val tr=Locale.forLanguageTag("tr")
    private val header=Regex("""(?:kura cek|listeden (?:isim|birini) sec|rastgele isim sec|takimlara ayir|\d{1,2} takima ayir|rastgele sayi sec)""")
    private val range=Regex("""(-?\d{1,9}) *(?:ile|\.\.|ve) *(-?\d{1,9})""")
    private val natural=Regex("""(-?\d{1,9}) (?:ile|ve) (-?\d{1,9}) arasinda(?: rastgele)? (?:bir )?sayi sec""")
    private val separator=Regex("""[,;\r\n]""")
    private fun fold(s:String)=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex("[ \t]+")," ")
    fun isRequest(input:String):Boolean{
        val s=fold(input.take(150))
        if(natural.matches(s.trimEnd('!','?','.')))return true
        val m=header.find(s) ?: return false
        return m.range.first==0 && (m.range.last==s.lastIndex || s[m.range.last+1] in ": ?!.\n")
    }
    fun draw(input:String,random:Random=Random.Default):String?{
        if(input.length>2000 || input.any{it.isISOControl() && it !in "\r\n\t"})return null
        val s=input.trim()
        natural.matchEntire(fold(s).trimEnd('?','!','.'))?.let{
            return chooseNumber(it.groupValues[1],it.groupValues[2],random)
        }
        val colon=s.indexOf(':')
        if(colon<1)return null
        val head=fold(s.substring(0,colon))
        if(!header.matches(head))return null
        val payload=s.substring(colon+1).trim()
        if(head=="rastgele sayi sec"){
            val (from,to)=range.matchEntire(fold(payload).trimEnd('?','!','.'))?.destructured ?: return null
            return chooseNumber(from,to,random)
        }
        val teams:Int
        val list:String
        if(head=="takimlara ayir"){
            val i=payload.indexOf('|')
            if(i<1)return null
            teams=payload.substring(0,i).trim().toIntOrNull()?.takeIf{it in 2..12} ?: return null
            list=payload.substring(i+1)
        }else if(head.endsWith(" takima ayir")){
            teams=head.substringBefore(' ').toIntOrNull()?.takeIf{it in 2..12} ?: return null
            list=payload
        }else{
            teams=0
            list=payload
        }
        val entries=separator.split(list).map(String::trim).filter(String::isNotEmpty)
        if(entries.size !in 2..60 || entries.any{ it.length>70 || '|' in it ||
                    it.any{char -> Character.getType(char)==Character.FORMAT.toInt()} })return null
        fun identity(s:String)=Normalizer.normalize(s,Normalizer.Form.NFC).lowercase(tr).replace(Regex("[ \t]+")," ")
        if(entries.distinctBy(::identity).size!=entries.size)return null
        if(teams==0)return "Selected: "+entries[random.nextInt(entries.size)]
        if(teams>entries.size)return null
        val groups=List(teams){mutableListOf<String>()}
        entries.shuffled(random).forEachIndexed{idx,name->groups[idx%teams].add(name)}
        return groups.mapIndexed{i,names->"Team "+(i+1)+": "+names.joinToString(", ")}.joinToString("\n")
    }
    private fun chooseNumber(a:String,b:String,random:Random):String?{
        val from=a.toIntOrNull() ?: return null
        val to=b.toIntOrNull() ?: return null
        if(from>to)return null
        return "Selected number: "+random.nextInt(from,to+1)
    }
}
