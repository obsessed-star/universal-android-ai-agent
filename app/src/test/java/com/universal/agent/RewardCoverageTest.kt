package com.universal.agent

import com.universal.agent.core.RewardCoverage
import com.universal.agent.core.TaskMemory
import com.universal.agent.tools.ToolCatalog
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RewardCoverageTest {
    @Test fun scrolledSidebarKeepsOneEntryWhenOcrAppendsItsDescription() {
        fun row(text:String,y:Int,lines:Int)=JSONObject().put("source","ocr").put("text",text).put("id",text)
            .put("ocrLineCount",lines).put("bounds",JSONArray(listOf(100,y,248,y+25)))
        val first=JSONObject().put("package","com.mobile.legends").put("windowId",5).put("width",1000).put("height",600)
            .put("observationMode","on-device OCR").put("nodes",JSONArray()
                .put(row("Festival",15,1).put("bounds",JSONArray(listOf(150,15,240,32))))
                .put(row("Special login event",110,2)).put(row("Toplam 200",220,1))
                .put(row("Weekly challenge",335,2)).put(row("Milestone rewards",460,1)))
        val moved=JSONObject(first.toString())
        val nodes=moved.getJSONArray("nodes")
        for(i in 1 until nodes.length()) {
            val b=nodes.getJSONObject(i).getJSONArray("bounds")
            b.put(1,b.getInt(1)-35).put(3,b.getInt(3)-35)
        }
        nodes.getJSONObject(2).put("text","Toplam 200 Arkadaş Jetonu almak için giriş yap.")
            .put("ocrLineCount",3).put("ocrFirstLine","Toplam 200")
        val ledger=RewardCoverage()
        ledger.observe(first)
        val between=JSONObject(first.toString())
        val betweenRows=between.getJSONArray("nodes")
        listOf("Another festival event","Daily card calendar","Weekly card tasks","Extra gift previews").forEachIndexed {i,name->
            betweenRows.getJSONObject(i+1).put("text",name).put("id",name)
        }
        ledger.observe(between)
        ledger.observe(moved)
        assertEquals("Toplam 200",nodes.getJSONObject(2).getString("rewardCatalogArea"))
        assertEquals(8,ledger.context().getJSONArray("areas").length())
    }

    @Test fun confirmedMailboxFoldersDoNotCreateAnEventListToScroll() {
        val page=JSONObject().put("package","com.mobile.legends").put("width",1000).put("height",600)
            .put("observationMode","on-device OCR").put("nodes",JSONArray())
        val rows=page.getJSONArray("nodes")
        listOf("Posta","Sistem","Gelen Kutusu","Hediyeler","İndirme Hatırlatıcısı","Önemli Duyuru").forEachIndexed {i,text->
            val y=if(i==0) 20 else 64+i*74
            rows.put(JSONObject().put("source","ocr").put("text",text).put("id","row.$i")
                .put("bounds",JSONArray(listOf(90,y,210,y+30))).put("ocrLineCount",if(i>=3) 2 else 1))
        }
        val ledger=RewardCoverage()
        ledger.observe(page)
        assertEquals(0,ledger.context().getJSONArray("menuLists").length())
        assertTrue(ledger.context().getJSONArray("areas").toString().contains("Gelen Kutusu"))
    }
    @Test fun menuEndNeedsTwoStationarySwipesAndResetsOnMovement() {
        fun menu(title:String,shift:Int=0):JSONObject {
            fun row(text:String,x:Int,y:Int,lines:Int)=JSONObject().put("source","ocr").put("text",text).put("id",text)
                .put("ocrLineCount",lines).put("bounds",JSONArray(listOf(x,y,x+120,y+25)))
            return JSONObject().put("package","game").put("windowId",5).put("width",1000).put("height",600)
                .put("observationMode","on-device OCR").put("nodes",JSONArray()
                    .put(row(title,150,16,1))
                    .put(row("Special login event",60,100+shift,2))
                    .put(row("Weekly challenge",60,215+shift,2))
                    .put(row("Milestone rewards",60,365+shift,2)))
        }
        val ledger=RewardCoverage()
        val first=menu("Daily events")
        val moved=menu("Daily events",20)
        val other=menu("Arena calendar")
        val swipe=JSONObject().put("x",90).put("endX",90).put("y",400).put("endY",100)
        fun proven()=ledger.context().getJSONArray("menuLists").getJSONObject(0).getBoolean("endObserved")
        ledger.recordMenuScroll(swipe,first,first);assertFalse(proven())
        assertTrue(ledger.needsMenuEndConfirmation(swipe,first))
        assertFalse(ledger.needsMenuEndConfirmation(JSONObject(swipe.toString()).put("endX",900),first))
        ledger.recordMenuScroll(swipe,first,moved);assertFalse(proven())
        ledger.recordMenuScroll(swipe,moved,moved);assertFalse(proven())
        ledger.observe(other)
        ledger.recordMenuScroll(swipe,moved,moved);assertFalse(proven())
        ledger.recordMenuScroll(swipe,moved,moved);assertTrue(proven())
        assertFalse(ledger.needsMenuEndConfirmation(swipe,moved))
    }


    @Test fun explicitZeroBadgeGoalCannotSucceedWithAConditionalRedBadge() {
        val ledger=RewardCoverage()
        val page=screen("Etkinlikler","Next free reward tomorrow 0/1")
        page.getJSONArray("nodes").getJSONObject(0).put("attentionBadge",true)
        ledger.observe(page)
        ledger.audit(audit("Etkinlikler","conditional").put("evidence_ids",JSONArray().put("row1")),page)
        ledger.audit(audit("Etkinlikler","catalog").put("evidence_ids",JSONArray().put("row1")),page)
        assertNull(ledger.completionIssue())
        assertTrue(ledger.completionIssue(true)!!.contains("Red attention badges remain"))
        page.getJSONArray("nodes").getJSONObject(0).put("attentionBadge",false)
        ledger.observe(page)
        assertNull(ledger.completionIssue(true))
        assertTrue(TaskMemory.requiresClearedRewardBadges("Tüm kırmızı noktaları gider ve ödülleri topla"))
        assertTrue(TaskMemory.requiresClearedRewardBadges("Collect rewards and clear all red badges"))
        assertFalse(TaskMemory.requiresClearedRewardBadges("Collect daily rewards"))
    }
    @Test fun overviewInspectionIsCachedUntilAnActualReceiptReopensTheArea() {
        val ledger=RewardCoverage();val root=screen("Mağaza","Etkinlikler")
        ledger.observe(root);assertFalse(ledger.needsOverview(root))
        ledger.recordNavigation("tap",JSONObject().put("id","row0"),root)
        assertTrue(ledger.needsOverview(root));ledger.recordOverview(root)
        assertFalse(ledger.needsOverview(root))
        ledger.observedReceipt("another.game");assertFalse(ledger.needsOverview(root))
        ledger.observedReceipt("game");assertTrue(ledger.needsOverview(root))
    }
    @Test fun gameSurfaceAndPunctuationCannotProveEligibilityOrCompletion() {
        val ledger=RewardCoverage();val page=screen("Görevler","Game view",")")
        ledger.observe(page)
        for(id in listOf("row1","row2")) assertThrows(IllegalArgumentException::class.java) {
            ledger.audit(audit("Görevler","conditional").put("evidence_ids",JSONArray().put(id)),page)
        }
        assertEquals("pending",ledger.context().getJSONArray("areas").getJSONArray(0).getString(2))
    }
    @Test fun taskDrawerAssessmentCannotResolveItsParentMilestoneTrack() {
        val ledger=RewardCoverage();val root=screen("Etkinlikler","Named Event")
        ledger.observe(root);ledger.audit(audit("Etkinlikler","pending","Named Event"),root)
        root.put("rewardMenuEntries",JSONArray().put(JSONArray(listOf("row1","Named Event","pending",false))))
        ledger.recordNavigation("tap",JSONObject().put("id","row1"),root)
        fun row(id:String,text:String,y:Int)=JSONObject().put("id",id).put("source","ocr").put("text",text)
            .put("bounds",JSONArray(listOf(650,y,850,y+30)))
        val drawer=JSONObject().put("package","game").put("width",1000).put("height",600).put("nodes",JSONArray()
            .put(row("header","Düzenli Görevler",30)).put(row("other","Mücadele Görevleri",70))
            .put(row("task","Log in tomorrow 0/1",150)).put(row("bulk","Hepsini Al",540)))
        ledger.observe(drawer)
        val result=ledger.audit(audit("Named Event","conditional").put("evidence_ids",JSONArray().put("task")),drawer)
        assertEquals("pending",result.getString("status"));assertEquals("conditional",result.getString("panelAssessment"))
        assertEquals(1,ledger.context().getJSONArray("taskPanelAssessments").length())
        assertNotNull(ledger.completionIssue())
        val overview=screen("Named Event","Next tier needs level34")
        ledger.observe(overview)
        ledger.audit(audit("Named Event","conditional").put("evidence_ids",JSONArray().put("row1")),overview)
        assertEquals(0,ledger.context().getJSONArray("taskPanelAssessments").length())
        assertEquals("conditional",ledger.context().getJSONArray("areas").getJSONArray(1).getString(2))
    }
    @Test fun innerTaskButtonRetainsItsNamedParentInsteadOfCreatingAGlobalTasksRoom() {
        val ledger=RewardCoverage();val root=screen("Etkinlikler","Free Event")
        ledger.observe(root);ledger.audit(audit("Etkinlikler","pending","Free Event"),root)
        root.put("rewardMenuEntries",JSONArray().put(JSONArray(listOf("row1","Free Event","pending",false))))
        ledger.recordNavigation("tap",JSONObject().put("id","row1"),root)
        val inner=screen("Free Event","Görevler");ledger.observe(inner)
        ledger.recordNavigation("tap",JSONObject().put("id","row1"),inner)
        assertEquals("Free Event",ledger.context().getString("lastSelectedArea"))
        assertEquals(2,ledger.context().getJSONArray("areas").length())
        ledger.observe(screen("Mağaza","Etkinlikler"))
        assertEquals("",ledger.context().getString("lastSelectedArea"))
    }
    @Test fun observedRootCategoryTapSetsTheCurrentAreaWithoutInventingAnAudit() {
        val ledger=RewardCoverage();val root=screen("Mağaza","Etkinlikler");ledger.observe(root)
        ledger.recordNavigation("tap",JSONObject().put("id","row0"),root)
        assertEquals("Mağaza",ledger.context().getString("lastSelectedArea"))
        assertEquals("pending",ledger.context().getJSONArray("areas").getJSONArray(0).getString(2))
        ledger.audit(audit("Mağaza","blocked").put("evidence_ids",JSONArray().put("row1")),root)
        assertTrue(ledger.context().getBoolean("currentAreaAlreadyAudited"))
        ledger.recordNavigation("wait",JSONObject(),root)
        assertTrue(ledger.context().getBoolean("currentAreaAlreadyAudited"))
        ledger.recordNavigation("press_back",JSONObject(),root)
        assertFalse(ledger.context().getBoolean("currentAreaAlreadyAudited"))
    }
    @Test fun readOnlyAssessmentCanRetainTheActualDecisionSnapshotAfterAnimatedTextDisappears() {
        val ledger=RewardCoverage();val decision=screen("Mağaza","Sınırlı etkinlik başlığı")
        ledger.observe(decision)
        val now=screen("Mağaza","Başka reklam")
        for(i in 0..1) now.getJSONArray("nodes").getJSONObject(i).put("id","new$i")
        ledger.observe(now)
        val assessment=audit("Mağaza","pending").put("evidence_ids",JSONArray().put("row1"))
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(assessment,now)}
        val result=ledger.audit(assessment,decision)
        assertTrue(result.getBoolean("ok"));assertNotNull(ledger.completionIssue())
    }

    @Test fun readOnlyAuditSurvivesOcrHashJitterOnlyForUniqueStillVisibleText() {
        val ledger=RewardCoverage();val old=screen("Yıldönümü","Görevler");ledger.observe(old)
        val fresh=screen("Yıldönümü","Görevler")
        for(i in 0..1) fresh.getJSONArray("nodes").getJSONObject(i).put("id","new$i")
        ledger.observe(fresh)
        assertTrue(ledger.audit(audit("Yıldönümü","pending"),fresh).getBoolean("ok"))
        val missing=screen("Başka Etkinlik");missing.getJSONArray("nodes").getJSONObject(0).put("id","new")
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Yıldönümü","exhausted"),missing)}
        val ambiguous=screen("Yıldönümü","Yıldönümü")
        for(i in 0..1) ambiguous.getJSONArray("nodes").getJSONObject(i).put("id","duplicate$i")
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Yıldönümü","exhausted"),ambiguous)}
    }

    @Test fun freePriceCaptionCannotStandInForAnAuditedRewardArea() {
        val ledger=RewardCoverage();val page=screen("Mağaza","Ücretsiz","Günlük Limit: 1/1")
        ledger.observe(page)
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Ücretsiz","exhausted"),page)}
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Mağaza","pending","Ücretsiz"),page)}
        assertNotNull(ledger.completionIssue())
    }
    @Test fun unmetCountersAndMissionSentencesDoNotBecomeNewEventFrontiers() {
        val ledger=RewardCoverage();val page=screen("Mücadele Görevleri","Hedef (13/14)","modunda 50 maç at.","22")
        ledger.observe(page)
        for(label in listOf("Hedef (13/14)","modunda 50 maç at.","22"))
            assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Mücadele Görevleri","conditional",label),page)}
        ledger.audit(audit("Mücadele Görevleri","conditional").put("evidence_ids",JSONArray().put("row1")),page)
        assertEquals(1,ledger.context().getJSONArray("areas").length())
        assertEquals("conditional",ledger.context().getJSONArray("areas").getJSONArray(0).getString(2))
    }
    @Test fun freshUniqueTitleAllowsAccentAndTrailingHelpGlyphWithoutInventingAnArea() {
        val ledger=RewardCoverage();val page=screen("Yıldönümü Karnavalı ?")
        ledger.observe(page)
        val result=ledger.audit(audit("Yildonumu Karnavali","pending"),page)
        assertEquals("Yıldönümü Karnavalı ?",result.getString("area"))
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Yildonumu Karnavali II","exhausted"),page)}
    }
    @Test fun normalizedTitleCollisionAndStaleEvidenceRemainRejected() {
        val ledger=RewardCoverage();val page=screen("Çağrı","Cagri")
        ledger.observe(page)
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("cagrı","pending"),page)}
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Çağrı","exhausted").put("evidence_ids",JSONArray().put("stale")),page)}
    }
    private fun screen(vararg labels:String)=JSONObject().put("package","game").put("nodes",JSONArray(labels.mapIndexed {i,s->
        JSONObject().put("id","row$i").put("text",s)
    }))
    private fun audit(area:String,status:String,vararg discovered:String)=JSONObject().put("area",area).put("status",status)
        .put("evidence_ids",JSONArray().put("row0")).also {if(discovered.isNotEmpty()) it.put("discovered",JSONArray(discovered.toList()))}
    @Test fun oneReceiptAndEmptyModelPlanCannotCloseAnUnauditedCatalog() {
        val memory=TaskMemory()
        memory.observe(screen("Etkinlikler","Günlük","Tebrikler!"))
        assertTrue(memory.hasRewardReceipt())
        memory.acceptPlan("finish_task",JSONObject().put("verified",true).put("task_step","Bitti").put("remaining_steps",JSONArray()))
        assertNotNull(memory.rewardCoverage.completionIssue())
        assertEquals(2,memory.rewardCoverage.context().getJSONArray("areas").length())
    }
    @Test fun discoveredNamedEventsSurviveNavigationAndBlockCompletionUntilAudited() {
        val ledger=RewardCoverage();val root=screen("Etkinlikler","Yıldönümü","Günlük","Alınabilir ödül yok","Yarın yenilenir")
        ledger.observe(root)
        ledger.audit(audit("Etkinlikler","exhausted","Yıldönümü").put("evidence_ids",JSONArray().put("row3")),root)
        ledger.audit(audit("Günlük","conditional").put("evidence_ids",JSONArray().put("row4")),root)
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Etkinlikler","catalog"),root)}
        assertFalse(ledger.context().getBoolean("catalogAudited"))
        val event=screen("Yıldönümü","47/50");ledger.observe(event)
        ledger.audit(audit("Yıldönümü","blocked"),event)
        assertNotNull(ledger.completionIssue())
        ledger.audit(audit("Yıldönümü","conditional").put("evidence_ids",JSONArray().put("row1")),event)
        ledger.audit(audit("Yıldönümü","catalog").put("evidence_ids",JSONArray().put("row1")),event)
        assertNull(ledger.completionIssue())
        ledger.observe(screen("Mağaza"))
        assertNotNull(ledger.completionIssue())
        assertFalse(ledger.context().getBoolean("catalogAudited"))
    }
    @Test fun backgroundRootMenuLabelsCannotCloseUnvisitedRewardCatalog() {
        val ledger=RewardCoverage();val ad=screen("Mağaza","Etkinlikler","ŞİMDİ OYUNDA")
        ledger.observe(ad)
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Etkinlikler","catalog"),ad)}
        assertFalse(ledger.context().getBoolean("catalogAudited"))
        assertNotNull(ledger.completionIssue())
    }
    @Test fun completedAreasStillNeedContentEvidenceAndReopeningInvalidatesCatalog() {
        val ledger=RewardCoverage();val page=screen("Etkinlikler","Alınabilir ödül yok")
        ledger.observe(page)
        ledger.audit(audit("Etkinlikler","exhausted").put("evidence_ids",JSONArray().put("row1")),page)
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Etkinlikler","catalog"),page)}
        ledger.audit(audit("Etkinlikler","catalog").put("evidence_ids",JSONArray().put("row1")),page)
        assertNull(ledger.completionIssue())
        ledger.audit(audit("Etkinlikler","blocked"),page)
        assertFalse(ledger.context().getBoolean("catalogAudited"))
        assertNotNull(ledger.completionIssue())
    }
    @Test fun inventedAreasStaleEvidenceAndPrivateFieldsCannotCloseWork() {
        val ledger=RewardCoverage();val root=screen("Etkinlikler")
        ledger.observe(root)
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Unseen event","exhausted"),root)}
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Etkinlikler","exhausted","Invented"),root)}
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Etkinlikler","exhausted").put("evidence_ids",JSONArray().put("stale")),root)}
        root.getJSONArray("nodes").getJSONObject(0).put("password",true)
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Etkinlikler","exhausted"),root)}
    }
    @Test fun unrelatedPhoneTasksDoNotGainRewardAuditToolsOrCompletionGates() {
        assertFalse(TaskMemory.requiresRewardCoverage("Alarmı saat 8'e kur"))
        assertFalse(TaskMemory.requiresRewardCoverage("Bu sandıktaki ödülü al"))
        assertTrue(TaskMemory.requiresRewardCoverage("Mobile Legends günlük ödüllerini topla"))
        assertFalse(ToolCatalog.agentTools(true).any {it.name=="audit_reward_area"})
        assertFalse(ToolCatalog.deviceTools.any {it.name=="audit_reward_area"})
        assertTrue(ToolCatalog.agentTools(true,rewardAudit=true).any {it.name=="audit_reward_area"})
    }
}
