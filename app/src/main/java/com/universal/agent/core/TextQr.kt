package com.universal.agent.core

import java.util.Locale

internal object TextQr {
    private val tr=Locale.forLanguageTag("tr")
    private val head=Regex("""(?:metin|yazi) qr(?: kodu?| kdu)? (?:yap|olustur|uret|hazirla)|(?:bu |su )?(?:metni|yaziyi) (?:qr(?: koduna| koda)?|kare ?koda) (?:cevir|cevirir misin)|qr metni""")
    fun isRequest(s:String):Boolean {
        val colon=s.indexOf(':')
        if(colon !in 1..80)return false
        val prefix=LocalSpelling.fold(s.substring(0,colon).trim().lowercase(tr)).replace(Regex(" +")," ").removePrefix("lutfen ")
        return head.matches(prefix)
    }
    fun payload(s:String):String?{
        if(s.length>620||!isRequest(s))return null
        val literal=s.substring(s.indexOf(':')+1).trim().replace("\r\n","\n")
        if(literal.any{(it.isISOControl()&&it!='\n'&&it!='\t')||Character.getType(it)==Character.FORMAT.toInt()})return null
        return literal.takeIf{it.isNotBlank()&& Charsets.UTF_8.newEncoder().canEncode(it)&&it.toByteArray(Charsets.UTF_8).size<=480}
    }
}