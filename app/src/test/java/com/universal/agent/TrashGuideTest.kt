package com.universal.agent

import com.universal.agent.core.TrashGuide
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class TrashGuideTest {
    @Test fun dailyGenericAndAppSpecificWording(){
        val pairs=listOf("Sildiğim fotoğrafı nereden bulurum?" to null,
            "Yanlışlıkla sildiğim fotoğrafı nasıl geri alırım?" to null,
            "Son silinenler nerede?" to null,
            "Sildiğim videoyu geri getir" to null,
            "Google Fotoğraflar’da çöp kutusu nerede?" to TrashGuide.Source.PHOTOS,
            "Samsung Galeri’de son silinenleri göster" to TrashGuide.Source.SAMSUNG,
            "Files by Google’da çöp kutusunu aç" to TrashGuide.Source.FILES,
            "Lütfen fotograf cop kutusunu goster" to null)
        for((s,target) in pairs){
            val parsed=checkNotNull(TrashGuide.parse(s)){s}
            assertEquals(s,target,parsed.source)
            assertEquals(s,TaskRouting.Route.TRASH_GUIDE,TaskRouting.choose(s,true,true,true,true))
        }
    }
    @Test fun appSourcesNeverSubstituteOrAcceptAMutation(){
        assertEquals(listOf(TrashGuide.Source.PHOTOS),TrashGuide.choices(TrashGuide.Request(TrashGuide.Source.PHOTOS)))
        assertEquals(3,TrashGuide.choices(TrashGuide.Request(null)).size)
        assertNull(TrashGuide.parse("Çöp kutusunu boşalt"))
        assertNull(TrashGuide.parse("Çöp kutusunu aç ve hepsini sil"))
        assertNull(TrashGuide.parse("Sildiğim fotoğrafı nereden bulurum ve hepsini geri yükle"))
        assertNull(TrashGuide.parse("Sildiğim fotoğrafı şuraya gönder"))
    }
}
