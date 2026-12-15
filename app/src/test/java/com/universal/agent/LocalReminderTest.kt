package com.universal.agent
import com.universal.agent.core.LocalReminder
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class LocalReminderTest{
    @Test fun preservesReminderMessageAndTimeAcrossWritings(){
        val examples=mapOf("Numuneyi teslim et diye 20 dakika sonra hatırlat" to LocalReminder.Request("Numuneyi teslim et",1200),
            "2 saat sonra hatırlat: Sunumu gönder" to LocalReminder.Request("Sunumu gönder",7200),
            "Bana 15 saniye sonra çayı kapat diye hatırlat" to LocalReminder.Request("çayı kapat",15),
            "Lütfen 1 dakika sonra hatırlat: Ödevi kaydet" to LocalReminder.Request("Ödevi kaydet",60),
            "10 saniye sonra bana hatırlat: Test" to LocalReminder.Request("Test",10),
            "Evi ara diye 30 dakika sonra bana hatırlat" to LocalReminder.Request("Evi ara",1800))
        for((q,want) in examples){
            assertEquals(q,want,LocalReminder.parse(q))
            assertEquals(q,TaskRouting.Route.LOCAL_REMINDER,TaskRouting.choose(q,true,true,true,true))
        }
        assertTrue(LocalReminder.isCancel("Orbit hatırlatmasını iptal et"))
    }
    @Test fun rejectsMissingTitleAndOutOfRangeAndSeparatesTimer(){
        assertNull(LocalReminder.parse("3 saniye sonra hatırlat: Test"))
        assertNull(LocalReminder.parse("25 saat sonra hatırlat: Test"))
        assertNull(LocalReminder.parse("20 dakika sonra hatırlat"))
        assertFalse(LocalReminder.isRequest("20 dakika sayaç kur"))
        assertEquals("20 dakika",LocalReminder.duration(1200))
    }
}