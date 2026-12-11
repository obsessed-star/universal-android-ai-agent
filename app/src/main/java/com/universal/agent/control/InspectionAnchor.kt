package com.universal.agent.control

import org.json.JSONObject

/** Read-only crop binding. Never resolves or authorizes a tap. */
class InspectionAnchor private constructor(private val screen:JSONObject,private val node:JSONObject) {
    fun resolve(current:JSONObject):JSONObject? {
        if(listOf("package","windowId","width","height").any {screen.opt(it)!=current.opt(it)}) return null
        val nodes=current.optJSONArray("nodes") ?: return null
        val text=node.optString("text").ifBlank {node.optString("description")}.trim()
        val bounds=node.getJSONArray("bounds")
        return (0 until nodes.length()).map {nodes.getJSONObject(it)}.filter {
            val b=it.optJSONArray("bounds")
            !it.optBoolean("password") && !it.optBoolean("editable") && b!=null && b.length()==4 &&
                (it.optString("text").ifBlank {it.optString("description")}.trim()==text ||
                    (node.optString("source")=="ocr" && it.optString("source")=="ocr" &&
                        com.universal.agent.core.OcrCaptionIdentity.similar(text,it.optString("text")))) &&
                (0..3).all {i->kotlin.math.abs(bounds.getInt(i)-b.getInt(i))<=12}
        }.singleOrNull()
    }
    companion object {
        fun bind(screen:JSONObject,id:String):InspectionAnchor? {
            val nodes=screen.optJSONArray("nodes") ?: return null
            val node=UiElements.find(nodes,id) ?: return null
            val b=node.optJSONArray("bounds") ?: return null
            if(node.optBoolean("password") || node.optBoolean("editable") || b.length()!=4 ||
                b.getInt(2)<=b.getInt(0) || b.getInt(3)<=b.getInt(1) ||
                node.optString("text").ifBlank {node.optString("description")}.isBlank()) return null
            return InspectionAnchor(JSONObject(screen.toString()),JSONObject(node.toString()))
        }
    }
}
