package com.universal.agent.core

import com.universal.agent.control.UiElements
import com.universal.agent.security.CheckoutGuard
import org.json.JSONObject
import java.util.Locale

/** Reward collection never authorizes purchases, recharge prerequisites or priced checkout controls. */
object FreeRewardGuard {
    /** Observed caption candidates for READ-ONLY recovery, never an automatic claim. */
    fun inspectionCandidates(goal:String,screen:JSONObject):org.json.JSONArray {
        val out=org.json.JSONArray()
        if(!rewardScope(goal)) return out
        val nodes=screen.optJSONArray("nodes") ?: return out
        for(i in 0 until nodes.length()) {
            val node=nodes.getJSONObject(i)
            if(node.optBoolean("editable") || node.optBoolean("password") || node.optString("id").isBlank()) continue
            val text=node.optString("text").ifBlank {node.optString("description")}
            if(canonical(text) !in setOf("ucretsiz","free","ucretsiz al","claim free","collect free")) continue
            if(rejection(goal,"tap",JSONObject().put("id",node.getString("id")),screen)!=null) continue
            out.put(JSONObject().put("id",node.getString("id")).put("label",text))
            if(out.length()>=6) break
        }
        return out
    }
    /** Mark observed controls before planning, not only after a forbidden selection. */
    fun annotate(goal:String,screen:JSONObject) {
        if(!rewardScope(goal)) return
        val nodes=screen.getJSONArray("nodes")
        for(i in 0 until nodes.length()) {
            val node=nodes.getJSONObject(i)
            if(node.optString("id").isBlank() || node.optBoolean("editable") || node.optBoolean("password")) continue
            if(rejection(goal,"tap",JSONObject().put("id",node.getString("id")),screen)!=null)
                node.put("excludedFromRewardScope",true)
        }
    }
    // Normalization is for policy matching only; never rewrite action selectors or user text.
    private fun canonical(value:String)=value.lowercase(Locale.ROOT).replace("\u0307","").replace('ı','i').replace('ü','u').replace('ö','o').replace('ş','s').replace('ç','c').replace('ğ','g').replace(Regex("\\s+")," ").trim()
    private val bulkCaptions = setOf("hepsini al", "hepsini ai", "tumunu al", "tumunu topla", "collect all", "claim all")
    fun bulkClaimCaption(label:String):Boolean = canonical(label).trimEnd('.', '!', ':') in bulkCaptions
    private val spending=Regex("satin\\s*al|takas|\\b(?:purchase|buy|exchange|redeem|spend|recharge|subscribe)\\b|\\btop[ -]?up\\b|\\byukle(?:me)?\\b|abone ol|buy diamonds")
    private val modifying=Regex(
        """^(?:kullan|simdi kullan|etkinlestir|simdi etkinlestir|hepsini sil|tumunu sil|tumunu okundu(?: olarak)? isaretle|sec|hemen al|use|use now|activate|activate now|buy now|delete all|mark all (?:as )?read|choose|select)[.!]?$"""
    )
    private val money=Regex("[₺$€£¥₹₽]\\s*[0-9]|[0-9][0-9.,]*\\s*(?:tl|try|usd|eur|gbp)\\b",RegexOption.IGNORE_CASE)
    private val rechargePage=Regex("^(?:yukleme(?: yap)?|recharge|top[ -]?up|elmas satin al|buy diamonds|diamond shop|odeme|payment|checkout)$")
    private val rechargeOffer=Regex("ilk yukleme hediyesi|first top[ -]?up gift|recharge reward")
    private val giftWord=Regex("\\b(?:hediye(?:si|ler(?:i(?:ni)?)?|yi|ni)?|gifts?|gifting)\\b")
    private val outgoingGift=Regex("hediye\\s*(?:gonder(?:in|iniz|mek)?|et(?:mek|me|in)?|ver(?:in|mek)?)\\b|\\b(?:send|give|buy|purchase)\\b.{0,24}\\bgifts?\\b|\\bgifts?\\b.{0,20}\\b(?:send|recipient)\\b")
    private val giftableCurrency=Regex("hediye\\s*edilebilir\\s*elmas|giftable\\s*diamonds")
    private val recipient=Regex("aramak icin arkadasinin adini gir|alici sec|alici adi|select (?:a )?(?:friend|recipient)|choose (?:a )?(?:friend|recipient)|search (?:a )?friend|recipient name")
    private val giftPage=Regex("^(?:(?:kostum|kahraman|elmas|esya) hediyesi|(?:skin|hero|diamond|item) gifts?|hediye gonder|send gifts?)$")
    private val receivingGift=Regex("(?:ucretsiz|free).{0,24}(?:hediye|gift)|(?:hediye(?:yi|leri|lerini)? (?:al|topla)|(?:claim|collect|receive).{0,24}gifts?|(?:gelen|alinan) hediy|gifts? (?:received|claimed))")
    private val outgoingMessage=Regex("\\b(?:gonder(?:in|iniz|mek)?|send|share|paylas(?:in|mak)?|davet|invite)\\b")
    private fun rewardScope(goal:String):Boolean {
        val normalized=canonical(goal)
        return TaskMemory.requiresRewardReceipt(goal) || normalized.contains("odul") || normalized.contains("reward") ||
            ((normalized.contains("hediye") || normalized.contains("gift")) && Regex("\\b(?:topla|al|collect|claim)\\b").containsMatchIn(normalized)) ||
            (normalized.contains("ucretsiz") && normalized.contains("sandik"))
    }
    private fun labels(screen:JSONObject):List<String> {
        val nodes=screen.optJSONArray("nodes") ?: return emptyList()
        return (0 until nodes.length()).map {nodes.getJSONObject(it)}.filterNot {it.optBoolean("password")}
            .flatMap {listOf(it.optString("text"),it.optString("description"))}.map(::canonical).filter {it.isNotBlank()}.distinct()
    }
    /** Independent of the proposed button: a recipient/transfer scene is outside reward collection. */
    fun restrictedScene(goal:String,screen:JSONObject):String? = null
    private fun gameplay(label:String)=Regex("^\\s*(?:s[ıi]ral[ıi]|ranked|klasik|classic|oyna|play|başlat|start|maç (?:bul|başlat)|find match)\\b",RegexOption.IGNORE_CASE).containsMatchIn(label) &&
        !Regex("ödül|reward|görev|task|kılavuz|guide",RegexOption.IGNORE_CASE).containsMatchIn(label)
    fun rejectionForLabel(goal:String,label:String):String? {
        val screen=JSONObject().put("nodes",org.json.JSONArray().put(JSONObject().put("id","target").put("text",label)))
        return rejection(goal,"tap",JSONObject().put("id","target"),screen)
    }
    fun rejectionForVisualTarget(goal:String,target:JSONObject,screen:JSONObject):String? {
        rejectionForLabel(goal,target.optString("label"))?.let {return it}
        val x=target.optInt("x",-1);val y=target.optInt("y",-1)
        val strip=target.optString("navigationCorner")=="left_edge" && target.optString("role") in setOf("navigate","unknown") &&
            x in 0 until (screen.optInt("width")*.1).toInt() &&
            y in (screen.optInt("height")*.1).toInt()..(screen.optInt("height")*.9).toInt() && RewardMenuCatalog.entries(screen).size>=3
        // A current magnified category badge can itself be a number. Only the
        // bare-number rejection is relaxed in the observed outer strip; every
        // spending, gameplay, sending and foreground rule still runs below.
        val current=if(strip) JSONObject(screen.toString()).also {copy->
            val nodes=copy.getJSONArray("nodes")
            for(i in nodes.length()-1 downTo 0) {
                val n=nodes.getJSONObject(i);val b=n.optJSONArray("bounds")
                if(n.optString("source")=="ocr" && n.optString("text").trim().matches(Regex("[0-9o]+",RegexOption.IGNORE_CASE)) &&
                    b!=null && b.getInt(2)<=screen.optInt("width")*.1) nodes.remove(i)
            }
        } else screen
        return rejection(goal,"tap",JSONObject().put("x",x).put("y",y),current)
    }
    // Record observed button captions only from a fixed vocabulary; never save raw OCR,
    // a model-invented label, editable fields, account names or arbitrary tool arguments.
    fun rejectionTrace(name:String,args:JSONObject,screen:JSONObject,visual:JSONObject?):String {
        val captions=listOf("Hepsini Al","Hepsini AI","Tümünü Al","Collect All","Claim All","Ücretsiz Al",
            "Ödül Al","Claim","Satın Al","Buy","Takas","Exchange","Yükleme","Recharge","Git","Go",
            "Mücadele","Challenge","Hediye","Gift","Gönder","Send","Davet","Invite","Kabul Et","Reddet",
            "Geri","Back","Mağaza","Shop","Etkinlikler","Events","Görevler","Tasks")
        val nodes=screen.optJSONArray("nodes") ?: org.json.JSONArray()
        val x=(visual ?: args).optInt("x",-1); val y=(visual ?: args).optInt("y",-1)
        val ids=args.optJSONArray("ids")
        val actionId=args.optString("id")
        val px=(screen.optInt("width")*.06).toInt(); val py=(screen.optInt("height")*.06).toInt()
        val evidence=mutableListOf<String>()
        for(i in 0 until nodes.length()) {
            val node=nodes.optJSONObject(i) ?: continue
            if(node.optBoolean("password") || node.optBoolean("editable")) continue
            val id=node.optString("id")
            val b=node.optJSONArray("bounds")
            val inside=b!=null && b.length()==4 && b.optInt(2)>b.optInt(0) && b.optInt(3)>b.optInt(1)
            val exact=(actionId.isNotBlank() && id==actionId) ||
                (id.isNotBlank() && ids!=null && (0 until ids.length()).any {ids.optString(it)==id}) ||
                (inside && x in b!!.optInt(0)..b.optInt(2) && y in b.optInt(1)..b.optInt(3))
            val nearby=!exact && inside && x>=0 && y>=0 && x in (b!!.optInt(0)-px)..(b.optInt(2)+px) &&
                y in (b.optInt(1)-py)..(b.optInt(3)+py)
            if(!exact && !nearby) continue
            val label=node.optString("text").ifBlank {node.optString("description")}
            val caption=captions.firstOrNull {canonical(it)==canonical(label)}
                ?: if(money.matches(label.trim())) "Price" else if(label.trim().matches(Regex("[0-9o]+(?:[.,][0-9]+)*(?:\\s*/\\s*[0-9]+)?",RegexOption.IGNORE_CASE))) "Numeric label" else null
            if(caption!=null) evidence.add((if(exact) "target" else "nearby")+"="+caption+
                (if(node.optString("rewardButtonTone")=="gray") " (gray)" else ""))
        }
        val verb=if(name in setOf("tap","long_press","tap_sequence","swipe","type_text")) name else "other"
        val pos=if(x>=0 && y>=0) " ($x,$y)" else ""
        val observed=evidence.distinct().sortedBy { !it.startsWith("target=") }.take(5).joinToString(", ")
        return "$verb$pos; "+observed.ifBlank {"no verified button label"}
    }

    fun rejection(goal:String,name:String,args:JSONObject,screen:JSONObject):String? = null

}
