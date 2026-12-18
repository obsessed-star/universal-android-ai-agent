package com.universal.agent.core

/** A single grouping dot can be indistinguishable from a decimal point. */
internal object TurkishDecimal {
    private val groupOrFraction=Regex("""[+-]?[1-9][0-9]{0,2}\.[0-9]{3}""")
    fun read(raw:String)=raw.takeUnless(groupOrFraction::matches)?.replace(',','.')?.toBigDecimalOrNull()
}