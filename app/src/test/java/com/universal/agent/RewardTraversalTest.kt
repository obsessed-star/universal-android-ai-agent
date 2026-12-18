package com.universal.agent

import com.universal.agent.core.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RewardTraversalTest {
    @Test fun magnifiedNumericCategoryBadgeIsNavigationWhileNearbySpendingStillBlocksIt() {
        val s=page();val nodes=s.getJSONArray("nodes")
        nodes.put(JSONObject().put("id","badge").put("source","ocr").put("text","10").put("bounds",JSONArray(listOf(100,200,200,250))))
        val target=JSONObject().put("label","Anniversary category").put("role","navigate").put("navigationCorner","left_edge").put("x",150).put("y",225)
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("x",150).put("y",225),s))
        assertNull(FreeRewardGuard.rejectionForVisualTarget(goal,target,s))
        target.put("role","unknown");assertNull(FreeRewardGuard.rejectionForVisualTarget(goal,target,s))
        target.put("role","claim");assertNotNull(FreeRewardGuard.rejectionForVisualTarget(goal,target,s))
        target.put("role","navigate")
        nodes.put(JSONObject().put("id","forbidden").put("text","O 1 Mücadele").put("bounds",JSONArray(listOf(140,215,210,245))))
        assertNotNull(FreeRewardGuard.rejectionForVisualTarget(goal,target,s))
    }
    @Test fun oneEventListCannotCloseTheUnseenOuterCategoryCatalog() {
        val before=page().put("package","com.mobile.legends");val ledger=RewardCoverage();ledger.observe(before)
        assertTrue(ledger.needsOuterCatalog());assertTrue(ledger.completionIssue()!!.contains("Outer"))
        val navigation=LocalRewardNavigation()
        assertNull(navigation.candidate(goal,before,ledger.context()))
        val w=before.getInt("width");val h=before.getInt("height")
        val targets=JSONArray((1..3).map {i->JSONObject().put("navigationCorner","left_edge").put("role","navigate")
            .put("label","Category $i").put("x",w/20).put("y",h*i/5)})
        ledger.recordOuterCatalog(before,targets)
        assertFalse(ledger.needsOuterCatalog())
        assertNotNull(navigation.candidate(goal,before,ledger.context()))
        assertTrue(ledger.completionIssue()!!.contains("unvisited"))
        ledger.recordOuterNavigation(before,before,w/20,h/5)
        assertFalse(ledger.context().getJSONArray("outerCategories").getJSONObject(0).getBoolean("visited"))
        val after=JSONObject(before.toString())
        RewardMenuCatalog.entries(after).forEachIndexed {i,row->row.put("text","Another actual event $i")}
        ledger.recordOuterNavigation(before,after,w/20,h/5)
        val tabs=ledger.context().getJSONArray("outerCategories")
        assertTrue(tabs.getJSONObject(0).getBoolean("visited"));assertFalse(tabs.getJSONObject(1).getBoolean("visited"))
    }
    @Test fun outerCategoriesWithTheSameHeadingKeepSeparateMenuEndEvidence() {
        val before=page();val after=page();val ledger=RewardCoverage();ledger.observe(before)
        ledger.recordOuterNavigation(before,before,40,200);ledger.observe(before)
        assertEquals(1,ledger.context().getJSONArray("menuLists").length())
        RewardMenuCatalog.entries(after).forEachIndexed {i,row->row.put("text","Different category event $i")}
        ledger.recordOuterNavigation(before,after,40,200);ledger.observe(after)
        assertEquals(2,ledger.context().getJSONArray("menuLists").length())
        assertEquals("",ledger.context().getString("lastSelectedArea"))
        val third=page()
        ledger.recordOuterNavigation(after,third,40,400);ledger.observe(third)
        assertEquals(3,ledger.context().getJSONArray("menuLists").length())
    }
    private val goal="Bütün günlük ödülleri topla"
    private fun page():JSONObject=JSONObject(javaClass.getResource("/reward-pixels/menu.json")!!.readText().removePrefix("\uFEFF")).also {
        it.getJSONArray("nodes").put(JSONObject().put("id","body").put("text","Bugün yeni ücretsiz ödül yok; koşullar tamamlanmadı")
            .put("bounds",JSONArray(listOf(1500,400,2400,450))))
    }
    private fun audit(area:String,status:String)=JSONObject().put("area",area).put("status",status).put("evidence_ids",JSONArray().put("body"))
    private fun resolve(ledger:RewardCoverage,s:JSONObject) {
        val areas=ledger.context().getJSONArray("areas")
        for(i in 0 until areas.length()) ledger.audit(audit(areas.getJSONArray(i).getString(1),"conditional"),s)
    }
    @Test fun grayDrawerReturnsOnceAfterObservedTabsWithoutAuditingCompletion() {
        fun row(id:String,text:String,left:Int,top:Int)=JSONObject().put("id",id).put("text",text)
            .put("bounds",JSONArray(listOf(left,top,left+180,top+30)))
        val selected=row("regular","Düzenli Görevler",600,20).put("rewardTabState","selected")
        val other=row("challenge","Mücadele Görevleri",800,20).put("rewardTabState","other")
        val bulk=row("bulk","Hepsini Al",750,520).put("rewardButtonTone","gray")
        val screen=JSONObject().put("package","game").put("width",1000).put("height",600).put("nodes",JSONArray().put(selected).put(other).put(bulk))
        val coverage=JSONObject().put("lastSelectedArea","Event").put("areas",JSONArray().put(JSONArray(listOf("game","Event","pending"))))
        val router=LocalRewardNavigation()
        assertFalse(router.needsCatalogReturn(goal,screen,coverage))
        router.record("tap",JSONObject().put("id","challenge"),screen,coverage)
        assertTrue(router.needsCatalogReturn(goal,screen,coverage))
        router.markCatalogReturned(screen,coverage)
        assertFalse(router.needsCatalogReturn(goal,screen,coverage))
        assertEquals("pending",coverage.getJSONArray("areas").getJSONArray(0).getString(2))
    }
    @Test fun menuEndMustBeObservedByScrollingItsOwnPaneBeforeCatalogCloses() {
        val s=page();val ledger=RewardCoverage();ledger.observe(s);resolve(ledger,s)
        val area=ledger.context().getJSONArray("areas").getJSONArray(0).getString(1)
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit(area,"catalog"),s)}
        val router=LocalRewardNavigation();val swipe=router.scrollCandidate(goal,s,ledger.context())!!
        assertTrue(swipe.getInt("x")<s.getInt("width")*.32)
        router.deferSwipe(swipe,ledger.context())
        val alternative=router.scrollCandidate(goal,s,ledger.context())!!
        assertNotEquals(swipe.toString(),alternative.toString())
        assertNull(FreeRewardGuard.rejection(goal,"swipe",alternative,s))
        val wrong=JSONObject(swipe.toString()).put("x",2200).put("endX",2200)
        ledger.recordMenuScroll(wrong,s,s)
        assertFalse(ledger.context().getJSONArray("menuLists").getJSONObject(0).getBoolean("endObserved"))
        ledger.recordMenuScroll(swipe,s,s)
        assertNotNull(router.scrollCandidate(goal,s,ledger.context()))
        ledger.recordMenuScroll(swipe,s,s)
        assertNull(router.scrollCandidate(goal,s,ledger.context()))
        ledger.audit(audit(area,"catalog"),s);assertNull(ledger.completionIssue())
    }
    @Test fun unexplainedRedBadgeCannotBeAuditedExhaustedOrUsedAsClaimAuthorization() {
        val s=page();val row=RewardMenuCatalog.entries(s).first();row.put("attentionBadge",true)
        val ledger=RewardCoverage();ledger.observe(s)
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit(row.getString("text"),"exhausted"),s)}
        ledger.audit(audit(row.getString("text"),"conditional"),s)
        assertTrue(ledger.context().getJSONArray("attentionAreas").toString().contains(row.getString("text")))
        assertNotNull(ledger.completionIssue())
    }
    @Test fun aNewRedBadgeReopensAnAlreadyAuditedArea() {
        val s=page();val row=RewardMenuCatalog.entries(s).first();row.put("attentionBadge",false)
        val ledger=RewardCoverage();ledger.observe(s)
        ledger.audit(audit(row.getString("text"),"exhausted"),s)
        row.put("attentionBadge",true);ledger.observe(s)
        val areas=ledger.context().getJSONArray("areas")
        val area=(0 until areas.length()).map {areas.getJSONArray(it)}.single {it.getString(1)==row.getString("text")}
        assertEquals("pending",area.getString(2))
    }
    @Test fun verifiedCategoryFrontierCanYieldToOtherRootsWithoutClearingPendingMenu() {
        val s=page().put("package","com.mobile.legends").put("rewardTextOnly",true)
        val w=s.getInt("width");val h=s.getInt("height")
        val points=listOf(9,17,25)
        val observed=JSONArray()
        for ((i, gy) in points.withIndex()) {
            val x=w*3/50+2;val y=h*gy/50+2
            s.getJSONArray("nodes").put(JSONObject().put("id","shape.reward-category.$i")
                .put("source","local-shape").put("rewardCategoryControl",true)
                .put("bounds",JSONArray(listOf(x-5,y-5,x+5,y+5))))
            observed.put(JSONObject().put("grid","3,$gy").put("visited",true))
        }
        val group="menu/category:3,25"
        val menus=JSONArray().put(JSONObject().put("id",group).put("endObserved",false))
            .put(JSONObject().put("id","menu/category:3,9").put("endObserved",true))
        val coverage=JSONObject().put("outerCategoryCatalogObserved",true).put("outerCategories",observed)
            .put("currentMenuGroup",group).put("menuLists",menus)
        val nav=LocalRewardNavigation()
        assertTrue(nav.canReturnToLobby(goal,s,coverage))
        assertFalse(menus.getJSONObject(0).getBoolean("endObserved"))
        observed.getJSONObject(1).put("visited",false)
        assertFalse(nav.canReturnToLobby(goal,s,coverage))
        observed.getJSONObject(1).put("visited",true).put("grid","8,17")
        assertFalse(nav.canReturnToLobby(goal,s,coverage))
        observed.getJSONObject(1).put("grid","3,17")
        nav.markReturnedToLobby()
        assertFalse(nav.canReturnToLobby(goal,s,coverage))
    }
    @Test fun newsTitleOcrVariantsReuseOnlyTheProvenSameHistoricalMenu() {
        fun news(title:String, prefix:String, selected:Boolean=false):JSONObject {
            val s=page().put("package","com.mobile.legends").put("rewardTextOnly",true)
            val nodes=s.getJSONArray("nodes")
            (0 until nodes.length()).map(nodes::getJSONObject).first {
                val b=it.getJSONArray("bounds")
                b.getInt(0) in 268..1075 && b.getInt(1)<90 && it.optString("text").any(Char::isLetter)
            }.put("text",title)
            RewardMenuCatalog.entries(s).forEachIndexed {i,item->
                item.put("text",when(prefix) {
                    "Original" -> listOf("Weekend rankings","Treasure adventure","Spring notice","Morning parcel","Weekly forecast")[i%5]
                    "Distinct" -> listOf("Golden ticket","Island ceremony","Premium wardrobe","Return to camp","Different headlines")[i%5]
                    else -> listOf("Special alert","Updated settings","Animal collection","Desert route","Night sky")[i%5]
                })
            }
            for ((i,y) in listOf(200,400,600).withIndex()) {
                nodes.put(JSONObject().put("id","shape.reward-category.$i").put("source","local-shape")
                    .put("rewardCategoryControl",true).put("rewardCategorySelected",selected && i==1)
                    .put("bounds",JSONArray(listOf(155,y-5,165,y+5))))
            }
            return s
        }
        val original=news("Haber","Original",true)
        val cover=RewardCoverage()
        cover.observe(original)
        val first=cover.context().getString("currentMenuGroup")
        assertTrue(first.contains("/haber/category:"))
        cover.observe(news("Other pane","Distinct"))
        cover.observe(news("Haberler","Original"))
        assertEquals(first,cover.context().getString("currentMenuGroup"))
        cover.observe(news("Haberler","Unrelated"))
        assertNotEquals(first,cover.context().getString("currentMenuGroup"))
    }

    @Test fun verifiedEventsReentryAnchorsToFreshSelectedCategoryWithoutDiscardingEarlierCoverage() {
        fun frame(selected: Int): JSONObject {
            val screen=page().put("package","com.mobile.legends").put("rewardTextOnly",true)
            val nodes=screen.getJSONArray("nodes")
            for ((i,y) in listOf(200,400,600).withIndex()) {
                nodes.put(JSONObject().put("id","shape.reward-category.$i").put("source","local-shape")
                    .put("rewardCategoryControl",true).put("rewardCategorySelected",selected==i)
                    .put("bounds",JSONArray(listOf(155,y-5,165,y+5))))
            }
            return screen
        }
        val cover=RewardCoverage()
        cover.observe(frame(2))
        val old=cover.context().getString("currentMenuGroup")
        assertTrue(old.contains("/category:"))
        cover.beginVerifiedEventEntry()
        cover.observe(frame(0))
        val state=cover.context()
        assertTrue(state.getString("currentMenuGroup").contains("/category:"))
        assertNotEquals(old,state.getString("currentMenuGroup"))
        val history=state.getJSONArray("menuLists")
        assertTrue((0 until history.length()).any {history.getJSONObject(it).getString("id")==old})
        val tabs=state.getJSONArray("outerCategories")
        assertEquals(2,(0 until tabs.length()).count {tabs.getJSONObject(it).getBoolean("visited")})
    }

    @Test fun noLocalMenuScrollWhileAnyVisibleAreaIsStillPendingOrAFieldIsPrivate() {
        val s=page();val ledger=RewardCoverage();ledger.observe(s)
        assertNull(LocalRewardNavigation().scrollCandidate(goal,s,ledger.context()))
        resolve(ledger,s)
        s.getJSONArray("nodes").put(JSONObject().put("password",true))
        assertNull(LocalRewardNavigation().scrollCandidate(goal,s,ledger.context()))
    }
}
