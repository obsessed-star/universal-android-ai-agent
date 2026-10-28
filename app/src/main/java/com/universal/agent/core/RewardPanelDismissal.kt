package com.universal.agent.core

import org.json.JSONObject
import kotlin.math.abs

/** Local backdrop-dismiss navigation, never a claim target or a fabricated UI node. */
object RewardPanelDismissal {
    data class Point(val x:Int,val y:Int)
    fun candidate(goal:String,screen:JSONObject):Point? = candidates(goal,screen).firstOrNull()
    fun candidates(goal:String,screen:JSONObject):List<Point> {
        if(!TaskMemory.requiresRewardCoverage(goal) || screen.optString("observationMode")!="on-device OCR" ||
            FreeRewardGuard.restrictedScene(goal,screen)!=null || GameInterruptionDismissal.foregroundInvitation(screen)) return emptyList()
        val panel=RewardPanelLayout.bounds(screen) ?: return emptyList()
        val nodes=screen.optJSONArray("nodes") ?: return emptyList()
        val rows=(0 until nodes.length()).map {nodes.getJSONObject(it)}
        if(rows.any {it.optBoolean("password") || it.optBoolean("editable") ||
            Regex("emin misiniz|onayla|confirm|tebrikler|yeni emoji|reward preview",RegexOption.IGNORE_CASE).containsMatchIn(it.optString("text"))}) return emptyList()
        val w=screen.optInt("width");val h=screen.optInt("height");val edge=panel.getInt(0)
        if(w<=0 || h<=0 || edge !in (w*.45).toInt()..(w*.8).toInt()) return emptyList()
        // Stay clear of sidebar columns, corner icons, bottom tiers and the drawer.
        // Every point is derived from the current drawer and checked for visible controls/text.
        val margin=maxOf(24,(w*.015).toInt())
        val points=mutableListOf<Point>()
        for(xFraction in listOf(.70,.76,.64)) for(yFraction in listOf(.42,.50,.35,.58)) {
            val x=(edge*xFraction).toInt();val y=(h*yFraction).toInt()
            if(x<w*.33 || x+margin>=edge) continue
            val occupied=rows.any {n->
                val b=n.optJSONArray("bounds")
                val control=n.optBoolean("clickable") || n.optBoolean("checkable") || n.optBoolean("scrollable") ||
                    n.optString("text").isNotBlank() || (n.optString("description").isNotBlank() && b!=null &&
                    (b.getInt(2)-b.getInt(0))<w*.8)
                b!=null && control && x in (b.getInt(0)-margin)..(b.getInt(2)+margin) &&
                    y in (b.getInt(1)-margin)..(b.getInt(3)+margin)
            }
            if(!occupied) points.add(Point(x,y))
        }
        return points
    }
    fun sameCandidate(goal:String,before:JSONObject,after:JSONObject,point:Point):Boolean {
        if(before.optString("package")!=after.optString("package") || before.optInt("windowId",-1)!=after.optInt("windowId",-1) ||
            before.optInt("width")!=after.optInt("width") || before.optInt("height")!=after.optInt("height")) return false
        return candidates(goal,after).any {current->abs(current.x-point.x)<=8 && abs(current.y-point.y)<=8}
    }
    fun verifiedClosed(before:JSONObject,after:JSONObject):Boolean =
        before.optString("package")==after.optString("package") && before.optInt("windowId",-1)==after.optInt("windowId",-1) &&
            after.optString("observationMode")=="on-device OCR" && RewardPanelLayout.bounds(before)!=null &&
            RewardPanelLayout.bounds(after)==null && RewardMenuCatalog.entries(after).size>=3
}
