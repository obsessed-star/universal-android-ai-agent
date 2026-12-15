package com.universal.agent
import com.universal.agent.core.PhotoRotation
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class PhotoRotationTest {
    @Test fun everydayWordingSelectsCorrectTurnOrAsks(){
        val cases=mapOf(
            "Bu fotoğrafı sağa çevir" to PhotoRotation.Turn.RIGHT,
            "Belge fotoğrafı yan duruyor, düzelt" to null,
            "Resmi sola 90 derece döndür" to PhotoRotation.Turn.LEFT,
            "Fotoğrafı 180 derece çevir" to PhotoRotation.Turn.HALF,
            "Görüntüyü baş aşağı çevir" to PhotoRotation.Turn.HALF,
            "Yan duran belge fotoğrafı düzelt" to null,
            "Lütfen fotografi sola dondur" to PhotoRotation.Turn.LEFT,
            "Şu fotoğrafı sağa 90 derece döndür" to PhotoRotation.Turn.RIGHT
        )
        for((s,v) in cases){
            assertEquals(s,v,checkNotNull(PhotoRotation.parse(s)){s}.turn)
            assertEquals(s,TaskRouting.Route.PHOTO_ROTATE,TaskRouting.choose(s,true,true,true,true))
        }
    }
    @Test fun doesNotGuessUnsupportedDirectionsOrMixedActions(){
        assertNull(PhotoRotation.parse("Fotoğrafı 45 derece çevir"))
        assertNull(PhotoRotation.parse("Fotoğrafı sağa çevir ve gönder"))
        assertNull(PhotoRotation.parse("Ekranı döndür"))
        assertNull(PhotoRotation.parse("Resmi sağa sola döndür"))
    }
}
