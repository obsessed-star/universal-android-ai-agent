package com.universal.agent.control

import org.json.JSONArray
import org.json.JSONObject

object UiElements {
    /** Read-only crop lookup. Action selectors keep the strict find() contract. */
    fun focusAnchor(nodes:JSONArray,value:String):JSONObject? {
        find(nodes,value)?.let {return it}
        fun caption(text:String):String {
            val folded=java.text.Normalizer.normalize(text.trim().lowercase(java.util.Locale.ROOT),java.text.Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"),"").replace('ı','i')
            return when(folded) {"hepsini ai"->"hepsini al";"tumunu ai"->"tumunu al";else->folded}
        }
        val wanted=caption(value)
        return (0 until nodes.length()).map {nodes.getJSONObject(it)}.filter {
            it.optString("source")=="ocr" && !it.optBoolean("editable") && !it.optBoolean("password") &&
                it.optString("text").isNotBlank() && caption(it.optString("text"))==wanted
        }.singleOrNull()
    }
    /** Bind a coordinate inside one observed OCR label to that label's fresh identity. */
    fun coordinateAnchor(nodes:JSONArray,x:Int,y:Int):JSONObject? {
        val matches=(0 until nodes.length()).map {nodes.getJSONObject(it)}.filter {node->
            val bounds=node.optJSONArray("bounds")
            node.optString("source")=="ocr" && node.optString("text").isNotBlank() && !node.optBoolean("password") && bounds!=null &&
                x>=bounds.getInt(0) && x<bounds.getInt(2) && y>=bounds.getInt(1) && y<bounds.getInt(3)
        }
        return matches.singleOrNull()
    }
    fun find(nodes: JSONArray, value: String): JSONObject? {
        if(value.isBlank()) return null
        val all=(0 until nodes.length()).map { nodes.getJSONObject(it) }
        all.firstOrNull { it.optString("id") == value }?.let { return it }
        val resourceMatches=all.filter { it.optString("viewId").isNotBlank() &&
            (it.optString("viewId") == value || it.optString("viewId").substringAfter(":id/") == value) }
        if(resourceMatches.size == 1) return resourceMatches.single()
        if(resourceMatches.isNotEmpty()) return null
        return all.filter { it.optString("text") == value || it.optString("description") == value }.singleOrNull()
    }
}
