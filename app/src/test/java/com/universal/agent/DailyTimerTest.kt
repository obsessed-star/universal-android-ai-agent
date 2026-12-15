package com.universal.agent
import com.universal.agent.ui.TaskRouting
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test
class DailyTimerTest {
    @Test fun recognizesDailyCountdownCommands(){
        val inputs=listOf("Çayı 7 dakika sonra hatırlat","Fırın için 12 dakika tut","Yumurta için 1 dakika 30 saniye say","Makarna 8 dakika sonra hatırlat","2 dakika 15 saniyelik geri sayım başlat","Molam için 20 dakikalık zamanlayıcı kurar mısın?","Otuz saniye say sonra haber ver","Çay için 5 dk tut")
        val wrong=inputs.filter{
            TaskRouting.choose(it,true,true,true,true).name!="DAILY_TIMER" ||
                TaskRouting.choose(it,false,false,false,false).name!="DAILY_TIMER"
        }
        assertTrue(wrong.joinToString(" | "),wrong.isEmpty())
    }

    @Test fun durationAndFixedLabelAreExact(){
        assertEquals(DailyTimer.Draft(420,"Çay"),DailyTimer.parse("Çayı 7 dakika sonra hatırlat"))
        assertEquals(DailyTimer.Draft(90,"Yumurta"),DailyTimer.parse("Yumurta için 1 dakika 30 saniye say"))
        assertEquals(DailyTimer.Draft(135,null),DailyTimer.parse("2 dakika 15 saniyelik geri sayım başlat"))
        assertEquals(DailyTimer.Draft(1200,"Mola"),DailyTimer.parse("Molam için 20 dakikalık zamanlayıcı kurar mısın?"))
        assertNull(DailyTimer.parse("Çay için 0 dakika tut"))
        assertNull(DailyTimer.parse("Fırın için 61 dakika tut"))
        assertNull(DailyTimer.parse("Çay için 1 dakika 90 saniye say"))
        assertNull(DailyTimer.parse("7 dakika sonra hatırlat"))
        assertFalse(DailyTimer.isRequest("Fırın için 12 dakika tut ve mesaj gönder"))
        assertFalse(RemotePlan.eligible("Çayı 7 dakika sonra hatırlat"))
    }
}
