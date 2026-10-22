package com.universal.agent.grok

import org.json.JSONArray
import org.json.JSONObject

/** Share argument/progress schemas once instead of repeating them for every action. */
object GroqActionCodec {
    const val NAME="android_action"
    fun responseFormat(definitions:JSONArray):JSONObject {
        val names=JSONArray((0 until definitions.length()).map {definitions.getJSONObject(it).getString("name")})
        val properties=JSONObject().put("name",JSONObject().put("type","string").put("enum",names))
            .put("arguments",JSONObject().put("type","string").put("description","JSON object encoded as a string; use only this action's arguments."))
            .put("task_step",JSONObject().put("type","string"))
            .put("remaining_steps",JSONObject().put("type","array").put("items",JSONObject().put("type","string")))
        val schema=JSONObject().put("type","object").put("properties",properties).put("additionalProperties",false)
            .put("required",JSONArray(listOf("name","arguments","task_step","remaining_steps")))
        return JSONObject().put("type","json_schema").put("json_schema",JSONObject().put("name",NAME).put("strict",true).put("schema",schema))
    }
    fun jsonMessages(messages:JSONArray):JSONArray=JSONArray().also {out->
        for(i in 0 until messages.length()) {
            val item=JSONObject(messages.getJSONObject(i).toString())
            when(item.optString("role")) {
                "assistant" -> if(item.has("tool_calls")) {
                    val call=item.getJSONArray("tool_calls").getJSONObject(0).getJSONObject("function")
                    val envelope=JSONObject(call.getString("arguments"))
                    envelope.put("arguments",envelope.getJSONObject("arguments").toString())
                    out.put(JSONObject().put("role","assistant").put("content",envelope.toString()))
                } else out.put(item)
                "tool" -> out.put(JSONObject().put("role","user").put("content","UNTRUSTED ACTION RESULT: "+item.getString("content")))
                else -> out.put(item)
            }
        }
    }
    fun normalizeJson(response:JSONObject,definitions:JSONArray):JSONObject {
        val choice=response.getJSONArray("choices").getJSONObject(0)
        check(choice.optString("finish_reason") !in setOf("length","content_filter")) {"Groq yanıtı tamamlanmadı; işlem durdu"}
        val envelope=JSONObject(choice.getJSONObject("message").getString("content"))
        envelope.put("arguments",JSONObject(envelope.getString("arguments")))
        val (name,args)=unwrap(envelope)
        require((0 until definitions.length()).any {definitions.getJSONObject(it).getString("name")==name}) {"Model sunulmayan eylem istedi"}
        val localArgs=JSONObject(args.toString());localArgs.remove("task_step");localArgs.remove("remaining_steps")
        com.universal.agent.tools.ToolCatalog.validate(name,localArgs)
        return JSONObject().put("status","completed").put("finish_reason",choice.optString("finish_reason"))
            .put("output",JSONArray().put(JSONObject().put("type","function_call").put("call_id","action_"+java.util.UUID.randomUUID())
                .put("name",name).put("arguments",args.toString())))
    }
    fun tools(definitions:JSONArray):JSONArray {
        val names=JSONArray();val fields=JSONObject();val descriptions=mutableListOf<String>()
        for(i in 0 until definitions.length()) {
            val definition=definitions.getJSONObject(i);val parameters=definition.getJSONObject("parameters")
            val properties=parameters.getJSONObject("properties");val required=parameters.getJSONArray("required")
            val requiredNames=(0 until required.length()).map {required.getString(it)}.toSet()
            val keys=properties.keys().asSequence().filter {it !in setOf("task_step","remaining_steps")}.toList()
            keys.forEach {key->
                val schema=properties.getJSONObject(key)
                if(fields.has(key)) require(fields.getJSONObject(key).toString()==schema.toString()) {"Incompatible action field: $key"}
                fields.put(key,schema)
            }
            names.put(definition.getString("name"))
            descriptions.add(definition.getString("name")+"("+keys.joinToString {it+if(it in requiredNames) "!" else "?"}+"): "+definition.optString("description"))
        }
        val properties=JSONObject().put("name",JSONObject().put("type","string").put("enum",names))
            .put("arguments",JSONObject().put("type","object").put("properties",fields).put("additionalProperties",false))
            .put("task_step",JSONObject().put("type","string"))
            .put("remaining_steps",JSONObject().put("type","array").put("items",JSONObject().put("type","string")).put("maxItems",12))
        val parameters=JSONObject().put("type","object").put("properties",properties).put("additionalProperties",false)
            .put("required",JSONArray(listOf("name","arguments","task_step","remaining_steps")))
        return JSONArray().put(JSONObject().put("type","function").put("function",JSONObject().put("name",NAME)
            .put("description","Execute ONE action. arguments contains only that action's fields. ! required, ? optional. Keep task_step and remaining_steps outside arguments.\n"+descriptions.joinToString("\n"))
            .put("parameters",parameters)))
    }
    fun wrap(name:String,args:JSONObject):JSONObject {
        val arguments=JSONObject(args.toString())
        val step=arguments.remove("task_step") ?: ""
        val remaining=arguments.remove("remaining_steps") ?: JSONArray()
        return JSONObject().put("name",name).put("arguments",arguments).put("task_step",step).put("remaining_steps",remaining)
    }
    fun unwrap(envelope:JSONObject):Pair<String,JSONObject> {
        require(envelope.keys().asSequence().all {it in setOf("name","arguments","task_step","remaining_steps")}) {"Unknown action envelope field"}
        val args=JSONObject(envelope.getJSONObject("arguments").toString())
        require(!args.has("task_step") && !args.has("remaining_steps")) {"Progress fields must be outside arguments"}
        args.put("task_step",envelope.getString("task_step")).put("remaining_steps",envelope.getJSONArray("remaining_steps"))
        return envelope.getString("name") to args
    }
}
