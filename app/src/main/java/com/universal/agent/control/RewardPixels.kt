package com.universal.agent.control

import com.universal.agent.core.RewardMenuCatalog
import com.universal.agent.core.RewardMailTabs
import com.universal.agent.core.RewardTaskRows
import com.universal.agent.core.OcrCaptionIdentity
import org.json.JSONArray
import org.json.JSONObject

/** Current local pixels only. Attention/colour hints never assert native enabled state or a receipt. */
object RewardPixels {
    private fun fold(s:String)=java.text.Normalizer.normalize(s.lowercase(java.util.Locale.ROOT),java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"),"").replace('ı','i').trim()
    private val bulk=setOf("hepsini al","hepsini ai","tumunu al","claim all","collect all")
    private val lobbyLabels=setOf("etkinlikler","events","gunluk oduller","daily rewards","gorevler","tasks",
        "gelen kutusu","inbox","posta","mail","magaza","shop")
    val taskTabs=setOf("duzenli gorevler","mucadele gorevleri","gunluk gorevler","haftalik gorevler","giris gorevleri","mac gorevleri",
        "standart gorevler","birikmeli gorevler","standard tasks","cumulative tasks",
        "regular tasks","challenge tasks","daily tasks","weekly tasks","login tasks","match tasks")
    fun annotate(width:Int,height:Int,pixels:IntArray,nodes:JSONArray,readRewardCategories:Boolean=false) {
        require(width>0 && height>0 && pixels.size==width*height)
        for(i in 0 until nodes.length()) {
            val n=nodes.getJSONObject(i);val b=n.optJSONArray("bounds") ?: continue
            if(n.optString("source")!="ocr" || n.optBoolean("focusedLocalText")) continue
            val label=fold(n.optString("text"))
            val provedRoute=fold(n.optString("rewardLobbyRoute"))
            if(label in taskTabs || label in lobbyLabels || readRewardCategories && provedRoute in lobbyLabels) {
                n.put("attentionBadge",redBadge(width,height,pixels,b,sidebar=false))
            }
            if(label !in bulk && label !in taskTabs) continue
            val tone=tone(width,height,pixels,b)
            if(label in bulk) n.put("rewardButtonTone",tone)
            if(label in taskTabs && tone in setOf("gold","purple","cyan")) {
                n.put("rewardTabTone",tone).put("rewardTabState",if(tone=="purple") "other" else "selected")
            }
        }
        annotatePairedTab(width,height,nodes)
        for(i in 0 until nodes.length()) {
            val n=nodes.getJSONObject(i)
            if(n.optString("source")=="ocr" && n.optString("rewardTaskTab") in taskTabs && !n.has("attentionBadge"))
                n.optJSONArray("bounds")?.let {n.put("attentionBadge",redBadge(width,height,pixels,it,sidebar=false))}
        }
        annotateEarnedFraction(width,height,pixels,nodes)
        val screen=JSONObject().put("width",width).put("height",height).put("nodes",nodes).put("observationMode","on-device OCR")
        // Use the same mixed-line sidebar rules as navigation, only for full MLBB frames.
        if(readRewardCategories) {
            screen.put("package","com.mobile.legends")
            if(com.universal.agent.core.RewardShopLayout.openDraws(screen))
                for(n in com.universal.agent.core.RewardShopLayout.drawNavigation(screen)) {
                    val b=n.optJSONArray("bounds") ?: continue
                    n.put("attentionBadge",redBadge(width,height,pixels,b))
                }
        }
        for(n in RewardMenuCatalog.entries(screen)) {
            val b=n.getJSONArray("bounds")
            n.put("attentionBadge",redBadge(width,height,pixels,b))
        }
        if(RewardMailTabs.compensationDetail(screen)) {
            for(n in rowsForMailClaim(nodes)) n.optJSONArray("bounds")?.let {
                n.put("rewardButtonTone",tone(width,height,pixels,it))
            }
        }
        for(n in RewardMailTabs.entries(screen)) {
            val b=n.getJSONArray("bounds")
            n.put("attentionBadge",redBadge(width,height,pixels,b))
            val left=(b.optInt(0)-width*.028).toInt().coerceAtLeast(0)
            val right=(b.optInt(2)+width*.026).toInt().coerceAtMost(width)
            val top=(b.optInt(1)-height*.019).toInt().coerceAtLeast(0)
            val bottom=(b.optInt(3)+height*.018).toInt().coerceAtMost(height)
            var samples=0; var highlight=0
            for (y in top until bottom step 2) for(x in left until right step 2) {
                val pixel=pixels[y*width+x]
                val r=pixel shr 16 and 255; val g=pixel shr 8 and 255; val blue=pixel and 255
                samples++
                if(g>152 && blue>177 && blue-r>40 && g-r>23) highlight++
            }
            if(samples>0 && highlight>samples*.25) n.put("rewardTabState","selected")
        }
    }
    private fun rowsForMailClaim(nodes:JSONArray)=(0 until nodes.length()).map(nodes::getJSONObject).filter {
        it.optString("source")=="ocr" && fold(it.optString("text")) in setOf("al","claim")
    }
    private fun annotatePairedTab(width:Int,height:Int,nodes:JSONArray) {
        val headers=(0 until nodes.length()).map(nodes::getJSONObject).filter {row ->
            val b=row.optJSONArray("bounds")
            row.optString("source")=="ocr" && !row.optBoolean("focusedLocalText") && b!=null &&
                b.optInt(0)>width*.50 && b.optInt(1)<height*.32 && b.optInt(3)>height*.07
        }
        val selected=headers.singleOrNull {it.optString("rewardTabState")=="selected"} ?: return
        val selectedBounds=selected.getJSONArray("bounds")
        val role=fold(selected.optString("text"))
        val alternatives=headers.mapNotNull {row ->
            if(row===selected || row.optString("rewardTabState")=="selected") return@mapNotNull null
            val bounds=row.getJSONArray("bounds")
            if(kotlin.math.abs(bounds.optInt(1)-selectedBounds.optInt(1))>height*.035 ||
                (bounds.optInt(0)<selectedBounds.optInt(2) && selectedBounds.optInt(0)<bounds.optInt(2))) return@mapNotNull null
            val label=fold(row.optString("text"))
            val match=taskTabs.singleOrNull {it!=role && OcrCaptionIdentity.similar(label,it)} ?: return@mapNotNull null
            row to match
        }
        alternatives.singleOrNull()?.let {(row,canonical)->
            selected.put("rewardTaskTab",role)
            row.put("rewardTaskTab",canonical).put("rewardTabState","other")
        }
    }
    private fun annotateEarnedFraction(w:Int,h:Int,pixels:IntArray,nodes:JSONArray) {
        val rows=(0 until nodes.length()).map(nodes::getJSONObject)
        val bulkButton=rows.singleOrNull {fold(it.optString("text")) in bulk && it.optString("rewardButtonTone")=="gold"} ?: return
        val bulkBounds=bulkButton.getJSONArray("bounds")
        val counterLane=rows.filter {node->
            val b=node.optJSONArray("bounds")
            node.optString("source")=="ocr" && b!=null && b.optInt(0)>w*.88 &&
                b.optInt(1)>h*.13 && b.optInt(3)<bulkBounds.optInt(1)-h*.1
        }
        val counters=counterLane.filter {it.optString("text").trim().matches(Regex("[0-9]+\\s*/\\s*[0-9]+"))}
        if(counters.isEmpty()) return
        val blurredSlash=counterLane.singleOrNull {node->
            val value=node.optString("text").trim()
            value.length==3 && value[0] in '1'..'9' && value[0]==value[2] && value[1]=='1'
        } ?: return
        val b=blurredSlash.getJSONArray("bounds")
        val center=(b.optInt(0)+b.optInt(2))/2
        val y=(b.optInt(1)+b.optInt(3))/2
        fun aligned(node:JSONObject)=kotlin.math.abs(node.getJSONArray("bounds").optInt(2)-b.optInt(2))<w*.015
        val intact=counters.count(::aligned)
        if(intact==0) return
        var samples=0; var amber=0;var yellow=0;var purple=0
        for(py in (y+h*.075).toInt() until minOf(h,(y+h*.135).toInt()) step 2) {
            for(px in (center-w*.016).toInt() until minOf(w,(center+w*.016).toInt()) step 2) {
                val p=pixels[py*w+px]
                val r=p shr 16 and 255; val g=p shr 8 and 255; val blue=p and 255
                samples++
                if(r>=200 && g in 92..216 && blue<110 && r>g*1.12) amber++
                if(r>190 && g>155 && blue<110) yellow++
                if(blue>155 && blue>r*1.2 && blue>g*1.2) purple++
            }
        }
        if(samples==0) return
        val digit=blurredSlash.optString("text").trim().first()
        // Some task skins show a yellow gift on a purple tile. Two of three slashes
        // may read as "1". Require an intact sibling, sequential tiers and the gift badge.
        val markedGift=yellow>samples*.17 && purple>samples*.06 &&
            rows.count {it.optString("rewardTabState")=="selected" && fold(it.optString("text")) in taskTabs}==1 &&
            redBadge(w,h,pixels,JSONArray(listOf(b.optInt(0),y+(h*.095).toInt(),b.optInt(2),y+(h*.14).toInt())),sidebar=false) &&
            sequentialTiers(counterLane.filter(::aligned),blurredSlash,digit,h)
        if((intact>=2 && amber>samples*.27) || markedGift) {
            blurredSlash.put("rewardProgressCounter","$digit/$digit")
        }
    }
    private fun sequentialTiers(lane:List<JSONObject>,first:JSONObject,digit:Char,h:Int):Boolean {
        val rows=lane.sortedBy {it.getJSONArray("bounds").getInt(1)}.take(3)
        if(rows.size!=3 || rows.first()!==first) return false
        val gaps=rows.map {it.getJSONArray("bounds").getInt(1)}.zipWithNext {a,b->b-a}
        if(gaps.first()<h*.12 || kotlin.math.abs(gaps.first()-gaps.last())>h*.025) return false
        val labels=rows.map {it.optString("text").filterNot(Char::isWhitespace)}
        return labels.any {'/' in it} && labels.withIndex().all { (index,value) ->
            val tier=digit.digitToInt()+index
            value=="$digit/$tier" || value=="${digit}1$tier"
        }
    }
    fun tone(w:Int,h:Int,pixels:IntArray,b:JSONArray):String {
        val left=(b.getInt(0)-w*.025).toInt().coerceIn(0,w-1);val right=(b.getInt(2)+w*.025).toInt().coerceIn(left+1,w)
        val top=(b.getInt(1)-h*.018).toInt().coerceIn(0,h-1);val bottom=(b.getInt(3)+h*.018).toInt().coerceIn(top+1,h)
        var count=0;var gold=0;var gray=0;var purple=0;var cyan=0
        for(y in top until bottom step 2) for(x in left until right step 2) {
            val p=pixels[y*w+x];val r=(p ushr 16) and 255;val g=(p ushr 8) and 255;val blue=p and 255;count++
            if(r>=180 && g>=145 && blue<170 && r>blue*1.2 && g>blue*1.1) gold++
            if(minOf(r,g,blue)>=140 && maxOf(r,g,blue)-minOf(r,g,blue)<30) gray++
            if(blue>140 && blue>r*1.2 && blue>g*1.2) purple++
            if(g>=155 && blue>=150 && r<110 && g>r*1.3 && blue>r*1.4) cyan++
        }
        return when {gold>count*.25->"gold";gray>count*.35->"gray";purple>count*.25->"purple";cyan>count*.25->"cyan";else->"unknown"}
    }
    internal fun redBadge(w:Int,h:Int,pixels:IntArray,b:JSONArray,sidebar:Boolean=true):Boolean {
        // Sidebar badges are aligned alongside OCR text; lobby icons and inner tabs
        // can be anywhere. For those, use only a small region above the right edge.
        val left=(if(sidebar) b.getInt(0) else b.getInt(2)-(w*.025).toInt()).coerceIn(0,w-1)
        val right=(if(sidebar) minOf((w*.32).toInt(),b.getInt(2)+(w*.08).toInt())
            else b.getInt(2)+(w*.023).toInt()).coerceIn(left+1,w)
        val top=(b.getInt(1)-h*(if(sidebar) .04 else .07)).toInt().coerceIn(0,h-1)
        val bottom=(b.getInt(1)+h*.018).toInt().coerceIn(top+1,h)
        val rw=right-left;val rh=bottom-top;val mask=BooleanArray(rw*rh)
        for(y in 0 until rh) for(x in 0 until rw) {
            val p=pixels[(y+top)*w+x+left];val r=(p ushr 16) and 255;val g=(p ushr 8) and 255;val blue=p and 255
            mask[y*rw+x]=r>=180 && r>g*1.5 && r>blue*1.25 && g<150
        }
        val queue=IntArray(mask.size)
        for(start in mask.indices) {
            if(!mask[start]) continue
            var head=0;var tail=1;queue[0]=start;mask[start]=false
            var l=rw;var t=rh;var r=0;var d=0
            while(head<tail) {
                val i=queue[head++];val x=i%rw;val y=i/rw
                l=minOf(l,x);r=maxOf(r,x);t=minOf(t,y);d=maxOf(d,y)
                for(k in 0..3) {
                    val dx=if(k==0) -1 else if(k==1) 1 else 0
                    val dy=if(k==2) -1 else if(k==3) 1 else 0
                    val nx=x+dx;val ny=y+dy
                    if(nx in 0 until rw && ny in 0 until rh && mask[ny*rw+nx]) {mask[ny*rw+nx]=false;queue[tail++]=ny*rw+nx}
                }
            }
            val bw=r-l+1;val bh=d-t+1
            if(minOf(bw,bh)>=w*.0025 && maxOf(bw,bh)<=w*.016 && bw.toDouble()/bh in .65..1.5 && tail.toDouble()/(bw*bh)>=.45) return true
        }
        return false
    }
}
