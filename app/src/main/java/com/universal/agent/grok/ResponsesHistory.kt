package com.universal.agent.grok

import org.json.JSONArray

object ResponsesHistory {
    /** Images are sent on the next turn once, never retransmitted on every later step. */
    fun dropSentImages(input: JSONArray) {
        for(i in input.length()-1 downTo 0) {
            val content = input.optJSONObject(i)?.optJSONArray("content") ?: continue
            if ((0 until content.length()).any { content.optJSONObject(it)?.optString("type") == "input_image" }) input.remove(i)
        }
    }
}
