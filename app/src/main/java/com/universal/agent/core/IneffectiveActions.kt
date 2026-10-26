package com.universal.agent.core

import com.universal.agent.control.UiElements
import org.json.JSONObject
import org.json.JSONArray
import kotlin.math.abs

/** Bounded task-local failures. OCR row hashes and intervening reads are not progress. */
class IneffectiveActions {
    private data class Attempt(val name:String,val point:List<Int>,val screen:JSONObject,val state:String)
    private val attempts=ArrayDeque<Attempt>()

    fun blockedTapIds(screen:JSONObject,state:JSONObject):JSONArray = JSONArray().also { ids ->
        val nodes=screen.getJSONArray("nodes")
        for(i in 0 until nodes.length()) {
            val id=nodes.getJSONObject(i).optString("id")
            if(id.isNotBlank() && repeated("tap",JSONObject().put("id",id),screen,state)) ids.put(id)
        }
    }

    fun repeated(name:String,args:JSONObject,screen:JSONObject,state:JSONObject):Boolean {
        val point=point(name,args,screen) ?: return false
        return attempts.any { old -> old.name==name && old.state==state.toString() &&
            old.point.size==point.size && point.indices.all {abs(point[it]-old.point[it])<=12} &&
            ScreenConsistency.sameProgressContext(name,coordinateArgs(name,old.point),old.screen,screen)
        }
    }

    fun record(name:String,args:JSONObject,before:JSONObject,after:JSONObject,stateBefore:JSONObject,stateAfter:JSONObject) {
        val point=point(name,args,before) ?: return
        if(DeviceObservation.changes(stateBefore,stateAfter).length()!=0 ||
            !ScreenConsistency.sameProgressContext(name,coordinateArgs(name,point),before,after)) return
        attempts.addLast(Attempt(name,point,JSONObject(after.toString()),stateAfter.toString()))
        while(attempts.size>8) attempts.removeFirst()
    }

    private fun point(name:String,args:JSONObject,screen:JSONObject):List<Int>? {
        if(name=="press_back") return listOf(-1,-1)
        if(name=="swipe") return listOf("x","y","endX","endY").map {if(args.has(it)) args.getInt(it) else return null}
        if(name!="tap") return null
        if(args.optString("id").isNotBlank()) {
            val bounds=UiElements.find(screen.getJSONArray("nodes"),args.getString("id"))?.optJSONArray("bounds") ?: return null
            return listOf((bounds.getInt(0)+bounds.getInt(2))/2,(bounds.getInt(1)+bounds.getInt(3))/2)
        }
        return if(args.has("x") && args.has("y")) listOf(args.getInt("x"),args.getInt("y")) else null
    }

    private fun coordinateArgs(name:String,point:List<Int>)=JSONObject().also {
        if(name!="press_back") it.put("x",point[0]).put("y",point[1])
        if(name=="swipe") it.put("endX",point[2]).put("endY",point[3])
    }
}
