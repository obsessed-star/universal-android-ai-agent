package com.universal.agent

import com.universal.agent.core.FreeRewardGuard
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FreeRewardGuardTest {
    @Test fun singleRewardScopeRejectsBulkThroughObservedAndVisualTargets() {
        val single="Giriş Görevleri sekmesinde yalnızca tamamlanmış bir ücretsiz ödülü al."
        val page=screen("Hepsini AI")
        val id=JSONObject().put("id","target")
        val point=JSONObject().put("x",100).put("y",75).put("label","Ödül Al").put("role","claim")
        page.getJSONArray("nodes").getJSONObject(0).put("bounds",JSONArray(listOf(95,65,120,85)))
        assertNotNull(FreeRewardGuard.rejection(single,"tap",id,page))
        assertNotNull(FreeRewardGuard.rejectionForVisualTarget(single,point,page))
        assertNotNull(FreeRewardGuard.rejection(single,"tap_sequence",JSONObject().put("ids",JSONArray().put("target")),page))
        assertNull(FreeRewardGuard.rejection(single,"tap",id,screen("Ücretsiz Al")))
        assertNull(FreeRewardGuard.rejection(goal,"tap",id,page))
    }

    @Test fun bareOcrProgressFractionsCannotBeClaimButtonsButNamedTabsRemainAvailable() {
        for(label in listOf("0/25","O/25","1 / 1","18")) {
            val s=screen(label);s.getJSONArray("nodes").getJSONObject(0).put("source","ocr")
            assertNotNull(label,FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","target"),s))
            assertNull(FreeRewardGuard.rejection(goal,"inspect_target",JSONObject().put("id","target"),s))
        }
        val tab=screen("Hepsi (0/20)");tab.getJSONArray("nodes").getJSONObject(0).put("source","ocr")
        assertNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","target"),tab))
    }
    @Test fun realMlbbChallengeButtonIsBlockedOutsideItsOcrGlyphBoxEvenWhenInferredAsBack() {
        val page=JSONObject(javaClass.getResource("/reward-policy/mlbb-star-challenge-overview.json")!!.readText())
        val nodes=page.getJSONArray("nodes")
        val challenge=(0 until nodes.length()).map {nodes.getJSONObject(it)}.single {it.optString("text").contains("Mücadele")}
        val b=challenge.getJSONArray("bounds")
        val point=JSONObject().put("x",b.getInt(2)+40).put("y",b.getInt(1)-20)
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",point,page))
        assertNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("x",180).put("y",50),page))
        assertNotNull(FreeRewardGuard.rejection(goal,"swipe",JSONObject(point.toString()).put("endX",1200).put("endY",500),page))
        assertNull(FreeRewardGuard.rejection(goal,"press_back",JSONObject(),page))
        for(role in listOf("navigate","claim","close")) {
            assertNotNull(FreeRewardGuard.rejectionForVisualTarget(goal,JSONObject(point.toString())
                .put("label","Geri").put("role",role),page))
            for(label in listOf("Mücadele","1 Mücadele","O1 Mücadele","O 1 Mücadele"))
                assertNotNull(FreeRewardGuard.rejectionForVisualTarget(goal,JSONObject().put("x",180).put("y",50)
                    .put("label",label).put("role",role),page))
        }
    }
    @Test fun activeGameplayCannotBeAuditedOrPlayedAsAFreeRewardPage() {
        val page=screen("Mevcut Puan: 1520");page.getJSONArray("nodes").put(JSONObject().put("id","life").put("text","Dirilmek için Paylaş"))
        assertNotNull(FreeRewardGuard.restrictedScene(goal,page))
        assertNotNull(FreeRewardGuard.rejection(goal,"swipe",JSONObject().put("x",100).put("y",100).put("endX",200).put("endY",200),page))
        assertNull(FreeRewardGuard.rejection(goal,"press_back",JSONObject(),page))
    }
    @Test fun rechargeRejectionOffersActualFreeCaptionForInspectionWithoutTappingIt() {
        val page=screen("Git")
        page.getJSONArray("nodes").put(JSONObject().put("id","title").put("text","İlk Yükleme Hediyesi"))
            .put(JSONObject().put("id","free").put("text","Ücretsiz"))
            .put(JSONObject().put("id","paid").put("text","Ücretsiz deneme için abone ol"))
        val candidates=FreeRewardGuard.inspectionCandidates(goal,page)
        assertEquals(1,candidates.length());assertEquals("free",candidates.getJSONObject(0).getString("id"))
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","target"),page))
        page.getJSONArray("nodes").getJSONObject(2).put("password",true)
        assertEquals(0,FreeRewardGuard.inspectionCandidates(goal,page).length())
    }
    @Test fun incomingInvitationAllowsOnlyExplicitDeclineAndBack() {
        val invite=screen("Reddet")
        invite.getJSONArray("nodes").put(JSONObject().put("id","accept").put("text","Kabul Et"))
            .put(JSONObject().put("id","invite").put("text","Seni KULÜP oynamaya davet ediyor."))
        assertNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","target"),invite))
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","accept"),invite))
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("x",500).put("y",20),invite))
        assertNull(FreeRewardGuard.rejection(goal,"press_back",JSONObject(),invite))
    }
    @Test fun dailyTasksShorthandKeepsSpendingAndMessagesOutsideCollection() {
        val command="Git MLBB'deki günlük görevleri topla"
        for(label in listOf("Satın Al","Gönder","Maç Başlat","Takas"))
            assertNotNull(label,FreeRewardGuard.rejection(command,"tap",JSONObject().put("id","target"),screen(label)))
        assertNull(FreeRewardGuard.rejection(command,"tap",JSONObject().put("id","target"),screen("Hepsini Al")))
    }
    @Test fun collectionCanAcknowledgeAReceiptButCannotConsumeItsItems() {
        for(label in listOf("Şimdi Kullan","Use Now"))
            assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","target"),screen(label)))
        assertNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","target"),screen("Tamam")))
    }
    @Test fun bareOcrTierNumbersCannotBypassFocusedRewardIconGrounding() {
        val s=screen("22");s.getJSONArray("nodes").getJSONObject(0).put("source","ocr")
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","target"),s))
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("x",200).put("y",250),s))
        assertNull(FreeRewardGuard.rejection(goal,"inspect_target",JSONObject().put("id","target"),s))
        assertNull(FreeRewardGuard.rejection("Hesap makinesinde 22 yaz","tap",JSONObject().put("id","target"),s))
        s.getJSONArray("nodes").getJSONObject(0).put("source","native").put("clickable",true)
        assertNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","target"),s))
    }
    @Test fun excludedControlsAreLabelledBeforeTheModelChoosesATarget() {
        val s=screen("Hediye")
        s.getJSONArray("nodes").put(JSONObject().put("id","claim").put("text","Hepsini Al").put("bounds",JSONArray(listOf(0,0,10,10))))
        FreeRewardGuard.annotate(goal,s)
        assertTrue(s.getJSONArray("nodes").getJSONObject(0).getBoolean("excludedFromRewardScope"))
        assertFalse(s.getJSONArray("nodes").getJSONObject(1).optBoolean("excludedFromRewardScope"))
        val other=screen("Gönder")
        FreeRewardGuard.annotate("Medya sesini değiştir",other)
        assertFalse(other.getJSONArray("nodes").getJSONObject(0).optBoolean("excludedFromRewardScope"))
    }
    @Test fun collectingRewardsDoesNotAuthorizeMessagesIncludingCannedInvitationReplies() {
        for(label in listOf("Gönder","SEND","Paylaş","Send message","Davet Et","Davet","Invite","Invite friend")) {
            assertNotNull(label,FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","target"),screen(label)))
            assertNotNull(label,FreeRewardGuard.rejection(goal,"tap",JSONObject().put("x",200).put("y",250),screen(label)))
        }
        val reply=screen("Bekle, ben davet edeyim.")
        reply.getJSONArray("nodes").put(JSONObject().put("id","title").put("text","Ret Nedeni"))
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","target"),reply))
        assertNull(FreeRewardGuard.rejection(goal,"press_back",JSONObject(),reply))
        assertNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","target"),screen("Hepsini Al")))
    }
    @Test fun observedRechargeGiftPathAndRealMoneyPricesAreBlockedBeforeNavigation() {
        for(label in listOf("ilk Yükleme Hediyesi","Yükleme Yap","YÜKLEME","Ilk Yukleme Hediyesi","First Top-Up Gift","Recharge reward","Abone Ol","₺155,99","155,99 TL","$9.99"))
            assertNotNull(label,FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","target"),screen(label)))
        val offer=screen("Git")
        offer.getJSONArray("nodes").put(JSONObject().put("id","title").put("text","İlk Yükleme Hediyesi").put("bounds",JSONArray(listOf(0,0,100,50))))
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","target"),offer))
    }
    @Test fun rechargePageRejectsUnlabelledCoordinatesAndKeepsExitAvailable() {
        val page=screen("YÜKLEME YAP")
        for(name in listOf("tap","long_press")) assertNotNull(FreeRewardGuard.rejection(goal,name,JSONObject().put("x",900).put("y",900),page))
        assertNull(FreeRewardGuard.rejection(goal,"press_back",JSONObject(),page))
        assertNull(FreeRewardGuard.rejection(goal,"press_home",JSONObject(),page))
        assertNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","target"),screen("Ücretsiz Elmas Ödülü")))
    }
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
