package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class WorldClockCommandsTest {
    @Test fun convertsByDateAndRefusesAmbiguousDstHours(){
        for((goal,value) in listOf(
            "2026-12-15 İstanbul'da saat 23:30 iken Tokyo'da saat kaç?" to "İstanbul: 15 Aralık 2026, 23:30\nTokyo: 16 Aralık 2026, 05:30",
            "2026-12-15 Londra’da saat 12:15 iken New York’ta saat kaç olur?" to "Londra: 15 Aralık 2026, 12:15\nNew York: 15 Aralık 2026, 07:15",
            "2026-07-15 Londra'da saat 12:15 iken İstanbul'da saat kaç?" to "Londra: 15 Temmuz 2026, 12:15\nİstanbul: 15 Temmuz 2026, 14:15",
            "2026-12-15 Samsun'da saat 12:00 iken Yeni Delhi'de kaç?" to "Samsun: 15 Aralık 2026, 12:00\nYeni Delhi: 15 Aralık 2026, 14:30",
            "2026-12-15 İstanbul'da saat 12:00 iken Katmandu'da saat kaç?" to "İstanbul: 15 Aralık 2026, 12:00\nKatmandu: 15 Aralık 2026, 14:45",
            "Samsun ve İstanbul arasındaki saat farkı ne kadar?" to "Samsun ve İstanbul aynı saatte.",
            "2026-03-29 Londra'da saat 01:30 iken Paris'te saat kaç?" to "Bu yerel saat, yaz saati geçişi nedeniyle yok. Başka bir saat seç.",
            "2026-10-25 Londra'da saat 01:30 iken Paris'te saat kaç?" to "Bu yerel saat iki kez yaşanıyor. Saat farkı geçişinden uzak başka bir saat seç."
        )){
            assertEquals(goal,value,LocalTextTools.transform(goal))
            assertEquals(goal,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(goal,true,true,true,true))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
    }
    @Test fun usesSameInstantForNowAndDifference(){
        val winter=Instant.parse("2026-12-15T04:00:00Z")
        val summer=Instant.parse("2026-07-15T04:00:00Z")
        assertEquals("New York: 14 Aralık 2026, 23:00",WorldClockCommands.calculate("New York'ta şu an saat kaç?",winter))
        assertEquals("Londra, İstanbul saatine göre 3 saat geride.",WorldClockCommands.calculate("İstanbul ile Londra arasında saat farkı kaç saat?",winter))
        assertEquals("Londra, İstanbul saatine göre 2 saat geride.",WorldClockCommands.calculate("İstanbul ile Londra arasında saat farkı kaç saat?",summer))
        assertEquals("Katmandu, Yeni Delhi saatine göre 15 dakika ileride.",WorldClockCommands.calculate("Yeni Delhi ve Katmandu arasındaki saat farkı nedir?",summer))
    }
    @Test fun unknownOrInvalidNeverLaunchesAnApp(){
        for(goal in listOf("Atlantis'te saat kaç?","2026-02-30 Londra'da saat 10:00 iken Paris'te saat kaç?",
            "Londra'da saat 25:00 iken Paris'te saat kaç?","Tokyo'da saat kaç ve Chrome'u aç")){
            assertTrue(goal,WorldClockCommands.isRequest(goal))
            assertNull(goal,LocalTextTools.transform(goal))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
        assertFalse(WorldClockCommands.isRequest("Dünya Saati sekmesini aç"))
    }
}
