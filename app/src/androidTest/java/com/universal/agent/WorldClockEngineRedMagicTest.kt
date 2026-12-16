package com.universal.agent

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.LocalTextTools
import com.universal.agent.core.RemotePlan
import com.universal.agent.ui.TaskRouting
import android.os.Bundle
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorldClockEngineRedMagicTest {
    @Test fun validatesDeviceZoneRulesWithoutOpeningTheScreen(){
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-clock-engine-only")
        val cases=listOf(
            "2026-12-15 İstanbul'da saat 23:30 iken Tokyo'da saat kaç?" to "Istanbul: 15 December 2026, 23:30\nTokyo: 16 December 2026, 05:30",
            "2026-12-15 Londra’da saat 12:15 iken New York’ta saat kaç olur?" to "London: 15 December 2026, 12:15\nNew York: 15 December 2026, 07:15",
            "2026-07-15 Londra'da saat 12:15 iken İstanbul'da saat kaç?" to "London: 15 July 2026, 12:15\nIstanbul: 15 July 2026, 14:15",
            "2026-12-15 Samsun'da saat 12:00 iken Yeni Delhi'de kaç?" to "Samsun: 15 December 2026, 12:00\nNew Delhi: 15 December 2026, 14:30",
            "2026-12-15 İstanbul'da saat 12:00 iken Katmandu'da saat kaç?" to "Istanbul: 15 December 2026, 12:00\nKathmandu: 15 December 2026, 14:45",
            "Samsun ve İstanbul arasındaki saat farkı ne kadar?" to "Samsun and Istanbul have the same time.",
            "2026-03-29 Londra'da saat 01:30 iken Paris'te saat kaç?" to "This time falls in a daylight saving gap. Choose another time.",
            "2026-10-25 Londra'da saat 01:30 iken Paris'te saat kaç?" to "This time occurs twice. Choose a time away from the clock change."
        )
        cases.forEachIndexed { idx, (goal, expected) ->
            val equal=LocalTextTools.transform(goal)==expected
            val local=TaskRouting.choose(goal,false,false,false,false)==TaskRouting.Route.LOCAL_TEXT && !RemotePlan.eligible(goal)
            instrumentation.sendStatus(2,Bundle().apply{putString("zoneEngineCase",(idx+1).toString()+" pass="+(equal && local))})
            assertTrue(goal,equal && local)
        }
        assertNull(LocalTextTools.transform("Atlantis'te saat kaç?"))
    }
}