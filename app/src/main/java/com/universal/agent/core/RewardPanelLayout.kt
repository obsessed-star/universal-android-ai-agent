package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject

/** Text-derived exclusion boundary for a task drawer; never a tap coordinate or success proof. */
object RewardPanelLayout {
    private fun text(n:JSONObject)=java.text.Normalizer.normalize(n.optString("text").lowercase(java.util.Locale.ROOT),java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"),"").replace('ı','i').trim()

    fun selectedPointTab(screen:JSONObject):String? {
        val array=screen.optJSONArray("nodes") ?: return null
        val tabs=(0 until array.length()).map(array::getJSONObject).filter {node ->
            val b=node.optJSONArray("bounds") ?: return@filter false
            text(node) in RewardTaskRows.pointTaskTabs && b.optInt(0)>screen.optInt("width")*.5 &&
                b.optInt(1) in 0..(screen.optInt("height")*.2).toInt()
        }
        if(tabs.map(::text).distinct().size!=2 || tabs.size!=2) return null
        return tabs.singleOrNull {it.optString("rewardTabState")=="selected"}?.let(::text)
    }

    fun bounds(screen:JSONObject):JSONArray? {
        val array=screen.optJSONArray("nodes") ?: return null
        val nodes=(0 until array.length()).map {array.getJSONObject(it)}.filterNot {it.optBoolean("focusedLocalText") || it.optBoolean("password") || it.optBoolean("editable")}
        val bulkNode=nodes.singleOrNull {FreeRewardGuard.bulkClaimCaption(text(it))}
        val pointTab=selectedPointTab(screen)
        if(bulkNode==null && pointTab==null) return null
        // Login/match tabs can be an inline event pane; they do not establish a modal drawer.
        val drawerTabs=com.universal.agent.control.RewardPixels.taskTabs-setOf("giris gorevleri","mac gorevleri","login tasks","match tasks")
        val headers=nodes.filter {text(it) in drawerTabs && it.optJSONArray("bounds")!=null}
        val width=screen.optInt("width");val height=screen.optInt("height")
        if(width<=0 || height<=0) return null
        val cyanInline=headers.any {it.optString("rewardTabTone")=="cyan"} &&
            headers.none {it.optString("rewardTabTone") in setOf("gold","purple")}
        // A proven paired point drawer can cover a milestone strip; the strip is then background.
        if(pointTab==null && bulkNode!=null && headers.isNotEmpty() && (cyanInline || RewardTaskRows.hasMilestoneStrip(screen,bulkNode)) &&
            RewardMenuCatalog.sidebarEntries(screen).size>=3) return null
        if(headers.isEmpty()) {
            // Some task drawers have no heading: require multiple separate right-side
            // requirement counters AND a lower-right bulk control. Counters are never claims.
            val bulk=bulkNode?.optJSONArray("bounds") ?: return null
            if(bulk.getInt(0)<width*.65 || bulk.getInt(1)<height*.75) return null
            val counters=nodes.filter {n->val b=n.optJSONArray("bounds")
                b!=null && b.getInt(0)>width*.58 && b.getInt(1)>height*.1 && b.getInt(3)<height*.8 &&
                    Regex("(?:gunluk|daily|ozel|special)\\s+[0-9o]+\\s*/\\s*[0-9]+").containsMatchIn(text(n))}
            if(counters.size>=2 && counters.maxOf {it.getJSONArray("bounds").getInt(1)}-
                counters.minOf {it.getJSONArray("bounds").getInt(1)}>=height*.12) {
                val first=counters.minOf {it.getJSONArray("bounds").getInt(0)}
                return JSONArray(listOf((first-width*.12).toInt(),0,width,height))
            }
            // A separate Daily badge can sit next to each task rather than containing its counter.
            if(nodes.any {text(it) in com.universal.agent.control.RewardPixels.taskTabs} ||
                RewardTaskRows.inlineProgress(screen,bulkNode).isEmpty()) return null
            val dailyBadges=nodes.mapNotNull {node->
                node.optJSONArray("bounds")?.takeIf {text(node) in setOf("gunluk","daily") &&
                    it.optInt(0)>width*.82 && it.optInt(1)>height*.12 && it.optInt(3)<height*.7}
            }
            if(dailyBadges.size<2 || dailyBadges.maxOf {it.optInt(1)}-dailyBadges.minOf {it.optInt(1)}<height*.12) return null
            val taskRows=nodes.mapNotNull {node->
                node.optJSONArray("bounds")?.takeIf {it.optInt(0)>width*.55 && it.optInt(3)<height*.7 &&
                    RewardTaskRows.progress(text(node)).size==1}
            }
            val first=taskRows.minOfOrNull {it.optInt(0)} ?: return null
            return JSONArray(listOf((first-width*.035).toInt(),0,width,height))
        }
        val first=headers.minOf {it.getJSONArray("bounds").getInt(0)}
        if(first<width*.45) return null // No reliable side-drawer boundary.
        return JSONArray(listOf((first-width*.12).toInt().coerceAtLeast(0),0,width,height))
    }
    fun inside(bounds:JSONArray?,x:Int,y:Int)=bounds==null || (x in bounds.getInt(0)..bounds.getInt(2) && y in bounds.getInt(1)..bounds.getInt(3))
}
