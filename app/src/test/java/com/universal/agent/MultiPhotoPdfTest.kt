package com.universal.agent
import com.universal.agent.ui.TaskRouting
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test
class MultiPhotoPdfTest {
    @Test fun routesMultiPagePhrasingsLocally(){
        val inputs=listOf("İki fotoğrafı tek PDF yap","Belge fotoğraflarını tek PDF’de birleştir","Birden fazla fotoğraftan PDF oluştur","Bu fotoğrafları tek bir PDF dosyasında topla","Sayfa fotoğraflarını sırayla PDF yap","Fotoğrafları çok sayfalı PDF olarak kaydet","Evrak fotoğraflarından tek PDF hazırla","Birden çok JPEG’i tek PDF’ye dönüştür")
        val wrong=inputs.filter{
            TaskRouting.choose(it,true,true,true,true).name!="MULTI_PHOTO_PDF" ||
                TaskRouting.choose(it,false,false,false,false).name!="MULTI_PHOTO_PDF"
        }
        assertTrue(wrong.joinToString(" | "),wrong.isEmpty())
    }

    @Test fun keepsOnePhotoSeparateAndNeverUploads() {
        assertTrue(PhotoPdf.matches("Bu fotoğrafı PDF yap"))
        assertFalse(PhotoPdf.matchesMultiple("Bu fotoğrafı PDF yap"))
        assertTrue(PhotoPdf.matchesMultiple("İki fotoğrafı tek PDF yap"))
        assertFalse(PhotoPdf.matchesMultiple("İki fotoğrafı tek PDF yap ve gönder"))
        assertFalse(RemotePlan.eligible("İki fotoğrafı tek PDF yap"))
        assertEquals(5,PhotoPdf.MAX_PAGES)
    }
}
