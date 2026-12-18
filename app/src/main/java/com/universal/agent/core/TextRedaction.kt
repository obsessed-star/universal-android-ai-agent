package com.universal.agent.core

import java.util.Locale

/** Masks only recognized patterns in typed text; output is never assumed anonymized. */
internal object TextRedaction {
    data class Result(val text:String,val emails:Int,val phones:Int,val ibans:Int)
    private val tr=Locale.forLanguageTag("tr")
    private val header=Regex("""(?:kisisel bilgileri|iletisim bilgilerini|(?:su |bu )?metni) (?:maskele|gizle)|(?:bilgileri maskele|maskele)|(?:mask|redact) (?:my |the )?(?:contact (?:details|information)|personal (?:details|information)|phone numbers and email addresses)""")
    private val email=Regex("""(?<![\p{L}\p{N}._%+\-])[\p{L}\p{N}._%+\-]{1,80}@(?:[\p{L}\p{N}](?:[\p{L}\p{N}\-]{0,62})\.){1,8}[\p{L}]{2,30}(?![\p{L}\p{N}_\-])""")
    private val iban=Regex("""(?i)(?<![\p{L}\p{N}])TR(?:[ \u00a0\-]?[0-9]){24}(?![0-9])""")
    private val trPhone=Regex("""(?<![\p{L}\p{N}+])(?:\+90[ .\u00a0\u202f\-]{0,3}|0[ .\u00a0\u202f\-]{0,3})(?:[2-58][0-9]{2}|\([2-58][0-9]{2}\))[ .\u00a0\u202f\-]{0,3}[0-9]{3}[ .\u00a0\u202f\-]{0,3}[0-9]{2}[ .\u00a0\u202f\-]{0,3}[0-9]{2}(?![0-9])""")
    private val intlPhone=Regex("""(?<![\p{L}\p{N}+])\+[1-9](?:[ .()\u00a0\u202f\-]{0,3}[0-9]){7,14}(?![0-9])""")
    private val labeledTr=Regex("""(?i)\b((?:tel(?:efon)?|gsm)[ .]*[:=][ ]*)([2-58][0-9]{2}[- .]*[0-9]{3}[- .]*[0-9]{2}[- .]*[0-9]{2})(?![0-9])""")
    private fun fold(s:String)=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex("[ \t]+")," ")
    fun isRequest(input:String):Boolean{
        val s=fold(input.take(100))
        val m=header.find(s) ?: return false
        return m.range.first==0 && (m.range.last==s.lastIndex || s[m.range.last+1] in ": ?!.\n")
    }
    fun mask(input:String):Result?{
        if(input.length>2600 || input.any{it.isISOControl() && it !in "\r\n\t"})return null
        val colon=input.indexOf(':')
        if(colon<1 || !header.matches(fold(input.substring(0,colon))))return null
        val text=input.substring(colon+1).trim()
        if(text.isEmpty())return null
        var emails=0;var phones=0;var ibans=0
        val clean=iban.replace(text){ibans++; "[IBAN]"}
            .let{ email.replace(it){emails++; "[EMAIL]"} }
            .let{ trPhone.replace(it){phones++; "[PHONE]"} }
            .let{ intlPhone.replace(it){phones++; "[PHONE]"} }
            .let{ labeledTr.replace(it){hit->phones++;hit.groupValues[1]+"[PHONE]"} }
        return Result(clean,emails,phones,ibans)
    }
}
