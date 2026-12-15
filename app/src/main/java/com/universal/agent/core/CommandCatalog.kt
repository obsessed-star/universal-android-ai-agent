package com.universal.agent.core

import java.util.Locale

/** Curated local examples: showing a command never calls the command. */
internal object CommandCatalog {
    data class Group(val title:String,val keywords:String,val samples:List<String>)
    private val tr=Locale.forLanguageTag("tr")
    private val heading=Regex("""(?:orbit )?(?:komut(?:lari(?: goster| listele)?| listesi| ornekleri| rehberi)|neler yapabilir|ne yapabilir|ne yapabiliyor)|orbit yardim""")
    private val prefix=Regex("""^(?:orbit )?(?:komut(?:lari(?: goster| listele)?| listesi| ornekleri| rehberi)|neler yapabilir|ne yapabilir|ne yapabiliyor)(?=[:\s.?!]|$)|^orbit yardim(?=[:\s.?!]|$)""")
    private val groups=listOf(
        Group("Okuma ve ses","metin yazı büyüt erişilebilirlik tts ekran",
            listOf("Büyük yazıyla göster: Yarın saat 10.30’da buluşalım.","Sesli oku: Merhaba Dünya.")),
        Group("Telefon ve ayarlar","telefon pil şarj depolama internet bağlantı klavye altyazı",
            listOf("Telefonumun durum özetini göster","Ekran klavyelerini aç","Altyazı tercihlerini aç")),
        Group("Not defteri","not notlar kaydet notlarda ara ekle aç",
            listOf("Orbit notlarımı göster","Orbit not kaydet: Alışveriş | Süt ve ekmek","Orbit notlarında ara: süt","Orbit notuna ekle: Alışveriş | Yoğurt")),
        Group("Saat ve tarih","saat tarih gün takvim londra zaman dilimi dünya saati",
            listOf("Londra’da saat kaç?","1 Ocak 2027 hangi gün?","15/12/2026 ile 01/01/2027 arasında kaç gün var?")),
        Group("Ölçü ve alışveriş","ölçü dönüşüm litre kilogram fiyat indirim hesap para",
            listOf("2,5 litre kaç mililitre?","100 TL 3 kişiye eşit böl","750 gram 120 TL ise kilosu kaç lira?")),
        Group("Tarif ve listeler","mutfak tarif kişi ölçekle eksik madde liste",
            listOf("Tarifi ölçekle: 4 -> 6: 200 g un; 2 yumurta","Eksikleri bul: süt, ekmek | süt")),
        Group("Ders notu","vize final ortalama ders okul not hesabı",
            listOf("Not hesapla: vize 20, vize %40, hedef 50"))
    )

    private fun fold(s:String)=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex("[ \t]+")," ")
    fun isRequest(input:String):Boolean=prefix.containsMatchIn(fold(input.take(150)))
    fun find(input:String):List<Group>?{
        if(input.length>140 || input.any(Char::isISOControl))return null
        val normalized=fold(input).trimEnd('!','?','.').trimEnd()
        val colon=normalized.indexOf(':')
        val header=if(colon<0)normalized else normalized.substring(0,colon).trim()
        if(!heading.matches(header))return null
        if(colon<0)return groups
        val topic=normalized.substring(colon+1).trim()
        if(topic.length !in 1..45 || topic.any{ !it.isLetter() && it!=' ' })return null
        val terms=topic.split(" ").filter(String::isNotEmpty)
        return groups.filter{ group ->
            val index=fold(group.title+" "+group.keywords)
            terms.all{index.contains(it)}
        }
    }
}
