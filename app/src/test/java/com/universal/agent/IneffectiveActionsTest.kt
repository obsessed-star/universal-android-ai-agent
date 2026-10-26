package com.universal.agent

import com.universal.agent.core.IneffectiveActions
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class IneffectiveActionsTest {
    @Test fun ineffectiveBackRemainsKnownAfterReadsAndExpandedPerformanceOverlayChanges() {
        fun page(overlay:String)=screen().also {it.getJSONArray("nodes").put(JSONObject()
            .put("id",overlay).put("source","ocr").put("text",overlay).put("bounds",JSONArray(listOf(400,270,1100,320))))}
        val before=page("20:50 144FPS 1,65 KB/s 37% 1,3h")
        val after=page("20:51 142FPS 0,11 KB/s 38% 1,2h")
        val guard=IneffectiveActions()
        guard.record("press_back",JSONObject(),before,after,state,state)
        guard.record("get_screen",JSONObject(),after,after,state,state)
        assertTrue(guard.repeated("press_back",JSONObject(),after,state))
        assertFalse(guard.repeated("press_back",JSONObject(),screen(counter="30"),state))
        assertEquals(com.universal.agent.core.ScreenConsistency.signature(before),com.universal.agent.core.ScreenConsistency.signature(after))
    }
    @Test fun noisyFpsHeaderCannotHideAnIneffectiveActionButRewardCounterStillCanChange() {
        fun withFps(value:String,counter:String="15"):JSONObject {
            val screen=screen(counter=counter)
            screen.getJSONArray("nodes").put(JSONObject().put("id","fps").put("source","ocr").put("text",value)
                .put("bounds",JSONArray(listOf(600,20,760,50))))
            return screen
        }
        val before=withFps("144FPS");val after=withFps("O144FPS")
        val guard=IneffectiveActions();guard.record("tap",tap("ocr-old"),before,after,state,state)
        assertTrue(guard.repeated("tap",tap("ocr-old"),withFps("141FPS NEW"),state))
        assertEquals(com.universal.agent.core.ScreenConsistency.signature(before),com.universal.agent.core.ScreenConsistency.signature(after))
        assertFalse(guard.repeated("tap",tap("ocr-old"),withFps("O144FPS",counter="30"),state))
    }
    private fun screen(id:String="ocr-old",counter:String="15")=JSONObject().put("package","example.game").put("windowId",7)
        .put("width",1000).put("height",600).put("observationMode","on-device OCR")
        .put("nodes",JSONArray(listOf("Etkinlikler","Günlük","Ödüller","Hepsini Al",counter).mapIndexed {i,text->
            JSONObject().put("id",if(i==3) id else "row$i").put("source","ocr").put("text",text)
                .put("bounds",JSONArray(listOf(100+i*100,100,180+i*100,150)))
        }))
    private fun tap(id:String)=JSONObject().put("id",id)
    private val state=JSONObject().put("mediaVolume",4)

    @Test fun changingOcrIdAndSwitchingToCoordinatesCannotRepeatAnIneffectiveTap() {
        val guard=IneffectiveActions();val before=screen();val after=screen("ocr-new")
        guard.record("tap",tap("ocr-old"),before,after,state,state)
        assertTrue(guard.repeated("tap",tap("ocr-new"),after,state))
        assertEquals("[\"ocr-new\"]",guard.blockedTapIds(after,state).toString())
        assertEquals(0,guard.blockedTapIds(screen(counter="30"),state).length())
        assertTrue(guard.repeated("tap",JSONObject().put("x",440).put("y",125),after,state))
        assertFalse(guard.repeated("tap",JSONObject().put("x",140).put("y",125),after,state))
    }
    @Test fun interveningReadOrAnotherNoEffectActionDoesNotEraseFailure() {
        val guard=IneffectiveActions();val screen=screen()
        guard.record("tap",tap("ocr-old"),screen,screen,state,state)
        guard.record("get_screen",JSONObject(),screen,screen,state,state)
        guard.record("tap",JSONObject().put("x",140).put("y",125),screen,screen,state,state)
        assertTrue(guard.repeated("tap",tap("ocr-old"),screen,state))
    }
    @Test fun changedRewardCounterDeviceStateOrWindowPermitsReevaluation() {
        val guard=IneffectiveActions();val screen=screen()
        guard.record("tap",tap("ocr-old"),screen,screen,state,state)
        assertFalse(guard.repeated("tap",tap("ocr-old"),screen(counter="30"),state))
        assertFalse(guard.repeated("tap",tap("ocr-old"),screen,JSONObject().put("mediaVolume",5)))
        assertFalse(guard.repeated("tap",tap("ocr-old"),screen().put("windowId",8),state))
        assertFalse(guard.repeated("tap",tap("ocr-old"),screen().put("package","other.game"),state))
    }
    @Test fun successfulClaimIsNotRecordedAsAnIneffectiveAction() {
        val guard=IneffectiveActions();val before=screen();val after=screen(counter="30")
        guard.record("tap",tap("ocr-old"),before,after,state,state)
        assertFalse(guard.repeated("tap",tap("ocr-old"),after,state))
    }
    @Test fun unchangedSwipePaneIsBlockedEvenWhenDurationChanges() {
        val guard=IneffectiveActions();val screen=screen()
        val args=JSONObject().put("x",440).put("y",500).put("endX",440).put("endY",100).put("milliseconds",400)
        guard.record("swipe",args,screen,screen,state,state)
        assertTrue(guard.repeated("swipe",JSONObject(args.toString()).put("milliseconds",700),screen,state))
        assertFalse(guard.repeated("swipe",JSONObject(args.toString()).put("endY",550),screen,state))
    }
}
