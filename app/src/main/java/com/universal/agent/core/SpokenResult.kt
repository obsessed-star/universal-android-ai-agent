package com.universal.agent.core

import java.util.Locale

/** A two-step, local workflow: calculate first, then read only the computed result. */
internal object SpokenResult {
    private val tr=Locale.forLanguageTag("tr")
    private val prefix=Regex("""^(?:lutfen )?(?:sonucu sesli oku(?:r musun)?|hesapla ve sesli oku)(?=[:\s?!.,]|$)""")
    private val suffix=Regex("""(?:[;,.?!]\s*|\s+)(?:(?:ve|sonra|ardindan) )?(?:sonucu|cevabi|sonucunu) (?:sesli oku(?:r musun)?|sesli soyle)(?: lutfen)?[.!?]*$""")
    private val signal=Regex("""(?:\bsonucu|\bcevabi|\bsonucunu) (?:sesli oku\w*|sesli soyle\w*)\b""")
    private fun normalized(s:String)=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex("[ \t]+")," ")

    fun isRequest(input:String):Boolean {
        val s=normalized(input.take(350))
        return prefix.containsMatchIn(s) || signal.containsMatchIn(s)
    }

    fun calculate(input:String):String? {
        if(input.length>280 || input.any(Char::isISOControl))return null
        val s=normalized(input)
        val inputOnly=if(prefix.containsMatchIn(s)){
            val colon=s.indexOf(':')
            if(colon<=0 || !prefix.matches(s.substring(0,colon).trim()))return null
            s.substring(colon+1).trim()
        }else{
            val ending=suffix.find(s) ?: return null
            s.substring(0,ending.range.first).trimEnd(' ','.',',',';','!','?','-')
        }
        return when{
            LocalShoppingMath.isRequest(inputOnly)->LocalShoppingMath.transform(inputOnly)
            LocalMeasures.isRequest(inputOnly)->LocalMeasures.transform(inputOnly)
            LocalDateMath.isRequest(inputOnly)->LocalDateMath.transform(inputOnly)
            else->null
        }
    }
}
