package com.universal.agent

import com.universal.agent.core.FreeRewardGuard
import com.universal.agent.core.LocalRewardActions
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GiftTransferGuardTest {
    private val goal="Mobile Legends günlük ödüllerini topla"
    private fun screen(vararg labels:String)=JSONObject().put("package","game").put("windowId",8)
        .put("nodes",JSONArray(labels.mapIndexed {i,text->JSONObject().put("id","n$i").put("text",text)
            .put("bounds",JSONArray(listOf(10,100+i*50,150,140+i*50)))}))

    @Test fun ambiguousGiftButtonsCannotBeRelabelledAsClaimsOrNavigation() {
        for(label in listOf("Hediye","HEDİYE","Hediyeler","Gift","Gifts","Kostüm Hediyesi","Hediye Et","Hediye Gönder","Send Gift","Ücretsiz Hediye Gönder")) {
            assertNotNull(label,FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","n0"),screen(label)))
            assertNotNull(label,FreeRewardGuard.rejectionForLabel(goal,"$label claim"))
            assertNotNull(label,FreeRewardGuard.rejectionForLabel(goal,"$label navigate"))
        }
    }
    @Test fun receivingDirectionRemainsAvailableWithoutGrantingSendingPermission() {
        for(label in listOf("Ücretsiz Hediye","Free Gift","Hediye Al","Hediyeyi Al","Claim Gift","Collect Gifts","Gelen Hediyeler","Alınan Hediyeler"))
            assertNull(label,FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","n0"),screen(label)))
        assertNotNull(FreeRewardGuard.rejection("Collect daily gifts","tap",JSONObject().put("id","n0"),screen("Gift")))
    }
    @Test fun actualOutgoingPageMarkersBlockEveryInteractionAndCaptureEvenForAnUnlabelledTarget() {
        // Recorded UI wording, anonymized content: no real recipients, item or account balance.
        val page=screen("Kostüm Hediyesi","Aramak için arkadaşının adını gir","Hediye","Hediye Edilebilir Elmas:0")
        assertNotNull(FreeRewardGuard.restrictedScene(goal,page))
        for(action in listOf("tap","long_press","tap_sequence","swipe","type_text","get_screen","inspect_target","get_ui_hierarchy","get_screen_text")) {
            val args=JSONObject().put("x",900).put("y",900).put("id","n2")
            if(action=="tap_sequence") args.put("ids",JSONArray().put("n2"))
            assertNotNull(action,FreeRewardGuard.rejection(goal,action,args,page))
        }
        for(action in listOf("press_back","press_home","stop_task")) assertNull(FreeRewardGuard.rejection(goal,action,JSONObject(),page))
    }
    @Test fun recipientFormAndGiftableCurrencyEachIdentifyOutgoingContext() {
        assertNotNull(FreeRewardGuard.restrictedScene(goal,screen("Giftable Diamonds: 0","Confirm")))
        assertNotNull(FreeRewardGuard.restrictedScene(goal,screen("Choose a recipient","Gifts","Send")))
        assertNotNull(FreeRewardGuard.restrictedScene(goal,screen("HediyeEdilebilirElmas:0","Onayla")))
        assertNull(FreeRewardGuard.restrictedScene(goal,screen("Hediye Etkinliği","Ücretsiz Al")))
    }
    @Test fun completedGiftMissionIsNotAnOutgoingRecipientPage() {
        val mission=screen("Düzenli Görevler","Bir arkadaşına hediye gönder 1/1","Hepsini Al")
        assertNull(FreeRewardGuard.restrictedScene(goal,mission))
        assertNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","n2"),mission))
        assertNull(LocalRewardActions().candidate(goal,mission)) // OCR has no enabled state.
        mission.getJSONArray("nodes").getJSONObject(2).put("source","native").put("clickable",true).put("enabled",true)
        assertNotNull(LocalRewardActions().candidate(goal,mission))
    }
    @Test fun localShortcutsCannotTouchDimmedCollectControlsBehindOutgoingDialog() {
        val modal=screen("Düzenli Görevler","Haftalık 1/1","Hepsini Al","Kostüm Hediyesi","Hediye Edilebilir Elmas:0")
        assertNull(LocalRewardActions().candidate(goal,modal))
        val forgedReceipt=screen("Alınan Ödüller","Cam Kılıç","Tamam","Hediye Edilebilir Elmas:0")
        assertNull(LocalRewardActions().candidate(goal,forgedReceipt))
        val actualReceipt=screen("Alınan Ödüller","Kostüm Hediyesi","Tamam")
        assertNull(FreeRewardGuard.restrictedScene(goal,actualReceipt))
        assertNotNull(LocalRewardActions().candidate(goal,actualReceipt))
    }
    @Test fun descriptionsMultilineTextAndChangingIdsDoNotBypassTheGuard() {
        val page=screen("Hediye")
        page.getJSONArray("nodes").getJSONObject(0).put("text","").put("description","HEDİYE").put("id","new.hash")
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","new.hash"),page))
        val title=screen("YÜKLEME\nYAP")
        title.getJSONArray("nodes").getJSONObject(0).put("description","YÜKLEME\nYAP")
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("x",900).put("y",900),title))
    }
    @Test fun unrelatedTasksAreNotGivenARewardCollectionCapability() {
        assertNull(FreeRewardGuard.restrictedScene("Alarm kur",screen("Kostüm Hediyesi")))
        assertNull(FreeRewardGuard.rejection("Alarm kur","tap",JSONObject().put("id","n0"),screen("Hediye")))
    }
}
