package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject

/** Identify the paired shop and event entries on the observed MLBB lobby rail. */
object RewardLobbyRoutes {
    fun annotate(width: Int, height: Int, nodes: JSONArray) {
        val rail = (0 until nodes.length()).map(nodes::getJSONObject).filter { node ->
            val bounds = node.optJSONArray("bounds") ?: return@filter false
            node.optString("source") == "ocr" && !node.optBoolean("focusedLocalText") &&
                bounds.optInt(2) < width * .16 && bounds.optInt(1) in (height * .30).toInt()..(height * .65).toInt()
        }
        val shop = rail.singleOrNull { OcrCaptionIdentity.similar(it.optString("text"), "Mağaza") } ?: return
        val events = rail.singleOrNull {
            val caption = it.optString("text").trim().trimEnd('.', ',', ':')
            caption.length >= 8 && OcrCaptionIdentity.similar(caption, "Etkinlikler")
        } ?: return
        val shopBounds = shop.getJSONArray("bounds")
        val eventBounds = events.getJSONArray("bounds")
        val gap = eventBounds.getInt(1) - shopBounds.getInt(1)
        if (gap < height * .07 || gap > height * .15 ||
            kotlin.math.abs(eventBounds.getInt(0) - shopBounds.getInt(0)) > width * .03) return
        shop.put("rewardLobbyRoute", "Mağaza")
        events.put("rewardLobbyRoute", "Etkinlikler")
    }

    fun caption(node: JSONObject): String =
        node.optString("rewardLobbyRoute").ifBlank { node.optString("text") }
}
