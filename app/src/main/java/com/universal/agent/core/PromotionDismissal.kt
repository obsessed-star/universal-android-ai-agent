package com.universal.agent.core

import java.text.Normalizer
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** Close only a locally observed MLBB announcement, not its Go or dimmed background menus. */
object PromotionDismissal {
    private val promotionalActions=setOf("go", "git", "enter", "takip", "takip et", "follow", "learn more", "daha fazla")
    private val promotionalCaption=Regex(
        """\b(?:sinematik\s+tanitimi|resmi\s+fragman|canli\s+yayin\s+zamani|canli\s+yayini\s+program\s+listesi|cinematic\s+(?:trailer|teaser)|official\s+trailer|livestream\s+schedule)\b"""
    )
    private fun isPromotionCaption(text:String):Boolean {
        if(OcrCaptionIdentity.similar(text,"Şimdi Oyunda")) return true
        val folded=Normalizer.normalize(text.lowercase(Locale.ROOT),Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"),"").replace('ı','i')
        return promotionalCaption.containsMatchIn(folded)
    }

    fun announcement(nodes:JSONArray,width:Int,height:Int):Boolean {
        val rows=(0 until nodes.length()).map {nodes.getJSONObject(it)}
        if(width<=0 || height<=0 || rows.any {it.optBoolean("password") || it.optBoolean("editable")}) return false
        if(membershipOffer(nodes,width,height)!=null || luckyStarOffer(nodes,width,height)) return true
        val roots = listOf("Mağaza", "Etkinlikler")
        val rootsSeen = roots.count { root -> rows.any { node ->
            OcrCaptionIdentity.similar(node.optString("text"), root) &&
                node.optJSONArray("bounds")?.optInt(0, width)?.let { it < width * .2 } == true
        } }
        if (rootsSeen == 0) return false

        // This second launch announcement can sit over both lobby routes after another modal closes.
        // A close button is not required to block the background; dismissal still requires the pixel-proven X.
        fun membershipPromo(x:ClosedFloatingPointRange<Double>, y:ClosedFloatingPointRange<Double>,
            minWidth:Double, match:(String)->Boolean) = rows.any { node ->
            val b=node.optJSONArray("bounds") ?: return@any false
            node.optString("source")=="ocr" && !node.optBoolean("focusedLocalText") &&
                (b.optInt(0)+b.optInt(2))/(2.0*width) in x &&
                b.optInt(1)/height.toDouble() in y && b.optInt(2)-b.optInt(0)>=width*minWidth &&
                match(com.universal.agent.routine.fold(node.optString("text")).replace('ı','i'))
        }
        if(membershipPromo(.43.. .57,.13.. .22,.42) {it in setOf("yildiz uyelik sandigi","starlight membership chest","starlight chest")} &&
            membershipPromo(.42.. .59,.09.. .16,.18) {it in setOf("yildiz uyelik karti kazanma sansi","chance to win a starlight membership card")} &&
            membershipPromo(.38.. .62,.70.. .82,.13) {
                (it.contains("cekilis") && it.contains("uyelik karti garanti")) ||
                    (it.contains("draw") && it.contains("guaranteed") && it.contains("starlight"))
            }) return true

        // Some full-screen collection announcements use a centered CTA, unlike the
        // usual lower-right promo. The headline alone is not a modal classifier.
        if (rootsSeen == roots.size) {
            val collectionHeading = rows.any { node ->
                val b=node.optJSONArray("bounds") ?: return@any false
                val text=com.universal.agent.routine.fold(node.optString("text"))
                node.optString("source")=="ocr" && (b.optInt(0)+b.optInt(2))/2.0 in width*.42..width*.58 &&
                    b.optInt(2)-b.optInt(0) >= width*.42 &&
                    b.optInt(1) in (height*.10).toInt()..(height*.25).toInt() &&
                    b.optInt(3)-b.optInt(1) >= height*.045 &&
                    text.split(' ').any {it in setOf("koleksiyon","collection")} &&
                    text.count(Char::isLetter)>=14
            }
            val campaignBadges = rows.map { com.universal.agent.routine.fold(it.optString("text")) }
                .toSet().containsAll(setOf("collector","luckybox"))
            val centerAction = rows.any { node ->
                val b=node.optJSONArray("bounds") ?: return@any false
                com.universal.agent.routine.fold(node.optString("text")) in setOf("go","git") &&
                    (b.optInt(0)+b.optInt(2))/2.0 in width*.43..width*.57 &&
                    b.optInt(1) in (height*.72).toInt()..(height*.91).toInt() &&
                    b.optInt(2)-b.optInt(0) < width*.12
            }
            if(collectionHeading && campaignBadges && centerAction) return true
        }
        if (rootsSeen == roots.size && rows.any {n->val b=n.optJSONArray("bounds")
            isPromotionCaption(n.optString("text")) && b!=null &&
                b.getInt(0)>width*.2 && b.getInt(2)<width*.9 &&
                b.getInt(1)>height*.08 && b.getInt(3)-b.getInt(1)>height*.02
        }) return true
        // Full-bleed event art can omit "Now in game". The large title and
        // low, isolated CTA identify the overlay over both lobby roots.
        // OCR may miss an icon, so the close target still needs pixel evidence.
        val richTitle = rows.any { node ->
            val bounds = node.optJSONArray("bounds") ?: return@any false
            bounds.optInt(0) > width * .2 && bounds.optInt(2) < width * .86 &&
                bounds.optInt(1) in (height * .10).toInt()..(height * .87).toInt() &&
                bounds.optInt(2) - bounds.optInt(0) >= width * .23 &&
                bounds.optInt(3) - bounds.optInt(1) >= height * .055 &&
                node.optString("text").count(Char::isLetter) >= 8
        }
        val lowerAction = rows.any { node ->
            val bounds = node.optJSONArray("bounds") ?: return@any false
            node.optString("text").trim().lowercase(Locale.ROOT).replace("\u0307", "").trimEnd('!', '.') in promotionalActions &&
                bounds.optInt(0) > width * .65 && bounds.optInt(1) > height * .64
        }
        // Some pop-ups obscure a lobby caption. Their separate centered
        // heading above the artwork provides the missing structural cue.
        val centeredHeader = rows.any { node ->
            val bounds = node.optJSONArray("bounds") ?: return@any false
            (bounds.optInt(0) + bounds.optInt(2)) / 2 in (width * .43).toInt()..(width * .57).toInt() &&
                bounds.optInt(2) - bounds.optInt(0) >= width * .18 &&
                bounds.optInt(3) < height * .12 &&
                node.optString("text").count(Char::isLetter) >= 12
        }
        return richTitle && lowerAction && (rootsSeen == roots.size || centeredHeader)
    }

    /** Foreground Lucky Star pricing carousel. Never treats a discount card as a free claim. */
    internal fun luckyStarOffer(nodes:JSONArray,width:Int,height:Int):Boolean {
        if(width<=0 || height<=0) return false
        val rows=(0 until nodes.length()).map(nodes::getJSONObject)
        if(rows.any { it.optBoolean("password") || it.optBoolean("editable") }) return false
        fun clean(node:JSONObject)=com.universal.agent.routine.fold(node.optString("text")).replace('ı','i')
        fun screenOcr(n:JSONObject) = n.optString("source")=="ocr" &&
            !n.optBoolean("focusedLocalText") && n.optJSONArray("bounds")?.length()==4
        if(rows.none { n ->
            val b=n.optJSONArray("bounds")
            screenOcr(n) && b!=null && (b.optInt(0)+b.optInt(2))/(2.0*width) in .43.. .63 &&
                b.optInt(1) in (height*.035).toInt()..(height*.14).toInt() &&
                (clean(n).startsWith("super sansli yildiz") || clean(n).startsWith("super lucky star"))
        }) return false
        val cardXs=rows.filter { n ->
            val b=n.optJSONArray("bounds")
            screenOcr(n) && b!=null && b.optInt(0)>width*.19 && b.optInt(2)<width*.91 &&
                b.optInt(1) in (height*.20).toInt()..(height*.36).toInt() &&
                Regex("""%\s*[0-9]{2}\b|\b[0-9]{2}\s*%""").containsMatchIn(clean(n))
        }.map { it.getJSONArray("bounds").optInt(0) }.sorted()
        return cardXs.size>=3 && cardXs.last()-cardXs.first()>=width*.20 && rows.any { n ->
            val b=n.optJSONArray("bounds")
            screenOcr(n) && b!=null && b.optInt(1) in (height*.22).toInt()..(height*.43).toInt() &&
                Regex("""\b(?:indirim|dene|discount|try)\b""").containsMatchIn(clean(n))
        }
    }

    internal fun membershipOffer(nodes:JSONArray,width:Int,height:Int):String? {
        if(width<=0 || height<=0) return null
        val rows=(0 until nodes.length()).map(nodes::getJSONObject)
        val shop=JSONObject().put("package","com.mobile.legends").put("observationMode","on-device OCR")
            .put("width",width).put("height",height).put("nodes",nodes)
        if(!RewardShopLayout.storefront(shop)) return null
        val action=rows.singleOrNull {row->
            val b=row.optJSONArray("bounds")
            RewardShopLayout.label(row) in setOf("satin almaya git","go to purchase","purchase now") &&
                b!=null && b.optInt(0)>width*.30 && b.optInt(2)<width*.72 && b.optInt(1)>height*.62
        } ?: return null
        if(action.optString("id").isBlank()) return null
        return rows.firstOrNull {row->
            val b=row.optJSONArray("bounds")
            val caption=RewardShopLayout.label(row)
            (caption.contains("yildiz uyeligi etkinlestir") || caption.contains("activate starlight membership")) &&
                b!=null && b.optInt(0)>width*.22 && b.optInt(2)<width*.82 && b.optInt(3)<height*.23
        }?.optString("text")
    }
    fun headline(screen:JSONObject):String {
        val nodes=screen.optJSONArray("nodes") ?: return ""
        val w=screen.optInt("width");val h=screen.optInt("height")
        return (0 until nodes.length()).map {nodes.getJSONObject(it)}.filter {n->
            val b=n.optJSONArray("bounds")
            val text=n.optString("text")
            b!=null && !n.optBoolean("focusedLocalText") && !n.optBoolean("password") && !n.optBoolean("editable") &&
                b.getInt(0)>w*.2 && b.getInt(1)>h*.1 && b.getInt(1)<h*.9 && b.getInt(3)-b.getInt(1)>h*.03 &&
                text.count {it.isLetter()}>=8 && !isPromotionCaption(text)
        }.sortedByDescending {it.getJSONArray("bounds").getInt(3)-it.getJSONArray("bounds").getInt(1)}
            .firstOrNull()?.optString("text").orEmpty().trim().take(180)
    }
    fun candidate(screen:JSONObject):JSONObject? {
        if(screen.optString("package")!="com.mobile.legends" || GameInterruptionDismissal.foregroundInvitation(screen)) return null
        val nodes=screen.optJSONArray("nodes") ?: return null
        if(!announcement(nodes,screen.optInt("width"),screen.optInt("height"))) return null
        val node=(0 until nodes.length()).map {nodes.getJSONObject(it)}.singleOrNull {
            it.optString("id")=="shape.promotion-close" && it.optString("source")=="local-shape" &&
                it.optDouble("shapeScore")>=.82 && it.optBoolean("enabled",true)
        } ?: return null
        return JSONObject().put("id",node.getString("id"))
    }
}
