package com.universal.agent.core

import java.util.Locale

/** Curated local examples: showing a command never calls the command. */
internal object CommandCatalog {
    class Group(val title: String, val keywords: String, vararg examples: Pair<String, String>) {
        val commands = examples.toMap()
        val samples = commands.keys.toList()
    }

    private val tr=Locale.forLanguageTag("tr")
    private const val headingText = """(?:(?:orbit|zerage|zeroagent) )?(?:komut(?:lari(?: goster| listele)?| listesi| ornekleri| rehberi)|neler yapabilir|ne yapabilir|ne yapabiliyor|commands|command guide|command examples)|(?:orbit|zerage|zeroagent) yardim|(?:orbit|zerage|zeroagent) help|what can (?:(?:orbit|zerage|zeroagent)|you) do"""
    private val heading = Regex(headingText)
    private val prefix = Regex("""^(?:$headingText)(?=[:\s.?!]|$)""")
    private val groups = listOf(
        Group("Reading and speech", "text voice accessibility screen okuma ses metin yazı büyüt erişilebilirlik tts ekran",
            "Show in large text: Meet me at 10:30 tomorrow." to "Büyük yazıyla göster: Meet me at 10:30 tomorrow.",
            "Read aloud: Hello world." to "Sesli oku: Hello world."),
        Group("Phone and settings", "battery storage internet connection keyboard captions telefon ayarlar pil şarj depolama bağlantı klavye altyazı",
            "Show my phone status" to "Telefonumun durum özetini göster",
            "Open on-screen keyboards" to "Ekran klavyelerini aç",
            "Open caption preferences" to "Altyazı tercihlerini aç"),
        Group("Notes", "save search append not defteri notlar kaydet notlarda ara ekle aç",
            "Show my Zerage notes" to "Zerage notlarımı göster",
            "Save a Zerage note: Shopping | Milk and bread" to "Zerage not kaydet: Shopping | Milk and bread",
            "Search Zerage notes: milk" to "Zerage notlarında ara: milk",
            "Append to Zerage note: Shopping | Yogurt" to "Zerage notuna ekle: Shopping | Yogurt"),
        Group("Time and dates", "clock calendar london saat tarih gün takvim londra zaman dilimi dünya saati",
            "What time is it in London?" to "Londra’da saat kaç?",
            "What day is January 1, 2027?" to "1 Ocak 2027 hangi gün?",
            "How many days from December 15, 2026 to January 1, 2027?" to "15/12/2026 ile 01/01/2027 arasında kaç gün var?"),
        Group("Units and shopping", "conversion liter price discount money ölçü alışveriş dönüşüm litre kilogram fiyat indirim hesap para",
            "How many milliliters are in 2.5 liters?" to "2,5 litre kaç mililitre?",
            "Split 100 TL equally between 3 people" to "100 TL 3 kişiye eşit böl",
            "If 750 grams cost 120 TL, how much is a kilo?" to "750 gram 120 TL ise kilosu kaç lira?"),
        Group("Recipes and lists", "scale ingredients missing tarif listeler mutfak kişi ölçekle eksik madde liste",
            "Scale recipe from 4 to 6: 200 g flour, 2 eggs" to "Tarifi ölçekle: 4 -> 6: 200 g flour; 2 eggs",
            "Find missing items: milk, bread | milk" to "Eksikleri bul: milk, bread | milk"),
        Group("Course grades", "midterm average school vize final ortalama ders okul not hesabı",
            "Calculate my final exam target: midterm 20, weight 40%, goal 50" to "Not hesapla: vize 20, vize %40, hedef 50")
    )

    // The same English labels are used for the local preview and the approval dialog.
    private val previews = GroqIntent.entries.mapNotNull { intent ->
        intent.previewLabel?.let { it to checkNotNull(intent.example) }
    }.toMap()
    private val commands = previews + groups.flatMap { it.commands.entries }.associate { it.key to it.value }
    private val labels = commands.entries.associate { it.value to it.key }

    private val legacyBrandCommands = commands.entries.filter { it.key.contains("Zerage") }.associate { it.key.replace("a Zerage", "an Orbit").replace("Zerage", "Orbit") to it.value }
    fun canonical(input: String): String = commands[input.trim()] ?: legacyBrandCommands[input.trim()] ?: input
    fun display(input: String): String = labels[input] ?: input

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
