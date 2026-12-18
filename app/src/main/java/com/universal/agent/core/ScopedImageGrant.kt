package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** Approval follows the exact preview bytes, app window and provider/model, never future content. */
internal class ScopedImageGrant(private val reuse: Boolean) {
    data class Scope(val pkg:String,val window:Int,val provider:String,val model:String)
    enum class Decision { PREVIEW, SEND_APPROVED, SKIP }
    private var scope: Scope?=null
    private val decisions=LinkedHashMap<String,Boolean>()
    private var offered=false
    private var closed=false
    val needsCapture get() = !closed && (reuse || !offered)

    private fun key(image:String)=MessageDigest.getInstance("SHA-256").digest(image.toByteArray())
        .joinToString("") {"%02x".format(it)}

    fun decision(target:Scope,image:String):Decision {
        if (!needsCapture) return Decision.SKIP
        if (scope!=target) { scope=target;decisions.clear() }
        return when(decisions[key(image)]) {
            true -> Decision.SEND_APPROVED
            false -> Decision.SKIP
            null -> if (decisions.size<5) Decision.PREVIEW else Decision.SKIP
        }
    }

    fun record(target:Scope,image:String,approved:Boolean) {
        check(!closed && scope==target)
        offered=true
        decisions[key(image)]=approved
    }

    fun clear() { scope=null;decisions.clear();closed=true }

    companion object {
        fun appendExact(input:JSONArray,image:String,geometry:JSONObject,context:String) {
            input.put(JSONObject().put("role","user").put("screenGeometry",geometry).put("content",JSONArray()
                .put(JSONObject().put("type","input_text").put("text",context))
                .put(JSONObject().put("type","input_image").put("image_url",image).put("detail","low"))))
        }
    }
}
