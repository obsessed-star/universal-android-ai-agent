package com.universal.agent
import com.universal.agent.ui.TaskRouting
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test
class PhotoPdfTest {
    @Test fun routesPhotoDocumentPhrasingsLocally() {
        val queries=listOf("Bu fotoğrafı PDF yap","JPEG’i PDF’e çevir","Resmi PDF olarak kaydet","Şu belge fotoğrafını PDF’ye dönüştür","Fotoğraftan tek sayfalık PDF hazırla","JPG dosyasını PDF yapar mısın?","Bu görseli PDF dosyası yap","Sistem PDF istiyor, fotoğrafı PDF yap")
        val wrong=queries.filter{
            TaskRouting.choose(it,true,true,true,true).name!="PHOTO_PDF" ||
                TaskRouting.choose(it,false,false,false,false).name!="PHOTO_PDF"
        }
        assertTrue(wrong.joinToString(" | "),wrong.isEmpty())
    }

    @Test fun layoutFitsWithoutCroppingAndDoesNotSend(){
        val landscape=PhotoPdf.layout(1600,800)
        assertEquals(842,landscape.width)
        assertEquals(595,landscape.height)
        assertTrue(landscape.left>=23.99f && landscape.top>=23.99f)
        assertEquals(2f,(landscape.right-landscape.left)/(landscape.bottom-landscape.top),0.001f)
        val portrait=PhotoPdf.layout(800,1600)
        assertEquals(595,portrait.width)
        assertEquals(842,portrait.height)
        assertTrue(portrait.right<=571.01f && portrait.bottom<=818.01f)
        assertFalse(PhotoPdf.matches("Bu fotoğrafı PDF yap ve yükle"))
        assertFalse(RemotePlan.eligible("Bu fotoğrafı PDF yap"))
        assertFalse(PhotoPdf.matches("PDF'deki yazıyı oku"))
    }
}
