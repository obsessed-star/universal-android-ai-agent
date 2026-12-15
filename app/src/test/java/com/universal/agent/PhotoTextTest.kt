package com.universal.agent
import com.universal.agent.core.PhotoText
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class PhotoTextTest {
    @Test fun routesOnlyExplicitCommandsIncludingNaturalTypos(){
        for(s in listOf("Fotoğraftaki yazıyı oku","Bu fotoğrafta ne yazıyor?","Resimden metin çıkar",
            "Ekran görüntüsündeki yazıları göster","Görseli metne dönüştür","Fotograftki yazıyı bana oku",
            "Bu resimdeki metni okur musun?","Fotoğrafı yazıya çevir")){
            assertTrue(s,PhotoText.matches(s))
            assertEquals(s,TaskRouting.Route.PHOTO_TEXT,TaskRouting.choose(s,true,true,true,true))
        }
        assertFalse(PhotoText.matches("Fotoğraftaki QR kodunu oku"))
        assertFalse(PhotoText.matches("Fotoğraftaki yazıyı oku ve gönder"))
    }
    @Test fun preservesTurkishAndDoesNotInventAnyTextForBlank(){
        assertEquals(PhotoText.Result.Found("ÇAĞRI\nİŞLEM ÖZETİ",false),PhotoText.display(" ÇAĞRI\nİŞLEM ÖZETİ "))
        assertEquals(PhotoText.Result.Blank,PhotoText.display(" \n\t "))
        assertEquals(PhotoText.Result.Found("Yazı",false),PhotoText.display("Ya\u202Ezı"))
        val long=PhotoText.display("a".repeat(5001)) as PhotoText.Result.Found
        assertEquals(5000,long.text.length)
        assertTrue(long.shortened)
    }
}