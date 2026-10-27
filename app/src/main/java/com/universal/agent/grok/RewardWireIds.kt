package com.universal.agent.grok

import org.json.JSONArray
import org.json.JSONObject

/** Request-local short labels. Executors only receive original, freshly validated IDs. */
class RewardWireIds(private val original:JSONArray) {
    private val forward=linkedMapOf<String,String>()
    init {
        for(i in 0 until original.length()) {
            val fields=original.getJSONObject(i).getJSONObject("parameters").getJSONObject("properties")
            for(key in listOf("id","evidence_ids")) {
                val spec=fields.optJSONObject(key) ?: continue
                val values=if(key=="id") spec.optJSONArray("enum") else spec.optJSONObject("items")?.optJSONArray("enum")
                if(values!=null) for(j in 0 until values.length()) forward.getOrPut(values.getString(j)) {"r"+forward.size}
            }
        }
    }
    private val reverse get()=forward.entries.associate {it.value to it.key}
    val tools:JSONArray get() {
        val copy=JSONArray(original.toString())
        for(i in 0 until copy.length()) {
            val fields=copy.getJSONObject(i).getJSONObject("parameters").getJSONObject("properties")
            for(key in listOf("id","evidence_ids")) {
                val spec=fields.optJSONObject(key) ?: continue
                val values=if(key=="id") spec.optJSONArray("enum") else spec.optJSONObject("items")?.optJSONArray("enum")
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
            if(args.has("id")) args.put("id",requireNotNull(inverse[args.getString("id")]) {"Unknown request-local target"})
            args.optJSONArray("evidence_ids")?.let {ids->for(j in 0 until ids.length())
                ids.put(j,requireNotNull(inverse[ids.getString(j)]) {"Unknown request-local evidence"})}
            RewardDecisionTools.validateSelection(original,call.getString("name"),args)
            call.put("arguments",args.toString())
        }
        return out
    }
}
