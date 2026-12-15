package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class Hybrid228Test {
    @Test fun localEvenWhenConfigured() {
        for (line in javaClass.getResourceAsStream("/orbit-full-phrasing-audit.tsv")!!.bufferedReader().readLines()) {
            val q = line.split('\t')[2]
            val offline = TaskRouting.choose(q,false,false)
            if (offline != TaskRouting.Route.UNAVAILABLE)
                assertEquals(q, offline, TaskRouting.choose(q,true,true,true,true))
        }
        assertEquals(TaskRouting.Route.SHIFT_LEDGER, TaskRouting.choose("Bu ay toplam mesaimi göster",true,true,true,true))
    }

    @Test fun onlyFixedLocalPreviews() {
        for (i in GroqIntent.entries) {
            i.step?.let { assertTrue(LightPlan.preview(it).isNotBlank()) }
            val q = i.example ?: continue
            assertTrue(GroqIntent.catalog.contains(i.name))
            assertNotNull(q, TaskRouting.previewRoute(q))
            assertTrue(i.resolve(null,false,"bir şey") is GroqDecision.Stop)
            assertTrue(i.resolve(null,true,"şifremi oku") is GroqDecision.Stop)
            assertTrue(i.resolve(LightPlan.parse("Ayarları aç"),true,"Ayarları aç") is GroqDecision.Stop)
        }
        val q="Kral şu iki fotoyu yan yana getir de tek resim olsun"
        assertEquals(TaskRouting.Route.GROQ_FIRST,TaskRouting.choose(q,true,true,true,true))
        val result = GroqIntent.decode("""{"intent":"PHOTO_PAIR_SIDE"}""").resolve(null,true,q) as GroqDecision.Preview
        assertEquals(PhotoPair.Layout.SIDE, PhotoPair.parse(result.example))
        assertEquals(PhotoPair.Layout.STACK, PhotoPair.parse(GroqIntent.PHOTO_PAIR_STACK.example!!))
        assertNull(TaskRouting.previewRoute("Kamerayı aç"))
    }

    @Test fun restrictMemory() {
        val query = "Şarjımın yüzdesine bi bakar mısın"
        val fact = GroqIntent.BATTERY_LEVEL
        assertEquals(fact, VerifiedPhrases.fact(query, listOf(fact.step!!)))
        assertEquals(fact.step, VerifiedPhrases.restore(query, fact.name))
        for (id in listOf("CAMERA","SCREENSHOT","BRIGHTNESS_UP","UNKNOWN","PHOTO_PAIR_SIDE"))
            assertNull(VerifiedPhrases.restore(query,id))
        for (secret in listOf("Banka şifrem","PIN kodum","SMS kutum","isim@example.com"))
            assertNull(secret, VerifiedPhrases.restore(secret,fact.name))
    }
}
