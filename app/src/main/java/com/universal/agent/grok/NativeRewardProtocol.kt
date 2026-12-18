package com.universal.agent.grok

import org.json.JSONArray
import org.json.JSONObject

/** Native function transport; the same fresh schemas and wire-ID decoder still validate every action. */
object NativeRewardProtocol {
    fun normalize(response:JSONObject,definitions:JSONArray,boundAuditArea:String?=null):JSONObject {
        val choice=response.getJSONArray("choices").getJSONObject(0)
        require(choice.optString("finish_reason") in setOf("tool_calls","stop")) {"Native reward response is incomplete"}
        val calls=choice.getJSONObject("message").optJSONArray("tool_calls") ?: JSONArray()
        require(calls.length()==1) {"Exactly one offered reward function is required"}
        val function=calls.getJSONObject(0).getJSONObject("function")
        val name=function.getString("name")
        require((0 until definitions.length()).any {definitions.getJSONObject(it).getString("name")==name}) {"Native reward function was not offered"}
        val args=JSONObject(function.getString("arguments"))
        val step=args.getString("task_step");val remaining=args.getJSONArray("remaining_steps")
        require(step.length<=500 && remaining.length()<=12 && (0 until remaining.length()).all {
            remaining.get(it) is String && remaining.getString(it).length<=500
        }) {"Invalid native progress fields"}
        args.remove("task_step");args.remove("remaining_steps")
        val envelope=JSONObject().put("action",JSONObject().put("name",name).put("arguments",if(args.length()==0) JSONObject.NULL else args))
            .put("task_step",step).put("remaining_steps",remaining)
        val mapped=JSONObject(response.toString())
        mapped.getJSONArray("choices").getJSONObject(0).getJSONObject("message").put("content",envelope.toString())
        return GroqActionCodec.normalizeJson(mapped,definitions,true,boundAuditArea)
    }
}
