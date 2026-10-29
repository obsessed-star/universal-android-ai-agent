package com.universal.agent.grok

import org.json.JSONArray
import org.json.JSONObject

/** Request-local short labels. Executors only receive original, freshly validated IDs. */
class RewardWireIds(private val original:JSONArray,private val bindSingleArea:Boolean=false) {
    val boundAuditArea:String? get() {
        if(!bindSingleArea) return null
        val audit=(0 until original.length()).map {original.getJSONObject(it)}.singleOrNull {it.getString("name")=="audit_reward_area"} ?: return null
        val values=audit.getJSONObject("parameters").getJSONObject("properties").optJSONObject("area")?.optJSONArray("enum") ?: return null
        return if(values.length()==1) values.getString(0) else null
    }
    private val forward=linkedMapOf<String,String>()
    private val areas=linkedMapOf<String,String>()
    private val bodyEvidence=linkedSetOf<String>()
    init {
        for(i in 0 until original.length()) {
            val fields=original.getJSONObject(i).getJSONObject("parameters").getJSONObject("properties")
            fields.optJSONObject("area")?.optJSONArray("enum")?.let {values->
                for(j in 0 until values.length()) areas.getOrPut(values.getString(j)) {"a"+areas.size}
            }
            fields.optJSONObject("evidence_ids")?.optJSONObject("items")?.optJSONArray("enum")?.let {values->
                for(j in 0 until minOf(values.length(),8)) bodyEvidence.add(values.getString(j))
            }
            for(key in listOf("id")) {
                val spec=fields.optJSONObject(key) ?: continue
                val values=spec.optJSONArray("enum")
                if(values!=null) for(j in 0 until values.length()) forward.getOrPut(values.getString(j)) {"r"+forward.size}
            }
        }
    }
    private val reverse get()=forward.entries.associate {it.value to it.key}
    val areaCatalog:String get()=JSONObject(areas.entries.associate {it.value to it.key}).toString()
    val tools:JSONArray get() {
        val copy=JSONArray(original.toString())
        for(i in 0 until copy.length()) {
            val tool=copy.getJSONObject(i);val params=tool.getJSONObject("parameters");val fields=params.getJSONObject("properties")
            if(tool.getString("name")=="audit_reward_area" && boundAuditArea!=null) {
                fields.remove("area")
                val required=params.getJSONArray("required")
                params.put("required",JSONArray((0 until required.length()).map {required.getString(it)}.filter {it!="area"}))
            }
            fields.optJSONObject("area")?.optJSONArray("enum")?.let {values->
                for(j in 0 until values.length()) values.put(j,areas.getValue(values.getString(j)))
            }
            for(key in listOf("id","evidence_ids")) {
                val spec=fields.optJSONObject(key) ?: continue
                val values=if(key=="id") spec.optJSONArray("enum") else spec.optJSONObject("items")?.optJSONArray("enum")
                if(key=="evidence_ids" && bodyEvidence.isNotEmpty()) {
                    spec.getJSONObject("items").put("enum",JSONArray().put("current_content"))
                    spec.put("minItems",1).put("maxItems",1)
                    continue
                }
                if(values!=null) for(j in 0 until values.length()) values.put(j,forward.getValue(values.getString(j)))
            }
        }
        return copy
    }
    fun messages(source:JSONArray):JSONArray {
        val copy=JSONArray(source.toString())
        for(i in 0 until copy.length()) {
            val item=copy.getJSONObject(i)
            val text=item.opt("content") as? String ?: continue
            // Row IDs are JSON strings inside compact screen text. Replace exact
            // quoted tokens only, not captions, bounds or arbitrary substrings.
            var mapped=text
            if(text.startsWith("UNTRUSTED SCREEN DATA:\n")) {
                val screen=runCatching {JSONObject(text.substringAfter('\n'))}.getOrNull()
                if(screen!=null) {
                    for(key in listOf("rows","rewardMenuEntries")) screen.optJSONArray(key)?.let {rows->
                        for(j in 0 until rows.length()) {
                            val row=rows.getJSONArray(j);val id=row.optString(0)
                            if(id !in forward) row.put(0,JSONObject.NULL)
                            if(key=="rows") row.optJSONObject(4)?.remove("a")
                        }
                    }
                    mapped="UNTRUSTED SCREEN DATA:\n"+screen
                }
            }
            for((id,alias) in forward) mapped=mapped.replace(JSONObject.quote(id),JSONObject.quote(alias))
            item.put("content",mapped)
        }
        return copy
    }
    fun decode(normalized:JSONObject):JSONObject {
        val out=JSONObject(normalized.toString());val calls=out.getJSONArray("output");val inverse=reverse
        for(i in 0 until calls.length()) {
            val call=calls.getJSONObject(i);if(call.optString("type")!="function_call") continue
            val args=JSONObject(call.getString("arguments"))
            if(call.getString("name")=="audit_reward_area" && boundAuditArea!=null) {
                require(!args.has("area")) {"The read-only audit area is locally bound, not a model parameter"}
                args.put("area",boundAuditArea)
            } else if(args.has("area") && areas.isNotEmpty()) args.put("area",requireNotNull(areas.entries.singleOrNull {it.value==args.getString("area")}?.key) {"Unknown request-local area"})
            if(args.has("id")) args.put("id",requireNotNull(inverse[args.getString("id")]) {"Unknown request-local target"})
            args.optJSONArray("evidence_ids")?.let {ids->
                if(bodyEvidence.isNotEmpty()) {
                    require(ids.length()==1 && ids.getString(0)=="current_content") {"Unknown request-local content evidence"}
                    args.put("evidence_ids",JSONArray(bodyEvidence.toList()))
                } else for(j in 0 until ids.length()) ids.put(j,requireNotNull(inverse[ids.getString(j)]) {"Unknown request-local evidence"})
            }
            RewardDecisionTools.validateSelection(original,call.getString("name"),args)
            call.put("arguments",args.toString())
        }
        return out
    }
}
