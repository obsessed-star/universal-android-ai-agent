package com.universal.agent
import com.universal.agent.core.ImageFacts
import com.universal.agent.core.RemotePlan
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class ImageFactsTest {
    @Test fun routesImageMetadataLocallyWithoutOpeningThePickerInTests(){
        for(goal in listOf("Fotoğrafın boyutunu göster","Resmin çözünürlüğünü söyle","Görsel bilgilerini göster",
            "Fotografin dosya boyutunu goster","Fotoğraf kaç piksel?","Resmin biçimini göster")){
            assertTrue(goal,ImageFacts.accepts(goal))
            assertEquals(goal,TaskRouting.Route.IMAGE_FACTS,TaskRouting.choose(goal,false,false,false,false))
            assertEquals(goal,TaskRouting.Route.IMAGE_FACTS,TaskRouting.choose(goal,true,true,true,true))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
        for(goal in listOf("Fotoğrafın boyutunu değiştir","Görsel bilgilerini göster ve paylaş","Fotoğrafın bilgilerini göster: /özel.jpg")){
            assertTrue(goal,ImageFacts.isRequest(goal))
            assertFalse(goal,ImageFacts.accepts(goal))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
    }

    @Test fun reportsRawDimensionsAndAnUnknownSizeHonestly(){
        val facts=checkNotNull(ImageFacts.summarize(1920,1080,"image/png",1_250_000))
        assertEquals(listOf("Piksel ölçüsü" to "1920 × 1080","En-boy oranı" to "16:9",
            "Dosya biçimi" to "PNG","Dosya boyutu" to "1,2 MB"),facts.rows())
        val noSize=checkNotNull(ImageFacts.summarize(1080,1920,"image/heic",-1))
        assertEquals("9:16",noSize.rows()[1].second)
        assertEquals("Bilinmiyor",noSize.rows().last().second)
        assertNull(ImageFacts.summarize(-1,1080,"image/png",100))
    }

    @Test fun limitsHeaderReadsAndDiscardsFilenames(){
        val raw=ByteArray(45){it.toByte()}
        val short=ImageFacts.header(raw.inputStream(),20)
        assertArrayEquals(raw.copyOf(20),short.bytes)
        assertFalse(short.reachedEnd)
        val full=ImageFacts.header(raw.inputStream(),50)
        assertArrayEquals(raw,full.bytes)
        assertTrue(full.reachedEnd)
    }
}
