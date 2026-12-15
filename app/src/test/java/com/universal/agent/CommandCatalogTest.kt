package com.universal.agent

import com.universal.agent.core.CommandCatalog
import com.universal.agent.core.RemotePlan
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class CommandCatalogTest {
    @Test fun findsLocalExamplesEvenWithoutAccessibility(){
        val cases=mapOf(
            "Orbit neler yapabilir?" to listOf("Okuma ve ses","Telefon ve ayarlar","Not defteri","Saat ve tarih","Ölçü ve alışveriş","Tarif ve listeler","Ders notu"),
            "Orbit komutları: not" to listOf("Not defteri","Ders notu"),
            "Orbit komut rehberi: ERİŞİLEBİLİRLİK" to listOf("Okuma ve ses"),
            "Komut örnekleri: tarıf" to listOf("Tarif ve listeler"),
            "Orbit yardım: vize" to listOf("Ders notu"),
            "Komut listesi: bağlantı" to listOf("Telefon ve ayarlar"),
            "Orbit komutları: e dosya" to emptyList()
        )
        for((goal,names) in cases){
            assertEquals(goal,names,CommandCatalog.find(goal)?.map{it.title})
            assertEquals(goal,TaskRouting.Route.CATALOG,TaskRouting.choose(goal,false,false,false,false))
            assertEquals(goal,TaskRouting.Route.CATALOG,TaskRouting.choose(goal,true,true,true,true))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
    }
    @Test fun examplesHaveActualLocalRoutesAndNoAutomaticActions(){
        val allowed=setOf(TaskRouting.Route.LARGE_PRINT,TaskRouting.Route.LOCAL_SPEECH,
            TaskRouting.Route.DEVICE_STATUS,TaskRouting.Route.DIRECT_SETTINGS,TaskRouting.Route.NOTES,
            TaskRouting.Route.LOCAL_TEXT)
        val samples=CommandCatalog.find("Orbit neler yapabilir?")!!.flatMap{it.samples}
        assertEquals(18,samples.size)
        assertEquals(samples.size,samples.toSet().size)
        for(cmd in samples){
            assertTrue(cmd,TaskRouting.choose(cmd,false,false,false,false) in allowed)
            assertFalse(cmd,RemotePlan.eligible(cmd))
        }
        for(goal in listOf("Orbit komutları:","Orbit komutları ve Wi-Fi aç","Orbit komutları: ayar; Chrome'u aç")){
            assertTrue(goal,CommandCatalog.isRequest(goal))
            assertNull(goal,CommandCatalog.find(goal))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
    }
}
