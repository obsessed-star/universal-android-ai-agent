package com.universal.agent

import com.universal.agent.core.ScreenSettler
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ScreenSettlerTest {
    @Test fun missingRootDuringAppLaunchIsReadAgainWithoutRepeatingTheAction()=runBlocking {
        var time=0L; var reads=0
        val result=ScreenSettler.await(null,{
            reads++
            if(time<240) throw com.universal.agent.core.ScreenUnavailableException("transition")
            screen("Game lobby")
        },{time+=it},{time})
        assertEquals(240L,time)
        assertEquals(4,reads)
        assertEquals("Game lobby",result.getJSONArray("nodes").getJSONObject(0).getString("text"))
    }
    @Test fun persistentlyUnavailableRootStopsWithinThreeSeconds()=runBlocking {
        var time=0L
        try {
            ScreenSettler.await(null,{throw com.universal.agent.core.ScreenUnavailableException("gone")},{time+=it},{time})
            fail("Must report missing observation")
        } catch(_:com.universal.agent.core.ScreenUnavailableException) { assertTrue(time in 3000L..3080L) }
    }
    @Test fun lockOrProtectedScreenErrorsAreNeverRetried()=runBlocking {
        var sleeps=0
        try {
            ScreenSettler.await(null,{throw IllegalStateException("Telefon kilitli")},{sleeps++},{0L})
            fail("Must preserve the protection error")
        } catch(e:IllegalStateException) { assertEquals("Telefon kilitli",e.message) }
        assertEquals(0,sleeps)
    }
    @Test fun cancellationIsNotConvertedToAWindowRetry()=runBlocking {
        var sleeps=0
        try {
            ScreenSettler.await(null,{throw kotlinx.coroutines.CancellationException("stop")},{sleeps++},{0L})
            fail("Must stop")
        } catch(_:kotlinx.coroutines.CancellationException) { assertEquals(0,sleeps) }
    }
    @Test fun shortExplicitWaitIsAllowedButNegativeAndUnboundedWaitsAreRejected() {
        com.universal.agent.tools.ToolCatalog.validate("wait",JSONObject().put("milliseconds",80))
        for(value in listOf(-1,0,79,10001)) assertThrows(IllegalArgumentException::class.java) {
            com.universal.agent.tools.ToolCatalog.validate("wait",JSONObject().put("milliseconds",value))
        }
    }
    private fun screen(text:String)=JSONObject().put("package","example").put("nodes",JSONArray().put(
        JSONObject().put("id","label").put("text",text).put("bounds",JSONArray(listOf(0,0,100,100)))))
    @Test fun preflightReadHasNoArtificialSleep()=runBlocking {
        var sleeps=0
        assertEquals("Ready",ScreenSettler.await(null,{screen("Ready")},{sleeps++},{0L}).getJSONArray("nodes").getJSONObject(0).getString("text"))
        assertEquals(0,sleeps)
    }
    @Test fun immediatelyChangedScreenContinuesAfterOneShortStabilityCheck()=runBlocking {
        var time=0L
        ScreenSettler.await(screen("Before"),{screen("After")},{time+=it},{time})
        assertEquals(80L,time)
    }
    @Test fun delayedTransitionDoesNotTreatTheOldScreenAsReady()=runBlocking {
        var time=0L
        val result=ScreenSettler.await(screen("Before"),{screen(if(time<240) "Before" else "After")},{time+=it},{time})
        assertEquals(320L,time)
        assertEquals("After",result.getJSONArray("nodes").getJSONObject(0).getString("text"))
    }
    @Test fun noEffectAndContinuousAnimationHaveBoundedWaits()=runBlocking {
        var time=0L
        ScreenSettler.await(screen("Same"),{screen("Same")},{time+=it},{time})
        assertEquals(640L,time)
        time=0L
        ScreenSettler.await(screen("Before"),{screen("Frame $time")},{time+=it},{time})
        assertEquals(1200L,time)
    }
    @Test fun blankTransitionIsNotAcceptedAsSettled()=runBlocking {
        var time=0L
        ScreenSettler.await(screen("Before"),{screen(if(time<320) "" else "After")},{time+=it},{time})
        assertEquals(400L,time)
    }
    @Test fun visibleLoadingDoesNotLookReadyMerelyBecauseItsLabelIsUnchanged()=runBlocking {
        var time=0L
        ScreenSettler.await(screen("Before"),{screen(if(time<400) "Yükleniyor…" else "After")},{time+=it},{time})
        assertEquals(480L,time)
    }
}
