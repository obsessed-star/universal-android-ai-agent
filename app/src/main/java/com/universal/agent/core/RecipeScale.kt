package com.universal.agent.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/** Scales only the quantities supplied by the user. No recipe retrieval or external calls. */
internal object RecipeScale {
    private val tr=Locale.forLanguageTag("tr")
    private val short=Regex("""tarif(?:i)? (?:olcekle|uyarla) *: *(\d{1,3}) *(?:->|→) *(\d{1,3}) *: *""")
    private val natural=Regex("""(?:tarifi )?(\d{1,3}) (?:kisiden|kisilik tarifi) (\d{1,3}) (?:kisiye|kisilige) (?:uyarla|cevir|cikar|indir) *: *""")
    private val leading=Regex("""^(?:tarif(?:i)? (?:olcekle|uyarla)|(?:tarifi )?\d{1,3} (?:kisiden|kisilik tarifi) \d{1,3} (?:kisiye|kisilige))(?=\b|:)""")
    private val englishHeader=Regex("""(?:scale|adjust) (?:this|the) recipe from (\d{1,3}) to (\d{1,3}) (?:servings?|people) *: *""")
    private val divider=Regex(""";|\r?\n|,(?=\s)""")
    private val ingredient=Regex("""^(\d{1,5}/\d{1,5}|\d{1,5}(?:[.,]\d{1,4})?|[¼½¾]|\p{L}+)\s+([\p{L}][\p{L}\p{M} '\-]{0,90})$""")
    private val whitespace=Regex("""[ \t]+""")

    private fun fold(s:String)=LocalSpelling.fold(s.lowercase(tr)).replace(whitespace," ")

    fun isRequest(s:String):Boolean=fold(s.trimStart().take(150)).let {
        leading.containsMatchIn(it) || englishHeader.matches(it.substringBefore(':') + ":") && ':' in it
    }

    fun calculate(input:String):String? {
        if(input.length>1700 || input.any{it.isISOControl() && it !in "\r\n\t"})return null
        val trimmed=input.trim()
        // Match only the header, retaining the ingredient text and its casing verbatim.
        val originalHeader=Regex("""^[^:\r\n]+:(?:\s*\d{1,3}\s*(?:->|→)\s*\d{1,3}\s*:)?""")
            .find(trimmed) ?: return null
        val header=fold(originalHeader.value)
        val match=short.matchEntire(header) ?: natural.matchEntire(header) ?: englishHeader.matchEntire(header) ?: return null
        val (from,to)=match.destructured
        val old=from.toInt().takeIf{it in 1..100} ?: return null
        val people=to.toInt().takeIf{it in 1..100} ?: return null
        val lines=divider.split(trimmed.substring(originalHeader.range.last+1)).map(String::trim)
        if(lines.size !in 1..20 || lines.any(String::isEmpty))return null
        val output=mutableListOf<String>()
        for(line in lines){
            val (amount,name)=ingredient.matchEntire(line)?.destructured ?: return null
            val (numerator,denominator)=number(amount) ?: return null
            if(numerator.signum()<=0 || denominator.signum()<=0)return null
            val scaled=numerator.multiply(BigDecimal(people))
            val by=denominator.multiply(BigDecimal(old))
            val rounded=scaled.divide(by,3,RoundingMode.HALF_UP).stripTrailingZeros()
            if(rounded.signum()==0)return null
            val approximation=if(rounded.multiply(by).compareTo(scaled)==0)"" else "≈ "
            output+=approximation+rounded.toPlainString()+" "+name
        }
        return "Serves $people:\n"+output.joinToString("\n")
    }

    private fun number(q:String):Pair<BigDecimal,BigDecimal>? {
        val value=fold(q)
        if(Regex("""[1-9]\d*\.\d{3}""").matches(value))return null
        val fraction=when(value){
            "half","yarim","½" -> 1 to 2
            "quarter","ceyrek","¼" -> 1 to 4
            "¾" -> 3 to 4
            else -> if('/' in value) {
                val (a,b)=value.split('/')
                a.toInt() to b.toInt()
            }else null
        }
        if(fraction!=null)return BigDecimal(fraction.first) to BigDecimal(fraction.second)
        return (value.replace(',','.').toBigDecimalOrNull() ?: return null) to BigDecimal.ONE
    }
}
