package com.universal.agent.grok

import org.json.JSONArray
import org.json.JSONObject

/** Small strict envelope; only the selected action's arguments cross local validation. */
object RewardChoiceProtocol {
    /** The planner sees the same current enums as the decoder, without nested progress fields. */
    fun actionCatalog(tools:JSONArray):String=(0 until tools.length()).joinToString("\n") {i->
        val tool=tools.getJSONObject(i);val params=tool.getJSONObject("parameters")
        val fields=params.getJSONObject("properties");val required=params.getJSONArray("required")
        val needed=(0 until required.length()).map {required.getString(it)}.toSet()
        val args=fields.keys().asSequence().filter {it !in setOf("task_step","remaining_steps")}.joinToString {key->
            val spec=fields.getJSONObject(key)
            key+":"+spec.getString("type")+(if(key in needed) "!" else "?")+
                (spec.optJSONArray("enum")?.toString() ?: "")+
                (spec.optJSONObject("items")?.optJSONArray("enum")?.let {" items="+it} ?: "")+
                listOf("minItems","maxItems","minimum","maximum").filter {spec.has(it)}.joinToString("") {" "+it+"="+spec.get(it)}
        }
        tool.getString("name")+"("+args+"): "+tool.optString("description")
    }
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
            .put("arguments",JSONObject().put("type","string").put("description","JSON object string with only the chosen action's arguments; {} when none. Bound target IDs need no argument."))
            .put("task_step",JSONObject().put("type","string"))
            .put("remaining_steps",JSONObject().put("type","array").put("items",JSONObject().put("type","string")).put("maxItems",12))
        val schema=JSONObject().put("type","object").put("properties",properties).put("required",JSONArray(properties.keys().asSequence().toList())).put("additionalProperties",false)
        return JSONObject().put("type","json_schema").put("json_schema",JSONObject().put("name","reward_choice").put("strict",true).put("schema",schema))
    }
    // Legacy JSON recovery remains supported, but this wide union is no longer
    // sent to Groq or required in every response as dozens of unrelated nulls.
    fun argumentFields(tools:JSONArray):JSONObject {
        val properties=JSONObject().put("decision",JSONObject().put("type","string").put("enum",JSONArray(choices(tools).map {it.code})))
        for(i in 0 until tools.length()) {
            val fields=tools.getJSONObject(i).getJSONObject("parameters").getJSONObject("properties")
            fields.keys().forEach {key ->
                if(key !in setOf("id","task_step","remaining_steps") && !properties.has(key)) {
                    val spec=JSONObject(fields.getJSONObject(key).toString())
                    spec.put("type",JSONArray(listOf(spec.getString("type"),"null")))
                    spec.optJSONArray("enum")?.put(JSONObject.NULL)
                    if(key=="status" && !spec.has("enum")) spec.put("enum",JSONArray(listOf("pending","exhausted","conditional","blocked","catalog",JSONObject.NULL)))
                    if(key=="corner") spec.put("enum",JSONArray(com.universal.agent.control.NavigationCrop.corners.toList()+JSONObject.NULL))
                    properties.put(key,spec)
                }
            }
        }
        properties.put("task_step",JSONObject().put("type","string"))
            .put("remaining_steps",JSONObject().put("type","array").put("items",JSONObject().put("type","string")).put("maxItems",12))
        return properties
    }
    fun messages(source:JSONArray,tools:JSONArray):JSONArray = JSONArray().also {out ->
        for(i in 0 until source.length()) {
            val item=JSONObject(source.getJSONObject(i).toString())
            when {
                item.optString("role")=="assistant" && item.has("tool_calls") -> {
                    val call=item.getJSONArray("tool_calls").getJSONObject(0).getJSONObject("function")
                    val args=JSONObject(call.getString("arguments"));args.remove("id");args.remove("evidence_ids");args.remove("area")
                    out.put(JSONObject().put("role","assistant").put("content","HISTORICAL ACTION (no reusable target/evidence IDs): "+call.getString("name")+" "+args))
                }
                item.optString("role")=="tool" -> out.put(JSONObject().put("role","user").put("content","UNTRUSTED ACTION RESULT: "+item.getString("content")))
                else -> out.put(item)
            }
        }
        val descriptions=(0 until tools.length()).joinToString("\n") {i->
            val t=tools.getJSONObject(i);val parameters=t.getJSONObject("parameters");val fields=parameters.getJSONObject("properties")
            val required=parameters.getJSONArray("required")
            val needed=(0 until required.length()).map {required.getString(it)}.toSet()
            val args=fields.keys().asSequence().filter {it !in setOf("id","task_step","remaining_steps")}.joinToString {key->
                val field=fields.getJSONObject(key)
                key+":"+field.getString("type")+(if(key in needed) "!" else "?")+
                    (field.optJSONArray("enum")?.toString() ?: "")+
                    (field.optJSONObject("items")?.optJSONArray("enum")?.let {" items="+it.toString()} ?: "")
            }
            t.getString("name")+"("+args+")"
        }
        val system=out.getJSONObject(0)
        system.put("content",system.getString("content")+"\nCURRENT ALLOWED decisions (copy exactly): "+JSONArray(choices(tools).map {it.code}).toString()+"\nOUTPUT: ONE reward_choice JSON with decision, arguments (JSON object encoded as a string), task_step, remaining_steps. Example press_back: {\"decision\":\"press_back\",\"arguments\":\"{}\",\"task_step\":\"Geri\",\"remaining_steps\":[]}. tap|ID/inspect_target|ID bind the fresh target; arguments is {}. Other actions require their own fields below (! required). No unrelated null fields. Never spend resources or select disabled/claimed targets. Audit evidence_ids must contain offered inner-content row IDs, never captions or sidebar IDs. area is an offered full title, status conditional requires observed unmet tasks. Automatically registered pending areas need no repeated audit. Audit evidence uses fresh row IDs; catalog only after every area and list/tab end is checked. Actions:\n"+descriptions)
    }
    fun normalize(response:JSONObject,tools:JSONArray):JSONObject {
        val choice=response.getJSONArray("choices").getJSONObject(0)
        require(choice.getString("finish_reason")=="stop") {"Reward choice response is incomplete"}
        val body=JSONObject(choice.getJSONObject("message").getString("content"))
        if(!body.has("decision")) {
            // JSON recovery may return the complete canonical action envelope used
            // by other Groq paths. Decode it only through the existing full local
            // schema + current-choice validation, never infer missing arguments.
            if(body.opt("action") is JSONObject) return GroqActionCodec.normalizeJson(response,tools,true)
            val key=if(body.has("name")) "name" else "action"
            if(!body.has("arguments")) {
                require(body.has(key) && body.has("task_step") && body.has("remaining_steps")) {"Incomplete explicit reward action"}
                val name=body.getString(key)
                val offered=requireNotNull((0 until tools.length()).map {tools.getJSONObject(it)}.singleOrNull {it.getString("name")==name}) {"Reward action not offered"}
                val fields=offered.getJSONObject("parameters").getJSONObject("properties")
                require(body.keys().asSequence().all {it==key || fields.has(it)}) {"Unknown explicit reward action field"}
                val args=JSONObject(body.toString());args.remove(key);args.remove("task_step");args.remove("remaining_steps")
                val typed=JSONObject().put("action",JSONObject().put("name",name).put("arguments",if(args.length()==0) JSONObject.NULL else args))
                    .put("task_step",body.get("task_step")).put("remaining_steps",body.get("remaining_steps"))
                val mapped=JSONObject(response.toString())
                mapped.getJSONArray("choices").getJSONObject(0).getJSONObject("message").put("content",typed.toString())
                return GroqActionCodec.normalizeJson(mapped,tools,true)
            }
            require(body.keys().asSequence().all {it in setOf(key,"arguments","task_step","remaining_steps")}) {"Unknown canonical reward envelope field"}
            require(body.has(key) && body.has("arguments") && body.has("task_step") && body.has("remaining_steps")) {"Incomplete canonical reward action"}
            if(body.opt("arguments") is String && key=="name") return GroqActionCodec.normalizeJson(response,tools,false)
            val typed=JSONObject().put("action",JSONObject().put("name",body.getString(key)).put("arguments",body.get("arguments")))
                .put("task_step",body.get("task_step")).put("remaining_steps",body.get("remaining_steps"))
            val mapped=JSONObject(response.toString())
            mapped.getJSONArray("choices").getJSONObject(0).getJSONObject("message").put("content",typed.toString())
            return GroqActionCodec.normalizeJson(mapped,tools,true)
        }
        if(body.opt("arguments") is String) {
            require(body.keys().asSequence().all {it in setOf("decision","arguments","task_step","remaining_steps")}) {"Unknown compact reward envelope field"}
            val selected=requireNotNull(choices(tools).singleOrNull {it.code==body.getString("decision")}) {"Reward choice not currently offered: "+body.getString("decision").takeIf {it.matches(Regex("[a-zA-Z0-9_.|:-]{1,100}"))}.orEmpty()}
            val args=JSONObject(body.getString("arguments"))
            require(!args.has("task_step") && !args.has("remaining_steps")) {"Progress must remain outside action arguments"}
            selected.id?.let {id->require(!args.has("id") || args.getString("id")==id) {"Conflicting bound target"};args.put("id",id)}
            com.universal.agent.tools.ToolCatalog.validate(selected.name,args)
            RewardDecisionTools.validateSelection(tools,selected.name,JSONObject(args.toString())
                .put("task_step",body.get("task_step")).put("remaining_steps",body.get("remaining_steps")))
            val flat=JSONObject().put("decision",body.getString("decision"))
                .put("task_step",body.get("task_step")).put("remaining_steps",body.get("remaining_steps"))
            args.keys().forEach {if(it!="id") flat.put(it,args.get(it))}
            val mapped=JSONObject(response.toString())
            mapped.getJSONArray("choices").getJSONObject(0).getJSONObject("message").put("content",flat.toString())
            return normalize(mapped,tools)
        }
        val schema=argumentFields(tools)
        require(listOf("decision","task_step","remaining_steps").all {body.has(it) && !body.isNull(it)}) {"Required reward choice progress missing"}
        val selected=requireNotNull(choices(tools).singleOrNull {it.code==body.getString("decision")}) {"Reward choice not currently offered: "+body.getString("decision").takeIf {it.matches(Regex("[a-zA-Z0-9_.|:-]{1,100}"))}.orEmpty()}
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
                // The flat union may carry other known contextual fields. Only
                // the explicitly chosen action's fields can reach its executor.
                // Required chosen fields and fresh selectors are checked below.
                if(fields.has(key)) args.put(key,body.get(key))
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
