package com.universal.agent

import com.universal.agent.control.BangBangCard
import com.universal.agent.routine.DailyGoal
import com.universal.agent.routine.Detector
import com.universal.agent.routine.PipelineSession
import com.universal.agent.routine.RewardArrival
import com.universal.agent.routine.RewardPipeline
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class BangBangCardTest {
    private val w=2688
    private val h=1216
    private fun row(id:String,text:String,x:Int,y:Int)=JSONObject().put("id",id).put("text",text)
        .put("source","ocr").put("bounds",JSONArray(listOf(x-20,y-12,x+20,y+12)))
    private fun screen(nodes:JSONArray,pixels:IntArray):JSONObject{
        BangBangCard.annotate(w,h,pixels,nodes)
        return JSONObject().put("package","com.mobile.legends").put("observationMode","on-device OCR")
            .put("rewardTextOnly",true).put("windowId",2).put("width",w).put("height",h).put("nodes",nodes)
    }
    private fun paint(p:IntArray,x:Int,y:Int,dx:Int,dy:Int,color:Int) {
        for(v in y-dy..y+dy) for(u in x-dx..x+dx) p[v*w+u]=color
    }
    private fun board(n:Int, title:String="Karti cevirmek icin dokun!",priced:Boolean=false):JSONObject {
        val p=IntArray(w*h)
        listOf(1150,1280,1409,1538).take(n).forEach {paint(p,it,1044,8,4,0x88E2FF)}
        val centers=listOf(listOf(688,1125,1563,1999),listOf(1125,1563,1999),listOf(1344,1782),listOf(1563))
        for(x in centers[n]) for(y in listOf(425,675)) paint(p,x,y,24,12,0xEEEEEE)
        val rows=JSONArray().put(row("heading",title,1344,194))
        if(priced) rows.put(row("cost","Satin al",1344,1044))
        return screen(rows,p)
    }
    @Test fun cardSweepRequiresMarkedLobbyAndFreshProgressBeforeVerifiedReceipt() {
        val p=IntArray(w*h)
        paint(p,139,779,10,2,0x33D2EA); paint(p,184,779,10,2,0x20478D)
        val shop=row("shop","Magaza",158,503).put("rewardLobbyRoute","Magaza")
        val events=row("events","Etkinlikler",158,633).put("rewardLobbyRoute","Etkinlikler")
        fun lobby()=screen(JSONArray().put(shop).put(events),p)
        assertNull(BangBangCard.target(lobby()))
        paint(p,202,682,12,8,0xD8215E)
        val marked=lobby()
        assertEquals(BangBangCard.ENTRY,BangBangCard.target(marked)?.getString("id"))
        assertNull(BangBangCard.target(board(0,"Other card screen")))
        assertNull(BangBangCard.target(board(0,priced=true)))
        val boards=(0..3).map {board(it)}
        val reward=screen(JSONArray()
            .put(row("receipt","Tebrikler! Bu Odulu Kazandin",1344,170))
            .put(row("item","Dyrroth - Bang Bang Karti Sansli Vurus",1344,692))
            .put(row("next","Devam",1138,1107)).put(row("go","Git",1556,1107)),IntArray(w*h))
        val path=listOf(marked)+boards+listOf(reward,board(0))
        val pipeline=PipelineSession(RewardPipeline.parse(File("src/main/assets/pipelines/mlbb-daily.json").readText()))
        for(i in 0 until path.lastIndex) {
            val from=path[i]; val to=path[i+1]
            val target=checkNotNull(BangBangCard.target(from))
            assertNotEquals("go",target.optString("id"))
            val bag=JSONObject().put("id",target.getString("id"))
            assertNull(com.universal.agent.core.FreeRewardGuard.rejection(DailyGoal.text,"tap",bag,from))
            assertEquals(RewardArrival.Evidence.NO_EVIDENCE,RewardArrival.evidence(Detector.ROUTE,from,from,target))
            assertTrue("transition $i",pipeline.observe(checkNotNull(pipeline.match(Detector.ROUTE,from)),from,to,true,target))
            assertEquals(if(i<4) 0 else 1,pipeline.receipts)
        }
    }
}
