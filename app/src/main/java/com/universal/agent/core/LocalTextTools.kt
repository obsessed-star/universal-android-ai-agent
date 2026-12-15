package com.universal.agent.core

import java.util.Locale

/** Direct text transformations. The payload is never a second command or a remote input. */
internal object LocalTextTools {
    const val title = "Metin sonucu"
    const val helpTitle = "Metin komutu eksik"
    const val help = "Komutu iki noktayla metinden ayır. Örnek: Liste yap: ekmek, süt, elma. Ölçü dönüşümü örneği: 2,5 litre kaç mililitre? Tarih hesabı örneği: 1 Ocak 2027 hangi gün? Alışveriş hesabı örneği: 750 gram 120 TL ise kilosu kaç? Şehir saati örneği: Londrada saat kaç? Tarif örneği: Tarifi ölçekle: 4 -> 6: 200 g un; 2 yumurta. Not hesabı: Not hesapla: vize 20, vize %40, hedef 50. Liste örneği: Eksikleri bul: süt, ekmek | süt. Vardiya örneği: Vardiya: 18:00-02:00, 30 dakika mola"
    private val tr=Locale.forLanguageTag("tr")
    private enum class Kind { UPPER, LOWER, WORDS, CHARS, LIST }
    private val words=Regex("""[\p{L}\p{N}][\p{L}\p{N}\p{M}]*(?:['’\-][\p{L}\p{N}][\p{L}\p{N}\p{M}]*)*""")
    private val grapheme=Regex("""\X""")
    private val listSeparator=Regex("""[,;\r\n]+""")
    private val space=Regex("""\s+""")
    private val prefixes=mapOf(
        Kind.UPPER to Regex("""(?:buyuk harfe cevir|(?:sunu |bunu |metni )?buyuk harfle yaz)"""),
        Kind.LOWER to Regex("""(?:kucuk harfe cevir|(?:sunu |bunu |metni )?kucuk harfle yaz)"""),
        Kind.WORDS to Regex("""(?:kelime say|kelimeleri say|(?:bu metinde )?kac kelime var)"""),
        Kind.CHARS to Regex("""(?:karakter say|karakterleri say|kac karakter var)"""),
        Kind.LIST to Regex("""(?:liste yap|listeye cevir|madde madde yaz)""")
    )

    private fun kind(input:String):Kind? {
        val folded=LocalSpelling.fold(input.trimStart().take(100).lowercase(tr))
            .replace(space," ")
        return prefixes.entries.singleOrNull{(_,pattern)->
            val m=pattern.find(folded)
            m!=null && m.range.first==0 &&
                (m.range.last==folded.lastIndex || folded[m.range.last+1] in " :?!.")
        }?.key
    }
    fun isRequest(input:String):Boolean=kind(input)!=null || LocalMeasures.isRequest(input) || LocalDateMath.isRequest(input) || LocalShoppingMath.isRequest(input) || WorldClockCommands.isRequest(input) || RecipeScale.isRequest(input) || CourseGrade.isRequest(input) || ListComparison.isRequest(input) || ShiftHours.isRequest(input)

    /** Returns null for an invalid or missing payload without falling through to another router. */
    fun transform(input:String):String? {
        if(input.length>2650)return null
        if(ShiftHours.isRequest(input)) return ShiftHours.calculate(input)
        if(ListComparison.isRequest(input)) return ListComparison.compare(input)
        if(CourseGrade.isRequest(input)) return CourseGrade.calculate(input)
        if(RecipeScale.isRequest(input)) return RecipeScale.calculate(input)
        if(WorldClockCommands.isRequest(input)) return WorldClockCommands.calculate(input)
        if(LocalShoppingMath.isRequest(input)) return LocalShoppingMath.transform(input)
        if(LocalMeasures.isRequest(input)) return LocalMeasures.transform(input)
        if(LocalDateMath.isRequest(input)) return LocalDateMath.transform(input)

        val split=input.indexOf(':')
        if(split<1)return null
        val header=LocalSpelling.fold(input.substring(0,split).trim().trimEnd('?','!','.').lowercase(tr))
            .replace(space," ")
        val action=prefixes.entries.singleOrNull{(_,regex)->regex.matches(header)}?.key ?: return null
        val text=input.substring(split+1).trimStart(' ','\t')
        if(text.isBlank() || text.length>2000 ||
            text.any{it.isISOControl() && it!='\n' && it!='\t' && it!='\r'}) return null
        return when(action){
            Kind.UPPER -> text.uppercase(tr)
            Kind.LOWER -> text.lowercase(tr)
            Kind.WORDS -> "${words.findAll(text).count()} kelime"
            Kind.CHARS -> "${grapheme.findAll(text.replace("\r\n","\n")).count()} karakter (boşluklar dahil)"
            Kind.LIST -> listSeparator.split(text).map(String::trim).filter(String::isNotEmpty)
                .takeIf{it.size in 1..50}?.joinToString("\n"){"• "+it}
        }
    }
}
