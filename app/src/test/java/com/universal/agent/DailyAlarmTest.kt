package com.universal.agent
import com.universal.agent.core.DailyAlarm
import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime

class DailyAlarmTest{
    @Test fun differentWording(){
        for((s,v) in mapOf("Sabah yedide beni uyandır" to "07:00","Sabah 6:40 için alarm kur" to "06:40",
            "Saat 16:25’e alarm kurar mısın?" to "16:25","Akşam dokuzda uyandır" to "21:00",
            "06.55 alarmı ayarla" to "06:55","Lütfen saat 22:10 alarm kur" to "22:10",
            "Sabah sekizde alarm kur" to "08:00","Saat 18:45 alarmı ayarlar mısın" to "18:45"))
            assertEquals(s,v,DailyAlarm.parse(s)?.time())
        assertNull(DailyAlarm.parse("7 alarm kur"))
        assertNull(DailyAlarm.parse("24:10 alarm kur"))
        assertNull(DailyAlarm.parse("13:70 alarm kur"))
        assertNull(DailyAlarm.parse("Yarın sabah yedide alarm kur"))
        assertNull(DailyAlarm.parse("Sabah yedide alarm kur ve gönder"))
        assertNull(DailyAlarm.parse("90 saniye geri sayım başlat"))
    }
    @Test fun choosesNextOccurrence(){
        val now=ZonedDateTime.parse("2026-12-15T09:00:00+03:00[Europe/Istanbul]")
        assertEquals(16,DailyAlarm.Draft(7,0).next(now).dayOfMonth)
        assertEquals(15,DailyAlarm.Draft(10,0).next(now).dayOfMonth)
    }
}
