package com.universal.agent
import com.universal.agent.core.PhotoTakenTime
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class PhotoTakenTimeTest {
    @Test fun recognizesCommonCaptureTimeQuestions(){
        for(s in listOf("Bu fotoğraf ne zaman çekilmiş?","Resim hangi tarihte çekilmiş?","Şu fotoğraf saat kaçta çekilmiş?",
            "Fotoğrafın çekim tarihini söyle","Resmin çekildiği tarihi göster","Lütfen fotograf ne zaman cekildi",
            "Bu görsel hangi gün çekilmiş?","Fotoğrafın çekim saatini bul")){
            assertTrue(s,PhotoTakenTime.matches(s))
            assertEquals(s,TaskRouting.Route.PHOTO_TAKEN_TIME,TaskRouting.choose(s,true,true,true,true))
        }
        assertFalse(PhotoTakenTime.matches("Fotoğraf nerede çekilmiş?"))
        assertFalse(PhotoTakenTime.matches("Fotoğrafın çekim tarihini söyle ve gönder"))
        assertFalse(PhotoTakenTime.matches("Dosya ne zaman indirildi?"))
    }
    @Test fun strictCaptureDateAndOffset(){
        assertEquals(PhotoTakenTime.Stamp("29.02.2024 15:26:07","Saat farkı: UTC+03:00"),
            PhotoTakenTime.stamp("2024:02:29 15:26:07","+03:00"))
        assertNull(PhotoTakenTime.stamp("2023:02:29 15:26:07",null))
        assertNull(PhotoTakenTime.stamp("0000:00:00 00:00:00",null))
        assertNull(PhotoTakenTime.stamp(null,"+03:00"))
        assertEquals("Saat dilimi kayıtlı değil.",PhotoTakenTime.stamp("2024:02:29 15:26:07",null)?.zone)
        assertEquals("Saat dilimi kayıtlı değil.",PhotoTakenTime.stamp("2024:02:29 15:26:07","+25:00")?.zone)
    }
}
