package com.universal.agent.core

import java.text.Normalizer
import java.util.Locale

internal sealed interface NoteCommand {
    data class Draft(val title:String,val body:String):NoteCommand
    data class Open(val title:String):NoteCommand
    data class Present(val title:String,val mode:Presentation):NoteCommand
    enum class Presentation { LARGE, SPEECH }
    data class Search(val query:String):NoteCommand
    data class Append(val title:String,val body:String):NoteCommand
    data object ListNotes:NoteCommand
    data object Invalid:NoteCommand

    companion object {
        private val tr=Locale.forLanguageTag("tr")
        private val create=Regex("""(?:(?:orbit|zerage|zeroagent) )?not(?:u)? (?:kaydet|ekle|olustur)|not taslagi olustur""")
        private val open=Regex("""(?:(?:orbit|zerage|zeroagent) )?notunu (?:ac|goster)|(?:orbit|zerage|zeroagent) notu ac""")
        private val list=Regex("""(?:orbit|zerage|zeroagent) notlarimi? (?:goster|listele|ac)|(?:orbit|zerage|zeroagent) notlarini (?:goster|listele|ac)""")
        private val big=Regex("""(?:(?:orbit|zerage|zeroagent) )?notunu buyuk (?:yaziyla |puntoda )?(?:ac|goster)""")
        private val audio=Regex("""(?:(?:orbit|zerage|zeroagent) )?notunu sesli oku(?:r musun)?""")
        private val search=Regex("""(?:(?:orbit|zerage|zeroagent) )?notlar(?:da|imda|inda) (?:ara|bul)""")
        private val append=Regex("""(?:(?:orbit|zerage|zeroagent) )?notuna (?:ekle|satir ekle|metin ekle)""")
        private val prefix=Regex("""^(?:(?:orbit|zerage|zeroagent) not(?:larim|larimi|larini|larinda|larimda|larda|una|unu|u)?|notlar(?:da|inda|imda) (?:ara|bul)|notuna (?:ekle|satir ekle|metin ekle)|notunu (?:buyuk|sesli)|not(?:u|unu)? (?:kaydet|ekle|olustur|ac|goster)|not taslagi olustur)(?= |:|[?!.\n]|$)""")
        private val titleRule=Regex("""[\p{L}\p{N}][\p{L}\p{M}\p{N} ._'’\-]{0,59}""")
        fun storageKey(title:String)=Normalizer.normalize(title.trim(),Normalizer.Form.NFC)
            .lowercase(tr).replace(Regex(" +")," ")
        private fun folded(s:String)=LocalSpelling.fold(storageKey(s))
        fun isRequest(s:String)=prefix.containsMatchIn(folded(s.trimStart().take(100)))
        fun parse(input:String):NoteCommand? {
            if(!isRequest(input))return null
            if(input.length>1550 || input.any { it.isISOControl() && it !in "\r\n\t" })return Invalid
            val s=input.trim()
            val split=s.indexOf(':')
            if(split<0)return if(list.matches(folded(s.trimEnd('?','!','.').trimEnd()))) ListNotes else Invalid
            val command=folded(s.substring(0,split))
            val rest=s.substring(split+1).trim()
            if(big.matches(command) || audio.matches(command)){
                if(!titleRule.matches(rest))return Invalid
                return Present(rest,if(big.matches(command))Presentation.LARGE else Presentation.SPEECH)
            }
            if(open.matches(command))return if(titleRule.matches(rest))Open(rest) else Invalid
            if(search.matches(command))return if(rest.length in 1..80 && rest.none(Char::isISOControl))Search(rest) else Invalid
            val addToExisting=append.matches(command)
            if(!addToExisting && !create.matches(command))return Invalid
            val i=rest.indexOf('|')
            if(i<1)return Invalid
            val title=rest.substring(0,i).trim()
            val body=rest.substring(i+1).trim()
            if(!titleRule.matches(title) || body.length !in 1..1200)return Invalid
            return if(addToExisting)Append(title,body) else Draft(title,body)
        }
    }
}
