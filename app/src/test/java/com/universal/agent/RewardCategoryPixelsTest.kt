package com.universal.agent

import com.universal.agent.control.RewardCategoryPixels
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
        val rows=JSONArray()
        repeat(4) {index -> rows.put(JSONObject().put("id","event.$index").put("source","ocr").put("ocrLineCount",2)
            .put("text","Observed event $index").put("bounds",JSONArray(listOf(137,115+index*122,250,145+index*122))))}
        RewardCategoryPixels.annotate(width,height,pixels,rows)
        assertEquals(7,rows.length())
        centers.forEachIndexed {index,center->
            val row=rows.getJSONObject(4+index)
            val bounds=row.getJSONArray("bounds")
            assertTrue(row.getBoolean("rewardCategoryControl"))
            assertTrue(center in bounds.getInt(1)..bounds.getInt(3))
        }
        val noList=JSONArray()
        RewardCategoryPixels.annotate(width,height,pixels,noList)
        assertEquals(0,noList.length())
    }
}
