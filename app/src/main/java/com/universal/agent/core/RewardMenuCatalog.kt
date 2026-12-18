package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/** Conservative observed sidebar paragraphs, not inferred claim controls or eligibility. */
object RewardMenuCatalog {
    fun groupKey(screen:JSONObject):String? {
        if(entries(screen).isEmpty()) return null
        val nodes=screen.getJSONArray("nodes");val w=screen.optInt("width");val h=screen.optInt("height")
        val titles=(0 until nodes.length()).map {nodes.getJSONObject(it)}.filter {n->
            val b=n.optJSONArray("bounds")
            n.optString("source")=="ocr" && n.optString("text").any(Char::isLetter) && b!=null &&
                b.getInt(0) in (w*.1).toInt()..(w*.4).toInt() && b.getInt(1)<h*.075 && n.optString("text").length in 4..80
        }
        val title=titles.minByOrNull {it.getJSONArray("bounds").getInt(0)}?.optString("text") ?: return null
        val folded=java.text.Normalizer.normalize(title.lowercase(java.util.Locale.ROOT),java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"),"").replace('ı','i').replace(Regex("[^a-z0-9]"),"")
        val heading=if(folded in setOf("10yildonumu","1oyildonumu")) "10yildonumu" else title.lowercase(java.util.Locale.ROOT)
        return screen.optString("package")+"/"+screen.optInt("windowId")+"/"+heading
    }
    fun sameViewport(before:JSONObject,after:JSONObject):Boolean {
        if(before.optString("package")!=after.optString("package") || before.optInt("windowId")!=after.optInt("windowId")) return false
        val a=entries(before);val b=entries(after)
        if(a.size<3 || a.size!=b.size) return false
        return a.count {old->b.any {fresh->
            OcrCaptionIdentity.similar(old.optString("text"),fresh.optString("text")) &&
                kotlin.math.abs(old.getJSONArray("bounds").getInt(1)-fresh.getJSONArray("bounds").getInt(1))<=12
        }}>=kotlin.math.ceil(a.size*.8).toInt()
    }
    fun entries(screen:JSONObject):List<JSONObject> {
        if(RewardPanelLayout.bounds(screen)!=null || RewardMemoryCard.foreground(screen)) return emptyList()
        return sidebarEntries(screen)
    }
    internal fun sidebarEntries(screen:JSONObject):List<JSONObject> {
        if(screen.optString("observationMode")!="on-device OCR" || RewardMailTabs.entries(screen).isNotEmpty()) return emptyList()
        val w=screen.optInt("width");val h=screen.optInt("height")
        if(w<=0 || h<=0) return emptyList()
        val nodes=screen.getJSONArray("nodes")
        val rows=(0 until nodes.length()).map {nodes.getJSONObject(it)}
        // The vertical collection shortcuts include premium supply. Never browse them
        // as an ordinary event sidebar, even when a frame misses the chest artwork.
        if(screen.optString("package")=="com.mobile.legends" && rows.any {it.has("dailySurpriseBadge") ||
                RewardShopLayout.label(it) in setOf("gunluk surpriz","daily surprise")}) return emptyList()
        if(rows.any {it.optBoolean("password") || it.optBoolean("editable")}) return emptyList()
        // A protected button still contributes to the visible list geometry.
        // The navigation guard applies separately to every proposed entry.
        val candidates=rows.filter {n->
            val b=n.optJSONArray("bounds")
            n.optString("source")=="ocr" && n.optInt("ocrLineCount")>=2 &&
                !n.optBoolean("focusedLocalText") && !n.optBoolean("password") && !n.optBoolean("editable") &&
                n.optString("text").length in 8..140 && b!=null && b.getInt(0)<w*.3 &&
                b.getInt(2)-b.getInt(0)<w*.32 && b.getInt(1)>h*.08 && b.getInt(3)<h*.98
        }
        val aligned=candidates.maxByOrNull {a->candidates.count {b->abs(a.getJSONArray("bounds").getInt(0)-b.getJSONArray("bounds").getInt(0))<w*.008}} ?: return emptyList()
        val left=aligned.getJSONArray("bounds").getInt(0)
        val column=candidates.filter {abs(it.getJSONArray("bounds").getInt(0)-left)<w*.008}.sortedBy {it.getJSONArray("bounds").getInt(1)}
        if(column.size<2) return emptyList()
        val single=rows.filter {n->
            val b=n.optJSONArray("bounds")
            n.optString("source")=="ocr" && !n.optBoolean("focusedLocalText") &&
                !n.optBoolean("password") && !n.optBoolean("editable") &&
                n.optString("text").length in 5..140 && n.optInt("ocrLineCount")==1 && b!=null &&
                abs(b.getInt(0)-left)<w*.008 && b.getInt(2)-b.getInt(0)<w*.32 &&
                b.getInt(1)>h*.08 && b.getInt(3)<h*.98 &&
                // The news sidebar can expose a clipped tail of the preceding row beneath the header.
                // An explicitly unmarked fragment is not a new row. Keep marked and unreadable cases.
                !(screen.optString("package")=="com.mobile.legends" && screen.optBoolean("rewardTextOnly") &&
                    n.opt("attentionBadge")==false && b.getInt(3)<=h*.13 && b.getInt(3)-b.getInt(1)<h*.03) &&
                !n.optString("text").matches(Regex("[\\d\\s.,/%]+")) && column.none {other->
                    val q=other.getJSONArray("bounds");b.getInt(1)>=q.getInt(1)-h*.035 && b.getInt(3)<=q.getInt(3)+h*.035
                }
        }
        val entries=(column+single).sortedBy {it.getJSONArray("bounds").getInt(1)}
        fun spansMenu(items:List<JSONObject>):Boolean =
            items.last().getJSONArray("bounds").getInt(1)-items.first().getJSONArray("bounds").getInt(1)>=h*.3
        val mixedMlbbSidebar=screen.optString("package")=="com.mobile.legends" && left in (w*.07).toInt()..(w*.20).toInt() &&
            entries.size>=4 && spansMenu(entries)
        if(!mixedMlbbSidebar && (column.size<3 || !spansMenu(column))) return emptyList()
        if(entries.count {!it.optBoolean("excludedFromRewardScope")}<2) return emptyList()
        return entries
    }
}
