package com.universal.agent.core

import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

/** Scroll the visible free-task body independently of the adjacent event selector. */
internal object RewardTaskList {
    private val task = Regex("""^\((?:tek sefer|günlük|haftalık|sabit|one.time|daily|weekly)\)\s+\S""", RegexOption.IGNORE_CASE)

    data class Viewport(val header: String, val tone: String, val rows: List<Pair<String, Int>>, val x: Int,
        val top: Int, val bottom: Int) {
        fun sameRows(other: Viewport): Boolean = rows.size == other.rows.size && rows.zip(other.rows).all { (a, b) ->
            abs(a.second - b.second) <= 14 && OcrCaptionIdentity.similar(a.first, b.first)
        }

        fun swipe() = JSONObject().put("x", x).put("endX", x).put("y", bottom).put("endY", top).put("milliseconds", 430)
    }

    fun read(screen: JSONObject): Viewport? {
        if (screen.optString("package") != "com.mobile.legends" || RewardPanelLayout.bounds(screen) != null ||
            RewardMenuCatalog.entries(screen).size < 3) return null
        val nodes = screen.optJSONArray("nodes") ?: return null
        val width = screen.optInt("width")
        val height = screen.optInt("height")
        val pane = (0 until nodes.length()).map(nodes::getJSONObject).filter { row ->
            val b = row.optJSONArray("bounds") ?: return@filter false
            row.optString("source") == "ocr" && !row.optBoolean("focusedLocalText") && b.optInt(0) > width * .54
        }
        fun caption(row: JSONObject) = row.optString("text").trim().lowercase(Locale.ROOT)
        val header = pane.singleOrNull {
            caption(it) in setOf("ücretsiz ödüller", "free rewards") && it.getJSONArray("bounds").optInt(1) < height * .28
        } ?: return null
        val bulk = pane.singleOrNull {
            FreeRewardGuard.bulkClaimCaption(caption(it)) && it.optString("rewardButtonTone") in setOf("gray", "gold") &&
                it.getJSONArray("bounds").optInt(1) > height * .80
        } ?: return null
        val headerBounds = header.getJSONArray("bounds")
        val roof = headerBounds.optInt(3)
        val floor = bulk.getJSONArray("bounds").optInt(1)
        val rows = pane.mapNotNull {
            val label = caption(it)
            val bounds = it.getJSONArray("bounds")
            val y = bounds.optInt(1)
            if (y > roof && y < floor && task.containsMatchIn(label)) label to y else null
        }.sortedBy { it.second }
        if (rows.size < 2 || rows.last().second - rows.first().second < height * .13) return null
        return Viewport(caption(header), bulk.getString("rewardButtonTone"), rows,
            (headerBounds.optInt(0) + headerBounds.optInt(2)) / 2, roof + (height * .10).toInt(), floor - (height * .16).toInt())
    }
}
