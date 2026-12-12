package com.universal.agent

import com.universal.agent.control.RewardResourcePixels
import com.universal.agent.core.LocalRewardActions
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RewardResourcePixelsTest {
    private val goal="MLBB günlük ödüllerini topla"
    private fun page(filled:Boolean=true,marked:Boolean=true,paid:Boolean=false):JSONObject {
        val w=1200;val h=600
        val rows=JSONArray()
        fun text(value:String,x:Int,y:Int,width:Int,lines:Int=1) {
            rows.put(JSONObject().put("id","ocr.${rows.length()}").put("text",value).put("source","ocr")
                .put("bounds",JSONArray(listOf(x,y,x+width,y+14))).put("ocrLineCount",lines))
        }
        repeat(4) { text("Observed event $it",120,90+it*110,120,2) }
        text("Download the update now",680,332,420)
        text("Main resources",700,365,100)
        text("Art resources",936,365,110)
        if(paid) text("20 diamonds",900,415,112)
        val pixels=IntArray(w*h)
        for((index,percent) in listOf(25,50,100).withIndex()) {
            val center=930+index*75
            text("$percent%",center-12,480,24)
            if(marked) for(x in center+11..center+20) for(y in 402..411) pixels[y*w+x]=0xffe23445.toInt()
        }
        if(filled) for(x in 900..1090) for(y in 466..471) pixels[y*w+x]=0xfff4d07a.toInt()
        RewardResourcePixels.annotate(w,h,pixels,rows)
        return JSONObject().put("package","com.mobile.legends").put("width",w).put("height",h)
            .put("windowId",2).put("observationMode","on-device OCR").put("nodes",rows)
    }
    @Test fun onlyMarkedIconsOnTheFinishedResourceTrackCanBeTriedOnce() {
        val actions=LocalRewardActions()
        val before=page()
        val first=actions.candidate(goal,before)!!
        assertEquals("shape.resource-tier.25",first.getString("id"))
        assertTrue(actions.freshResourceItem(goal,first,before,page()))
        for(other in listOf(page(filled=false),page(marked=false),page(paid=true),page().put("package","some.app"))) {
            assertNull(actions.candidate(goal,other))
            assertFalse(actions.freshResourceItem(goal,first,before,other))
        }
        assertFalse(actions.freshResourceItem(goal,first,before,page().put("windowId",3)))
        val ok=JSONObject().put("ok",true).put("accepted",true)
        for(percent in listOf(25,50,100)) {
            val next=actions.candidate(goal,before)!!
            assertEquals("shape.resource-tier.$percent",next.getString("id"))
            actions.recordResult("tap",next,before,ok,goal)
        }
        assertNull(actions.candidate(goal,before))
    }
}
