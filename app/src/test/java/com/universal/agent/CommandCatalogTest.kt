package com.universal.agent

import com.universal.agent.core.CommandCatalog
import com.universal.agent.core.RemotePlan
import com.universal.agent.core.GroqIntent
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class CommandCatalogTest {
    @Test fun everyEnglishPreviewLabelOpensTheSameLocalPreviewWithoutGroq() {
        for (intent in GroqIntent.entries) {
            val example = intent.example ?: continue
            val label = checkNotNull(intent.previewLabel)
            assertEquals(label, CommandCatalog.display(example))
            val command = CommandCatalog.canonical(label)
            assertEquals(example, command)
            val route = checkNotNull(TaskRouting.previewRoute(example))
            assertEquals(label, route, TaskRouting.choose(command, true, true, true, true))
        }
    }

    @Test fun findsLocalExamplesEvenWithoutAccessibility(){
        val cases=mapOf(
            "Zerage commands: notes" to listOf("Notes"),
            "What can Zerage do?" to CommandCatalog.find("Zerage neler yapabilir?")!!.map { it.title },
            "Zerage neler yapabilir?" to listOf("Reading and speech","Phone and settings","Notes","Time and dates","Units and shopping","Recipes and lists","Course grades"),
            "Zerage komutları: not" to listOf("Notes","Course grades"),
            "Zerage komut rehberi: ERİŞİLEBİLİRLİK" to listOf("Reading and speech"),
            "Komut örnekleri: tarıf" to listOf("Recipes and lists"),
            "Zerage yardım: vize" to listOf("Course grades"),
            "Komut listesi: bağlantı" to listOf("Phone and settings"),
            "Zerage komutları: e dosya" to emptyList()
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
        val samples=CommandCatalog.find("Zerage neler yapabilir?")!!.flatMap{it.samples}
        assertEquals(18,samples.size)
        assertEquals(samples.size,samples.toSet().size)
        for(sample in samples){
            val cmd = CommandCatalog.canonical(sample)
            assertNotEquals(sample, cmd)
            assertEquals(sample, CommandCatalog.display(cmd))
            assertTrue(cmd,TaskRouting.choose(cmd,false,false,false,false) in allowed)
            assertFalse(cmd,RemotePlan.eligible(cmd))
        }
        for(goal in listOf("Zerage komutları:","Zerage komutları ve Wi-Fi aç","Zerage komutları: ayar; Chrome'u aç")){
            assertTrue(goal,CommandCatalog.isRequest(goal))
            assertNull(goal,CommandCatalog.find(goal))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
    }
}
