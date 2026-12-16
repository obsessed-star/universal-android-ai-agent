package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.routine.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Real proposal and guard jointly arbitrate each synthetic foreground/background pair. */
class RewardOverlappingPopupTest {
    private val spec = RewardPipeline.parse(File("src/main/assets/pipelines/mlbb-daily.json").readText())
    private val goal=DailyGoal.text
    private fun row(id:String, label:String, l:Int,t:Int,r:Int,b:Int)=JSONObject()
        .put("id",id).put("text",label).put("source","ocr").put("bounds",JSONArray(listOf(l,t,r,b)))
    private fun frame(vararg rows:JSONObject)=JSONObject().put("package",RewardPipeline.PACKAGE)
        .put("observationMode","on-device OCR").put("windowId",8).put("width",1000).put("height",1000)
        .put("rewardTextOnly",true).put("nodes",JSONArray(rows.toList()))
    private fun claim()=row("claim","Hepsini Al",820,870,935,895).put("rewardButtonTone","gold")
    private fun tasks()=arrayOf(row("tasks","Daily Tasks",620,80,760,105),
        row("done","Login (1/1)",610,200,760,226),claim())
    private fun proposal(screen:JSONObject, session:PipelineSession=PipelineSession(spec))=
        RewardProposal(goal,screen,JSONObject(),LocalRewardActions(spec.taskTitles),
            LocalRewardNavigation(spec.lobbyOrder,spec.taskEntries),GameInterruptionDismissal(),session)
    private fun expect(screen:JSONObject, detector:Detector, selector:String, blocked:String) {
        val p=proposal(screen)
        assertTrue(p.coveringLayer)
        assertEquals(detector,p.detector)
        assertEquals(selector,p.arguments?.optString("id"))
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id",blocked),screen))
    }

    @Test fun promotionWinsOverAnOtherwiseCollectableReward() {
        val background=tasks()
        assertEquals(Detector.BULK,proposal(frame(*background)).detector)
        val rows=arrayOf(*background,row("store","Mağaza",50,300,125,331),
            row("events","Etkinlikler",50,400,125,431),
            row("ad","Official trailer",320,210,695,270),
            row("shape.promotion-close","X",832,120,854,146).put("source","local-shape").put("shapeScore",.96))
        expect(frame(*rows),Detector.PROMOTION,"shape.promotion-close","claim")
        val withoutClose=frame(*rows.dropLast(1).toTypedArray())
        assertTrue(proposal(withoutClose).coveringLayer)
        assertNull(proposal(withoutClose).detector)
    }

    @Test fun receiptDismissalDoesNotClaimOrCountTheBackgroundReward() {
        val receipt=frame(*tasks(),row("heading","Alınan Ödüller",440,110,560,135),
            row("item","Savaş Puanı",440,510,560,540),row("ok","Tamam",460,880,540,910))
        assertTrue(proposal(receipt).coveringLayer)
        assertEquals(Detector.RECEIPT,proposal(receipt).detector)
        assertEquals("ok",proposal(receipt).arguments?.optString("id"))
        val s=PipelineSession(spec)
        val rule=checkNotNull(s.match(Detector.RECEIPT,receipt))
        assertTrue(s.observe(rule,receipt,frame(*tasks()),true,receipt.rows().last()))
        assertEquals(0,s.receipts)
    }

    @Test fun invitationDeclinesInsteadOfTouchingTheCategory() {
        val category=row("category","",30,210,50,230).put("source","local-shape").put("rewardCategoryControl",true)
        val screen=frame(category,row("invite","Invitation to play",420,305,590,338),
            row("decline","Decline",420,455,508,480),row("accept","Accept",580,455,670,480))
        expect(screen,Detector.INVITE,"decline","category")
    }

    @Test fun exitConfirmationCancelsInsteadOfCollectingFromTheTaskPanel() {
        val screen=frame(*tasks(),row("title","Quit",100,100,300,150),
            row("question","Are you sure you want to quit?",100,160,300,210),
            row("cancel","Cancel",100,220,300,270),row("quit","Quit",100,280,300,330))
        expect(screen,Detector.EXIT,"cancel","claim")
    }
}
