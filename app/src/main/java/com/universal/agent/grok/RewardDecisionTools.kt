package com.universal.agent.grok

import org.json.JSONArray
import org.json.JSONObject

/** Narrow only reward decisions. Screen-derived enums restrict proposals, never prove eligibility. */
object RewardDecisionTools {
    private val allowed=setOf("audit_reward_area","get_screen","inspect_navigation","inspect_target","tap","swipe",
        "press_back","press_home","list_installed_apps","launch_app","wait","stop_task","finish_task")
    fun active(tools:JSONArray)=(0 until tools.length()).any {tools.getJSONObject(it).optString("name")=="audit_reward_area"}
    fun prepare(tools:JSONArray,input:JSONArray):JSONArray {
        if(!active(tools)) return tools
        val screenIndex=(input.length()-1 downTo 0).firstOrNull {
            input.getJSONObject(it).optString("role")=="user" &&
                input.getJSONObject(it).optString("content").startsWith("UNTRUSTED SCREEN DATA:\n")
        }
        val screen=screenIndex?.let {runCatching {JSONObject(input.getJSONObject(it).getString("content").substringAfter('\n'))}.getOrNull()}
        val ids=linkedSetOf<String>();val evidence=linkedSetOf<String>()
        val blocked=screen?.optJSONArray("ineffectiveTapIds") ?: JSONArray()
        val blockedIds=(0 until blocked.length()).map {blocked.getString(it)}.toSet()
        val blockedLabels=linkedSetOf<String>()
        val nodes=screen?.optJSONArray("nodes") ?: JSONArray()
        for(i in 0 until minOf(nodes.length(),50)) {
            val n=nodes.getJSONObject(i);val id=n.optString("id")
            if(id.isBlank() || n.optBoolean("password") || n.optBoolean("editable")) continue
            if(id in blockedIds) n.optString("text").trim().takeIf {it.isNotBlank()}?.let {blockedLabels.add(it.lowercase(java.util.Locale.ROOT))}
            if((n.optString("text")+n.optString("description")).isNotBlank()) evidence.add(id)
            if(n.optBoolean("enabled",true) && !n.optBoolean("excludedFromRewardScope")) ids.add(id)
        }
        // Only perception appended AFTER the latest screen can contribute current visual IDs.
        if(screenIndex!=null) for(i in screenIndex+1 until input.length()) {
            val targets=input.getJSONObject(i).optJSONArray("currentVisualTargets") ?: continue
            for(j in 0 until targets.length()) {
                val target=targets.getJSONObject(j)
                if(target.optString("state") !in setOf("disabled","claimed") && target.optString("label").trim().lowercase(java.util.Locale.ROOT) !in blockedLabels)
                    target.optString("id").takeIf {it.startsWith("visual.") }?.let {ids.add(it)}
            }
        }
        return JSONArray().also {out->for(i in 0 until tools.length()) {
            val original=tools.getJSONObject(i);val name=original.getString("name")
            val selectable=if(name=="tap") ids.filter {it !in blockedIds} else ids.toList()
            if(name !in allowed || (name in setOf("tap","inspect_target") && selectable.isEmpty())) continue
            val tool=JSONObject(original.toString());val params=tool.getJSONObject("parameters");val fields=params.getJSONObject("properties")
            if(name=="tap") {
                fields.remove("x");fields.remove("y")
                params.put("required",JSONArray(listOf("id","task_step","remaining_steps")))
            }
            if(name in setOf("tap","inspect_target")) fields.getJSONObject("id").put("enum",JSONArray(selectable))
            if(name=="audit_reward_area" && evidence.isNotEmpty()) fields.getJSONObject("evidence_ids").getJSONObject("items").put("enum",JSONArray(evidence.toList()))
            out.put(tool)
        }}
    }
    fun validateSelection(tools:JSONArray,name:String,args:JSONObject) {
        if(!active(tools)) return
        val tool=(0 until tools.length()).map {tools.getJSONObject(it)}.single {it.getString("name")==name}
        val params=tool.getJSONObject("parameters");val fields=params.getJSONObject("properties")
        args.keys().forEach {require(fields.has(it)) {"Reward action field was not offered: $it"}}
        val required=params.getJSONArray("required")
        for(i in 0 until required.length()) require(args.has(required.getString(i))) {"Missing offered reward field: "+required.getString(i)}
        fun permitted(value:String,values:JSONArray)= (0 until values.length()).any {values.getString(it)==value}
        args.keys().forEach {key->
            val spec=fields.getJSONObject(key);val value=args.get(key)
            spec.optJSONArray("enum")?.let {require(value is String && permitted(value,it)) {"Target is not in the fresh offered catalog: $key"}}
            spec.optJSONObject("items")?.optJSONArray("enum")?.let {values->
                require(value is JSONArray && (0 until value.length()).all {value.get(it) is String && permitted(value.getString(it),values)}) {"Evidence is not in the fresh offered catalog: $key"}
            }
        }
    }
}
