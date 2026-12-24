package com.universal.agent.core

import java.util.Locale

/** Maps a small set of unambiguous everyday phrases onto existing local commands.
 * Only the instruction prefix is normalized; literal text, names and paths are untouched.
 */
internal object EverydayWording {
    private val tr=Locale.forLanguageTag("tr")
    private val whole=mapOf(
        Regex("""(?:su )?telefonun durumunu(?: bir)? gosterir misin|(?:pilim|sarjim) kac,? bos yerim ne kadar,? internet var mi""")
            to "Telefonumun durum özetini göster",
        Regex("""(?:su |bu )?(?:fotograf|resim|gorsel) kac piksele kac piksel|sectigim (?:resmin|fotografin|gorselin) kac mb oldugunu (?:soyle|goster)""")
            to "Fotoğrafın boyutunu göster",
        Regex("""sakladigim notlari(?:mi?)? (?:gosterir misin|goster|listele)""")
            to "Zerage notlarımı göster",
        Regex("""dosyanin yazisini buyuterek (?:ac|goster)|sececegim metin dosyasini (?:buyuk harflerle degil )?buyuk yaziyla goster""")
            to "Metin dosyasını büyük yazıyla aç"
    )
    private val payloadHeaders=mapOf(
        Regex("""su isimlerden birini kurayla sec|bunlarin arasindan birini secer misin""")
            to "Kura çek",
        Regex("""listeyi esit takimlara bol""")
            to "Takımlara ayır",
        Regex("""bana bu araliktan rastgele bir sayi soyle""")
            to "Rastgele sayı seç",
        Regex("""bu yazidaki telefon ve e-postalari gizler misin|su yaziyi paylasmadan once kisisel bilgileri gizle|numara ve mail adreslerini maskele|yazidaki kisisel bilgileri kapat""")
            to "Kişisel bilgileri maskele",

        Regex("""(?:bunu )?(?:not defterime yaz|not olarak saklar misin)""")
            to "Not taslağı oluştur",
        Regex("""defterimdeki notu (?:ac|acar ?misin)""")
            to "Zerage notunu aç",
        Regex("""not defterimdeki yaziyi (?:bana )?sesli oku""")
            to "Zerage notunu sesli oku",
        Regex("""not defterimdeki yaziyi buyuk puntoda goster""")
            to "Zerage notunu büyük puntoda göster",
        Regex("""takvime koymak icin taslak hazirla|bana bir takvim kaydi taslagi yap""")
            to "Takvim taslağı hazırla",
        Regex("""gondermeden (?:sms|kisa mesaj) taslagi (?:hazirla|olustur)""")
            to "SMS taslağı hazırla",

        Regex("""(?:kucuk yaziyi okuyamiyorum|gozum zor goruyor),? (?:sunu|bunu|bu yaziyi|bu metni) buyuk goster""")
            to "Büyük yazıyla göster",
        Regex("""not defterimde (?:sunu )?(?:ara|bul)""")
            to "Zerage notlarında ara",
        Regex("""yazdiklarimi (?:bir )?(?:metin )?dosyaya kaydet|(?:bir )?txt dosyasi hazirlayabilir misin""")
            to "Metni dosyaya kaydet"
    )
    private fun fold(s:String)=LocalSpelling.fold(s.trim().lowercase(tr))
        .replace(Regex("[ \t]+")," ").trimEnd('?','!','.').trimEnd()
    fun rewrite(input:String):String{
        val colon=input.indexOf(':')
        if(colon<0){
            if(input.length>160 || input.any(Char::isISOControl))return input
            val normalized=fold(input)
            return whole.entries.singleOrNull{it.key.matches(normalized)}?.value ?: input
        }
        if(colon>150 || input.take(colon).any(Char::isISOControl))return input
        val normalized=fold(input.substring(0,colon))
        val new=payloadHeaders.entries.singleOrNull{it.key.matches(normalized)}?.value ?: return input
        return new+input.substring(colon)
    }
}
