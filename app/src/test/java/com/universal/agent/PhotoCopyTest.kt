package com.universal.agent
import com.universal.agent.ui.TaskRouting
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test
class PhotoCopyTest {
    @Test fun routesResizeRequestsLocally() {
        val commands=listOf("Şu fotoğrafı küçült","Fotoğrafı küçültüp kopyasını hazırla","JPG fotoğrafı küçült","Resmi 800 piksele küçült","Fotoğrafın uzun kenarını 1000 piksele indir","Bu görüntüyü daha küçük bir kopya yap","Fotoğrafı gönderilecek kadar küçült","Fotoğrafı 700 piksel olacak şekilde küçült")
        val wrong=commands.filter{
            TaskRouting.choose(it,true,true,true,true).name!="PHOTO_COPY" ||
                TaskRouting.choose(it,false,false,false,false).name!="PHOTO_COPY"
        }
        assertTrue(wrong.joinToString(" | "),wrong.isEmpty())
    }

    @Test fun validatesPixelCapAndKeepsAspectRatio(){
        assertEquals(1200,PhotoCopy.limit("Şu fotoğrafı küçült"))
        assertEquals(800,PhotoCopy.limit("Resmi 800 piksele küçült"))
        assertEquals(1000,PhotoCopy.limit("Fotoğrafın uzun kenarını 1000 piksele indir"))
        assertNull(PhotoCopy.limit("Fotoğrafı 9000 piksel olacak şekilde küçült"))
        assertTrue(PhotoCopy.isRequest("Fotoğrafı 9000 piksel olacak şekilde küçült"))
        assertEquals(800 to 400,PhotoCopy.dimensions(1600,800,800))
        assertEquals(400 to 800,PhotoCopy.dimensions(800,1600,800))
        assertEquals(200 to 100,PhotoCopy.dimensions(200,100,800))
        assertNull(PhotoCopy.dimensions(16000,16000,800))
        assertFalse(PhotoCopy.isRequest("Şu fotoğrafı küçült ve otomatik gönder"))
        assertFalse(RemotePlan.eligible("Fotoğrafı küçültüp kopyasını hazırla"))
    }

    @Test fun combinesNewSizePhrasingsWithoutChangingScope() {
        val cases=mapOf("Fotoğrafın uzun tarafını 640 piksele indir" to 640,
            "Bu resmi 900 piksele küçült" to 900, "Fotoğrafı 400 piksele düşür" to 400,
            "Resmin uzun kenarını 1400 piksele indir" to 1400)
        for((s,cap) in cases){
            assertEquals(s,cap,PhotoCopy.limit(s))
            assertEquals(s,TaskRouting.Route.PHOTO_COPY,TaskRouting.choose(s,false,false,false,false))
        }
        assertFalse(PhotoCopy.isRequest("Bu resmi 900 piksele küçült ve paylaş"))
    }
}
