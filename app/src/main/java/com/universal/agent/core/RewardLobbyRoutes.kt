package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject

/** Identify the paired shop and event entries on the observed MLBB lobby rail. */
object RewardLobbyRoutes {
    fun annotate(width: Int, height: Int, nodes: JSONArray) {
        val rail = (0 until nodes.length()).map(nodes::getJSONObject).filter { node ->
            val bounds = node.optJSONArray("bounds") ?: return@filter false
            node.optString("source") == "ocr" && !node.optBoolean("focusedLocalText") &&
                bounds.optInt(2) < width * .16 && bounds.optInt(1) in (height * .19).toInt()..(height * .65).toInt()
        }
        if(width<=0 || height<=0) return
        fun alias(node:JSONObject)=com.universal.agent.routine.fold(node.optString("text"))
            .replace('ı','i').trimEnd('.',',',':')
        fun inRailSlot(node:JSONObject, slot:ClosedFloatingPointRange<Double>):Boolean {
            val b=node.getJSONArray("bounds")
            return b.optInt(0)/width.toDouble() in .028.. .075 &&
                b.optInt(1)/height.toDouble() in slot &&
                (b.optInt(2)-b.optInt(0))/width.toDouble() in .025.. .068 &&
                (b.optInt(3)-b.optInt(1))/height.toDouble() in .012.. .058
        }
        // The paired controls remain in the same left-rail slots while OCR loses letters
        // after a full-screen popup. Allow only the recorded errors in those slots.
        val shop = rail.singleOrNull {
            OcrCaptionIdentity.similar(it.optString("text"), "Mağaza") ||
                alias(it) in setOf("mag za","mac za") && inRailSlot(it,.38.. .43)
        } ?: return
        val events = rail.singleOrNull {
            val caption = it.optString("text").trim().trimEnd('.', ',', ':')
            caption.length >= 8 && OcrCaptionIdentity.similar(caption, "Etkinlikler") ||
                alias(it) in setOf("etkiikler","etkiler") && inRailSlot(it,.49.. .55)
        } ?: return
        val shopBounds = shop.getJSONArray("bounds")
        val eventBounds = events.getJSONArray("bounds")
        // The lightweight lobby while game art downloads has no banners above this rail.
        if(shopBounds.getInt(1)<height*.30 &&
            (!inRailSlot(shop,.19.. .23) || !inRailSlot(events,.30.. .34))) return
        val gap = eventBounds.getInt(1) - shopBounds.getInt(1)
        if (gap < height * .07 || gap > height * .15 ||
            kotlin.math.abs(eventBounds.getInt(0) - shopBounds.getInt(0)) > width * .03) return
        shop.put("rewardLobbyRoute", "Mağaza")
        events.put("rewardLobbyRoute", "Etkinlikler")
    }

    fun caption(node: JSONObject): String =
        node.optString("rewardLobbyRoute").ifBlank { node.optString("text") }
}
