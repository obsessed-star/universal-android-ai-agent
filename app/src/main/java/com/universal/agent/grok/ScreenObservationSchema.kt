package com.universal.agent.grok

import org.json.JSONArray
import org.json.JSONObject

/** Perception output is data, never a tool action or a completion declaration. */
object ScreenObservationSchema {
    private fun obj(fields:JSONObject)=JSONObject().put("type","object").put("properties",fields)
        .put("required",JSONArray(fields.keys().asSequence().toList())).put("additionalProperties",false)
    fun format(focused:Boolean,guided:Boolean,recovering:Boolean=false,categories:Boolean=false):JSONObject {
        val control=JSONObject().put("label",JSONObject().put("type","string").put("maxLength",80))
            .put("role",JSONObject().put("type","string").put("enum",JSONArray(listOf("claim","preview","navigate","close","purchase","unknown"))))
            .put("state",JSONObject().put("type","string").put("enum",JSONArray(listOf("available","claimed","disabled","unknown"))))
        if(guided) control.put("cell",JSONObject().put("type","string"))
        else {control.put("x",JSONObject().put("type","integer"));control.put("y",JSONObject().put("type","integer"))}
        val fields=JSONObject().put("controls",JSONObject().put("type","array").put("maxItems",if(recovering) 1 else if(categories) 6 else if(focused) 3 else 6).put("items",obj(control)))
        if(!focused) {
            fields.put("description",JSONObject().put("type","string").put("maxLength",100))
                .put("blockingOverlay",JSONObject().put("type","boolean"))
            val bounds=JSONObject()
            for(key in listOf("left","top","right","bottom")) bounds.put(key,JSONObject().put("type","integer"))
            fields.put("foregroundBounds",obj(bounds))
        }
        return JSONObject().put("type","json_schema").put("json_schema",JSONObject().put("name","screen_observation")
            .put("strict",true).put("schema",obj(fields)))
    }
}
