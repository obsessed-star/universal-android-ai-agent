package com.universal.agent

import com.universal.agent.core.LocalTextTools
import com.universal.agent.core.RemotePlan
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class TurkishNumericAmbiguityTest {
    @Test fun ambiguousGroupedWeightNeverYieldsAThousandfoldError() {
        val goal="1.000 gram kac kilo?"
        assertEquals(TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(goal,true,true,true,true))
        assertNull(LocalTextTools.transform(goal))
        assertFalse(RemotePlan.eligible(goal))
        assertEquals("1 kg",LocalTextTools.transform("1000 gram kac kilo?"))
        assertEquals("0.001 kg",LocalTextTools.transform("1,000 gram kac kilo?"))
        assertEquals("0.000125 kg",LocalTextTools.transform("0.125 gram kac kilo?"))
        assertEquals("150 cm",LocalTextTools.transform("1.5 m kac cm?"))
    }
    @Test fun unitPriceDoesNotTreatTurkishThousandsAsDecimals() {
        val goal="1.250 gram 125 TL ise kilosu kac lira?"
        assertEquals(TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(goal,true,true,true,true))
        assertNull(LocalTextTools.transform(goal))
        assertFalse(RemotePlan.eligible(goal))
        assertEquals("100.00 TL / kg",LocalTextTools.transform("1250 gram 125 TL ise kilosu kac lira?"))
        assertEquals("100000.00 TL / kg",LocalTextTools.transform("1,250 gram 125 TL ise kilosu kac lira?"))
    }
}
