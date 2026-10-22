package com.universal.agent.grok

import org.json.JSONArray
import org.json.JSONObject

/** Image base64 bytes are not text tokens. Groq Qwen vision charges 2048 tokens/image. */
object GroqImageBudget {
    const val TOKENS_PER_IMAGE=2048L
    fun nextEstimate(promptChars:Int,promptTokens:Long,charsPerToken:Double,imageCount:Int,reserve:Long):Long {
        val fromPayload=kotlin.math.ceil(promptChars/charsPerToken*1.05).toLong()+imageCount*TOKENS_PER_IMAGE+reserve
        val fromUsage=kotlin.math.ceil(promptTokens*1.05).toLong()+reserve
        return maxOf(fromPayload,fromUsage)
    }
    fun pending(input:JSONArray):Boolean=(0 until input.length()).any {i->
        val parts=input.optJSONObject(i)?.optJSONArray("content")
        parts!=null && (0 until parts.length()).any {parts.optJSONObject(it)?.optString("type")=="input_image"}
    }
    fun size(messages:JSONArray):Pair<Int,Int> {
        val text=JSONArray(messages.toString());var images=0
        for(i in 0 until text.length()) {
            val parts=text.getJSONObject(i).optJSONArray("content") ?: continue
            for(j in 0 until parts.length()) {
                val part=parts.getJSONObject(j)
                if(part.optString("type")=="image_url") {images++;part.put("image_url",JSONObject().put("url","[image]"))}
            }
        }
        return text.toString().length to images
    }
}
