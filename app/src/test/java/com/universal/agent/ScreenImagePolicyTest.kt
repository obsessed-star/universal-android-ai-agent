package com.universal.agent

import com.universal.agent.core.ScreenImagePolicy
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ScreenImagePolicyTest {
    @Test fun knownLocalButtonColourAvoidsRedundantCloudVisionButUncertaintyAndNoEffectDoNot() {
        val s=screen("Günlük Görevler","Hepsini Al","1/1")
        for(tone in listOf("gray","gold")) {
            s.getJSONArray("nodes").getJSONObject(1).put("rewardButtonTone",tone)
            assertFalse(ScreenImagePolicy.automaticNeeded(s,false))
            assertTrue(ScreenImagePolicy.automaticNeeded(s,true))
        }
        s.getJSONArray("nodes").getJSONObject(1).put("rewardButtonTone","unknown")
        assertTrue(ScreenImagePolicy.automaticNeeded(s,false))
    }
    @Test fun normalRewardFlowUsesReadableTextButStillImagesRecoveryAndDialogs() {
        val goal="Git MLBB günlük görevleri topla"
        assertFalse(ScreenImagePolicy.captureAutomatically(goal,screen("Etkinlikler"),false))
        assertTrue(ScreenImagePolicy.captureAutomatically(goal,screen("Etkinlikler"),true))
        assertTrue(ScreenImagePolicy.captureAutomatically(goal,screen("Are you sure?"),false))
        assertTrue(ScreenImagePolicy.captureAutomatically("Ekranı incele",screen("Etkinlikler"),false))
        assertTrue(ScreenImagePolicy.captureAutomatically(goal,screen("Günlük Görevler","Hepsini Al","1/1"),false))
        assertTrue(ScreenImagePolicy.captureAutomatically(goal,screen("Daily Tasks","Claim All","1/1"),false))
    }

    @Test fun mixedShopWithActualFreeCaptionCanBeReadAsTextButConfirmationAndNoEffectStillRequireVision() {
        val page=screen("Mağaza")
        for(text in listOf("İlk Yükleme Hediyesi","Git","Satın Al","Ücretsiz","Günlük Kaynaklar"))
            page.getJSONArray("nodes").put(JSONObject().put("source","ocr").put("text",text))
        assertFalse(ScreenImagePolicy.automaticNeeded(page,false))
        assertTrue(ScreenImagePolicy.automaticNeeded(page,true))
        page.getJSONArray("nodes").put(JSONObject().put("source","ocr").put("text","Are you sure?"))
        assertTrue(ScreenImagePolicy.automaticNeeded(page,false))
    }
    @Test fun focusedImageCannotAuthorizeAGuessedCoordinateOrBypassTheOfferedTargetCatalog() {
        val goal="MLBB günlük görevleri topla";val coords=JSONObject().put("x",2520).put("y",151);val game=screen("Tasks")
        assertTrue(ScreenImagePolicy.unidentifiedRewardCoordinate(goal,"tap",coords,game,false))
        assertFalse(ScreenImagePolicy.unidentifiedRewardCoordinate(goal,"tap",coords,game,true))
        assertFalse(ScreenImagePolicy.unidentifiedRewardCoordinate(goal,"tap",JSONObject().put("id","ocr.tasks"),game,false))
        assertFalse(ScreenImagePolicy.unidentifiedRewardCoordinate("Ayarları aç","tap",coords,game,false))
    }
    @Test fun unlabelledGameTapNeedsFocusedImageEvenWithAFullScreenVisionDecision() {
        val goal="Git MLBB günlük görevleri topla";val coords=JSONObject().put("x",2632).put("y",152)
        val game=screen("Etkinlikler")
        assertTrue(ScreenImagePolicy.focusedRewardTapRequired(goal,"tap",coords,game,false))
        assertFalse(ScreenImagePolicy.focusedRewardTapRequired(goal,"tap",coords,game,true))
        assertFalse(ScreenImagePolicy.focusedRewardTapRequired(goal,"inspect_navigation",JSONObject().put("corner","top_right"),game,false))
        assertFalse(ScreenImagePolicy.focusedRewardTapRequired(goal,"tap",JSONObject().put("id","ocr.events"),game,false))
        assertFalse(ScreenImagePolicy.focusedRewardTapRequired("Ayarları aç","tap",coords,game,false))
        assertFalse(ScreenImagePolicy.focusedRewardTapRequired(goal,"tap",coords,game.put("observationMode","accessibility"),false))
    }
    private fun screen(vararg text:String)=JSONObject().put("observationMode","on-device OCR").put("nodes",JSONArray(text.map {
        JSONObject().put("source","ocr").put("text",it)}))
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
