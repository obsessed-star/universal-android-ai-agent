package com.universal.agent.core

import org.json.JSONObject
import org.json.JSONArray
import java.text.Normalizer
import java.util.Locale

/** Identifies an inline task pane by its visible requirement rows and bulk control. */
object RewardTaskRows {
    private val fraction = Regex("""(?<![0-9])([0-9]{1,7})\s*/\s*([0-9]{1,7})(?![0-9])""")
    private val remaining = Regex("""^(.{5,75}?)\s+(?:kalan hak|remaining (?:attempts|chances|uses))\s*[:：]\s*(\d{1,4})$""")
    private val milestoneProgress = Regex("""^[x×]\s*(\d{1,5})$""",RegexOption.IGNORE_CASE)
    private val recurringTask = Regex("""^\((?:günlük|haftalık|daily|weekly)\)\s+\S""",RegexOption.IGNORE_CASE)
    val pointTaskTabs = setOf("standart gorevler", "birikmeli gorevler", "standard tasks", "cumulative tasks")

    data class Progress(val current: Long, val required: Long) {
        val complete get() = required > 0 && current == required
    }

    fun progress(caption: String): List<Progress> = fraction.findAll(caption).map {
        Progress(it.groupValues[1].toLong(), it.groupValues[2].toLong())
    }.toList()

    /** Point tasks sit beside the tier track, with a caption that OCR can split across lines. */
    fun annotatePointCollectionRoute(width: Int, height: Int, nodes: JSONArray) {
        val footer = (0 until nodes.length()).map(nodes::getJSONObject).filter { row ->
            val b = row.optJSONArray("bounds") ?: return@filter false
            row.optString("source") == "ocr" && !row.optBoolean("focusedLocalText") && b.optInt(1) > height * .84
        }
        fun text(row: JSONObject) = row.optString("text").trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        val tiers = footer.filter { row ->
            val x = row.getJSONArray("bounds").optInt(0)
            x > width * .33 && x < width * .73 && text(row).toIntOrNull()?.let { it > 0 } == true
        }.sortedBy { it.getJSONArray("bounds").optInt(0) }.map { text(it).toInt() }
        if (tiers.size < 3 || !tiers.zipWithNext().all { (a, b) -> a < b }) return
        val targets = footer.filter { it.getJSONArray("bounds").optInt(0) > width * .75 }
        val candidate = targets.singleOrNull { text(it) in setOf("macera puanı topla", "collect adventure points") }
            ?: targets.singleOrNull { text(it) == "puanı topla" }?.takeIf { lower ->
                val upper = targets.singleOrNull { text(it) == "macera" } ?: return@takeIf false
                val a = upper.getJSONArray("bounds")
                val b = lower.getJSONArray("bounds")
                val gap = b.optInt(1) - a.optInt(3)
                a.optInt(0) < b.optInt(2) && b.optInt(0) < a.optInt(2) && gap in 0..(height * .025).toInt()
            }
        candidate?.put("rewardTaskEntry", "adventure-points")
    }

    fun inlineProgress(screen: JSONObject, bulkButton: JSONObject): List<Progress> {
        val width = screen.optInt("width")
        val height = screen.optInt("height")
        val bulk = bulkButton.optJSONArray("bounds") ?: return emptyList()
        val nodes = screen.optJSONArray("nodes") ?: return emptyList()
        if (width <= 0 || height <= 0 || bulk.optInt(0) < width / 2 || bulk.optInt(1) < height * .65) return emptyList()
        val content = (0 until nodes.length()).mapNotNull { nodes.optJSONObject(it) }.filter { node ->
            val bounds = node.optJSONArray("bounds") ?: return@filter false
            !node.optBoolean("focusedLocalText") && !node.optBoolean("password") && !node.optBoolean("editable") &&
                bounds.optInt(0) >= width / 2 && bounds.optInt(1) > height * .12 &&
                bounds.optInt(3) < bulk.optInt(1)
        }
        val counters = content.mapNotNull { node ->
            val bounds = node.getJSONArray("bounds")
            val caption = node.optString("text").ifBlank { node.optString("description") }
            val counters = progress(node.optString("rewardProgressCounter").ifBlank { caption })
            if (counters.size != 1) return@mapNotNull null
            val y = centerY(node)
            val hasCaptionAbove = content.any { neighbor ->
                val title = neighbor.getJSONArray("bounds")
                val gap = bounds.optInt(1) - title.optInt(3)
                kotlin.math.abs(title.optInt(0) - bounds.optInt(0)) <= width * .015 &&
                    gap in 0..(height * .065).toInt() && recurringTask.containsMatchIn(neighbor.optString("text"))
            }
            val hasTaskCaption = hasCaptionAbove || caption.count(Char::isLetter) >= 5 || (bounds.optInt(2) >= bulk.optInt(0) && content.any { neighbor ->
                neighbor.getJSONArray("bounds").optInt(2) <= bounds.optInt(0) &&
                    kotlin.math.abs(centerY(neighbor) - y) <= height * .045 &&
                    neighbor.optString("text").count(Char::isLetter) >= 5
            })
            if (hasTaskCaption) y to counters.single() else null
        }
        return if (counters.size >= 2 &&
            counters.maxOf { it.first } - counters.minOf { it.first } >= height * .12
        ) counters.map { it.second } else emptyList()
    }

    private fun centerY(node: JSONObject): Int = node.getJSONArray("bounds").let { (it.optInt(1) + it.optInt(3)) / 2 }

    private fun boundedRows(screen:JSONObject):List<JSONObject> {
        val nodes=screen.optJSONArray("nodes") ?: return emptyList()
        return (0 until nodes.length()).mapNotNull(nodes::optJSONObject)
            .filter {it.optJSONArray("bounds")?.length()==4 && !it.optBoolean("editable") && !it.optBoolean("password")}
    }

    private data class MilestoneStrip(val anchor:JSONObject,val count:Int,val tiers:List<Int>)
    private fun milestoneStrip(screen:JSONObject,bulk:JSONObject,rows:List<JSONObject>):MilestoneStrip? {
        val width=screen.optInt("width"); val height=screen.optInt("height")
        val bulkLeft=bulk.optJSONArray("bounds")?.optInt(0) ?: return null
        val counters=rows.mapNotNull {node->
            val bounds=node.getJSONArray("bounds")
            if(bounds.optInt(0)<width*.13 || bounds.optInt(2)>width*.64 || bounds.optInt(1)<height*.80) return@mapNotNull null
            val count=milestoneProgress.matchEntire(node.optString("text").trim())?.groupValues?.get(1)?.toInt() ?: return@mapNotNull null
            node to count
        }
        val (anchor,count)=counters.singleOrNull() ?: return null
        val tiers=rows.filter {node ->
            val b=node.getJSONArray("bounds")
            b.optInt(0)>anchor.getJSONArray("bounds").optInt(2) && b.optInt(2)<bulkLeft &&
                kotlin.math.abs(centerY(node)-centerY(anchor))<=height*.035
        }.sortedBy {it.getJSONArray("bounds").optInt(0)}.mapNotNull {it.optString("text").trim().toIntOrNull()}
        if(tiers.size<3 || !tiers.zipWithNext().all {(a,b)->b>a}) return null
        return MilestoneStrip(anchor,count,tiers)
    }

    fun hasMilestoneStrip(screen:JSONObject,bulk:JSONObject):Boolean =
        milestoneStrip(screen,bulk,boundedRows(screen))!=null

    private fun pointTaskTotal(rows:List<JSONObject>,width:Int,height:Int):Pair<JSONObject,Int>? {
        val total=rows.singleOrNull { node ->
            val b=node.getJSONArray("bounds")
            node.optString("text").trim().lowercase(Locale.ROOT) in setOf("toplam","total") &&
                b.optInt(0) in (width * .24).toInt()..(width * .38).toInt() && b.optInt(1)>height*.86
        } ?: return null
        val label=total.getJSONArray("bounds")
        val count=rows.mapNotNull { node ->
            val b=node.getJSONArray("bounds")
            if(b.optInt(0)>=label.optInt(2) || b.optInt(2)<=label.optInt(0) ||
                label.optInt(1)-b.optInt(3) !in 0..(height*.032).toInt() || b.optInt(3)-b.optInt(1)<height*.04) return@mapNotNull null
            node.optString("text").trim().removePrefix("(").trim().toIntOrNull()?.takeIf {it in 0..9999}
        }.singleOrNull() ?: return null
        return total to count
    }

    /** Some task rewards add an earned use to a visible named balance instead of showing a receipt. */
    fun earnedUseIncreased(before: JSONObject, after: JSONObject, bulk: JSONObject): Boolean {
        if(before.optString("package")!=after.optString("package") || before.optInt("windowId")!=after.optInt("windowId") ||
            bulk.optString("rewardButtonTone")!="gold" || inlineProgress(before,bulk).none {it.complete}) return false
        val width=before.optInt("width"); val height=before.optInt("height")
        if(width<=0 || height<=0 || width!=after.optInt("width") || height!=after.optInt("height")) return false
        fun samePosition(a:JSONObject,b:JSONObject):Boolean {
            val x=a.getJSONArray("bounds");val y=b.getJSONArray("bounds")
            return kotlin.math.abs(x.optInt(0)-y.optInt(0))<=width*.025 &&
                kotlin.math.abs(centerY(a)-centerY(b))<=height*.04
        }
        fun namedCount(node:JSONObject):MatchResult? {
            val text=Normalizer.normalize(node.optString("text").lowercase(Locale.ROOT),Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"),"").replace('ı','i').replace(Regex("\\s+")," ").trim()
            return remaining.matchEntire(text)
        }
        val current=boundedRows(after)
        val previous=boundedRows(before)
        val oldPointTab=RewardPanelLayout.selectedPointTab(before)
        if(oldPointTab!=null && oldPointTab==RewardPanelLayout.selectedPointTab(after) && current.none {
            FreeRewardGuard.bulkClaimCaption(it.optString("text")) && it.optString("rewardButtonTone")!="gray"
        }) {
            val oldTotal=pointTaskTotal(previous,width,height)
            val freshTotal=pointTaskTotal(current,width,height)
            if(oldTotal!=null && freshTotal!=null && samePosition(oldTotal.first,freshTotal.first) && freshTotal.second>oldTotal.second &&
                RewardMenuCatalog.sidebarEntries(before).zip(RewardMenuCatalog.sidebarEntries(after)).count { (a,b) ->
                    samePosition(a,b) && OcrCaptionIdentity.similar(a.optString("text"),b.optString("text"))
                }>=3) return true
        }
        // Some task panes advance automatically to the next eligible tab. The gold button can
        // remain enabled for that other tab. Require both tab identities and the entire tier strip.
        if (before.optString("package") == "com.mobile.legends" &&
            current.count { FreeRewardGuard.bulkClaimCaption(it.optString("text")) &&
                it.optString("rewardButtonTone") == "gold" && samePosition(it,bulk) } == 1) {
            fun tab(rows: List<JSONObject>, state: String) = rows.singleOrNull {
                it.optString("source") == "ocr" && it.optString("rewardTabState") == state &&
                    it.getJSONArray("bounds").optInt(0) > width*.50 && centerY(it) < height*.31
            }
            fun switched(from: String, to: String): Boolean {
                val previousTab = tab(previous,from) ?: return false
                val currentTab = tab(current,to) ?: return false
                val label = RewardShopLayout.label(previousTab)
                return label in com.universal.agent.control.RewardPixels.taskTabs &&
                    label == RewardShopLayout.label(currentTab) && samePosition(previousTab,currentTab)
            }
            if (!switched("selected","other") || !switched("other","selected") ||
                inlineProgress(after,bulk).none { it.complete }) return false
            val oldStrip = milestoneStrip(before,bulk,previous) ?: return false
            val freshStrip = milestoneStrip(after,bulk,current) ?: return false
            return samePosition(oldStrip.anchor,freshStrip.anchor) && oldStrip.tiers == freshStrip.tiers &&
                freshStrip.count > oldStrip.count
        }
        if(current.count {FreeRewardGuard.bulkClaimCaption(it.optString("text")) &&
                it.optString("rewardButtonTone")=="gray" && samePosition(it,bulk)}!=1) return false
        val matchingUseCounts=previous.count { node ->
            val prior=namedCount(node) ?: return@count false
            val fresh=current.filter {samePosition(node,it)}.mapNotNull(::namedCount)
                .singleOrNull {it.groupValues[1]==prior.groupValues[1]} ?: return@count false
            fresh.groupValues[2].toInt()>prior.groupValues[2].toInt()
        }
        if(matchingUseCounts==1) return true
        if(matchingUseCounts!=0) return false
        // A milestone strip identifies its progress counter by unchanged, ordered tiers to its right.
        val oldStrip=milestoneStrip(before,bulk,previous) ?: return false
        val newStrip=milestoneStrip(after,bulk,current) ?: return false
        return samePosition(oldStrip.anchor,newStrip.anchor) && newStrip.count>oldStrip.count && oldStrip.tiers==newStrip.tiers
    }
}
