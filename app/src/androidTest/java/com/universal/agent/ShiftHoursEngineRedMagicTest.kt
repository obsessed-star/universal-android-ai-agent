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
            "Vardiya: 18:00-02:00, 30 dakika mola" to "Net time: 7 hr 30 min\nTotal: 8 hr • Break: 30 min • Ends the next day",
            "Çalışma süresini hesapla: 09.00 ile 17.00 arası, 1 saat mola" to "Net time: 7 hr\nTotal: 8 hr • Break: 1 hr",
            "Mesai hesabı: 09:10-12:25, 15 dk mola" to "Net time: 3 hr\nTotal: 3 hr 15 min • Break: 15 min",
            "Vardiya süresini hesapla: 09:00-12:00, 15 dk mola; 18:00-01:00, 30 dk mola" to "Total net time: 9 hr 15 min\nTotal: 10 hr • Break: 45 min\n1. Shift: 2 hr 45 min\n2. Shift: 6 hr 30 min (continues overnight)",
            "Vardiya: 8:00-09:00 1 saat mola" to "Net time: 0 min\nTotal: 1 hr • Break: 1 hr",
            "Mesai: 20:00-ertesi gün 01:15 1 saat 15 dakika mola" to "Net time: 4 hr\nTotal: 5 hr 15 min • Break: 1 hr 15 min • Ends the next day",
            "Vardiya: 12:00-12:30\n13:00-14:20" to "Total net time: 1 hr 50 min\nTotal: 1 hr 50 min • Break: 0 min\n1. Shift: 30 min\n2. Shift: 1 hr 20 min",
            "Mesai: 23:55-00:05" to "Net time: 10 min\nTotal: 10 min • Break: 0 min • Ends the next day"
        )
        testCases.forEachIndexed{index,(goal,expected)->
            val pass=LocalTextTools.transform(goal)==expected && !RemotePlan.eligible(goal)
            i.sendStatus(2,Bundle().apply{putString("shiftCase",(index+1).toString()+" pass="+pass)})
            assertTrue(goal,pass)
        }
    }
}
