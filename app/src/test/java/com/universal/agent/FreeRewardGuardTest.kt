package com.universal.agent

import com.universal.agent.core.FreeRewardGuard
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FreeRewardGuardTest {
    private val goal="Ücretsiz görev ve seviye ödüllerini al; para harcama"
    private fun screen(label:String)=JSONObject().put("nodes",JSONArray().put(JSONObject().put("id","target").put("text",label)
        .put("bounds",JSONArray(listOf(100,200,300,300)))))
    @Test fun gameplayCannotBecomeAClaimBecauseAVisualModelCallsItOne() {
        for(label in listOf("SIRALI","SIRALI MVP Korunması Aktif","Ranked","OYNA","Play","BAŞLAT","Start match"))
            assertNotNull(label,FreeRewardGuard.rejectionForLabel(goal,"$label claim"))
        assertNull(FreeRewardGuard.rejectionForLabel(goal,"Sıralı Ödülleri navigate"))
        assertNull(FreeRewardGuard.rejectionForLabel(goal,"Classic Guide navigate"))
    }
    @Test fun exchangeAndReminderCannotBeCalledFreeRewardsEvenWithAValidObservedId() {
        for(label in listOf("Takas","Takas Hatırlatıcısı","Satın Al","SATIN AL","Buy","Exchange","Redeem"))
            assertNotNull(label,FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","target"),screen(label)))
    }
    @Test fun coordinateLongPressAndBatchCannotBypassTheObservedSpendingLabel() {
        val screen=screen("Satın Al")
        for(name in listOf("tap","long_press")) assertNotNull(FreeRewardGuard.rejection(goal,name,JSONObject().put("x",200).put("y",250),screen))
        assertNotNull(FreeRewardGuard.rejection(goal,"tap_sequence",JSONObject().put("ids",JSONArray().put("target")),screen))
    }
    @Test fun FreeClaimsMilestonesShopNavigationAndBackRemainAvailable() {
        for(label in listOf("Hepsini AI","Ücretsiz Al","18","Etkinlik Mağazası","Görevler"))
            assertNull(label,FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","target"),screen(label)))
        assertNull(FreeRewardGuard.rejection(goal,"press_back",JSONObject(),screen("Takas")))
    }
    @Test fun unrelatedSettingTaskDoesNotBecomeARewardTask() {
        assertNull(FreeRewardGuard.rejection("Alarm kur","tap",JSONObject().put("id","target"),screen("Takas")))
    }
}
