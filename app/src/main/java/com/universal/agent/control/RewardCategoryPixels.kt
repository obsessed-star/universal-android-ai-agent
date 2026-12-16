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
        val samplesByRing=distinct.associateWith {ring ->
            val x=(ring.x+ring.radius*1.8).roundToInt()
            val dx=(ring.radius*.36).roundToInt().coerceAtLeast(2)
            val dy=(ring.radius*.23).roundToInt().coerceAtLeast(2)
            if(x+dx>=railWidth || x-dx<0) return@associateWith 0 to 0
            var bright=0; var sampled=0
            for(py in ring.y-dy..ring.y+dy step 2) for(px in x-dx..x+dx step 2) {
                val pixel=pixels[py*width+px]
                val r=pixel shr 16 and 255; val g=pixel shr 8 and 255; val b=pixel and 255
                sampled++
                if(minOf(r,g,b)>212 && maxOf(r,g,b)-minOf(r,g,b)<42) bright++
            }
            bright to sampled
        }
        val standard=distinct.map(samplesByRing::getValue)
        val selectedIndex=selectedMarkerIndex(standard) ?: run {
            // Some categories draw the highlight lower and farther right on the same rail.
            // Read only the narrow gutter before the menu, never a body/card or a red badge.
            if(distinct.size!=3 || standard.any {(bright,count)->count<80 || bright*100>count*4}) null
            else {
                val medianX=distinct.map(Ring::x).sorted()[1]
                val radius=distinct.map(Ring::radius).sorted()[1]
                val center=(medianX+radius*2.125).roundToInt()
                val half=(radius*.13).roundToInt().coerceAtLeast(3)
                val limit=(width*.093).toInt()-1
                val space=(center-half)..minOf(center+half,limit)
                val rows=distinct.map {ring ->
                    val first=ring.y+(radius*.225).roundToInt()
                    val last=ring.y+(radius*.525).roundToInt()
                    if(space.first<0 || first<0 || last>=height) emptyList()
                    else (first..last step 2).map {y ->
                        var bright=0;var count=0
                        for(x in space step 2) {
                            val pixel=pixels[y*width+x]
                            val r=pixel shr 16 and 255;val g=pixel shr 8 and 255;val b=pixel and 255
                            count++
                            if(minOf(r,g,b)>205 && maxOf(r,g,b)-minOf(r,g,b)<42) bright++
                        }
                        bright to count
                    }
                }
                selectedOffsetMarker(rows)
            }
        }
        val selected=selectedIndex?.let(distinct::get)
        distinct.sortedBy(Ring::y).forEachIndexed { index, ring ->
            val extent = ring.radius / 3
            val icon = JSONArray(listOf(ring.x-ring.radius,ring.y,ring.x+ring.radius,ring.y+ring.radius))
            nodes.put(JSONObject().put("id", "shape.reward-category.$index").put("source", "local-shape")
                .put("description", "Observed event category").put("rewardCategoryControl", true)
                .put("attentionBadge",RewardPixels.redBadge(width,height,pixels,icon,sidebar=false))
                .put("rewardCategorySelected",ring===selected)
                .put("rewardCategoryMarkerSamples",samplesByRing.getValue(ring).second)
                .put("rewardCategoryMarkerBright",samplesByRing.getValue(ring).first)
                .put("bounds", JSONArray(listOf(ring.x - extent, ring.y - extent, ring.x + extent, ring.y + extent))))
        }
    }
    /** A larger detected ring can dilute the same small selection marker with background pixels. */
    internal fun selectedMarkerIndex(readings:List<Pair<Int,Int>>):Int? {
        if(readings.size !in 2..6 || readings.any {(bright,count)->count<0 || bright !in 0..count}) return null
        fun ratio(i:Int):Double {
            val (bright,count)=readings[i]
            return if(count>0) bright.toDouble()/count else 0.0
        }
        val strong=readings.indices.filter {ratio(it)>.20}
        if(strong.isNotEmpty()) return strong.singleOrNull()
        // A weaker reading is usable only with substantial samples, a unique white mark,
        // and independently sampled dark neighbors. Arrival still needs changed sidebar content.
        return readings.indices.singleOrNull {i ->
            val (bright,count)=readings[i]
            count>=80 && bright>=24 && ratio(i)>=.14 && readings.indices.filter {it!=i}.all {other ->
                readings[other].second>=80 && ratio(other)<=.04 && ratio(i)>=3*ratio(other)
            }
        }
    }

    internal fun selectedOffsetMarker(rows:List<List<Pair<Int,Int>>>):Int? {
        if(rows.size!=3 || rows.any {lines->lines.size<6 || lines.any {(bright,count)->count<4 || bright !in 0..count}}) return null
        return rows.indices.singleOrNull {i ->
            val lines=rows[i]
            val bright=lines.sumOf {it.first}
            val count=lines.sumOf {it.second}
            bright>=19 && bright*100>=count*55 &&
                lines.count {(hits,total)->hits*2>=total}>=6 &&
                rows.indices.filter {it!=i}.all {j -> rows[j].sumOf {it.first}*100 <= rows[j].sumOf {it.second}*5}
        }
    }

}
