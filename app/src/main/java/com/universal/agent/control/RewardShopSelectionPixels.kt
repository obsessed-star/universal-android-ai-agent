package com.universal.agent.control

import com.universal.agent.core.RewardShopLayout
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** Read-only recognition of the cyan right-hand selection highlight in the Draw submenu. */
internal object RewardShopSelectionPixels {
    fun annotate(width:Int,height:Int,pixels:IntArray,nodes:JSONArray) {
        if(width<=0 || height<=0 || pixels.size!=width*height) return
        val screen=JSONObject().put("package","com.mobile.legends").put("observationMode","on-device OCR")
            .put("width",width).put("height",height).put("nodes",nodes)
        val items=RewardShopLayout.drawNavigation(screen).filter {it.optString("source")=="ocr"}
            .sortedBy {it.getJSONArray("bounds").optInt(1)}
        if(items.size !in 4..5 || items.map(RewardShopLayout::label).distinct().size!=items.size ||
            items.zipWithNext().any {(a,b)->
                val x=a.getJSONArray("bounds"); val y=b.getJSONArray("bounds")
                y.optInt(1)-x.optInt(1) !in (height*.07).roundToInt()..(height*.13).roundToInt() ||
                    kotlin.math.abs(x.optInt(2)-y.optInt(2))>width*.014
            }) return
        fun sample(x:Int,y:Int):Triple<Int,Int,Int>? {
            var red=0; var green=0; var blue=0; var n=0
            for(dx in -3..3) for(dy in listOf(-25,-18,-12,12,18,25)){
                val a=x+(dx*width/2688.0).roundToInt()
                val b=y+(dy*height/1216.0).roundToInt()
                if(a !in 0 until width || b !in 0 until height) return null
                val px=pixels[b*width+a]
                red+=(px ushr 16) and 255
                green+=(px ushr 8) and 255
                blue+=px and 255
                n++
            }
            return Triple(red/n,green/n,blue/n)
        }
        val selected=items.singleOrNull {item->
            val b=item.getJSONArray("bounds"); val end=b.optInt(2); val y=(b.optInt(1)+b.optInt(3))/2
            val left=sample(end-(width*.010).roundToInt(),y)?:return@singleOrNull false
            val center=sample(end+(width*.012).roundToInt(),y)?:return@singleOrNull false
            val right=sample(end+(width*.0305).roundToInt(),y)?:return@singleOrNull false
            center.second>=102 && center.third>=145 && center.second-center.first>=30 &&
                center.third-center.second>=22 && center.second-maxOf(left.second,right.second)>=35
        }?:return
        selected.put("rewardDrawSelected",true)
    }
}
