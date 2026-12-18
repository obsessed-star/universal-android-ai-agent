package com.universal.agent.control

import com.universal.agent.core.PromotionDismissal
import org.json.JSONArray
import org.json.JSONObject

object PromotionClosePixels {
    fun annotate(width:Int,height:Int,pixels:IntArray,nodes:JSONArray) {
        if(!PromotionDismissal.announcement(nodes,width,height)) return
        val lucky=PromotionDismissal.luckyStarOffer(nodes,width,height)
        // Only this identified overlay uses a gold upper-right X. Never select a discount card.
        val b=if(lucky) listOf((width*.829).toInt(),(height*.055).toInt(),
            (width*.889).toInt(),(height*.159).toInt()) else NavigationCrop.bounds("top_right",width,height)
        val w=b[2]-b[0];val h=b[3]-b[1]
        if(w<2 || h<2) return
        val crop=IntArray(w*h) {i->pixels[(b[1]+i/w)*width+b[0]+i%w]}
        val icons=CloseIconDetector.find(w,h,crop,allowWarm=lucky)
        if(icons.size!=1) return
        val icon=icons.single();val x=b[0]+icon.x;val y=b[1]+icon.y
        nodes.put(JSONObject().put("id","shape.promotion-close").put("text","X").put("source","local-shape")
            .put("description","Observed diagonal X on the announcement").put("shapeScore",icon.score)
            .put("bounds",JSONArray(listOf(x-icon.width/2,y-icon.height/2,x+(icon.width+1)/2,y+(icon.height+1)/2))))
    }
}
