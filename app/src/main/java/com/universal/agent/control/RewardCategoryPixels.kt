package com.universal.agent.control

import com.universal.agent.core.GameInterruptionDismissal
import com.universal.agent.core.ExitConfirmationDismissal
import com.universal.agent.core.PromotionDismissal
import com.universal.agent.core.RewardMenuCatalog
import com.universal.agent.core.RewardReceiptDismissal
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Recognizes aligned circular category controls beside an observed MLBB event list. */
object RewardCategoryPixels {
    private data class Ring(val x: Int, val y: Int, val radius: Int, val score: Int)
    private val angles = (0 until 32).map { index ->
        val angle = index * PI / 16
        cos(angle) to sin(angle)
    }

    fun annotate(width: Int, height: Int, pixels: IntArray, nodes: JSONArray) {
        if (height < 240 || width < height * 1.5) return
        val screen = JSONObject().put("package", "com.mobile.legends").put("nodes", nodes)
            .put("width", width).put("height", height).put("observationMode", "on-device OCR")
        if (RewardMenuCatalog.entries(screen).size < 3 || GameInterruptionDismissal.foregroundInvitation(screen) ||
            ExitConfirmationDismissal.mobileDataPrompt(screen) ||
            RewardReceiptDismissal.candidate(screen) != null || PromotionDismissal.announcement(nodes, width, height)) return

        val railWidth = (width * .12).toInt()
        val rail = IntArray(railWidth * height) { index ->
            val pixel = pixels[(index / railWidth) * width + index % railWidth]
            ((pixel shr 16 and 255) * 77 + (pixel shr 8 and 255) * 150 + (pixel and 255) * 29) shr 8
        }
        fun luminance(x: Int, y: Int): Int {
            val i = y * railWidth + x
            return (rail[i] * 4 + rail[i - 1] + rail[i + 1] + rail[i - railWidth] + rail[i + railWidth]) / 8
        }
        val step = (height * .005).roundToInt().coerceAtLeast(2)
        val inset = (height * .005).roundToInt().coerceAtLeast(2)
        val rings = mutableListOf<Ring>()
        for (radius in (height * .033).toInt()..(height * .049).toInt() step (step - 2).coerceAtLeast(1)) {
            val offsets = angles.map { (dx, dy) ->
                listOf(radius - inset, radius, radius + inset).map { r -> (dx * r).roundToInt() to (dy * r).roundToInt() }
            }
            for (y in (height * .105).toInt()..(height * .85).toInt() step step) {
                for (x in (width * .035).toInt()..(width * .085).toInt() step step) {
                    if (x <= radius + inset || x + radius + inset >= railWidth - 1) continue
                    var score = 0
                    var minimum = 8
                    var hits = 0
                    for ((index, points) in offsets.withIndex()) {
                        val (inner, middle, outer) = points
                        val center = luminance(x + middle.first, y + middle.second)
                        val delta = maxOf(abs(center - luminance(x + inner.first, y + inner.second)),
                            abs(center - luminance(x + outer.first, y + outer.second)))
                        score += delta.coerceAtMost(35)
                        if (delta > 14) hits++
                        if (index % 8 == 7) {
                            minimum = minOf(minimum, hits)
                            hits = 0
                        }
                    }
                    if (minimum >= 4 && score >= 32 * 23) rings.add(Ring(x, y, radius, score))
                }
            }
        }
        val distinct = mutableListOf<Ring>()
        for (ring in rings.sortedByDescending(Ring::score)) {
            if (distinct.none { abs(it.y - ring.y) < height * .07 }) distinct.add(ring)
        }
        if (distinct.size !in 2..6 || distinct.maxOf(Ring::x) - distinct.minOf(Ring::x) > width * .016) return
        val selected=distinct.singleOrNull {ring ->
            val x=(ring.x+ring.radius*1.8).roundToInt()
            val dx=(ring.radius*.36).roundToInt().coerceAtLeast(2)
            val dy=(ring.radius*.23).roundToInt().coerceAtLeast(2)
            if(x+dx>=railWidth || x-dx<0) return@singleOrNull false
            var bright=0; var sampled=0
            for(py in ring.y-dy..ring.y+dy step 2) for(px in x-dx..x+dx step 2) {
                val pixel=pixels[py*width+px]
                val r=pixel shr 16 and 255; val g=pixel shr 8 and 255; val b=pixel and 255
                sampled++
                if(minOf(r,g,b)>212 && maxOf(r,g,b)-minOf(r,g,b)<42) bright++
            }
            sampled>0 && bright>sampled*.20
        }
        distinct.sortedBy(Ring::y).forEachIndexed { index, ring ->
            val extent = ring.radius / 3
            val icon = JSONArray(listOf(ring.x-ring.radius,ring.y,ring.x+ring.radius,ring.y+ring.radius))
            nodes.put(JSONObject().put("id", "shape.reward-category.$index").put("source", "local-shape")
                .put("description", "Observed event category").put("rewardCategoryControl", true)
                .put("attentionBadge",RewardPixels.redBadge(width,height,pixels,icon,sidebar=false))
                .put("rewardCategorySelected",ring===selected)
                .put("bounds", JSONArray(listOf(ring.x - extent, ring.y - extent, ring.x + extent, ring.y + extent))))
        }
    }
}
