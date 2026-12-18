package com.universal.agent

import com.universal.agent.control.ReplyReasonPixels
import com.universal.agent.core.GameInterruptionDismissal
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import javax.imageio.ImageIO

class ReplyReasonPixelsTest {
    private fun rows():JSONArray {
        val labels=listOf("Ret Nedeni","Bekle, ben davet edeyim.","1 dakikaya geliyorum.","Üzgünüm, şu anda müsait değilim.","Üzgünüm, çıkmak üzereyim.")
        val bounds=listOf(listOf(1234,296,1454,329),listOf(1158,416,1525,448),listOf(1202,525,1508,564),listOf(1117,640,1605,676),listOf(1132,754,1560,790))
        return JSONArray(labels.mapIndexed {i,label->JSONObject().put("id","ocr.$i").put("source","ocr").put("text",label)
            .put("bounds",JSONArray(bounds[i].mapIndexed {index,v->v-if(index%2==0) 730 else 258}))})
    }
    private fun observed(name:String,nodes:JSONArray=rows()):JSONObject {
        val picture=ImageIO.read(javaClass.getResourceAsStream("/reply-reason/$name.png"))
        val pixels=picture.getRGB(0,0,picture.width,picture.height,null,0,picture.width)
        ReplyReasonPixels.annotate(picture.width,picture.height,pixels,nodes)
        return JSONObject().put("width",picture.width).put("height",picture.height).put("nodes",nodes)
    }
    @Test fun actualUncheckedBoxIsOfferedInsteadOfTheIneffectiveCaption() {
        val screen=observed("unselected")
        val box=GameInterruptionDismissal.leavingReasonTarget(screen)!!
        assertEquals("shape.reply-leaving-reason",box.getString("id"))
        assertEquals("unselected",box.getString("replyReasonTone"))
        assertFalse(box.has("enabled"));assertFalse(box.has("checked"));assertFalse(box.has("selected"))
        val b=box.getJSONArray("bounds")
        assertTrue(966-730 in b.getInt(0)..b.getInt(2));assertTrue(773-258 in b.getInt(1)..b.getInt(3))
    }
    @Test fun actualLitCheckIsNotToggledOffAndMissingAnchorsNeverBecomeTargets() {
        val screen=observed("selected")
        assertNull(GameInterruptionDismissal.leavingReasonTarget(screen))
        assertEquals("selected",screen.getJSONArray("nodes").getJSONObject(5).getString("replyReasonTone"))
        val jitter=rows();jitter.getJSONObject(0).put("bounds",JSONArray(listOf(528,31,724,78)))
        assertEquals("selected",observed("selected",jitter).getJSONArray("nodes").getJSONObject(5).getString("replyReasonTone"))
        val incomplete=rows();incomplete.remove(1)
        assertNull(GameInterruptionDismissal.leavingReasonTarget(observed("unselected",incomplete)))
        val absent=rows();absent.remove(0)
        assertNull(GameInterruptionDismissal.leavingReasonTarget(observed("unselected",absent)))
    }
}
