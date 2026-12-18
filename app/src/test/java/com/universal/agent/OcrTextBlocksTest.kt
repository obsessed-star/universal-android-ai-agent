package com.universal.agent

import com.universal.agent.control.OcrTextBlocks
import com.universal.agent.core.RewardCoverage
import com.universal.agent.core.RewardMenuCatalog
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OcrTextBlocksTest {
    private fun line(text:String,y:Int,x:Int=100)=OcrTextBlocks.Line(text,x,y,x+190,y+20)
    @Test fun multilinePromotionIsOneObservedTitleAndNeverAStandaloneClaim() {
        val rows=OcrTextBlocks.rows(listOf(listOf(line("Hero anniversary Epic",200),line("skin for free",225),line("Win!",250))))
        assertEquals(1,rows.length())
        val title=rows.getJSONObject(0)
        assertEquals("Hero anniversary Epic skin for free Win!",title.getString("text"))
        assertEquals(3,title.getInt("ocrLineCount"));assertFalse(title.getBoolean("clickable"))
        assertFalse(title.has("enabled"));assertFalse(title.has("selected"))
        assertEquals("[100,200,290,270]",title.getJSONArray("bounds").toString())
    }
    @Test fun separateColumnsOrLargeVerticalGapsDoNotBecomeOneActionTarget() {
        val rows=OcrTextBlocks.rows(listOf(listOf(line("Task",100),line("Claim",100,600)),listOf(line("Details",200),line("Claim All",500))))
        assertEquals(4,rows.length())
        assertTrue((0 until rows.length()).all {rows.getJSONObject(it).getInt("ocrLineCount")==1})
    }
    @Test fun separatelyDetectedParagraphFragmentsJoinButButtonsRemainIndependent() {
        val blocks=listOf(listOf(line("Anniversary",100)),listOf(line("free costume",123),line("Win!",146)),
            listOf(line("Mission description",400)),listOf(line("Claim",423)))
        val rows=OcrTextBlocks.rows(blocks)
        assertEquals(3,rows.length())
        assertEquals("Anniversary free costume Win!",rows.getJSONObject(0).getString("text"))
        assertEquals("Claim",rows.getJSONObject(2).getString("text"))
    }
    @Test fun liveSidebarFragmentsWithOverlappingOcrBoundsJoinBeforeCatalogDiscovery() {
        val rows=OcrTextBlocks.rows(listOf(
            listOf(OcrTextBlocks.Line("Nananin 10, Yl",268,549,428,584)),
            listOf(OcrTextBlocks.Line("Dönümü Epik",275,577,450,600),OcrTextBlocks.Line("Kostümünü Ücretsiz",275,604,474,624)),
            listOf(OcrTextBlocks.Line("Kazan!",270,631,338,646))))
        assertEquals(1,rows.length())
        assertEquals("Nananin 10, Yl Dönümü Epik Kostümünü Ücretsiz Kazan!",rows.getJSONObject(0).getString("text"))
        assertEquals(4,rows.getJSONObject(0).getInt("ocrLineCount"))
        assertEquals("[268,549,474,646]",rows.getJSONObject(0).getJSONArray("bounds").toString())
    }
    @Test fun overlappingDuplicateBoxesDoNotBecomeARepeatedTitle() {
        val rows=OcrTextBlocks.rows(listOf(listOf(line("Same title",200)),listOf(line("Same title",201))))
        assertEquals(2,rows.length())
        assertTrue((0 until rows.length()).all {rows.getJSONObject(it).getInt("ocrLineCount")==1})
    }
    @Test fun detachedYearOnTheFirstLineStaysInTheObservedEventTitle() {
        val rows=OcrTextBlocks.rows(listOf(
            listOf(OcrTextBlocks.Line("10. Yl",366,552,427,578)),
            listOf(OcrTextBlocks.Line("Nana'nin",269,555,360,578),OcrTextBlocks.Line("Dönümü Epik",269,580,450,602),
                OcrTextBlocks.Line("Kostümünü Ucretsiz",269,604,474,625),OcrTextBlocks.Line("Kazan!",269,630,338,647)),
            listOf(OcrTextBlocks.Line("Claim",500,552,560,578))))
        assertEquals(2,rows.length())
        val title=(0 until rows.length()).map {rows.getJSONObject(it)}.single {it.optInt("ocrLineCount")==4}
        assertEquals("Nana'nin 10. Yl Dönümü Epik Kostümünü Ucretsiz Kazan!",title.getString("text"))
        assertEquals("[269,552,474,647]",title.getJSONArray("bounds").toString())
        assertTrue((0 until rows.length()).any {rows.getJSONObject(it).getString("text")=="Claim"})
    }
    private fun screen():JSONObject {
        val blocks=(0..3).map {i->listOf(line("Event $i special",150+i*180),line("free rewards",175+i*180))}
        val nodes=OcrTextBlocks.rows(blocks+listOf(listOf(line("Claim All",900,800))))
        return JSONObject().put("package","example.game").put("width",1800).put("height",1000)
            .put("observationMode","on-device OCR").put("nodes",nodes)
    }
    @Test fun clippedUnmarkedNewsFragmentDoesNotBecomeASidebarDestination() {
        val rows=JSONArray()
        listOf(246,430,602,788,977).forEachIndexed { i,y ->
            rows.put(JSONObject().put("id","row.$i").put("text","Complete news entry $i")
                .put("source","ocr").put("ocrLineCount",2)
                .put("bounds",JSONArray(listOf(269,y,507,y+57))))
        }
        val fragment=JSONObject().put("id","clipped").put("text","Vuyu uJu").put("source","ocr")
            .put("ocrLineCount",1).put("attentionBadge",false)
            .put("bounds",JSONArray(listOf(283,126,397,152)))
        rows.put(fragment)
        val page=JSONObject().put("package","com.mobile.legends").put("observationMode","on-device OCR")
            .put("rewardTextOnly",true).put("width",2688).put("height",1216).put("nodes",rows)
        assertEquals(5,RewardMenuCatalog.entries(page).size)
        fragment.put("attentionBadge",true)
        assertTrue(RewardMenuCatalog.entries(page).any {it===fragment})
        fragment.remove("attentionBadge")
        assertTrue(RewardMenuCatalog.entries(page).any {it===fragment})
        fragment.put("attentionBadge",false).put("bounds",JSONArray(listOf(283,158,397,184)))
        assertTrue(RewardMenuCatalog.entries(page).any {it===fragment})
    }
    @Test fun realObservedSidebarTitlesAutomaticallyEnterUnfinishedFrontier() {
        val s=screen();val ledger=RewardCoverage();ledger.observe(s)
        assertEquals(4,s.getJSONArray("rewardMenuEntries").length())
        assertEquals(4,ledger.context().getJSONArray("areas").length())
        assertNotNull(ledger.completionIssue())
        val entry=s.getJSONArray("rewardMenuEntries").getJSONArray(2)
        ledger.recordNavigation("tap",JSONObject().put("id",entry.getString(0)),s)
        assertEquals(entry.getString(1),ledger.context().getString("lastSelectedArea"))
        assertFalse(ledger.context().getBoolean("lastSelectedAreaIsCompletionProof"))
        assertTrue((0..3).all {ledger.context().getJSONArray("areas").getJSONArray(it).getString(2)=="pending"})
    }
    @Test fun nativeScreensOrPrivateAndExcludedParagraphsDoNotCreateCatalog() {
        val s=screen().put("observationMode","accessibility")
        assertTrue(RewardMenuCatalog.entries(s).isEmpty())
        s.put("observationMode","on-device OCR")
        s.getJSONArray("nodes").getJSONObject(0).put("password",true)
        s.getJSONArray("nodes").getJSONObject(1).put("excludedFromRewardScope",true)
        assertTrue(RewardMenuCatalog.entries(s).isEmpty())
    }
    @Test fun stableSidebarAnchorsPermitReadOnlyOcrAliasesButNeverDifferentNumbers() {
        val ledger=RewardCoverage();val first=screen()
        first.getJSONArray("nodes").getJSONObject(2).put("text","Anniversary special costume rewards 10")
        ledger.observe(first)
        val next=screen();next.getJSONArray("nodes").getJSONObject(2).put("text","Anniversary special costurne rewards 10")
        ledger.observe(next)
        assertEquals(4,ledger.context().getJSONArray("areas").length())
        assertEquals("Anniversary special costume rewards 10",next.getJSONArray("nodes").getJSONObject(2).getString("rewardCatalogArea"))
        assertEquals("Anniversary special costume rewards 10",next.getJSONArray("rewardMenuEntries").getJSONArray(2).getString(1))
        val different=screen();different.getJSONArray("nodes").getJSONObject(2).put("text","Anniversary special costume rewards 11")
        ledger.observe(different)
        assertEquals(5,ledger.context().getJSONArray("areas").length())
        assertFalse(com.universal.agent.core.OcrCaptionIdentity.similar("Daily Quest I","Daily Quest II"))
    }
    @Test fun observedShortHeadingAndMissingLettersDoNotMultiplyTheCatalog() {
        val identity=com.universal.agent.core.OcrCaptionIdentity
        assertTrue(identity.similar("10. Yıl Dönümü","10, Yj Dönümü"))
        assertTrue(identity.similar("Kayan Yıldız Tırmanışı","Kayan Yldız Tmanişı"))
        assertFalse(identity.similar("10. Yıl Dönümü","11. Yıl Dönümü"))
        assertFalse(identity.similar("Daily Quest I","Daily Quest II"))
        assertFalse(identity.similar("Nana'nın 10. Yıl Dönümü Epik Kostümünü Ücretsiz Kazan!","Dönümü Epik Kostümünü Ücretsiz Kazan!"))
    }
    @Test fun sidebarTitleAloneCannotBeAuditedAsCompletedAndFocusedFragmentsAreNotAreas() {
        val s=screen();val ledger=RewardCoverage();ledger.observe(s)
        val first=s.getJSONArray("rewardMenuEntries").getJSONArray(0)
        val args=JSONObject().put("area",first.getString(1)).put("status","exhausted")
            .put("evidence_ids",JSONArray().put(first.getString(0)))
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(args,s)}
        args.put("evidence_ids",JSONArray().put(s.getJSONArray("nodes").getJSONObject(4).getString("id")))
        assertTrue(ledger.audit(args,s).getBoolean("ok"))
        s.getJSONArray("nodes").getJSONObject(0).put("focusedLocalText",true)
        s.getJSONArray("nodes").getJSONObject(1).put("focusedLocalText",true)
        assertTrue(RewardMenuCatalog.entries(s).isEmpty())
    }
}
