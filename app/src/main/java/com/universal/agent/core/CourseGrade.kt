package com.universal.agent.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/** Arithmetic for a two-exam course. No official grades, minima or passing rules assumed. */
internal object CourseGrade {
    private enum class Field { MIDTERM, FINAL, MID_WEIGHT, FINAL_WEIGHT, TARGET }
    private val tr=Locale.forLanguageTag("tr")
    private val value="""(-?\d{1,3}(?:[,.]\d{1,2})?)"""
    private val entries=mapOf(
        Field.MIDTERM to Regex("""(?:vize(?:m| notum?|den)?|ara sinav(?: notu)?) $value(?: aldim)?"""),
        Field.FINAL to Regex("""(?:final(?:im| notum?|den)?) $value(?: aldim)?"""),
        Field.MID_WEIGHT to Regex("""(?:vize(?: agirligi)?) %(?: *)$value"""),
        Field.FINAL_WEIGHT to Regex("""(?:final(?: agirligi)?) %(?: *)$value"""),
        Field.TARGET to Regex("""(?:gecme(?: notu)?|hedef(?: not)?) $value""")
    )
    private val header=Regex("""^(?:not hesapla|ders ortalamasi(?:ni)? hesapla|final hedefi(?:ni)? hesapla)(?= *:|$)""")
    private val signal=Regex("""^(?:vize(?:m| notum?|den)? |ara sinav(?: notu)? |finalden kac|final(?:im| notum?) )""")
    private val question=Regex("""(?:ortalama(?:m)? kac(?: olur| eder)?|ders notum kac(?: olur)?|finalden kac (?:almaliyim|almam lazim|almam gerekir|almak gerekir))""")
    private val divider=Regex(""";|\r?\n|,(?=\s|\p{L})|\?\s+""")
    private val hundred=BigDecimal(100)
    private fun normalize(input:String)=LocalSpelling.fold(input.trim().lowercase(tr)).replace(Regex("[ \t]+")," ")
    private fun shown(n:BigDecimal)=n.stripTrailingZeros().toPlainString()

    fun isRequest(input:String):Boolean{
        val s=normalize(input.take(320))
        return header.containsMatchIn(s) || (signal.containsMatchIn(s) &&
            (question.containsMatchIn(s) || Regex("""\b(?:vize|final) (?:agirligi )?%""").containsMatchIn(s)))
    }

    fun calculate(input:String):String?{
        if(input.length>280 || input.any{it.isISOControl() && it !in "\r\n\t"})return null
        var s=normalize(input)
        val prefix=header.find(s)
        if(prefix!=null){
            val rest=s.substring(prefix.range.last+1).trimStart()
            if(!rest.startsWith(':'))return null
            s=rest.substring(1).trim()
        }
        val fields=mutableMapOf<Field,BigDecimal>()
        var askedFinal=false
        var askedAverage=false
        for(piece in divider.split(s)){
            val part=piece.trim().trimEnd('?','!','.').trimEnd()
            if(question.matches(part)){
                if(part.startsWith("finalden"))askedFinal=true else askedAverage=true
                continue
            }
            val found=entries.entries.mapNotNull{(type,pattern)->
                pattern.matchEntire(part)?.let{type to it.groupValues[1]}
            }.singleOrNull() ?: return null
            val n=found.second.replace(',','.').toBigDecimalOrNull() ?: return null
            if(n.signum()<0 || n>hundred || fields.put(found.first,n)!=null)return null
        }
        val mid=fields[Field.MIDTERM] ?: return null
        val final=fields[Field.FINAL]
        val target=fields[Field.TARGET]
        val midWeight=fields[Field.MID_WEIGHT] ?: fields[Field.FINAL_WEIGHT]?.let{hundred-it} ?: return null
        val finalWeight=fields[Field.FINAL_WEIGHT] ?: hundred-midWeight
        if(midWeight.signum()<=0 || finalWeight.signum()<=0 || (midWeight+finalWeight).compareTo(hundred)!=0)return null
        if(askedAverage && askedFinal || final!=null && askedFinal || final==null && askedAverage)return null
        val fixed=mid.multiply(midWeight).movePointLeft(2)
        val weights=" (midterm "+shown(midWeight)+"%, final "+shown(finalWeight)+"%)."
        if(final!=null){
            val result=fixed+final.multiply(finalWeight).movePointLeft(2)
            return "Weighted grade: "+shown(result)+weights
        }
        if(target==null)return null
        val remaining=target-fixed
        if(remaining.signum()<=0)
            return "A final exam score of zero is enough to reach this target"+weights
        if(remaining>finalWeight)
            return "Even with 100 on the final, the highest possible grade is "+shown(fixed+finalWeight)+weights
        val twoDecimals=remaining.movePointRight(2).divide(finalWeight,2,RoundingMode.CEILING)
        val whole=remaining.movePointRight(2).divide(finalWeight,0,RoundingMode.CEILING)
        return "Minimum final exam score: "+shown(twoDecimals)+
            (if(twoDecimals.compareTo(whole)==0)"" else ". For whole-number grades, use "+shown(whole))+weights
    }
}
