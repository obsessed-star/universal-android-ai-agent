package com.universal.agent
import com.universal.agent.core.PhotoPair
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class PhotoPairTest {
    @Test fun sixPhrasesAndLayoutsWithoutRoutingUnrelatedRequests(){
        listOf("İki fotoğrafı yan yana koy","Lütfen yanyana iki resmi birleştir","Bu iki fotoğrafı tek görselde yan yana birleştir",
            "İki fotoyu alt alta getir","Fotoğrafları birleştir, altalta olsun","Alt alta iki fotoğrafı koy").forEachIndexed{i,s->
            assertEquals(s,if(i<3)PhotoPair.Layout.SIDE else PhotoPair.Layout.STACK,PhotoPair.parse(s))
            assertEquals(s,TaskRouting.Route.PHOTO_PAIR,TaskRouting.choose(s,true,true,true,true))
        }
        assertNull(PhotoPair.parse("İki fotoğrafı PDF yap"))
        assertNull(PhotoPair.parse("İki fotoğrafı yan yana koy sonra gönder"))
    }
    @Test fun preservesAspectRatioAndCentersWithoutCrop(){
        val side=checkNotNull(PhotoPair.plan(400,200,100,300,PhotoPair.Layout.SIDE))
        assertEquals(PhotoPair.Plan(500,300,PhotoPair.Placement(0,50,400,200),PhotoPair.Placement(400,0,100,300)),side)
        val stack=checkNotNull(PhotoPair.plan(400,200,100,300,PhotoPair.Layout.STACK))
        assertEquals(PhotoPair.Plan(400,500,PhotoPair.Placement(0,0,400,200),PhotoPair.Placement(150,200,100,300)),stack)
        assertEquals(800,PhotoPair.plan(8000,4000,8000,4000,PhotoPair.Layout.SIDE)?.height?.times(2))
        assertNull(PhotoPair.plan(0,400,100,100,PhotoPair.Layout.SIDE))
    }
}