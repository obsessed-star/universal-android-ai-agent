package com.universal.agent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.LocalTextTools
import com.universal.agent.core.RemotePlan
import android.os.Bundle
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShiftHoursEngineRedMagicTest {
    @Test fun runsLocalShiftExamplesWithoutOpeningUi(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-shift-hours")
        val testCases=listOf(
            "Vardiya: 18:00-02:00, 30 dakika mola" to "Net süre: 7 saat 30 dakika\nToplam: 8 saat • Mola: 30 dakika • Bitiş ertesi gün",
            "Çalışma süresini hesapla: 09.00 ile 17.00 arası, 1 saat mola" to "Net süre: 7 saat\nToplam: 8 saat • Mola: 1 saat",
            "Mesai hesabı: 09:10-12:25, 15 dk mola" to "Net süre: 3 saat\nToplam: 3 saat 15 dakika • Mola: 15 dakika",
            "Vardiya süresini hesapla: 09:00-12:00, 15 dk mola; 18:00-01:00, 30 dk mola" to "Toplam net süre: 9 saat 15 dakika\nToplam: 10 saat • Mola: 45 dakika\n1. vardiya: 2 saat 45 dakika\n2. vardiya: 6 saat 30 dakika (ertesi güne sarkıyor)",
            "Vardiya: 8:00-09:00 1 saat mola" to "Net süre: 0 dakika\nToplam: 1 saat • Mola: 1 saat",
            "Mesai: 20:00-ertesi gün 01:15 1 saat 15 dakika mola" to "Net süre: 4 saat\nToplam: 5 saat 15 dakika • Mola: 1 saat 15 dakika • Bitiş ertesi gün",
            "Vardiya: 12:00-12:30\n13:00-14:20" to "Toplam net süre: 1 saat 50 dakika\nToplam: 1 saat 50 dakika • Mola: 0 dakika\n1. vardiya: 30 dakika\n2. vardiya: 1 saat 20 dakika",
            "Mesai: 23:55-00:05" to "Net süre: 10 dakika\nToplam: 10 dakika • Mola: 0 dakika • Bitiş ertesi gün"
        )
        testCases.forEachIndexed{index,(goal,expected)->
            val pass=LocalTextTools.transform(goal)==expected && !RemotePlan.eligible(goal)
            i.sendStatus(2,Bundle().apply{putString("shiftCase",(index+1).toString()+" pass="+pass)})
            assertTrue(goal,pass)
        }
    }
}
