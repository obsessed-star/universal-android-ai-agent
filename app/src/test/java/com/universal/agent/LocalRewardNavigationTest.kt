package com.universal.agent

import com.universal.agent.core.LocalRewardNavigation
import com.universal.agent.core.FreeRewardGuard
import com.universal.agent.core.RewardCoverage
import com.universal.agent.core.RewardLobbyRoutes
import com.universal.agent.core.RewardTaskRows
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LocalRewardNavigationTest {
    @Test fun freeTaskListNeedsTwoStationarySwipesInsideTheTaskBody() {
        val page=screen("Annual festival","Spring activity","Family challenge","Ücretsiz Ödüller",
            "(Tek Sefer) Toplamda 2 gün boyunca giriş yap.","(Tek Sefer) Toplamda 3 gün boyunca giriş yap.","Hepsini Al")
            .put("package","com.mobile.legends").put("rewardTextOnly",true)
        val rows=page.getJSONArray("nodes")
        repeat(3) { i ->
            val y=200+i*160
            rows.getJSONObject(i).put("ocrLineCount",2).put("bounds",JSONArray(listOf(170,y,330,y+40)))
        }
        rows.getJSONObject(3).put("bounds",JSONArray(listOf(1190,141,1380,172)))
        rows.getJSONObject(4).put("bounds",JSONArray(listOf(1170,254,1570,279)))
        rows.getJSONObject(5).put("bounds",JSONArray(listOf(1170,464,1570,489)))
        rows.getJSONObject(6).put("bounds",JSONArray(listOf(1560,895,1700,928))).put("rewardButtonTone","gray")
        val router=LocalRewardNavigation()
        val ledger=RewardCoverage()
        ledger.observe(page)
        val coverage=ledger.context()
        val swipe=router.taskListSwipe(goal,page,coverage)!!
        assertTrue(swipe.getInt("x")>900 && swipe.getInt("y")<895)
        val end=JSONObject(page.toString())
        end.getJSONArray("nodes").getJSONObject(4).put("text","(Tek Sefer) Toplamda 7 gün boyunca giriş yap.")
        assertNull(router.recordTaskListSwipe(page,end,coverage,true))
        assertNull(router.recordTaskListSwipe(end,end,coverage,true))
        val header=router.recordTaskListSwipe(end,end,coverage,true)!!
        ledger.recordFreeTaskListEnd(header)
        assertNull(router.taskListSwipe(goal,end,ledger.context()))
        assertEquals(1,ledger.context().getJSONArray("observedFreeTaskListEnds").length())
        assertFalse(ledger.context().getBoolean("catalogAudited"))
    }
    @Test fun splitPointCaptionBesideOrderedTiersOpensItsTaskRouteOnce() {
        val page=screen("Annual festival","Spring activity","Family challenge","50","150","250","Macera","Puanı topla")
            .put("package","com.mobile.legends")
        val nodes=page.getJSONArray("nodes")
        repeat(3) { i ->
            val y=200+i*160
            nodes.getJSONObject(i).put("ocrLineCount",2).put("bounds",JSONArray(listOf(170,y,330,y+40)))
            val x=700+i*150
            nodes.getJSONObject(3+i).put("bounds",JSONArray(listOf(x,921,x+30,943)))
        }
        nodes.getJSONObject(6).put("bounds",JSONArray(listOf(1480,895,1555,915)))
        nodes.getJSONObject(7).put("bounds",JSONArray(listOf(1470,918,1565,939)))
        val context=JSONObject().put("lastSelectedArea","Annual festival")
        assertNotEquals("ocr.7",LocalRewardNavigation().candidate(goal,page,context)?.optString("id"))
        RewardTaskRows.annotatePointCollectionRoute(1800,1000,nodes)
        val router=LocalRewardNavigation()
        val selected=router.candidate(goal,page,context)!!
        assertEquals("ocr.7",selected.getString("id"))
        val merged=JSONObject(page.toString())
        merged.getJSONArray("nodes").getJSONObject(7).put("id","merged").put("text","Macera Puanı topla")
        RewardTaskRows.annotatePointCollectionRoute(1800,1000,merged.getJSONArray("nodes"))
        assertEquals("merged",router.freshPointTaskRoute(goal,page,merged,context)?.optString("id"))
        merged.getJSONArray("nodes").getJSONObject(0).put("text","A different category")
        assertNull(router.freshPointTaskRoute(goal,page,merged,context))
        router.record("tap",selected,page,context)
        assertNotEquals("ocr.7",router.candidate(goal,page,context)?.optString("id"))
    }
    @Test fun lobbyRoutesRecognizeOcrDriftOnlyWithBothEntriesOnTheLeftRail() {
        val page=screen("Mağaza,","Etkinliker").put("package","com.mobile.legends").put("rewardTextOnly",true)
        val nodes=page.getJSONArray("nodes")
        val shop=nodes.getJSONObject(0)
        val events=nodes.getJSONObject(1)
        shop.put("bounds",JSONArray(listOf(70,400,140,433)))
        events.put("bounds",JSONArray(listOf(470,513,540,543)))
        RewardLobbyRoutes.annotate(1800,1000,nodes)
        val ledger=RewardCoverage()
        val router=LocalRewardNavigation()
        assertNull(router.candidate(goal,page,ledger.context()))
        events.put("bounds",JSONArray(listOf(70,513,140,543)))
        RewardLobbyRoutes.annotate(1800,1000,nodes)
        ledger.observe(page)
        val shopTap=router.candidate(goal,page,ledger.context())!!
        assertEquals("ocr.0",shopTap.getString("id"))
        ledger.recordNavigation("tap",shopTap,page)
        assertEquals("Mağaza",ledger.context().getString("lastSelectedArea"))
        router.markLeftShop()
        assertEquals("ocr.1",router.candidate(goal,page,ledger.context())?.getString("id"))
    }
    @Test fun markedMlbbLobbyMenuTakesPriorityAndDeferredMenuIsSkipped() {
        val router=LocalRewardNavigation()
        val page=screen("Etkinlikler","Mağaza").put("package","com.mobile.legends")
        page.getJSONArray("nodes").getJSONObject(1).put("attentionBadge",true)
        val coverage=JSONObject()
        val marked=router.candidate(goal,page,coverage)!!
        assertEquals("ocr.1",marked.getString("id"))
        router.defer(marked,page,coverage)
        assertEquals("ocr.0",router.candidate(goal,page,coverage)!!.getString("id"))
    }
    @Test fun choosesOnlyTheMarkedEligibleInnerTabNotAMarkedClaim() {
        val page=screen("Düzenli Görevler","Mücadele Görevleri","Satın Al").put("package","com.mobile.legends")
        val nodes=page.getJSONArray("nodes")
        nodes.getJSONObject(1).put("attentionBadge",true)
        nodes.getJSONObject(2).put("attentionBadge",true)
        // A mixed-screen purchase caption remains a reason to leave this ambiguous panel to the guarded planner.
        val coverage=JSONObject().put("lastSelectedArea","Etkinlik")
        assertNull(LocalRewardNavigation().candidate(goal,page,coverage))
        nodes.getJSONObject(2).put("text","Hepsini Al")
        assertEquals("ocr.1",LocalRewardNavigation().candidate(goal,page,coverage)!!.getString("id"))
        nodes.getJSONObject(1).put("selected",true)
        assertNotEquals("ocr.2",LocalRewardNavigation().candidate(goal,page,coverage)?.optString("id"))
    }
    @Test fun onlyAnObservedMailboxCanOfferItsBadgedReceivingFolderAsNavigation() {
        val page=screen("POSTA","Sistem","Hediyeler","Delete All","Hepsini Al")
        val rows=page.getJSONArray("nodes")
        rows.getJSONObject(0).put("bounds",JSONArray(listOf(220,40,365,100)))
        rows.getJSONObject(1).put("bounds",JSONArray(listOf(55,210,200,270)))
        rows.getJSONObject(2).put("bounds",JSONArray(listOf(60,365,205,425))).put("attentionBadge",true)
        val ledger=RewardCoverage()
        ledger.observe(page)
        val args=LocalRewardNavigation().candidate(goal,page,ledger.context())!!
        assertEquals("ocr.2",args.getString("id"))
        ledger.recordNavigation("tap",args,page)
        assertEquals("Hediyeler",ledger.context().getString("lastSelectedArea"))
        assertNull(FreeRewardGuard.rejection(goal,"tap",args,page))
        rows.getJSONObject(0).put("text","Gift shop")
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",args,page))
    }
    @Test fun selectedMailboxFolderIsReadWithoutATapAndDoesNotBlockReturning() {
        val page=screen("POSTA","Sistem","Hediyeler").put("rewardTextOnly",true)
        val rows=page.getJSONArray("nodes")
        rows.getJSONObject(0).put("bounds",JSONArray(listOf(220,40,365,100)))
        rows.getJSONObject(1).put("bounds",JSONArray(listOf(55,210,200,270))).put("rewardTabState","selected")
        rows.getJSONObject(2).put("bounds",JSONArray(listOf(60,365,205,425)))
        val ledger=RewardCoverage()
        val router=LocalRewardNavigation()
        ledger.observe(page)
        val coverage=ledger.context()
        assertEquals("Sistem",coverage.getString("lastSelectedArea"))
        assertEquals("ocr.2",router.candidate(goal,page,coverage)?.optString("id"))
        assertFalse(router.canLeaveMailbox(goal,page,coverage))
        val emptyMessage=JSONObject().put("text","Şu anda hiçbir posta yok.")
            .put("bounds",JSONArray(listOf(710,550,1100,610)))
        rows.getJSONObject(1).remove("rewardTabState")
        rows.getJSONObject(2).put("rewardTabState","selected")
        rows.put(emptyMessage)
        ledger.observe(page)
        assertNull(router.candidate(goal,page,ledger.context()))
        assertTrue(router.canLeaveMailbox(goal,page,ledger.context()))
        assertFalse(coverage.getBoolean("catalogAudited"))
    }
    @Test fun emptyInboxOnlyResolvesTheVisuallySelectedReceivingFolder() {
        val page=screen("POSTA","Sistem","Gelen Kutusu","Hediyeler","Şu anda hiçbir posta yok.")
        val rows=page.getJSONArray("nodes")
        rows.getJSONObject(0).put("bounds",JSONArray(listOf(220,40,365,100)))
        rows.getJSONObject(1).put("bounds",JSONArray(listOf(55,210,200,270)))
        rows.getJSONObject(2).put("bounds",JSONArray(listOf(55,325,235,380))).put("rewardTabState","selected")
        rows.getJSONObject(3).put("bounds",JSONArray(listOf(60,365,205,425)))
        rows.getJSONObject(4).put("bounds",JSONArray(listOf(710,550,1100,610)))
        val ledger=RewardCoverage()
        ledger.observe(page)
        val areas=ledger.context().getJSONArray("areas")
        val states=(0 until areas.length()).map(areas::getJSONArray).associate {it.getString(1) to it.getString(2)}
        assertEquals("exhausted",states["Gelen Kutusu"])
        assertEquals("pending",states["Hediyeler"])
        assertFalse(ledger.context().getBoolean("catalogAudited"))
    }
    @Test fun rejectedLocalRouteIsDeferredWithoutTreatingItsTaskTabAsVisited() {
        val router=LocalRewardNavigation();val page=screen("Tasks");val coverage=JSONObject().put("lastSelectedArea","Free event")
        val action=router.candidate(goal,page,coverage)!!
        router.defer(action,page,coverage)
        assertNull(router.candidate(goal,page,coverage))
        assertNotNull(router.candidate(goal,page,JSONObject().put("lastSelectedArea","Another free event")))
        val drawer=screen("Düzenli Görevler","Mücadele Görevleri","Hepsini Al")
        drawer.getJSONArray("nodes").getJSONObject(0).put("rewardTabState","selected")
        drawer.getJSONArray("nodes").getJSONObject(2).put("rewardButtonTone","gray")
        val known=JSONObject().put("lastSelectedArea","Free event")
            .put("areas",JSONArray().put(JSONArray(listOf("example.game","Free event","pending"))))
        router.defer(JSONObject().put("id","ocr.1"),drawer,known)
        assertFalse(router.needsCatalogReturn(goal,drawer,known))
    }
    @Test fun auditedFullPageReturnsToItsKnownSidebarOnceWithoutAnotherCloudDecision() {
        val router=LocalRewardNavigation();val page=screen("Kayan Yıldız Tırmanışı","En Yüksek Puan")
        val coverage=JSONObject().put("lastSelectedArea","Kayan Yıldız Tırmanışı")
            .put("areas",JSONArray().put(JSONArray(listOf("example.game","Kayan Yıldız Tırmanışı","conditional"))))
            .put("menuLists",JSONArray().put(JSONObject().put("id","example.game/3/Anniversary")))
        assertTrue(router.needsResolvedAreaReturn(goal,page,coverage))
        router.markResolvedAreaReturned(page,coverage)
        assertFalse(router.needsResolvedAreaReturn(goal,page,coverage))
        assertFalse(LocalRewardNavigation().needsResolvedAreaReturn("Sesi aç",page,coverage))
        coverage.getJSONArray("areas").getJSONArray(0).put(2,"pending")
        assertFalse(LocalRewardNavigation().needsResolvedAreaReturn(goal,page,coverage))
        coverage.getJSONArray("areas").getJSONArray(0).put(2,"blocked")
        assertTrue(LocalRewardNavigation().needsResolvedAreaReturn(goal,page,coverage))
        coverage.remove("menuLists")
        assertFalse(LocalRewardNavigation().needsResolvedAreaReturn(goal,page,coverage))
    }
    @Test fun resolvedReturnRequiresActualEventHeadingAndCannotLeaveAnInvitationOrPrivateForm() {
        val coverage=JSONObject().put("lastSelectedArea","Kayan Yıldız Tırmanışı")
            .put("areas",JSONArray().put(JSONArray(listOf("example.game","Kayan Yıldız Tırmanışı","conditional"))))
            .put("menuLists",JSONArray().put(JSONObject().put("id","example.game/3/Anniversary")))
        val router=LocalRewardNavigation()
        assertFalse(router.needsResolvedAreaReturn(goal,screen("Game view"),coverage))
        assertFalse(router.needsResolvedAreaReturn(goal,screen("Kayan Yıldız Tırmanışı","Onayla"),coverage))
        assertFalse(router.needsResolvedAreaReturn(goal,screen("Kayan Yıldız Tırmanışı","Davet edildin","Kabul Et","Reddet"),coverage))
        val privatePage=screen("Kayan Yıldız Tırmanışı");privatePage.getJSONArray("nodes").getJSONObject(0).put("editable",true)
        assertFalse(router.needsResolvedAreaReturn(goal,privatePage,coverage))
    }
    private val goal="Oyundaki günlük ödülleri topla"
    private fun screen(vararg labels:String)=JSONObject().put("package","example.game").put("windowId",3)
        .put("width",1800).put("height",1000).put("observationMode","on-device OCR")
        .put("nodes",JSONArray(labels.mapIndexed {i,s->JSONObject().put("id","ocr.$i").put("source","ocr").put("text",s)
            .put("bounds",JSONArray(listOf(1000,100+i*80,1200,140+i*80)))}))
    @Test fun uniqueTaskRouteIsLocalOncePerObservedEventAndNeverAClaim() {
        val router=LocalRewardNavigation();val s=screen("Tasks");val c=JSONObject().put("lastSelectedArea","Free event A")
        val action=router.candidate(goal,s,c)!!;assertEquals("ocr.0",action.getString("id"))
        router.record("tap",action,s,c)
        assertNull(router.candidate(goal,s,c))
        assertNotNull(router.candidate(goal,s,JSONObject().put("lastSelectedArea","Free event B")))
        assertNull(router.candidate(goal,screen("Claim"),c))
    }
    @Test fun iconGlyphJoinedToTasksCaptionDoesNotCreateAnotherRoute() {
        val router=LocalRewardNavigation();val s=screen("F Görevler");val coverage=JSONObject().put("lastSelectedArea","Event")
        val action=router.candidate(goal,s,coverage)!!;router.record("tap",action,s,coverage)
        s.getJSONArray("nodes").getJSONObject(0).put("text","Görevler")
        assertNull(router.candidate(goal,s,coverage))
    }
    @Test fun observedMlbbEventCatalogPreviewCanEnterItsKnownNonSpendingOverview() {
        val s=screen("Git","Ödül Ön İzlemesi")
        repeat(3) {i->s.getJSONArray("nodes").put(JSONObject().put("id","menu.$i").put("source","ocr").put("ocrLineCount",2)
            .put("text","Event $i rewards").put("bounds",JSONArray(listOf(100,150+i*240,300,210+i*240))))}
        val coverage=JSONObject().put("lastSelectedArea","Kayan Yildız Tırmanışı")
        assertNotEquals("ocr.0",LocalRewardNavigation().candidate(goal,s,coverage)?.optString("id"))
        s.put("package","com.mobile.legends")
        assertEquals("ocr.0",LocalRewardNavigation().candidate(goal,s,coverage)!!.getString("id"))
        s.getJSONArray("nodes").put(JSONObject().put("id","paid").put("text","Yükleme Yap"))
        assertNull(LocalRewardNavigation().candidate(goal,s,coverage))
    }
    @Test fun ambiguousOrPaidOrInvitationRoutesAreNotAutomatic() {
        val c=JSONObject().put("lastSelectedArea","Free event")
        assertNull(LocalRewardNavigation().candidate(goal,screen("Tasks","Go"),c))
        assertNull(LocalRewardNavigation().candidate(goal,screen("Yükleme Yap","Git"),c))
        assertNull(LocalRewardNavigation().candidate(goal,screen("Davet edildin","Kabul Et","Reddet","Görevler"),c))
        assertNull(LocalRewardNavigation().candidate(goal,screen("Go"),JSONObject().put("lastSelectedArea","Recharge event")))
        assertNull(LocalRewardNavigation().candidate(goal,screen("Mücadele"),c))
        for(label in listOf("Mücadele","1 Mücadele","O1 Mücadele","Challenge","Hızlı Tamamla"))
            assertNotNull(com.universal.agent.core.FreeRewardGuard.rejectionForLabel(goal,label))
        assertNull(com.universal.agent.core.FreeRewardGuard.rejectionForLabel(goal,"Mücadele Görevleri"))
    }
    @Test fun privateDisabledSelectedAndNonRewardTasksRemainUntouched() {
        val router=LocalRewardNavigation();val s=screen("Görevler");val c=JSONObject()
        assertNull(router.candidate("Sesi aç",s,c))
        for(field in listOf("password","editable","selected","checked","excludedFromRewardScope")) {
            val value=JSONObject(s.toString());value.getJSONArray("nodes").getJSONObject(0).put(field,true)
            assertNull(router.candidate(goal,value,c))
        }
        s.getJSONArray("nodes").getJSONObject(0).put("enabled",false)
        assertNull(router.candidate(goal,s,c))
    }
    @Test fun singleOcrErrorIsNavigationOnlyAndRequiresAnObservedEventCatalog() {
        val s=screen("Görevley")
        assertNull(LocalRewardNavigation().candidate(goal,s,JSONObject()))
        val nodes=s.getJSONArray("nodes")
        repeat(3) {i->nodes.put(JSONObject().put("id","menu.$i").put("source","ocr").put("ocrLineCount",2)
            .put("text","Event $i rewards").put("bounds",JSONArray(listOf(100,150+i*240,300,210+i*240))))}
        val router=LocalRewardNavigation()
        val coverage=JSONObject().put("lastSelectedArea","Event 0 rewards")
        val action=router.candidate(goal,s,coverage)!!
        assertEquals("ocr.0",action.getString("id"))
        router.record("tap",action,s,coverage)
        nodes.getJSONObject(0).put("text","Görevler")
        assertNull(router.candidate(goal,s,coverage))
        nodes.getJSONObject(0).put("text","Gönder")
        assertNull(LocalRewardNavigation().candidate(goal,s,coverage))
    }
    @Test fun rootMenusUseObservedCaptionsOnceAndNeverClaimOrGuessCoordinates() {
        val s=screen("Events","Shop");val router=LocalRewardNavigation();val c=JSONObject()
        val events=router.candidate(goal,s,c)!!;assertEquals("ocr.0",events.getString("id"));assertFalse(events.has("x"))
        router.record("tap",events,s,c)
        val shop=router.candidate(goal,s,JSONObject().put("lastSelectedArea","Some event"))!!
        assertEquals("ocr.1",shop.getString("id"))
        router.record("tap",shop,s,c)
        assertNull(router.candidate(goal,s,c))
    }
    @Test fun aliasedSelectedCaptionCannotReopenTheSamePendingRoom() {
        val s=screen();val nodes=s.getJSONArray("nodes")
        repeat(3) {i->nodes.put(JSONObject().put("id","menu.$i").put("source","ocr").put("ocrLineCount",2)
            .put("text",if(i==0) "Anniversary speclal costume rewards" else "Event $i rewards")
            .put("bounds",JSONArray(listOf(100,150+i*240,300,210+i*240))))}
        nodes.getJSONObject(0).put("rewardCatalogArea","Anniversary special costume rewards")
        val areas=JSONArray().put(JSONArray(listOf("example.game","Anniversary special costume rewards","pending")))
            .put(JSONArray(listOf("example.game","Event 1 rewards","pending"))).put(JSONArray(listOf("example.game","Event 2 rewards","pending")))
        val coverage=JSONObject().put("lastSelectedArea","Anniversary special costume rewards").put("areas",areas)
        val router=LocalRewardNavigation();assertNull(router.candidate(goal,s,coverage))
        s.put("rewardTextOnly",true)
        val next=router.candidate(goal,s,coverage)!!
        assertEquals("menu.1",next.getString("id"))
        assertEquals("pending",areas.getJSONArray(0).getString(2))
        nodes.getJSONObject(1).put("excludedFromRewardScope",true).put("attentionBadge",true)
        assertEquals("menu.2",router.candidate(goal,s,coverage)!!.getString("id"))
        nodes.getJSONObject(1).remove("excludedFromRewardScope")
        s.remove("rewardTextOnly")
        areas.getJSONArray(0).put(2,"conditional")
        assertEquals("menu.1",router.candidate(goal,s,coverage)!!.getString("id"))
    }
    @Test fun drawerOpenedByGoDoesNotReopenViaItsOverviewTasksEntry() {
        val drawer=screen("Düzenli Görevler","Mücadele Görevleri","Hepsini Al")
        val coverage=JSONObject().put("lastSelectedArea","Named Event").put("areas",JSONArray().put(JSONArray(listOf("example.game","Named Event","pending"))))
        val router=LocalRewardNavigation();router.needsCatalogReturn(goal,drawer,coverage)
        assertNull(router.candidate(goal,screen("Görevler"),coverage))
        assertNotNull(router.candidate(goal,screen("Görevler"),JSONObject().put("lastSelectedArea","Another Event")))
    }
}
