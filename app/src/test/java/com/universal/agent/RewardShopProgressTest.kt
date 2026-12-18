package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.routine.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class RewardShopProgressTest {
    private val spec=RewardPipeline.parse(File("src/main/assets/pipelines/mlbb-daily.json").readText())
    private fun node(id:String,text:String,x:Int,y:Int,w:Int=36)=JSONObject()
        .put("id",id).put("text",text).put("source","ocr")
        .put("bounds",JSONArray(listOf(x-w,y-9,x+w,y+9)))
    private fun frame(vararg nodes:JSONObject)=JSONObject()
        .put("package",RewardPipeline.PACKAGE).put("windowId",7).put("width",1000).put("height",700)
        .put("observationMode","on-device OCR").put("rewardTextOnly",true).put("nodes",JSONArray(nodes.toList()))
    private fun shop(vararg extra:JSONObject)=frame(node("shop-title","Shop",180,40),
        node("featured","Featured",70,155),node("heroes","Heroes",70,215),*extra)

    @Test fun drawExpansionMustRevealAPanelSpecificControl() {
        val draw=node("draw","Draw v",80,315)
        val before=shop(draw)
        val after=shop(node("draw2","Draw",80,315),node("wheel","Magic Wheel",95,377))
        fun outcome(s:JSONObject):Boolean {
            val runner=PipelineSession(spec)
            return runner.observe(checkNotNull(runner.match(Detector.ROUTE,before)),before,s,true,draw).also {
                assertEquals(0,runner.receipts)
            }
        }
        assertTrue(outcome(after))
        assertFalse(outcome(shop(draw,node("fps","42 FPS",600,100))))
        assertFalse(outcome(shop(draw,node("random","Magic Wheel",680,377))))
    }

    @Test fun selectingAShopTabNeedsTheMatchingContentNotOnlyItsLabel() {
        val draw=node("draw","Draw",80,315)
        val wheel=node("wheel","Magic Wheel",95,377)
        val zodiac=node("zodiac","Zodiac Summon",95,490)
        val before=shop(draw,wheel,zodiac,node("page-title","Zodiac Summon",600,120,90))
        val after=shop(draw,wheel,zodiac,node("page-title2","Magic Wheel",600,120,90))
        fun outcome(s:JSONObject):Boolean {
            val runner=PipelineSession(spec)
            val rule=checkNotNull(runner.match(Detector.ROUTE,before))
            return runner.observe(rule,before,s,true,wheel)
        }
        assertTrue(outcome(after))
        assertFalse(outcome(shop(draw,wheel,zodiac,node("still-wrong","Zodiac Summon",600,120,90),node("fps","32 FPS",540,100))))
        assertFalse(outcome(shop(draw,wheel,zodiac,node("modal","Other panel",500,300).put("modal",true))))
    }

    @Test fun shopReturnRequiresLobbyNotShopAnimationOrUnrelatedRoot() {
        val before=shop(node("draw","Draw",80,310),node("wheel","Magic Wheel",95,375))
        val realLobby=frame(node("lobby-shop","Mağaza",75,245).put("rewardLobbyRoute","Mağaza"),
            node("lobby-events","Etkinlikler",75,315).put("rewardLobbyRoute","Etkinlikler"))
        fun outcome(s:JSONObject):Boolean {
            val runner=PipelineSession(spec)
            return runner.observe(checkNotNull(runner.match(Detector.RETURN,before)),before,s,true,null)
        }
        assertTrue(outcome(realLobby))
        assertFalse(outcome(shop(node("fps","60 FPS",500,80))))
        assertFalse(outcome(frame(node("unrelated","Options",500,100))))
        assertFalse(outcome(realLobby.put("windowId",8)))
    }



    @Test fun themedEventsNeedTheSidebarRailAndTaskTabsTogether() {
        val before=frame(node("shop","Mağaza",75,245).put("rewardLobbyRoute","Mağaza"),
            node("events","Etkinlikler",75,315).put("rewardLobbyRoute","Etkinlikler"))
        val target=before.rows().last()
        fun panel(withRail:Boolean, withTabs:Boolean):JSONObject {
            val labels=listOf(node("heading","Seasonal collaboration",190,28,72)) +
                listOf(145,310,490).mapIndexed { i,y ->
                    node("entry$i","Seasonal event item $i",165,y,62).put("ocrLineCount",2)
                }
            val controls=if(withRail) listOf(145,255,365).mapIndexed { i,y ->
                node("category$i","",70,y,9).put("source","local-shape")
                    .put("rewardCategoryControl",true).put("rewardCategorySelected",i==0)
            } else emptyList()
            val tabs=if(withTabs) listOf(node("login","Giriş Görevleri",650,112,41),
                node("match","Maç Görevleri",790,110,45)) else emptyList()
            return frame(*(labels+controls+tabs).toTypedArray())
        }
        fun verifies(after:JSONObject):Boolean {
            val runner=PipelineSession(spec)
            return runner.observe(checkNotNull(runner.match(Detector.ROUTE,before)),before,after,true,target)
        }
        assertTrue(verifies(panel(true,true)))
        assertFalse(verifies(panel(false,true)))
        assertFalse(verifies(panel(true,false)))
    }
    @Test fun drawTabProofUsesUniquePixelSelectionChangeInsteadOfInventingAHeading() {
        val labels=listOf("Magic Wheel","Star Summon","Zodiac Summon","New Arrival","Lucky Spin")
        fun observed(vararg highlighted:Int):JSONObject {
            val draw=node("draw","Draw",60,250)
            val items=labels.mapIndexed { i,t ->node("tab$i",t,90,312+i*58) }
            val frame=shop(draw,*items.toTypedArray())
            val pixel=IntArray(1000*700){0x172845}
            for(i in highlighted) for(y in (312+i*58-18)..(312+i*58+18)) for(x in 133..142)
                pixel[y*1000+x]=0x4385BD
            com.universal.agent.control.RewardShopSelectionPixels.annotate(1000,700,pixel,frame.getJSONArray("nodes"))
            return frame
        }
        val before=observed(0)
        val after=observed(2)
        val retry=observed(0)
        retry.rows().single {it.optString("id")=="tab2"}.put("id","fresh-tab2")
        val pending=JSONObject().put("id","tab2")
        assertTrue(RewardArrival.revalidatedDeferredDrawRoute(before,retry,pending))
        assertFalse(RewardArrival.revalidatedDeferredDrawRoute(before,observed(0),pending))
        assertFalse(RewardArrival.revalidatedDeferredDrawRoute(before,retry.put("windowId",444),pending))
        val target=before.rows().single {it.optString("id")=="tab2"}
        assertTrue(before.rows().single {it.optString("id")=="tab0"}.optBoolean("rewardDrawSelected"))
        assertTrue(after.rows().single {it.optString("id")=="tab2"}.optBoolean("rewardDrawSelected"))
        fun proof(s:JSONObject):Boolean {
            val runner=PipelineSession(spec)
            return runner.observe(checkNotNull(runner.match(Detector.ROUTE,before)),before,s,true,target).also {
                assertEquals(0,runner.receipts)
            }
        }
        assertTrue(proof(after))
        assertFalse(proof(observed(1)))
        assertFalse(proof(observed(0)))
        assertFalse(proof(observed(1,2)))
        val noPriorHighlight=observed()
        val rawTarget=noPriorHighlight.rows().single {it.optString("id")=="tab2"}
        fun proofFromUnknown(s:JSONObject):Boolean {
            val runner=PipelineSession(spec)
            return runner.observe(checkNotNull(runner.match(Detector.ROUTE,noPriorHighlight)),
                noPriorHighlight,s,true,rawTarget)
        }
        assertTrue(proofFromUnknown(after))
        assertFalse(proofFromUnknown(observed(1)))
        assertFalse(proofFromUnknown(observed(1,2)))
    }

}
