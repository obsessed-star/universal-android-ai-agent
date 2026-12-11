package com.universal.agent
import com.universal.agent.control.ReplyClosePixels
import com.universal.agent.core.GameInterruptionDismissal
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class ReplyClosePixelsTest {
    private fun rows()=JSONArray().put(JSONObject().put("id","title").put("text","Ret Nedeni").put("bounds",JSONArray(listOf(450,80,550,110))))
    private fun pixels(plus:Boolean=false)=IntArray(1000*500) {i->
        val x=i%1000-700;val y=i/1000-85
        if(x in -10..10 && y in -10..10 && (if(plus) kotlin.math.abs(x)<=1 || kotlin.math.abs(y)<=1 else kotlin.math.abs(x-y)<=1 || kotlin.math.abs(x+y)<=1)) 0xffffd864.toInt() else 0xff101020.toInt()
    }
    @Test fun warmXMissingFromOcrProducesOnlyShapeEvidenceBesideReplyHeading() {
        val nodes=rows();ReplyClosePixels.annotate(1000,500,pixels(),nodes)
        assertEquals(2,nodes.length());val close=nodes.getJSONObject(1)
        assertEquals("local-shape",close.getString("source"));assertFalse(close.has("enabled"));assertFalse(close.has("selected"))
        val screen=JSONObject().put("width",1000).put("height",500).put("nodes",nodes)
        assertEquals("shape.reply-close",GameInterruptionDismissal.replyCloseTarget(screen)!!.getString("id"))
    }
    @Test fun absentHeadingPlusShapeAndExistingOcrXDoNotCreateDuplicateTargets() {
        val absent=JSONArray();ReplyClosePixels.annotate(1000,500,pixels(),absent);assertEquals(0,absent.length())
        val plus=rows();ReplyClosePixels.annotate(1000,500,pixels(true),plus);assertEquals(1,plus.length())
        val existing=rows().put(JSONObject().put("id","ocr-x").put("text","X").put("bounds",JSONArray(listOf(690,75,711,96))))
        ReplyClosePixels.annotate(1000,500,pixels(),existing);assertEquals(2,existing.length())
    }
}
