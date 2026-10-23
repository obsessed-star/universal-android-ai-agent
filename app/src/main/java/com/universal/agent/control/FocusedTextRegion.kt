package com.universal.agent.control

import org.json.JSONArray
import org.json.JSONObject

/** A short-lived OCR region, tied to the screen that issued it. No inferred button coordinates. */
class FocusedTextRegion(val left:Int,val top:Int,val width:Int,val height:Int,
    private val screen:JSONObject,private val createdAt:Long) {
    fun sameWindow(current:JSONObject,now:Long):Boolean = now-createdAt in 0..60000 &&
        current.optString("package")==screen.optString("package") && current.optInt("windowId")==screen.optInt("windowId") &&
        current.optInt("width")==screen.optInt("width") && current.optInt("height")==screen.optInt("height") &&
        left>=0 && top>=0 && left+width<=current.optInt("width") && top+height<=current.optInt("height")
    fun valid(current:JSONObject,now:Long):Boolean {
        if(!sameWindow(current,now)) return false
        fun anchors(value:JSONObject):List<JSONObject> {
            val nodes=value.getJSONArray("nodes")
            return (0 until nodes.length()).map {nodes.getJSONObject(it)}
                .filterNot {it.optBoolean("focusedLocalText")}
                .filter {node->
                    val b=node.optJSONArray("bounds") ?: return@filter false
                    val x=(b.getInt(0)+b.getInt(2))/2;val y=(b.getInt(1)+b.getInt(3))/2
                    node.optString("text").isNotBlank() && x in left until left+width && y in top until top+height
                }
        }
        val old=anchors(screen);val fresh=anchors(current)
        val common=old.count {node->
            fresh.count { candidate->
                candidate.optString("text")==node.optString("text") && (0..3).all {
                    kotlin.math.abs(candidate.getJSONArray("bounds").getInt(it)-node.getJSONArray("bounds").getInt(it))<=12
                }
            }==1
        }
        return old.size>=2 && common>=2 && common.toDouble()/old.size>=0.75
    }

    fun merge(base:JSONArray,local:JSONArray):JSONArray {
        val output=JSONArray(base.toString())
        for(i in 0 until local.length()) {
            val node=JSONObject(local.getJSONObject(i).toString())
            val b=node.getJSONArray("bounds")
            if(b.getInt(0)<0 || b.getInt(1)<0 || b.getInt(2)>width || b.getInt(3)>height) continue
            val mapped=JSONArray(listOf(b.getInt(0)+left,b.getInt(1)+top,b.getInt(2)+left,b.getInt(3)+top))
            val exists=(0 until base.length()).any {index->
                val old=base.getJSONObject(index);val bounds=old.optJSONArray("bounds")
                old.optString("text")==node.optString("text") && bounds!=null &&
                    (0..3).all {kotlin.math.abs(bounds.getInt(it)-mapped.getInt(it))<=12}
            }
            if(exists) continue
            val id="focus.$left.$top."+node.getString("id")
            node.put("id",id).put("actionId",id).put("bounds",mapped).put("focusedLocalText",true)
            output.put(node)
        }
        return output
    }
}
