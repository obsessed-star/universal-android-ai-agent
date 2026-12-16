package com.universal.agent.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/** Calculates from user-supplied numbers only. Never places orders or transfers money. */
internal object LocalShoppingMath {
    private val tr=Locale.forLanguageTag("tr-TR")
    private val cash="""(-?\d{1,9}(?:[.,]\d{1,2})?)"""
    private val percent="""(-?\d{1,3}(?:[.,]\d{1,2})?)"""
    private val currency="""(?:tl|lira|₺)"""
    private val currencySuffix="""$currency(?:'?(?:ye|ya|yi|i|lik|likte))?"""
    private val number="""(\d{1,6}(?:[.,]\d{1,3})?)"""
    private val finalPrice="""(?:(?:indirimli )?fiyati(?: kac| ne kadar)?|kaca (?:duser|gelir)|ne kadar (?:olur|oderim)|kac (?:olur|oderim|lira kalir))"""
    private val discount=Regex("""$cash *$currencySuffix(?: olan urune)? (?:% *|yuzde )$percent indirim(?:li|le| olursa| yapilsa| uygula)?(?: $finalPrice)?""")
    private val split=Regex("""(?:hesap )?$cash *$currencySuffix(?: hesap)? (\d{1,5}) kisiye (?:esit )?bol(?: paylastir)?""")
    private val splitQuestion=Regex("""(?:hesap )?$cash *$currency(?: hesap)? (\d{1,5}) kisiyiz(?:,)? kisi basi (?:kac|ne kadar)(?: (?:duser|oderiz|olur))?""")
    private val units=Regex("""$number *(gram|g|kg|kilo|kilogram|ml|mililitre|l|litre|adet|tane) $cash *$currency(?: ise)? (?:(?:bir )?(kilosu|litresi|tanesi|adedi)) (?:kac|ne kadar)(?: (?:lira|eder|olur))?""")
    private val start=Regex("""^(?:(?:hesap )?-?\d+(?:[.,]\d+)? *$currencySuffix(?=\s|'|$)|\d+(?:[.,]\d+)? *(?:gram|g|kg|kilo|kilogram|ml|mililitre|l|litre|adet|tane) -?\d)""")
    private val signal=Regex("""\b(?:indirim|indirimli|indirimle|kisiye|kisi basi|kilosu|litresi|tanesi|adedi)\b""")
    private fun norm(s:String)=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex("[ \t]+")," ").trimEnd('?','!','.').trimEnd()
    private fun num(s:String)=s.replace(',','.').toBigDecimalOrNull()
    private fun money(value:BigDecimal)=value.setScale(2,RoundingMode.HALF_UP).toPlainString()+" TL"

    fun isRequest(input:String):Boolean {
        val s=norm(input.take(230))
        return start.containsMatchIn(s) && signal.containsMatchIn(s)
    }

    fun transform(input:String):String? {
        if(input.length>165 || input.any(Char::isISOControl))return null
        val s=norm(input)
        discount.matchEntire(s)?.let {
            val (p,r)=it.destructured
            val price=num(p) ?: return null
            val rate=num(r) ?: return null
            if(price.signum()<0 || rate.signum()<0 || rate>BigDecimal(100))return null
            return money(price.multiply(BigDecimal.ONE.subtract(rate.movePointLeft(2))))
        }
        (split.matchEntire(s) ?: splitQuestion.matchEntire(s))?.let {
            val (p,n)=it.destructured
            val price=num(p) ?: return null
            val count=n.toLong().takeIf{it in 1..10000} ?: return null
            if(price.signum()<0)return null
            val cents=price.movePointRight(2).longValueExact()
            val q=cents/count
            val remainder=cents%count
            val low=money(BigDecimal.valueOf(q,2))
            if(remainder==0L)return "$low per person"
            val high=money(BigDecimal.valueOf(q+1,2))
            val others=count-remainder
            fun share(people: Long, amount: String) =
                if (people == 1L) "1 person pays $amount" else "$people people pay $amount each"
            return share(remainder, high) + ", " + share(others, low)
        }
        units.matchEntire(s)?.let {
            val (q,u,p,target)=it.destructured
            val amount=num(q) ?: return null
            val price=num(p) ?: return null
            if(amount.signum()<=0 || price.signum()<0)return null
            val (base, label)=when(target){
                "kilosu" -> when(u){
                    "g","gram" -> BigDecimal(1000) to "kg"
                    "kg","kilo","kilogram" -> BigDecimal.ONE to "kg"
                    else -> return null
                }
                "litresi" -> when(u){
                    "ml","mililitre" -> BigDecimal(1000) to "L"
                    "l","litre" -> BigDecimal.ONE to "L"
                    else -> return null
                }
                else -> {
                    if(u!="adet" && u!="tane")return null
                    if(amount.stripTrailingZeros().scale()>0)return null
                    BigDecimal.ONE to "item"
                }
            }
            val scaled=price.multiply(base)
            val rounded=scaled.divide(amount,2,RoundingMode.HALF_UP)
            val approximation=if(rounded.multiply(amount).compareTo(scaled)==0) "" else "≈ "
            return approximation+money(rounded)+" / "+label
        }
        return null
    }
}
