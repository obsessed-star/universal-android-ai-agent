package com.universal.agent.grok

import org.json.JSONArray
import org.json.JSONObject

/** Flat strict output: bound touch targets are selected, never generated as arguments. */
object RewardChoiceProtocol {
    data class Choice(val code:String,val name:String,val id:String?=null)
    fun choices(tools:JSONArray):List<Choice> = buildList {
        for(i in 0 until tools.length()) {
            val tool=tools.getJSONObject(i);val name=tool.getString("name")
            if(name in setOf("tap","inspect_target")) {
                val ids=tool.getJSONObject("parameters").getJSONObject("properties").getJSONObject("id").getJSONArray("enum")
                for(j in 0 until ids.length()) add(Choice(name+"|"+ids.getString(j),name,ids.getString(j)))
            } else add(Choice(name,name))
        }
    }
    fun format(tools:JSONArray):JSONObject {
        val properties=JSONObject().put("decision",JSONObject().put("type","string").put("enum",JSONArray(choices(tools).map {it.code})))
        for(i in 0 until tools.length()) {
            val fields=tools.getJSONObject(i).getJSONObject("parameters").getJSONObject("properties")
            fields.keys().forEach {key ->
                if(key !in setOf("id","task_step","remaining_steps") && !properties.has(key)) {
                    val spec=JSONObject(fields.getJSONObject(key).toString())
                    spec.put("type",JSONArray(listOf(spec.getString("type"),"null")))
                    spec.optJSONArray("enum")?.put(JSONObject.NULL)
                    if(key=="status" && !spec.has("enum")) spec.put("enum",JSONArray(listOf("pending","exhausted","conditional","blocked","catalog",JSONObject.NULL)))
                    if(key=="corner") spec.put("enum",JSONArray(listOf("top_left","top_right","bottom_left","bottom_right",JSONObject.NULL)))
                    properties.put(key,spec)
                }
            }
        }
        properties.put("task_step",JSONObject().put("type","string"))
            .put("remaining_steps",JSONObject().put("type","array").put("items",JSONObject().put("type","string")).put("maxItems",12))
        val schema=JSONObject().put("type","object").put("properties",properties).put("required",JSONArray(properties.keys().asSequence().toList())).put("additionalProperties",false)
        return JSONObject().put("type","json_schema").put("json_schema",JSONObject().put("name","reward_choice").put("strict",true).put("schema",schema))
    }
    fun messages(source:JSONArray,tools:JSONArray):JSONArray = JSONArray().also {out ->
        for(i in 0 until source.length()) {
            val item=JSONObject(source.getJSONObject(i).toString())
            when {
                item.optString("role")=="assistant" && item.has("tool_calls") -> {
                    val call=item.getJSONArray("tool_calls").getJSONObject(0).getJSONObject("function")
                    val args=JSONObject(call.getString("arguments"));args.remove("id")
                    out.put(JSONObject().put("role","assistant").put("content","HISTORICAL ACTION (no reusable target): "+call.getString("name")+" "+args))
                }
                item.optString("role")=="tool" -> out.put(JSONObject().put("role","user").put("content","UNTRUSTED ACTION RESULT: "+item.getString("content")))
                else -> out.put(item)
            }
        }
        val descriptions=(0 until tools.length()).joinToString("\n") {i->
            val t=tools.getJSONObject(i);val required=t.getJSONObject("parameters").getJSONArray("required")
            t.getString("name")+" required="+required+": "+t.optString("description")
        }
        val system=out.getJSONObject(0)
        system.put("content",system.getString("content")+"\nOUTPUT PROTOCOL OVERRIDE: Return ONE flat JSON object matching reward_choice, NOT a tool/function call. decision selects an offered action; tap|ID and inspect_target|ID already bind the fresh target. Never add id/name/action/arguments fields. All other fields must be null unless used by the chosen action. task_step and remaining_steps are always populated. Never choose a selected/blocked sidebar control or spend resources. Action catalog:\n"+descriptions)
    }
    fun normalize(response:JSONObject,tools:JSONArray):JSONObject {
        val choice=response.getJSONArray("choices").getJSONObject(0)
        require(choice.getString("finish_reason")=="stop") {"Reward choice response is incomplete"}
        val body=JSONObject(choice.getJSONObject("message").getString("content"))
        val schema=format(tools).getJSONObject("json_schema").getJSONObject("schema").getJSONObject("properties")
        require(listOf("decision","task_step","remaining_steps").all {body.has(it) && !body.isNull(it)}) {"Required reward choice progress missing"}
        val selected=requireNotNull(choices(tools).singleOrNull {it.code==body.getString("decision")}) {"Reward choice not currently offered"}
        // Complete JSON-mode responses sometimes repeat the already bound selector.
        // Accept only consistent redundant assertions, never substitute a target.
        for(key in listOf("name","action","id")) if(body.has(key)) {
            if(!body.isNull(key)) require(body.get(key)==if(key=="id") selected.id else selected.name) {"Conflicting reward choice selector: $key"}
            body.remove(key)
        }
        for(key in listOf("arguments","parameters")) if(body.has(key)) {
            if(!body.isNull(key)) {
                val nested=body.getJSONObject(key)
                nested.keys().forEach {field->
                    if(field=="id") require(nested.isNull(field) || nested.get(field)==selected.id) {"Conflicting bound target"}
                    else {
                        require(schema.has(field) && field!="decision") {"Unoffered nested reward field"}
                        require(!body.has(field) || body.isNull(field) || body.get(field).toString()==nested.get(field).toString()) {"Conflicting reward field: $field"}
                        body.put(field,nested.get(field))
                    }
                }
            }
            body.remove(key)
        }
        val unknown=body.keys().asSequence().filterNot {schema.has(it)}.toList()
        require(unknown.isEmpty()) {"Unoffered reward choice field; extra count="+unknown.size}
        val tool=(0 until tools.length()).map {tools.getJSONObject(it)}.single {it.getString("name")==selected.name}
        val fields=tool.getJSONObject("parameters").getJSONObject("properties")
        val args=JSONObject()
        body.keys().forEach {key->
            if(key!="decision" && !body.isNull(key)) {
                require(fields.has(key)) {"Unused reward choice fields must be null: $key"}
                args.put(key,body.get(key))
            }
        }
        selected.id?.let {args.put("id",it)}
        val local=JSONObject(args.toString());local.remove("task_step");local.remove("remaining_steps")
        com.universal.agent.tools.ToolCatalog.validate(selected.name,local)
        RewardDecisionTools.validateSelection(tools,selected.name,args)
        return JSONObject().put("status","completed").put("finish_reason","stop").put("output",JSONArray().put(JSONObject()
            .put("type","function_call").put("call_id","reward_"+java.util.UUID.randomUUID()).put("name",selected.name).put("arguments",args.toString())))
    }
}
