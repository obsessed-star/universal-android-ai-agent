package com.universal.agent.core

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.Locale

/** Typed, offline conversions. No model call, app launch or device mutation. */
internal object LocalMeasures {
    private enum class Family { LENGTH, MASS, VOLUME, TEMPERATURE }
    private enum class UnitOf(val family: Family, val factor: String, val label: String, vararg val aliases: String) {
        MM(Family.LENGTH, "0.001", "mm", "mm", "milimetre"),
        CM(Family.LENGTH, "0.01", "cm", "cm", "santimetre"),
        M(Family.LENGTH, "1", "m", "m", "metre"),
        KM(Family.LENGTH, "1000", "km", "km", "kilometre"),
        IN(Family.LENGTH, "0.0254", "inç", "inc", "inch"),
        MI(Family.LENGTH, "1609.344", "mil", "mil", "mile"),
        G(Family.MASS, "0.001", "g", "g", "gram"),
        KG(Family.MASS, "1", "kg", "kg", "kilo", "kilogram"),
        LB(Family.MASS, "0.45359237", "lb", "lb", "libre", "pound"),
        ML(Family.VOLUME, "0.001", "mL", "ml", "mililitre"),
        L(Family.VOLUME, "1", "L", "l", "litre"),
        C(Family.TEMPERATURE, "1", "°C", "c", "°c", "santigrat", "celsius", "derece santigrat", "derece celsius"),
        F(Family.TEMPERATURE, "1", "°F", "f", "°f", "fahrenheit", "derece fahrenheit")
    }

    private val tr=Locale.forLanguageTag("tr")
    private val byAlias=UnitOf.entries.flatMap { u -> u.aliases.map { it to u } }.toMap()
    private val units=byAlias.keys.sortedByDescending(String::length).joinToString("|", "(?:", ")", transform=Regex::escape)
    private val amount="""([+-]?[0-9]{1,10}(?:[,.][0-9]{1,8})?)"""
    private val source="""$amount *($units)"""
    private val dest="""($units)(?:\s*'?(?:ye|ya|e|a))?"""
    private val query=Regex("""$source +kac +($units)(?: +(?:eder|yapar|olur|gelir))?""")
    private val convert=Regex("""$source(?:\s*'?(?:yi|yu|i|u))? +$dest +(?:cevir|donustur)""")
    private val convertFirst=Regex("""(?:olcu donustur|birim cevir) *: *$source +(?:->|→) +($units)""")
    private val numericPrefix=Regex("""^[+-]?\d+(?:[,.]\d+)? *$units(?= |'|$)""")
    private fun fold(input:String) = LocalSpelling.fold(input.lowercase(tr)).trim()
        .replace('’','\'').replace('−','-').replace(Regex("""[ \t]+""")," ")

    fun isRequest(input:String):Boolean {
        val text=fold(input)
        return text.startsWith("olcu donustur:") || text.startsWith("birim cevir:") ||
            numericPrefix.containsMatchIn(text) && Regex("""\b(?:kac|cevir|donustur)\b""").containsMatchIn(text)
    }

    fun transform(input:String):String? {
        if(input.length>180 || input.any(Char::isISOControl)) return null
        val text=fold(input).trimEnd('?', '!', '.').trimEnd()
        val match=query.matchEntire(text) ?: convert.matchEntire(text) ?: convertFirst.matchEntire(text) ?: return null
        val (number,fromName,toName)=match.destructured
        val from=byAlias.getValue(fromName)
        val to=byAlias.getValue(toName)
        if(from.family!=to.family) return null
        val n=number.replace(',','.').toBigDecimalOrNull() ?: return null
        val result=when {
            from==to -> n
            from==UnitOf.C -> n.multiply(BigDecimal(9)).divide(BigDecimal(5), MathContext.DECIMAL128).add(BigDecimal(32))
            from==UnitOf.F -> n.subtract(BigDecimal(32)).multiply(BigDecimal(5)).divide(BigDecimal(9), MathContext.DECIMAL128)
            else -> n.multiply(BigDecimal(from.factor)).divide(BigDecimal(to.factor), MathContext.DECIMAL128)
        }
        val rounded=result.setScale(12,RoundingMode.HALF_UP).stripTrailingZeros()
        if(rounded.signum()==0 && result.signum()!=0) return null
        return (if(result.compareTo(rounded)==0) "" else "≈ ") + rounded.toPlainString().replace('.',',')+" "+to.label
    }
}
