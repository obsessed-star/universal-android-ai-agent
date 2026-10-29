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
    private fun screen():JSONObject {
        val blocks=(0..3).map {i->listOf(line("Event $i special",150+i*180),line("free rewards",175+i*180))}
        val nodes=OcrTextBlocks.rows(blocks+listOf(listOf(line("Claim All",900,800))))
        return JSONObject().put("package","example.game").put("width",1800).put("height",1000)
            .put("observationMode","on-device OCR").put("nodes",nodes)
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
