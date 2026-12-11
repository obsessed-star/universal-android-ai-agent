package com.universal.agent

import com.universal.agent.control.RewardCategoryPixels
import com.universal.agent.core.RewardCoverage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardCategoryPixelsTest {
    @Test fun onlyTheAlignedVisibleRingsBesideAnEventListBecomeCategoryControls() {
        val width=1280; val height=640
        val centers=listOf(118,223,326)
        val pixels=IntArray(width*height) { 0xff182434.toInt() }
        for (center in centers) {
            for (y in center-30..center+30) for (x in 50..110) {
                val distance=(x-80)*(x-80)+(y-center)*(y-center)
                if(distance in 22*22..25*25) pixels[y*width+x]=0xffaac2e0.toInt()
            }
        }
        for(y in 219..228) for(x in 116..133) pixels[y*width+x]=0xfff6f2d9.toInt()
        val rows=JSONArray()
        rows.put(JSONObject().put("id","heading").put("source","ocr").put("text","Events")
            .put("bounds",JSONArray(listOf(145,24,245,49))))
        repeat(4) {index -> rows.put(JSONObject().put("id","event.$index").put("source","ocr").put("ocrLineCount",if(index<2) 2 else 1)
            .put("text","Observed event $index").put("bounds",JSONArray(listOf(137,115+index*122,250,145+index*122))))}
        RewardCategoryPixels.annotate(width,height,pixels,rows)
        assertEquals(8,rows.length())
        centers.forEachIndexed {index,center->
            val row=rows.getJSONObject(5+index)
            val bounds=row.getJSONArray("bounds")
            assertTrue(row.getBoolean("rewardCategoryControl"))
            assertTrue(center in bounds.getInt(1)..bounds.getInt(3))
            assertEquals(index==1,row.getBoolean("rewardCategorySelected"))
        }
        val coverage=RewardCoverage()
        val screen=JSONObject().put("package","com.mobile.legends").put("windowId",1)
            .put("observationMode","on-device OCR").put("rewardTextOnly",true)
            .put("width",width).put("height",height).put("nodes",JSONArray((0..4).map(rows::getJSONObject)))
        coverage.observe(screen)
        assertEquals(1,coverage.context().getJSONArray("menuLists").length())
        screen.put("nodes",rows)
        coverage.observe(screen)
        val categories=coverage.context().getJSONArray("outerCategories")
        assertTrue(categories.getJSONObject(1).getBoolean("visited"))
        assertTrue(coverage.completionIssue()!!.contains("unvisited"))
        val group=coverage.context().getString("currentMenuGroup")
        assertTrue(group.isNotBlank())
        assertEquals(1,coverage.context().getJSONArray("menuLists").length())
        rows.getJSONObject(0).put("text","")
        coverage.observe(screen)
        assertEquals(group,coverage.context().getString("currentMenuGroup"))
        val noList=JSONArray()
        RewardCategoryPixels.annotate(width,height,pixels,noList)
        assertEquals(0,noList.length())
    }
}
