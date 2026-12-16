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
    val pointTaskTabs = setOf("standart gorevler", "duzenli gorevler", "birikmeli gorevler", "standard tasks", "regular tasks", "cumulative tasks")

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

    /** Evidence to continue inspecting, never evidence of a received reward. */
    fun bulkClearedWithoutReceipt(before:JSONObject, after:JSONObject, bulk:JSONObject):Boolean {
        if (!com.universal.agent.routine.PipelineSession.usable(after) ||
            com.universal.agent.routine.RewardInterruption.blocked(after) ||
            before.optString("package")!=after.optString("package") ||
            before.optInt("windowId")!=after.optInt("windowId") ||
            before.optInt("width")!=after.optInt("width") || before.optInt("height")!=after.optInt("height") ||
            bulk.optString("rewardButtonTone")!="gold" ||
            !FreeRewardGuard.bulkClaimCaption(bulk.optString("text")) ||
            bulk.optJSONArray("bounds")?.length()!=4) return false
        val w=before.optInt("width"); val h=before.optInt("height")
        if(w<=0 || h<=0) return false
        fun readable(frame:JSONObject) = boundedRows(frame).filter {
            it.optString("source")=="ocr" && !it.optBoolean("focusedLocalText")
        }
        fun selected(rows:List<JSONObject>) = rows.singleOrNull {
            it.optString("rewardTabState")=="selected" &&
                it.optString("rewardTaskTab") in com.universal.agent.control.RewardPixels.taskTabs &&
                it.getJSONArray("bounds").optInt(0)>=w*.48
        }
        fun samePosition(a:JSONObject,b:JSONObject):Boolean {
            val u=a.getJSONArray("bounds"); val v=b.getJSONArray("bounds")
            return kotlin.math.abs(u.optInt(0)-v.optInt(0))<=w*.015 &&
                kotlin.math.abs(centerY(a)-centerY(b))<=h*.025
        }
        fun counters(rows:List<JSONObject>) = rows.filter {
            val b=it.getJSONArray("bounds")
            b.optInt(0)>=w*.55 && b.optInt(1)>h*.15 && b.optInt(3)<h*.80
        }.mapNotNull {
            val raw=it.optString("rewardProgressCounter").ifBlank { it.optString("text") }.trim()
            // OCR may draw zero as O in compact progress counters. This is not used as receipt evidence.
            progress(raw.replace(Regex("""^[Oo](?=\s*/\s*[1-9][0-9]*$)"""),"0")).singleOrNull()
        }
        fun title(n:JSONObject) = n.optString("text").replace(
            Regex("""\s+(?:[A-Za-z]\s+)?[0-9]{1,3}(?:g|d)\s+[0-9]{1,2}(?:sa|h)\s*$""",RegexOption.IGNORE_CASE),"")
        val old=readable(before); val fresh=readable(after)
        // The seasonal login pane has no separate task-tab rail. A gold-to-gray transition
        // proves only that the bulk control disabled, not what the account received.
        val a=selected(old)
        val b=selected(fresh)
        if(a==null && b==null){
            val caption=bulk.optString("text")
            if(old.count {FreeRewardGuard.bulkClaimCaption(it.optString("text"))}!=1 ||
                fresh.count {FreeRewardGuard.bulkClaimCaption(it.optString("text"))}!=1) return false
            val gray=fresh.singleOrNull {it.optString("rewardButtonTone")=="gray" &&
                FreeRewardGuard.bulkClaimCaption(it.optString("text")) &&
                OcrCaptionIdentity.similar(it.optString("text"),caption) && samePosition(it,bulk)} ?: return false
            if(gray.getJSONArray("bounds").optInt(1)<h*.80) return false
            val rights=w*.61
            fun normalized(n:JSONObject)=com.universal.agent.routine.fold(n.optString("text")).replace('ı','i')
            fun header(list:List<JSONObject>)=list.singleOrNull { n ->
                val box=n.getJSONArray("bounds")
                box.optInt(0)>=rights && box.optInt(1)<h*.23 &&
                    normalized(n) in setOf("ucretsiz oduller","free rewards")
            }
            val priorHeader=header(old)?:return false
            val nextHeader=header(fresh)?:return false
            if(!samePosition(priorHeader,nextHeader) || normalized(priorHeader)!=normalized(nextHeader)) return false
            fun loginFooter(list:List<JSONObject>)=list.singleOrNull { n ->
                val box=n.getJSONArray("bounds"); val text=normalized(n)
                box.optInt(0) in (w*.20).toInt()..(w*.54).toInt() && box.optInt(1)>h*.86 &&
                    (text.contains("her gun giris yap") || text.contains("log in every day"))
            }
            val x=loginFooter(old)?:return false
            val y=loginFooter(fresh)?:return false
            if(!samePosition(x,y) || !OcrCaptionIdentity.similar(x.optString("text"),y.optString("text"))) return false
            fun titles(list:List<JSONObject>)=list.filter { n ->
                val box=n.getJSONArray("bounds"); val text=normalized(n)
                box.optInt(0)>=rights && box.optInt(1)>h*.18 && box.optInt(3)<h*.83 &&
                    (text.contains("boyunca giris yap") || text.contains("log in for"))
            }.map(::normalized).toSet()
            val priorTitles=titles(old)
            val freshTitles=titles(fresh)
            val priorCounters=counters(old)
            val currentCounters=counters(fresh)
            return priorTitles.size>=2 && freshTitles.size>=2 && (priorTitles-freshTitles).size>=2 &&
                (freshTitles-priorTitles).size>=2 && priorCounters.count {it.complete}>=2 &&
                currentCounters.count {it.current<it.required}>=2
        }
        if(a==null || b==null) return false
        if(a.optString("rewardTaskTab")!=b.optString("rewardTaskTab") || !samePosition(a,b)) return false
        val oldCounters=counters(old); val newCounters=counters(fresh)
        val remainingBulk=fresh.filter { FreeRewardGuard.bulkClaimCaption(it.optString("text")) }
        if(remainingBulk.isNotEmpty()) {
            // Some task tabs replace completed rows and gray the original button. Continue inspection
            // only when the same tab and its neighboring tab remain, and counters positively change.
            // This does not establish what was granted.
            val gray=remainingBulk.singleOrNull {
                it.optString("rewardButtonTone")=="gray" && samePosition(it,bulk) &&
                    OcrCaptionIdentity.similar(it.optString("text"),bulk.optString("text"))
            }?:return false
            if(gray.getJSONArray("bounds").optInt(1)<h*.80 ||
                old.count {FreeRewardGuard.bulkClaimCaption(it.optString("text"))}!=1 ||
                oldCounters.count {it.complete}<2 || newCounters.any {it.complete} ||
                newCounters.count {it.current<it.required} < 2) return false
            fun sibling(rows:List<JSONObject>)=rows.singleOrNull {
                it.optString("rewardTabState")=="other" && it.optString("rewardTaskTab").isNotBlank() &&
                    it.getJSONArray("bounds").optInt(0)>=w*.48 && centerY(it)<h*.24
            }
            val oldSibling=sibling(old)?:return false
            val freshSibling=sibling(fresh)?:return false
            if(oldSibling.optString("rewardTaskTab")!=freshSibling.optString("rewardTaskTab") ||
                !samePosition(oldSibling,freshSibling)) return false
            fun captions(list:List<JSONObject>)=list.filter {
                val bounds=it.getJSONArray("bounds")
                bounds.optInt(0)>=w*.55 && bounds.optInt(1)>h*.19 && bounds.optInt(3)<h*.82 &&
                    it.optString("text").count(Char::isLetter)>=8
            }.map {com.universal.agent.routine.fold(it.optString("text")).replace('ı','i').trimEnd('.','!')}.toSet()
            val prior=captions(old); val current=captions(fresh)
            return (prior intersect current).isNotEmpty() && (prior-current).size>=2 && (current-prior).size>=2
        }
        if(oldCounters.none {it.complete} || newCounters.any {it.complete} || newCounters.count {!it.complete}<2) return false
        // Reject a page change, loading frame, or simple OCR dropout. Require the same left-side
        // event title and at least two surviving task captions from the right-side list.
        return old.any { x ->
            val box=x.getJSONArray("bounds")
            box.optInt(0) in (w*.26).toInt()..(w*.55).toInt() && box.optInt(1)<h*.16 &&
                x.optString("text").count(Char::isLetter)>=10 && fresh.any { y ->
                    samePosition(x,y) && OcrCaptionIdentity.similar(title(x),title(y))
                }
        } && old.count { x ->
            val box=x.getJSONArray("bounds")
            box.optInt(0)>=w*.55 && box.optInt(1)>h*.16 && box.optInt(3)<h*.77 &&
                x.optString("text").count(Char::isLetter)>=12 && fresh.any { y ->
                    kotlin.math.abs(box.optInt(0)-y.getJSONArray("bounds").optInt(0))<=w*.02 &&
                        OcrCaptionIdentity.similar(x.optString("text"),y.optString("text"))
                }
        }>=2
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
