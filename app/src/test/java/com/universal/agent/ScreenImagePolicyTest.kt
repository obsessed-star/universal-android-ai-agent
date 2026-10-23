package com.universal.agent

import com.universal.agent.core.ScreenImagePolicy
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ScreenImagePolicyTest {
    private fun screen(text:String)=JSONObject().put("observationMode","on-device OCR").put("nodes",JSONArray().put(
        JSONObject().put("source","ocr").put("text",text)))
    @Test fun readableCaptionsDoNotAutomaticallySpendAnotherVisionRequest() {
        assertFalse(ScreenImagePolicy.automaticNeeded(screen("Hepsini Al"),false))
        assertFalse(ScreenImagePolicy.automaticNeeded(screen("Git"),false))
    }
    @Test fun missingTextNumbersOnlyAndIneffectiveActionNeedAnImage() {
        assertTrue(ScreenImagePolicy.automaticNeeded(screen(""),false))
        assertTrue(ScreenImagePolicy.automaticNeeded(screen("400"),false))
        assertTrue(ScreenImagePolicy.automaticNeeded(screen("Hepsini Al"),true))
        assertFalse(ScreenImagePolicy.automaticNeeded(screen("Native").put("observationMode","accessibility"),true))
    }
    @Test fun textOnlyDecisionsCannotInventTapOrLongPressCoordinates() {
        val coords=JSONObject().put("x",100).put("y",200)
        assertTrue(ScreenImagePolicy.requiresImageForAction("tap",coords))
        assertTrue(ScreenImagePolicy.requiresImageForAction("long_press",coords))
        assertFalse(ScreenImagePolicy.requiresImageForAction("tap",JSONObject().put("id","ocr.git.0")))
        assertFalse(ScreenImagePolicy.requiresImageForAction("swipe",coords))
    }
    @Test fun recognizableBlockingDialogRequiresVisionDespiteReadableBackgroundText() {
        assertTrue(ScreenImagePolicy.automaticNeeded(screen("Ret Nedeni"),false))
        assertTrue(ScreenImagePolicy.automaticNeeded(screen("Satın Al"),false))
        assertTrue(ScreenImagePolicy.automaticNeeded(screen("Are you sure?"),false))
    }
}
