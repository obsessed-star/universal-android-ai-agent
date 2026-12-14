package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

/** Trusted executor and privacy regression for task intents; no real model response is synthesized as a score. */
class OrbitGroq133Test {
    @Test fun deviceIntentsReuseVerifiedExecutorsWithAnAccuratePreview() {
        val expected = "OPEN_SETTINGS,DISPLAY_SETTINGS,WIFI_SETTINGS,BLUETOOTH_SETTINGS,STORAGE_SETTINGS,APP_SETTINGS,FONT_UP,FONT_OPEN,ACCESSIBILITY_SETTINGS,BRIGHTNESS_UP,WIFI_SETTINGS,WIFI_STATUS,STORAGE_FREE,SCREENSHOT,HOME,ALARMS,CAMERA,PHOTOS,CONTACTS,SOUND_SETTINGS,CHROME_OPEN,CHROME_NEW_TAB,CHROME_SEARCH,LOCAL,PAGE_ZOOM,CHROME_FIND,CHROME_SCROLL_DOWN,CHROME_BACK,RECENT_PHOTO,HELP_WHATSAPP,HELP_MHRS,HELP_LAB,HELP_RING,KEYBOARD_UP,BATTERY_LEVEL,MEDIA_MAX".split(',')
        val corpus = checkNotNull(javaClass.getResourceAsStream("/orbit-20-prompts.tsv"))
            .bufferedReader(Charsets.UTF_8).use { it.readLines() }
            .filter { it.isNotBlank() }.map { it.split('\t',limit=3) }
        for (i in 1..36) {
            val forms = corpus.filter { it[0] == i.toString() }
            val first = forms[0][2]
            val code = expected[i-1]
            if (code == "LOCAL") {
                for (goal in forms.take(2).map { it[2] }) {
                    assertFalse(RemotePlan.eligible(goal))
                    assertEquals(goal, TaskRouting.Route.DEVICE, TaskRouting.choose(goal,true,true,true,true))
                }
                continue
            }
            val intent = GroqIntent.valueOf(code)
            if (code.startsWith("HELP_")) {
                assertEquals(intent, OrbitTaskHelp.forCommand(first))
                assertTrue(intent.resolve(LightPlan.parse(first), true, first) is GroqDecision.Stop)
                continue
            }
            val canonical = checkNotNull(LightPlan.parse(first))
            val decision = intent.resolve(canonical, true, first)
            assertEquals(first, GroqDecision.Device(canonical), decision)
            for (step in canonical) assertTrue(LightPlan.preview(step).isNotBlank())
            if (intent !in GroqIntent.legacy) assertTrue(intent.resolve(canonical, false, first) is GroqDecision.Stop)
        }
    }

    @Test fun politeClausesDoNotInventOrSplitActions() {
        val plain = "Ayarları aç"
        val polite = "Kusura bakma, ayarları aç, olur mu?"
        assertEquals(LightPlan.parse(plain), LightPlan.parse(polite))
        assertEquals(TaskRouting.Route.GROQ_FIRST, TaskRouting.choose(polite,true,true,true,true))
        assertNull(LightPlan.parse("Kusura bakma, ayarları aç, sonra bir mesaj gönder, olur mu?"))
        assertNull(LightPlan.parse("Kusura bakma, ayarları açma, olur mu?"))
    }

    @Test fun onlyTrustedLocalArgumentsAndHelpCanOverrideTheModel() {
        val search = "Samsun belediyesinin çalışma saatlerini Chrome'da bul"
        val question = "Samsun belediyesi ne zaman çalışıyor, Chrome'da arama yap"
        val find = "Chrome'da şu sayfadaki randevu kelimesine git"
        for (goal in listOf(search,question,find)) {
            val plan = checkNotNull(LightPlan.parse(goal))
            val code = if (goal == find) GroqIntent.CHROME_FIND else GroqIntent.CHROME_SEARCH
            assertEquals(GroqDecision.Device(plan),code.resolve(plan,true,goal))
        }
        assertTrue(GroqIntent.CHROME_SEARCH.resolve(null,true,"Bir şey ara") is GroqDecision.Stop)
        assertTrue(GroqIntent.FONT_UP.resolve(null,true,"Telefonun çalma sesini nasıl artıracağımı tarif et") is GroqDecision.Stop)
        for (goal in listOf("MHRS randevu adımlarını tarif et", "Tahlil sonuçlarını nereden göreceğimi söyle")) {
            assertEquals(TaskRouting.Route.LOCAL_HELP,TaskRouting.choose(goal,true,true,true,true))
        }
        assertTrue(GroqIntent.MEDIA_MAX.resolve(listOf(LightStep.Local(LocalAction.RING_UP)),true) is GroqDecision.Stop)
    }
}
