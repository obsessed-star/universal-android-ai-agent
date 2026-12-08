package com.universal.agent.core

import com.universal.agent.control.UiElements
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
    private val spending=Regex("satin\\s*al|takas|\\b(?:purchase|buy|exchange|redeem|spend|recharge|subscribe)\\b|\\btop[ -]?up\\b|\\byukle(?:me)?\\b|abone ol|elmas al|buy diamonds")
    private val diamond=Regex("""\b(?:elmas(?:lar)?(?:i|in|a|tan|la)?|diamonds?)\b""")
    private val diamondRequirement=Regex("""\b(?:harca(?:ma|yin|mak)?|spend|spent)\b""")
    private val modifying=Regex(
        """^(?:kullan|simdi kullan|hepsini sil|tumunu sil|tumunu okundu(?: olarak)? isaretle|sec|hemen al|use|use now|buy now|delete all|mark all (?:as )?read|choose|select)[.!]?$"""
    )
    private val receiving=Regex(
        """\b(?:ucretsiz|bedava|free|claim|collect|receive|topla|elde et|kazan)\b|^(?:al|hepsini al|odulu al|odulleri al)$"""
    )
    private val money=Regex("[₺$€£¥₹₽]\\s*[0-9]|[0-9][0-9.,]*\\s*(?:tl|try|usd|eur|gbp)\\b",RegexOption.IGNORE_CASE)
    private val rechargePage=Regex("^(?:yukleme(?: yap)?|recharge|top[ -]?up|elmas satin al|buy diamonds|diamond shop|odeme|payment|checkout)$")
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
    fun restrictedScene(goal:String,screen:JSONObject):String? {
        if(!rewardScope(goal)) return null
        val labels=labels(screen)
        if(labels.any {it.contains("mevcut puan") || it.contains("current score")} && labels.any {
            Regex("dalga gecildi|hayatta kalinan|dirilmek|yildizsal enerji|wave cleared|revive|survived").containsMatchIn(it)
        }) return "Active gameplay is outside free reward collection. Stop interacting and leave; no gameplay or ticket use was authorized."
        val received=labels.any {it in setOf("alinan oduller","alinan odul","rewards received","reward received","rewards claimed","tebrikler! bu odulu kazandin")}
        // Shop categories and an explicit free offer can coexist with paid tiles.
        val shopTitle=labels.any {it in setOf("magaza","shop","store")}
        val shopCatalog=shopTitle && labels.any {it in setOf("one cikanlar","featured","kahramanlar","heroes","kostumler","skins","cekilis","draw")}
        val mixedShop=shopTitle &&
            labels.any {it in setOf("ucretsiz al","claim free","collect free","ucretsiz","free")}
        if(labels.any {giftableCurrency.containsMatchIn(it)} || (!mixedShop && !shopCatalog && !received && labels.any {giftPage.matches(it)}) ||
            (labels.any {recipient.containsMatchIn(it)} && labels.any {giftWord.containsMatchIn(it)}))
            return "Outgoing gift/recipient page is outside free reward collection. Do not choose a recipient, search friends, send, confirm or spend diamonds. Exit with press_back; no gift was authorized."
        if(labels.any {it in setOf("odeme","payment","checkout")} || (!mixedShop && labels.any {rechargePage.matches(it)}))
            return "Free reward task reached a recharge/payment page. No interaction authorized. Exit with press_back; recharge gifts require spending."
        return null
    }
    private fun gameplay(label:String)=Regex("^\\s*(?:s[ıi]ral[ıi]|ranked|klasik|classic|oyna|play|başlat|start|maç (?:bul|başlat)|find match)\\b",RegexOption.IGNORE_CASE).containsMatchIn(label) &&
        !Regex("ödül|reward|görev|task|kılavuz|guide",RegexOption.IGNORE_CASE).containsMatchIn(label)
    fun rejectionForLabel(goal:String,label:String):String? {
        val screen=JSONObject().put("nodes",org.json.JSONArray().put(JSONObject().put("id","target").put("text",label)))
        return rejection(goal,"tap",JSONObject().put("id","target"),screen)
    }
    fun rejectionForVisualTarget(goal:String,target:JSONObject,screen:JSONObject):String? {
        rejectionForLabel(goal,target.optString("label"))?.let {return it}
        if(rewardScope(goal) && target.optString("role")=="claim" &&
            (target.optString("label").let {diamond.containsMatchIn(canonical(it))} || observedDiamondRisk(screen)))
            return "Diamonds and their associated requirements are outside reward collection. Inspect another earned reward."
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
                ?: if(money.matches(label.trim())) "Fiyat" else if(label.trim().matches(Regex("[0-9o]+(?:[.,][0-9]+)*(?:\\s*/\\s*[0-9]+)?",RegexOption.IGNORE_CASE))) "Sayısal etiket" else null
            if(caption!=null) evidence.add((if(exact) "hedef" else "yakın")+"="+caption+
                (if(node.optString("rewardButtonTone")=="gray") " (gri)" else ""))
        }
        val verb=if(name in setOf("tap","long_press","tap_sequence","swipe","type_text")) name else "diğer"
        val pos=if(x>=0 && y>=0) " ($x,$y)" else ""
        val observed=evidence.distinct().sortedBy { !it.startsWith("hedef=") }.take(5).joinToString(", ")
        return "$verb$pos; "+observed.ifBlank {"doğrulanmış düğme adı yok"}
    }

    fun rejection(goal:String,name:String,args:JSONObject,screen:JSONObject):String? {
        if(!rewardScope(goal)) return null
        if(name in setOf("press_back","press_home","stop_task","finish_task","get_device_info","get_task_status","launch_app","open_settings")) return null
        restrictedScene(goal,screen)?.let {return it}
        if(name=="swipe") {
            if(PromotionDismissal.announcement(screen.getJSONArray("nodes"),screen.optInt("width"),screen.optInt("height")))
                return "Dismiss the foreground announcement before swiping background menus."
            for((x,y) in listOf("x" to "y","endX" to "endY"))
                rejection(goal,"tap",JSONObject().put("x",args.optInt(x,-1)).put("y",args.optInt(y,-1)),screen)?.let {return it}
            return null
        }
        if(name !in setOf("tap","long_press","tap_sequence","type_text")) return null
        if(name=="tap_sequence" && TaskMemory.singleRewardRequested(goal))
            return "A single-reward request does not authorize a batch of taps. Use one current control for that reward."
        if(RewardMemoryCard.foreground(screen)) return "A memory detail covers the event. Leave it with press_back before touching background menus, reactions or sharing. This detail is not a reward receipt."
        val nodes=screen.getJSONArray("nodes")
        val labels=labels(screen)
        if(GameInterruptionDismissal.foregroundInvitation(screen)) {
            val allowedIds=listOfNotNull(GameInterruptionDismissal.declineTarget(screen),GameInterruptionDismissal.replyCloseTarget(screen),GameInterruptionDismissal.leavingReasonTarget(screen),
                GameInterruptionDismissal.sendReasonTarget(screen)?.takeIf {GameInterruptionDismissal.leavingReplyAuthorized(goal)}).map {it.optString("id")}
            if(name=="tap" && args.optString("id").isNotBlank() && args.optString("id") in allowedIds &&
                !args.has("x") && !args.has("y")) return null
            return "An invitation/reply dialog is in front. Use only offered fresh decline/reason/close controls. Send requires explicit goal authorization for the selected leaving-soon canned reason; never accept, send other replies or touch background controls."
        }
        if(PromotionDismissal.announcement(nodes,screen.optInt("width"),screen.optInt("height"))) {
            val close=PromotionDismissal.candidate(screen)?.optString("id")
            val target=(0 until nodes.length()).map {nodes.getJSONObject(it)}.singleOrNull {it.optString("id")==close}
            val b=target?.optJSONArray("bounds")
            if(name=="tap" && close!=null && (args.optString("id")==close ||
                (args.optString("id").isBlank() && b!=null && args.optInt("x",-1) in b.getInt(0)..b.getInt(2) &&
                    args.optInt("y",-1) in b.getInt(1)..b.getInt(3)))) return null
            return "A foreground announcement covers the menus. Only its current local X or Back may dismiss it; Go and background entries are unavailable."
        }
        val targets=if(name=="tap_sequence") {
            val ids=args.optJSONArray("ids") ?: return null
            (0 until ids.length()).mapNotNull {UiElements.find(nodes,ids.optString(it))}
        } else if(args.optString("id").isNotBlank()) listOfNotNull(UiElements.find(nodes,args.getString("id")))
        else {
            val x=args.optInt("x",-1);val y=args.optInt("y",-1)
            // OCR bounds cover glyphs, not the whole button. A model calling a
            // nearby icon 'Back' cannot authorize the priced/challenge control.
            val padX=(screen.optInt("width")*.06).toInt();val padY=(screen.optInt("height")*.06).toInt()
            if((0 until nodes.length()).map {nodes.getJSONObject(it)}.any {node->
                val b=node.optJSONArray("bounds")
                val label=node.optString("text").ifBlank {node.optString("description")}
                b!=null && b.length()==4 && b.getInt(2)>b.getInt(0) && b.getInt(3)>b.getInt(1) &&
                    x in (b.getInt(0)-padX)..(b.getInt(2)+padX) && y in (b.getInt(1)-padY)..(b.getInt(3)+padY) &&
                    rejectionForLabel(goal,label)!=null
            }) return "The point is inside or beside an observed forbidden control. A visual navigation/claim label cannot override nearby challenge, price, spending or sending text. No action executed."
            (0 until nodes.length()).map {nodes.getJSONObject(it)}.filter {node->
                val b=node.optJSONArray("bounds")
                b!=null && x>=b.optInt(0) && x<=b.optInt(2) && y>=b.optInt(1) && y<=b.optInt(3)
            }
        }
        if(TaskMemory.bulkRewardExcluded(goal) && targets.any {
            bulkClaimCaption(it.optString("text")) || bulkClaimCaption(it.optString("description"))
        }) return "Collect All is outside the user's requested scope. Use only a current individual receiving control."
        if(targets.any {it.optString("rewardButtonTone")=="gray"})
            return "Current local pixels show a gray bulk-claim button. No tap executed; inspect other tabs/menus instead."
        if(targets.any {it.optString("source")=="ocr" && it.optString("text").trim().matches(Regex("[0-9o]+(?:[.,][0-9]+)*(?:\\s*/\\s*[0-9]+)?",RegexOption.IGNORE_CASE))})
            return "A bare OCR tier/day/count number does not identify the reward ICON. No tap executed. Use inspect_target with this actual observed number, then select the actual icon from focused visual targets; do not tap its threshold/preview label."
        val mailboxTabs=RewardMailTabs.entries(screen)
        val controls=targets.filterNot {it in mailboxTabs}
        if(controls.any {node ->
                val captions=listOf(node.optString("text"),node.optString("description")).map(::canonical)
                captions.any {modifying.matches(it)} ||
                    (captions.any {diamond.containsMatchIn(it)} && node !in RewardMenuCatalog.entries(screen)) ||
                    (captions.any {bulkClaimCaption(it) || receiving.containsMatchIn(it)} && observedDiamondRisk(screen))
            }) return "Do not collect diamonds, spend them, select a reward option, use items or modify mail. A bulk claim with a diamond reward or spending requirement is out of scope."
        return if(controls.any {(it.optString("text")+" "+it.optString("description")).let {label->
                spending.containsMatchIn(canonical(label)) || outgoingMessage.containsMatchIn(canonical(label)) ||
                    Regex("\\b(?:simdi kullan|use now)\\b").containsMatchIn(canonical(label)) || money.containsMatchIn(label) || gameplay(label) ||
                    (giftWord.containsMatchIn(canonical(label)) && (outgoingGift.containsMatchIn(canonical(label)) || !receivingGift.containsMatchIn(canonical(label)))) ||
                    (canonical(label).trim() in setOf("git","go","enter","continue") && labels.any {spending.containsMatchIn(it)}) ||
                    canonical(label).trim().matches(Regex("(?:(?:o?\\s*[0-9]+)\\s*)?(?:mucadele|challenge|hizli tamamla|quick complete)(?:\\s*x?\\s*[0-9]+)?"))
            }})
            "Free reward collection does not authorize messages/sharing, sending gifts, choosing recipients, ambiguous Hediye/Gift buttons, purchases, recharge, subscriptions, exchanges, prices or gameplay. No action executed. Close invitation/reply dialogs with press_back without selecting or sending replies. Hediye/Gift alone does NOT mean receive. Use an explicitly free receiving/claim control elsewhere, or report incomplete."
        else null
    }

    private fun observedDiamondRisk(screen:JSONObject):Boolean {
        val nodes=screen.optJSONArray("nodes") ?: return false
        val menu=RewardMenuCatalog.entries(screen)
        val activeMenu=screen.optString("rewardAreaIdentity")
        if(diamond.containsMatchIn(canonical(activeMenu))) return true
        val walletLimit=(screen.optInt("height")*.10).toInt()
        val panel=RewardPanelLayout.bounds(screen)
        return (0 until nodes.length()).mapNotNull {nodes.optJSONObject(it)}.any { node ->
            val bounds=node.optJSONArray("bounds")
            node !in menu && !node.optBoolean("password") && !node.optBoolean("editable") &&
                (bounds==null || bounds.optInt(1)>=walletLimit &&
                    (panel==null || bounds.optInt(0)>=panel.optInt(0))) &&
                listOf(node.optString("text"),node.optString("description")).map(::canonical).any { label ->
                    diamond.containsMatchIn(label) &&
                        (receiving.containsMatchIn(label) || diamondRequirement.containsMatchIn(label) ||
                            label.matches(Regex("""(?:[x×]?\s*\d+\s+)?(?:promosyon\s+|promo(?:tional)?\s+)?(?:elmas(?:lar)?i?|diamonds?)(?:\s*[x×]?\s*\d+)?""")))
                }
        }
    }
}

