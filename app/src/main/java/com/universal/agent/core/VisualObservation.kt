package com.universal.agent.core

import com.universal.agent.control.UiElements
import org.json.JSONArray
import org.json.JSONObject

/** Model-inferred geometry can restrict actions, never authorize or prove an outcome. */
object VisualObservation {
    fun format():JSONObject {
        fun obj(fields:JSONObject)=JSONObject().put("type","object").put("properties",fields)
            .put("required",JSONArray(fields.keys().asSequence().toList())).put("additionalProperties",false)
        val bounds=obj(JSONObject().also { fields->listOf("left","top","right","bottom").forEach {
            fields.put(it,JSONObject().put("type","integer"))
        } })
        val schema=obj(JSONObject().put("description",JSONObject().put("type","string"))
            .put("blockingOverlay",JSONObject().put("type","boolean")).put("foregroundBounds",bounds))
        return JSONObject().put("type","json_schema").put("json_schema",JSONObject().put("name","screen_observation").put("strict",true).put("schema",schema))
    }

    fun parse(text:String,geometry:JSONObject?):Pair<String,JSONObject?> {
        val data=JSONObject(text)
        require(data.get("blockingOverlay") is Boolean)
        val description=data.getString("description").trim()
        require(description.isNotBlank() && description.length<=10000) {"Görsel açıklama geçersiz"}
        val b=data.getJSONObject("foregroundBounds")
        val coords=listOf("left","top","right","bottom").map {key->
            val value=b.get(key);require(value is Number && value.toDouble()==value.toInt().toDouble()) {"Görsel sınır tam sayı olmalı"}
            value.toInt().also {require(it in 0..1000) {"Görsel sınır ekran dışında"}}
        }
        require(coords[0]<coords[2] && coords[1]<coords[3]) {"Görsel pencere sınırları geçersiz"}
        val blocking=data.getBoolean("blockingOverlay")
        val width=geometry?.optInt("width") ?: 0;val height=geometry?.optInt("height") ?: 0
        val constraint=if(blocking && width in 1..20000 && height in 1..20000) JSONObject()
            .put("width",width).put("height",height).put("bounds",JSONArray(coords.mapIndexed {i,v->v*(if(i%2==0) width else height)/1000})) else null
        return ("Blocking foreground overlay: $blocking. Bounds normalized 0..1000: $coords. If blocking, background controls are unavailable; close the foreground overlay first.\n"+description) to constraint
    }

    fun allows(constraint:JSONObject?,name:String,args:JSONObject,screen:JSONObject):Boolean {
        if(constraint==null || name !in setOf("tap","long_press","swipe","tap_sequence","type_text")) return true
        if(constraint.optInt("width")!=screen.optInt("width") || constraint.optInt("height")!=screen.optInt("height")) return false
        val bounds=constraint.getJSONArray("bounds")
        fun inside(x:Int,y:Int)=x>=bounds.getInt(0) && y>=bounds.getInt(1) && x<=bounds.getInt(2) && y<=bounds.getInt(3)
        if(name=="swipe") return inside(args.optInt("x",-1),args.optInt("y",-1)) && inside(args.optInt("endX",-1),args.optInt("endY",-1))
        if(name=="tap_sequence") return false // Game navigation must remain one fresh action at a time.
        if(args.optString("id").isNotBlank()) {
            val node=UiElements.find(screen.getJSONArray("nodes"),args.getString("id")) ?: return false
            val b=node.optJSONArray("bounds") ?: return false
            return inside((b.getInt(0)+b.getInt(2))/2,(b.getInt(1)+b.getInt(3))/2)
        }
        return inside(args.optInt("x",-1),args.optInt("y",-1))
    }
}
