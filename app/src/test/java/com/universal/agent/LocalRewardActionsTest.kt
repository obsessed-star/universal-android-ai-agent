package com.universal.agent

import com.universal.agent.core.LocalRewardActions
import com.universal.agent.core.RewardTaskRows
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LocalRewardActionsTest {
    @Test fun standardPointTasksPairTheDailyCounterWithItsCaptionAbove() {
        fun row(id:String,text:String,x:Int,y:Int,w:Int)=JSONObject().put("id",id).put("text",text)
            .put("source","ocr").put("bounds",JSONArray(listOf(x,y,x+w,y+27)))
        val bulk=row("all","Hepsini Al",2220,1075,165).put("rewardButtonTone","gold")
        val rows=JSONArray()
            .put(row("standard","Standart Görevler",1673,123,265).put("rewardTabTone","gold").put("rewardTabState","selected"))
            .put(row("cumulative","Birikmeli Görevler",2152,123,265).put("rewardTabTone","purple").put("rewardTabState","other"))
            .put(row("login","(Günlük) Oyuna giriş yap.",1731,242,342))
            .put(row("earned","1/1",1730,326,43))
            .put(row("team","(Haftalık) Takım üyeleriyle 1 maç at.",1730,625,480))
            .put(row("unearned","0/1",1731,713,43))
            .put(bulk)
        rows.put(row("total", "Toplam", 822, 1089, 78))
        rows.put(row("points", "(0", 825, 1000, 80).put("bounds",JSONArray(listOf(825,1000,905,1079))))
        repeat(3) { i -> rows.put(row("event.$i","Observed event ${i + 1}",268,210+i*218,185).put("ocrLineCount",2)) }
        val page=screen().put("package","com.mobile.legends").put("width",2688).put("height",1216)
            .put("observationMode","on-device OCR").put("nodes",rows)
        assertEquals(listOf(true,false),RewardTaskRows.inlineProgress(page,bulk).map {it.complete})
        assertEquals("all",LocalRewardActions().candidate(goal,page)?.optString("id"))
        val after=JSONObject(page.toString())
        val updated=after.getJSONArray("nodes")
        updated.getJSONObject(8).put("text","1")
        updated.remove(6)
        assertTrue(RewardTaskRows.earnedUseIncreased(page,after,bulk))
        updated.getJSONObject(0).put("rewardTabState","other")
        updated.getJSONObject(1).put("rewardTabState","selected")
        assertFalse(RewardTaskRows.earnedUseIncreased(page,after,bulk))
        rows.getJSONObject(3).put("text","0/1")
        assertNull(LocalRewardActions().candidate(goal,page))
    }
    @Test fun zeroPriceSingleDrawIsSeparateFromThePaidMultiDraw() {
        fun row(id:String,text:String,x:Int,y:Int,w:Int)=JSONObject().put("id",id).put("text",text)
            .put("source","ocr").put("bounds",JSONArray(listOf(x,y,x+w,y+26)))
        val rows=JSONArray().put(row("store","Mağaza ?",385,25,195)).put(row("draws","Çekiliş A",215,420,160))
            .put(row("zodiac","Zodyak Çağrısı",120,793,205)).put(row("stars","Yıldız Çağrısı",145,673,181))
            .put(row("notice","1 ücretsiz hakkın var. Hemen dene!",1198,1006,297))
            .put(row("price","0 29",1281,1059,56)).put(row("single","1X",1389,1062,44))
            .put(row("paid","10X",1934,1057,64))
        val page=JSONObject().put("package","com.mobile.legends").put("observationMode","on-device OCR")
            .put("width",2688).put("height",1216).put("nodes",rows)
        assertEquals("single",LocalRewardActions().candidate(goal,page)?.getString("id"))
        assertNotNull(com.universal.agent.security.CheckoutGuard.actionRejection("tap",JSONObject().put("id","paid"),page))
        rows.getJSONObject(5).put("text","20")
        assertNull(LocalRewardActions().candidate(goal,page))
        assertNotNull(com.universal.agent.security.CheckoutGuard.actionRejection("tap",JSONObject().put("id","single"),page))
    }
    @Test fun luckyWheelRequiresItsObservedStoreAndExplicitFreeControl() {
        fun row(id:String,text:String,x:Int,y:Int,w:Int)=JSONObject().put("id",id).put("text",text)
            .put("source","ocr").put("bounds",JSONArray(listOf(x,y,x+w,y+26)))
        val rows=JSONArray().put(row("store","Mağaza",385,25,195)).put(row("draws","Çekiliş A",215,420,160))
            .put(row("wheel","Şanslı Çark",187,1027,145)).put(row("zodiac","Zodyak Çağrısı",120,793,205))
            .put(row("lucky-shop","Şanslı Mağaza",975,32,195)).put(row("action","Ücretsiz",1976,559,135))
        val page=JSONObject().put("package","com.mobile.legends").put("observationMode","on-device OCR")
            .put("width",2688).put("height",1216).put("nodes",rows)
        assertEquals("action",LocalRewardActions().candidate(goal,page)?.getString("id"))
        rows.getJSONObject(4).put("text","Yeni Teklif")
        assertNull(LocalRewardActions().candidate(goal,page))
        rows.getJSONObject(4).put("text","Şanslı Mağaza")
        rows.getJSONObject(5).put("text","20")
        assertNull(LocalRewardActions().candidate(goal,page))
    }
    @Test fun onlyTheTileWithItsOwnFreePriceAndDailyStockCanBeClaimed() {
        fun row(id:String,text:String,x:Int,y:Int,width:Int,height:Int)=JSONObject().put("id",id)
            .put("text",text).put("source","ocr").put("bounds",JSONArray(listOf(x,y,x+width,y+height)))
        val rows=JSONArray()
            .put(row("shop","MAĞAZA",382,24,202,45)).put(row("limit","Günlük Limit: 1/1",1733,474,198,20))
            .put(row("name","Günlük Kaynaklar",1766,652,242,29)).put(row("free","Ücretsiz",1827,713,115,30))
            .put(row("paid","15 Elmas",2175,713,90,30)).put(row("top-up","İlk Yükleme Hediyesi",970,180,405,48))
        val shop=JSONObject().put("package","com.mobile.legends").put("observationMode","on-device OCR")
            .put("width",2688).put("height",1216).put("nodes",rows)
        val rewards=LocalRewardActions()
        val claim=rewards.candidate(goal,shop)!!
        assertEquals("free",claim.getString("id"))
        assertNotNull(com.universal.agent.core.FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","paid"),shop))
        rows.getJSONObject(1).put("text","Günlük Limit: 0/1")
        assertNull(rewards.candidate(goal,shop))
        rows.getJSONObject(1).put("text","Günlük Limit: 1/1")
        rewards.recordResult("tap",claim,shop,JSONObject().put("ok",true).put("accepted",true),goal)
        assertNull(rewards.candidate(goal,shop))
    }
    @Test fun anUnseenInlineTaskPaneIsDetectedFromAlignedRowsAndTheCurrentGoldBulkControl() {
        fun row(id:String,text:String,left:Int,top:Int,right:Int) = JSONObject().put("id",id).put("text",text).put("source","ocr")
            .put("bounds",JSONArray(listOf(left,top,right,top+30)))
        val rows=JSONArray()
            .put(row("heading","Brand-new weekly bonus",630,62,855))
            .put(row("log","Oyuna giriş yap",620,150,775))
            .put(row("met","1/1",910,150,940))
            .put(row("games","Birlikte üç maç oyna",620,278,799))
            .put(row("unmet","1/3",912,278,943))
            .put(row("bulk","Hepsini Al",840,520,947).put("rewardButtonTone","gold"))
        val page=JSONObject().put("package","new.game").put("windowId",4).put("width",1000).put("height",600).put("nodes",rows)
        val actions=LocalRewardActions()
        assertEquals("bulk",actions.candidate(goal,page)?.getString("id"))
        actions.markAttempt(page)
        rows.getJSONObject(5).put("id","fresh-bulk-id")
        assertNull(actions.candidate(goal,page))
        rows.getJSONObject(2).put("text","0/1")
        assertNull(LocalRewardActions().candidate(goal,page))
        rows.getJSONObject(2).put("text","1/1")
        rows.put(row("premium","Ücretsiz Elmas",620,365,780))
        assertEquals("fresh-bulk-id", LocalRewardActions().candidate(goal,page)?.getString("id"))
        rows.getJSONObject(5).put("text","Hepsini Al • 20 Elmas karşılığı")
        assertNull(LocalRewardActions().candidate(goal,page))
    }
    @Test fun singleLoginRewardNeverUsesTheObservedGoldCollectAllButton() {
        val s=screen("Giriş Görevleri","Oyuna giriş yap. 1/1","Hepsini AI")
        s.getJSONArray("nodes").getJSONObject(2).put("source","ocr").put("rewardButtonTone","gold")
        assertNull(LocalRewardActions().candidate("Yalnızca zaten kazanılmış bir ücretsiz giriş ödülü al.",s))
        assertNull(LocalRewardActions().candidate("Günlük ödülleri topla; Hepsini Al düğmesine basma.",s))
        assertEquals("row2",LocalRewardActions().candidate(goal,s)?.getString("id"))
    }
    @Test fun alreadyEarnedLoginTaskCanBeCollectedNextToInstructionsAboutInviting() {
        fun row(id:String,text:String,bounds:List<Int>)=JSONObject().put("id",id).put("text",text)
            .put("source","ocr").put("bounds",JSONArray(bounds))
        val rows=JSONArray().put(row("login","Oyuna giriş yap. (1/1)",listOf(580,200,720,225)))
            .put(row("help","Başkalarına yardım et. (0/1)",listOf(580,390,790,420)))
            .put(row("description","Daha iyi bir indirim için arkadaşlarını davet edebilirsin.",listOf(585,700,940,750)))
            .put(row("bulk","Hepsini Al",listOf(835,860,937,905)).put("rewardButtonTone","gold"))
        val page=JSONObject().put("package","com.mobile.legends").put("windowId",4)
            .put("width",1000).put("height",1000).put("nodes",rows)
        assertEquals("bulk",LocalRewardActions().candidate(goal,page)?.getString("id"))
        rows.put(row("count","Kendin Pazarlık Kalan Hak: 2",listOf(440,850,525,905)))
        val after=JSONObject(page.toString())
        after.getJSONArray("nodes").getJSONObject(3).put("rewardButtonTone","gray")
        assertFalse(RewardTaskRows.earnedUseIncreased(page,after,rows.getJSONObject(3)))
        after.getJSONArray("nodes").getJSONObject(4).put("text","Kendin Pazarlik Kalan Hak: 3")
        assertTrue(RewardTaskRows.earnedUseIncreased(page,after,rows.getJSONObject(3)))
        after.getJSONArray("nodes").getJSONObject(3).put("rewardButtonTone","gold")
        assertFalse(RewardTaskRows.earnedUseIncreased(page,after,rows.getJSONObject(3)))
        rows.getJSONObject(4).put("text","X35")
        after.getJSONArray("nodes").getJSONObject(3).put("rewardButtonTone","gray")
        after.getJSONArray("nodes").getJSONObject(4).put("text","X36")
        assertFalse(RewardTaskRows.earnedUseIncreased(page,after,rows.getJSONObject(3)))
        listOf(60,100,135).forEachIndexed {index,tier ->
            val x=555+index*65
            val marker=row("tier$index",tier.toString(),listOf(x,870,x+25,900))
            rows.put(marker); after.getJSONArray("nodes").put(JSONObject(marker.toString()))
        }
        assertTrue(RewardTaskRows.earnedUseIncreased(page,after,rows.getJSONObject(3)))
        rows.getJSONObject(2).put("text","Satın alma onayı")
        assertNull(LocalRewardActions().candidate(goal,page))
    }

    @Test fun actualHeaderlessTaskDrawerAllowsOneGoldBulkAttemptAndRequiresAnEarnedCounter() {
        val s=JSONObject(javaClass.getResource("/reward-policy/mlbb-headerless-drawer.json")!!.readText())
            .put("rewardAreaIdentity","Efsanelerle Dolu On Yil")
        val rows=s.getJSONArray("nodes")
        val bulk=(0 until rows.length()).map {rows.getJSONObject(it)}.single {it.getString("text")=="Hepsini AI"}
        bulk.put("rewardButtonTone","gold")
        val actions=LocalRewardActions()
        assertEquals(bulk.getString("id"),actions.candidate(goal,s)!!.getString("id"))
        actions.markAttempt(s);bulk.put("id","new-ocr-id")
        assertNull(actions.candidate(goal,s))
        bulk.put("rewardButtonTone","gray");assertNull(LocalRewardActions().candidate(goal,s))
        bulk.put("rewardButtonTone","gold")
        for(i in 0 until rows.length()) {
            val row=rows.getJSONObject(i);row.put("text",row.getString("text").replace("1/1","0/1"))
        }
        assertNull(LocalRewardActions().candidate(goal,s))
    }
    @Test fun staleRejectedProposalDoesNotConsumeTheOnlyLocalClaimAttempt() {
        val s=screen("Düzenli Görevler","1/1","Hepsini Al");val a=LocalRewardActions()
        val args=a.candidate(goal,s)!!
        a.recordResult("tap",args,s,JSONObject().put("ok",false).put("accepted",false))
        assertNotNull(a.candidate(goal,s))
        a.recordResult("tap",args,s,JSONObject().put("ok",true).put("accepted",true))
        assertNull(a.candidate(goal,s))
    }
    @Test fun identicalPanelCaptionsInDifferentEventsAndTabsDoNotHideEarnedClaims() {
        val actions=LocalRewardActions()
        val first=screen("Giriş Görevleri","Maç Görevleri","1/1","Hepsini Al").put("rewardAreaIdentity","Event A")
        first.getJSONArray("nodes").getJSONObject(0).put("rewardTabState","selected")
        first.getJSONArray("nodes").getJSONObject(1).put("rewardTabState","other")
        assertNotNull(actions.candidate(goal,first));actions.markAttempt(first)
        assertNull(actions.candidate(goal,first))
        val otherEvent=JSONObject(first.toString()).put("rewardAreaIdentity","Event B")
        assertNotNull(actions.candidate(goal,otherEvent))
        val otherTab=JSONObject(first.toString())
        otherTab.getJSONArray("nodes").getJSONObject(0).put("rewardTabState","other")
        otherTab.getJSONArray("nodes").getJSONObject(1).put("rewardTabState","selected")
        assertNotNull(actions.candidate(goal,otherTab))
    }
    @Test fun grayOrUnknownOcrBulkControlsAreNeverTriedJustBecauseTheCounterIsComplete() {
        for(tone in listOf("gray","unknown","")) {
            val s=screen("Giriş Görevleri","1/1","Hepsini Al")
            s.getJSONArray("nodes").getJSONObject(2).put("source","ocr").put("rewardButtonTone",tone)
            assertNull(LocalRewardActions().candidate(goal,s))
        }
    }
    @Test fun renewedBulkCaptionMustStillBeGoldAndInTheSameTaskPane() {
        val before=screen("Giriş Görevleri","1/1","Hepsini Al").put("observationMode","on-device OCR")
            .put("rewardAreaIdentity","Event A")
        before.getJSONArray("nodes").getJSONObject(2).put("source","ocr").put("rewardButtonTone","gold")
        val after=JSONObject(before.toString())
        val button=after.getJSONArray("nodes").getJSONObject(2).put("id","fresh").put("text","Hepsini AI")
        val rewards=LocalRewardActions()
        val old=rewards.candidate(goal,before)!!
        assertEquals("fresh",rewards.freshBulkTarget(goal,old,before,after)?.getString("id"))
        button.put("rewardButtonTone","gray")
        assertNull(rewards.freshBulkTarget(goal,old,before,after))
        button.put("rewardButtonTone","gold")
        after.put("rewardAreaIdentity","Event B")
        assertNull(rewards.freshBulkTarget(goal,old,before,after))
    }
    @Test fun explicitOcrBulkCaptionPermitsOneAttemptButNeverClaimsEnabledOrSuccessfulState() {
        val actions=LocalRewardActions()
        val s=screen("Düzenli Görevler","Günlük 1/1","Hepsini Al")
        s.getJSONArray("nodes").getJSONObject(2).put("source","ocr").put("clickable",false).put("rewardButtonTone","gold").remove("enabled")
        val candidate=actions.candidate(goal,s)!!
        assertEquals("row2",candidate.getString("id"))
        assertFalse(candidate.has("verified"));assertFalse(candidate.has("enabled"))
        actions.markAttempt(s)
        s.getJSONArray("nodes").getJSONObject(2).put("id","changed.ocr.hash")
        assertNull(actions.candidate(goal,s))
    }
    @Test fun animatedArtAndOcrNoiseCannotRearmAnAlreadyAttemptedBulkClaim() {
        val actions=LocalRewardActions()
        val first=screen("Düzenli Görevler","Günlük 1/1","Hepsini AI","Layla'nın Ücretsiz Kostümü","26g 15sa","560")
        assertNotNull(actions.candidate(goal,first))
        actions.markAttempt(first)
        // Real-device regression: all checkmarks were already claimed; artwork OCR changed
        // every frame and the old whole-screen key tapped a disabled Claim All repeatedly.
        for(noise in listOf("WÜcretsiz Kostüma","Vücretsiz Yeni Kostun","Klasik Sıralı 1.000")) {
            val next=screen("Düzenli Görevler","Günlük 1/1","Hepsini Al",noise,"26g 14sa","560")
            assertNull(actions.candidate(goal,next))
        }
    }
    @Test fun plannerCannotRearmAnAttemptedBulkButtonButCanSelectOtherTabs() {
        val actions=LocalRewardActions();val s=screen("Düzenli Görevler","1/1","Hepsini Al","Mücadele Görevleri")
        assertFalse(actions.repeatedBulk("tap",JSONObject().put("id","row2"),s))
        actions.markAttempt(s)
        assertTrue(actions.repeatedBulk("tap",JSONObject().put("id","row2"),s))
        assertFalse(actions.repeatedBulk("tap",JSONObject().put("id","row3"),s))
        assertFalse(actions.repeatedBulk("inspect_target",JSONObject().put("id","row2"),s))
    }
    private val goal="Mobile Legends günlük ödüllerini topla"
    private fun screen(vararg labels:String)=JSONObject().put("package","game").put("windowId",7)
        .put("nodes",JSONArray(labels.mapIndexed {i,s->JSONObject().put("id","row$i").put("text",s)
            .put("source","native").put("clickable",true).put("bounds",JSONArray(listOf(50,100+i*50,150,140+i*50)))}))
    @Test fun uniqueExplicitTaskClaimWithCompletedCounterIsEligible() {
        val actions=LocalRewardActions()
        assertEquals("row2",actions.candidate(goal,screen("Düzenli Görevler","Haftalık 5/5","Hepsini Al"))!!.getString("id"))
        assertNotNull(actions.candidate(goal,screen("Daily tasks","20 / 20","Claim All")))
    }
    @Test fun incompleteCounterPreviewPurchaseAndInviteAreLeftToPlanner() {
        val actions=LocalRewardActions()
        for(counter in listOf("0/1","8/15","0/0","2026/10")) assertNull(actions.candidate(goal,screen("Düzenli Görevler",counter,"Hepsini Al")))
        for(label in listOf("Davet","Ödül Önizlemesi","Satın Al","Onayla"))
            assertNull(actions.candidate(goal,screen("Düzenli Görevler","1/1","Hepsini Al",label)))
        assertNull(actions.candidate(goal,screen("Mağaza","1/1","Hepsini Al")))
    }
    @Test fun ambiguousDisabledAndSensitiveControlsAreNeverUsed() {
        val actions=LocalRewardActions()
        assertNull(actions.candidate(goal,screen("Düzenli Görevler","1/1","Hepsini Al","Hepsini Al")))
        for(field in listOf("password","editable")) {
            val s=screen("Düzenli Görevler","1/1","Hepsini Al")
            s.getJSONArray("nodes").getJSONObject(0).put(field,true)
            assertNull(actions.candidate(goal,s))
        }
        val disabled=screen("Düzenli Görevler","1/1","Hepsini Al")
        disabled.getJSONArray("nodes").getJSONObject(2).put("enabled",false)
        assertNull(actions.candidate(goal,disabled))
    }
    @Test fun unchangedTasksCannotRetryByChangingOcrHashesOrPerformanceOverlay() {
        val actions=LocalRewardActions();val s=screen("Düzenli Görevler","Haftalık 5/5","Hepsini Al","144FPS")
        actions.markAttempt(s)
        val later=screen("Düzenli Görevler","Haftalık 5/5","Hepsini Al","120FPS")
        later.getJSONArray("nodes").getJSONObject(2).put("id","changed.ocr.hash")
        assertNull(actions.candidate(goal,later))
        assertNotNull(LocalRewardActions().candidate(goal,later))
    }
    @Test fun acknowledgedReceiptsNeedActualReceivedHeadingAndGoalAuthorization() {
        val actions=LocalRewardActions()
        assertNotNull(actions.candidate(goal,screen("Tebrikler! Bu Ödülü Kazandın","Şanslı Bilet","×2","Tamam")))
        assertNull(actions.candidate(goal,screen("Tebrikler","Şanslı Bilet","Tamam")))
        assertNull(actions.candidate("Ödülleri toplama, sadece oku",screen("Düzenli Görevler","1/1","Hepsini Al")))
    }
}
