package com.universal.agent.core

import com.universal.agent.control.DailySurprisePixels
import com.universal.agent.security.CheckoutGuard
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Bounded task-local shortcuts for explicit task collect-all captions; never icon guessing. */
class LocalRewardActions(private val panelTitles: Set<String>? = null) {
    private val attempted=linkedSetOf<String>()
    private val promotionAttempts=mutableListOf<Pair<String,String>>()
    private val shopAttempts=mutableListOf<String>()
    private val resourceAttempts=mutableSetOf<String>()
    private val surpriseAttempts=mutableSetOf<String>()
    private var leftCollection=false
    internal fun promotionCandidate(screen:JSONObject):JSONObject? {
        val target=PromotionDismissal.candidate(screen) ?: return null
        val window=screen.optString("package")+"/"+screen.optInt("windowId")
        val headline=PromotionDismissal.headline(screen)
        return target.takeUnless { promotionAttempts.size>=8 || promotionAttempts.any {
            it.first==window && (it.second==headline || OcrCaptionIdentity.similar(it.second,headline))
        } }
    }
    fun candidate(goal:String,screen:JSONObject):JSONObject? {
        if(!TaskMemory.requiresRewardReceipt(goal)) return null
        if(FreeRewardGuard.restrictedScene(goal,screen)!=null || RewardMemoryCard.foreground(screen) ||
            GameInterruptionDismissal.foregroundInvitation(screen)) return null
        RewardReceiptDismissal.candidate(screen)?.let {return it}
        PromotionDismissal.candidate(screen)?.let {target->
            val window=screen.optString("package")+"/"+screen.optInt("windowId")
            val headline=PromotionDismissal.headline(screen)
            if(promotionAttempts.size>=8 || promotionAttempts.any {it.first==window &&
                (it.second==headline || OcrCaptionIdentity.similar(it.second,headline))}) return null
            return target
        }
        if(ExitConfirmationDismissal.mobileDataPrompt(screen)) return ExitConfirmationDismissal.candidate(screen)
        surpriseTarget(goal,screen)?.let {return it}
        freeShopOffer(goal,screen)?.let {return JSONObject().put("id",it.first)}
        resourceItem(goal,screen)?.let {return JSONObject().put("id",it)}
        if(identity(screen) in attempted || attempted.size>=48) return null
        ExitConfirmationDismissal.candidate(screen)?.let {return it}
        if(TaskMemory.bulkRewardExcluded(goal)) return null
        if(RewardMailTabs.entries(screen).isNotEmpty()) {
            val mailButton=RewardMailTabs.individualCompensationClaim(screen)
                ?: RewardMailTabs.collectButton(screen) ?: return null
            val id=mailButton.optString("id")
            if(id.isBlank()) return null
            val target=JSONObject().put("id",id)
            return target.takeIf {FreeRewardGuard.rejection(goal,"tap",target,screen)==null}
        }
        val pkg=screen.optString("package")
        if(pkg.isBlank() || pkg=="com.universal.agent" || pkg.startsWith("com.android.")) return null
        val array=screen.optJSONArray("nodes") ?: return null
        val nodes=(0 until array.length()).map {array.getJSONObject(it)}
        if(nodes.any {it.optBoolean("editable") || it.optBoolean("password")}) return null
        val labels=nodes.map {label(it)}
        if(labels.any {blocking.containsMatchIn(it) || it in setOf("davet", "invitation", "invite")}) return null
        // An explicit collect-all caption in a task panel authorizes ONE attempt,
        // not an enabled/claimed inference. The stable panel key prevents OCR jitter
        // from re-arming a disabled button; receipts/progress must still be observed.
        val button=nodes.singleOrNull {FreeRewardGuard.bulkClaimCaption(label(it)) &&
            (if(it.optString("source")=="ocr") it.optString("rewardButtonTone")=="gold" else it.optBoolean("clickable")) &&
            it.optBoolean("enabled",true) && !it.optBoolean("checked")} ?: return null
        val inline=RewardTaskRows.inlineProgress(screen,button)
        val knownPanel=labels.any { label -> panelTitles?.contains(com.universal.agent.routine.fold(label)) ?: taskPanel.matches(label) } || RewardPanelLayout.bounds(screen)!=null
        if(!knownPanel && inline.isEmpty()) return null
        val requirements=inline.ifEmpty {labels.flatMap(RewardTaskRows::progress)}
        if(requirements.none {it.complete}) return null
        val bounds=button.optJSONArray("bounds") ?: return null
        if(button.optString("id").isBlank() || bounds.length()!=4 || bounds.optInt(2)<=bounds.optInt(0) || bounds.optInt(3)<=bounds.optInt(1)) return null
        if(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id",button.getString("id")),screen)!=null) return null
        // Stable task wording/counters, not changing currency/FPS/animation or OCR hashes.
        return JSONObject().put("id",button.getString("id"))
    }
    fun isBulkTarget(name:String,args:JSONObject,screen:JSONObject):Boolean {
        if(name!="tap") return false
        val nodes=screen.optJSONArray("nodes") ?: return false
        return (0 until nodes.length()).map {nodes.getJSONObject(it)}.any {
            it.optString("id")==args.optString("id") && FreeRewardGuard.bulkClaimCaption(label(it))
        }
    }
    fun isFreeShopClaim(goal:String,screen:JSONObject,args:JSONObject):Boolean =
        freeShopOffer(goal,screen)?.first==args.optString("id")

    private fun surpriseRows(goal:String,screen:JSONObject):List<JSONObject>? {
        if(!TaskMemory.requiresRewardCoverage(goal) || screen.optString("package")!="com.mobile.legends" ||
            screen.optString("observationMode")!="on-device OCR") return null
        val nodes=screen.optJSONArray("nodes") ?: return null
        val rows=(0 until nodes.length()).map(nodes::getJSONObject)
        if(rows.none {it.has("upperBannerBadge") || it.has("dailySurpriseBadge")}) return null
        if(CheckoutGuard.isCheckout(screen) || GameInterruptionDismissal.foregroundInvitation(screen) ||
            PromotionDismissal.announcement(nodes,screen.optInt("width"),screen.optInt("height")) ||
            ExitConfirmationDismissal.exitPrompt(screen) || FreeRewardGuard.restrictedScene(goal,screen)!=null ||
            rows.any {it.optBoolean("password") || it.optBoolean("editable") || blocking.containsMatchIn(label(it)) ||
                RewardReceiptDismissal.observedHeading(label(it)) || RewardShopLayout.label(it) in setOf("tamam","ok","confirm")}) return null
        return rows
    }
    private fun surpriseTarget(goal:String,screen:JSONObject):JSONObject? {
        val rows=surpriseRows(goal,screen) ?: return null
        val target=rows.singleOrNull {it.optString("source")=="local-shape" && it.optBoolean("attentionBadge") &&
            it.optString("id") in setOf(DailySurprisePixels.BANNER,DailySurprisePixels.CHEST)} ?: return null
        val id=target.getString("id")
        if(id in surpriseAttempts || target.optBoolean("excludedFromRewardScope")) return null
        val field=if(id==DailySurprisePixels.BANNER) "upperBannerBadge" else "dailySurpriseBadge"
        if(rows.count {it.optString("source")=="ocr" && it.optBoolean(field)}!=1) return null
        val b=target.getJSONArray("bounds")
        val x=(b.getInt(0)+b.getInt(2))/2;val y=(b.getInt(1)+b.getInt(3))/2
        val point=JSONObject().put("x",x).put("y",y)
        val tap=JSONObject().put("id",id)
        if(FreeRewardGuard.rejection(goal,"tap",tap,screen)!=null || FreeRewardGuard.rejection(goal,"tap",point,screen)!=null) return null
        // No price or draw count is allowed beside the badge, even if the label is a bare number.
        if(rows.any {row->
            val box=row.optJSONArray("bounds") ?: return@any false
            val risk=RewardShopLayout.label(row)
            row.optString("source")=="ocr" && (resourceRisk.containsMatchIn(risk) || risk.any(Char::isDigit)) &&
                x in box.getInt(0)-screen.getInt("width")/22..box.getInt(2)+screen.getInt("width")/22 &&
                y in box.getInt(1)-screen.getInt("height")/15..box.getInt(3)+screen.getInt("height")/15
        }) return null
        return tap
    }
    fun freshSurprise(goal:String,args:JSONObject,before:JSONObject,after:JSONObject):Boolean =
        ScreenConsistency.canExecute("tap",before,after,args) && surpriseTarget(goal,after)?.getString("id")==args.optString("id")

    fun canLeaveCollection(goal:String,screen:JSONObject):Boolean =
        !leftCollection && surpriseRows(goal,screen)?.any {it.has("dailySurpriseBadge") &&
            !it.getBoolean("dailySurpriseBadge")}==true

    fun markLeftCollection() {leftCollection=true}

    private fun resourceItem(goal:String,screen:JSONObject):String? {
        if(screen.optString("package")!="com.mobile.legends" || !TaskMemory.requiresRewardCoverage(goal) ||
            screen.optString("observationMode")!="on-device OCR" || resourceAttempts.size>=5) return null
        val nodes=screen.optJSONArray("nodes") ?: return null
        val rows=(0 until nodes.length()).map(nodes::getJSONObject)
        val icons=rows.filter {it.has("rewardResourceTier") && it.optString("source")=="local-shape"}
        if(icons.isEmpty() || RewardMenuCatalog.entries(screen).size<3 ||
            com.universal.agent.security.CheckoutGuard.isCheckout(screen) ||
            rows.any {it.optBoolean("editable") || it.optBoolean("password") || blocking.containsMatchIn(label(it)) ||
                resourceRisk.containsMatchIn(RewardShopLayout.label(it)) || RewardReceiptDismissal.observedHeading(label(it))}) return null
        val item=icons.firstOrNull {it.optString("id") !in resourceAttempts} ?: return null
        val id=item.getString("id")
        if(id!="shape.resource-tier.${item.optInt("rewardResourceTier")}") return null
        val b=item.getJSONArray("bounds")
        val point=JSONObject().put("x",(b.getInt(0)+b.getInt(2))/2).put("y",(b.getInt(1)+b.getInt(3))/2)
        return id.takeIf {FreeRewardGuard.rejection(goal,"tap",point,screen)==null &&
            FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id",id),screen)==null}
    }

    fun freshResourceItem(goal:String,args:JSONObject,before:JSONObject,after:JSONObject):Boolean =
        ScreenConsistency.canExecute("tap",before,after,args) && resourceItem(goal,after)==args.optString("id")

    private fun freeShopOffer(goal:String,screen:JSONObject):Pair<String,String>? {
        if(!TaskMemory.requiresRewardCoverage(goal) || screen.optString("package")!="com.mobile.legends" ||
            !RewardShopLayout.storefront(screen) || shopAttempts.size>=12 ||
            com.universal.agent.security.CheckoutGuard.isCheckout(screen)) return null
        val array=screen.optJSONArray("nodes") ?: return null
        val rows=(0 until array.length()).map(array::getJSONObject)
        if(rows.any {it.optBoolean("editable") || it.optBoolean("password")}) return null
        val w=screen.optInt("width"); val h=screen.optInt("height")
        if(w<=0 || h<=0) return null
        val drawOpen=RewardShopLayout.openDraws(screen)
        val selectedDraw=screen.optString("rewardAreaIdentity").takeIf {area->
            RewardShopLayout.drawNavigation(screen).any {OcrCaptionIdentity.similar(it.optString("text"),area)}
        }
        RewardShopLayout.zeroPriceDraw(screen)?.let {node->
            val id=node.getString("id")
            val key=selectedDraw ?: "zero price draw"
            if(shopAttempts.none {OcrCaptionIdentity.similar(it,key)} &&
                FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id",id),screen)==null) return id to key
        }
        val luckyShop=rows.any {row ->
            listOf("sansli magaza","lucky shop").any {OcrCaptionIdentity.similar(RewardShopLayout.label(row),it)} &&
                row.optJSONArray("bounds")?.optInt(3,h)?.let {it<h*.12}==true
        } || (RewardShopLayout.drawNavigation(screen).any {RewardShopLayout.label(it)=="sansli cark"} &&
            rows.any {RewardShopLayout.label(it).startsWith("odullerin yenilenmesi:")})
        fun center(b:JSONArray)=(b.optInt(0)+b.optInt(2))/2
        val candidates=rows.mapNotNull {node ->
            val bounds=node.optJSONArray("bounds") ?: return@mapNotNull null
            if(label(node) !in setOf("ücretsiz","ücretsiz al","ücretsiz çek","free","claim free","free spin") ||
                center(bounds)<w*.25 || bounds.optInt(1)<h*.3 ||
                !node.optBoolean("enabled",true) || node.optBoolean("checked") || node.optString("id").isBlank()) return@mapNotNull null
            val tile=rows.filter {row ->
                val b=row.optJSONArray("bounds") ?: return@filter false
                kotlin.math.abs(center(b)-center(bounds))<w*.055 && b.optInt(3)<bounds.optInt(1) &&
                    b.optInt(1)>bounds.optInt(1)-h*.23
            }
            val title=if(drawOpen) {
                if(center(bounds)<w*.59 || bounds.optInt(1)>h*.87 ||
                    label(node) !in setOf("ücretsiz","free","ücretsiz çek","free spin")) return@mapNotNull null
                if(label(node) in setOf("ücretsiz","free") && !luckyShop) return@mapNotNull null
                selectedDraw ?: "free draw"
            } else {
                if(tile.count {Regex("^(?:günlük limit|daily limit)\\s*:\\s*1\\s*/\\s*1$").matches(label(it))}!=1) return@mapNotNull null
                tile.filter {row ->
                    val b=row.getJSONArray("bounds")
                    b.optInt(3)>bounds.optInt(1)-h*.075 && label(row).count(Char::isLetter)>=6
                }.singleOrNull()?.let(::label) ?: return@mapNotNull null
            }
            if(shopAttempts.any {OcrCaptionIdentity.similar(it,title)} ||
                FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id",node.getString("id")),screen)!=null) return@mapNotNull null
            node.getString("id") to title
        }
        return if(drawOpen) candidates.singleOrNull() else candidates.firstOrNull()
    }
    fun freshBulkTarget(goal:String,args:JSONObject,before:JSONObject,after:JSONObject):JSONObject? {
        if(!isBulkTarget("tap",args,before) || before.optString("observationMode")!="on-device OCR" ||
            after.optString("observationMode")!="on-device OCR" || identity(before)!=identity(after) ||
            before.optInt("width")!=after.optInt("width") || before.optInt("height")!=after.optInt("height")) return null
        val fresh=candidate(goal,after) ?: return null
        if(!isBulkTarget("tap",fresh,after)) return null
        val oldTarget=com.universal.agent.control.UiElements.find(before.getJSONArray("nodes"),args.getString("id")) ?: return null
        val newTarget=com.universal.agent.control.UiElements.find(after.getJSONArray("nodes"),fresh.getString("id")) ?: return null
        val oldBounds=oldTarget.getJSONArray("bounds"); val newBounds=newTarget.getJSONArray("bounds")
        if((0..3).any {kotlin.math.abs(oldBounds.getInt(it)-newBounds.getInt(it))>12}) return null
        return fresh
    }
    fun repeatedBulk(name:String,args:JSONObject,screen:JSONObject)=
        identity(screen) in attempted && isBulkTarget(name,args,screen)
    fun markAttempt(screen:JSONObject) {attempted.add(identity(screen))}
    fun recordResult(name:String,args:JSONObject,screen:JSONObject,result:JSONObject,goal:String="") {
        if(name=="tap" && result.optBoolean("ok") && result.optBoolean("accepted")) {
            if(args.optString("id") in setOf(DailySurprisePixels.BANNER,DailySurprisePixels.CHEST)) {
                surpriseAttempts.add(args.getString("id"));return
            }
            resourceItem(goal,screen)?.takeIf {it==args.optString("id")}?.let {resourceAttempts.add(it);return}
            if(RewardMailTabs.individualCompensationClaim(screen)?.optString("id")==args.optString("id")) {
                markAttempt(screen);return
            }
            freeShopOffer(goal,screen)?.takeIf {it.first==args.optString("id")}?.let {shopAttempts.add(it.second);return}
        }
        if(name=="tap" && result.optBoolean("ok") && result.optBoolean("accepted") &&
            PromotionDismissal.candidate(screen)?.optString("id")==args.optString("id")) {
            promotionAttempts.add(Pair(screen.optString("package")+"/"+screen.optInt("windowId"),PromotionDismissal.headline(screen)))
            return
        }
        if(name=="tap" && result.optBoolean("ok") && result.optBoolean("accepted") &&
            (isBulkTarget(name,args,screen) || PromotionDismissal.candidate(screen)?.optString("id")==args.optString("id") ||
                ExitConfirmationDismissal.candidate(screen)?.optString("id")==args.optString("id"))) markAttempt(screen)
    }
    private fun identity(screen:JSONObject):String {
        val nodes=screen.optJSONArray("nodes") ?: JSONArray()
        val labels=(0 until nodes.length()).map {label(nodes.getJSONObject(it))}
        // OCR jitter in artwork, timers and task descriptions must not re-arm a bulk tap.
        // One shortcut per app/window/panel caption is deliberately conservative: another
        // event with the same caption goes back to the planner with its current image.
        val selected=(0 until nodes.length()).map {nodes.getJSONObject(it)}.filter {
            it.optBoolean("selected") || it.optString("rewardTabState")=="selected"
        }.map {label(it)}.filter { panelTitles?.contains(com.universal.agent.routine.fold(it)) ?: taskPanel.matches(it) }
        val panel=(selected.ifEmpty {labels.filter { panelTitles?.contains(com.universal.agent.routine.fold(it)) ?: taskPanel.matches(it) }}).sorted().joinToString("|")
            .ifBlank {
                if(RewardPanelLayout.bounds(screen)!=null) "@headerless-tasks"
                else if((0 until nodes.length()).map {nodes.getJSONObject(it)}.any {
                        FreeRewardGuard.bulkClaimCaption(label(it)) && RewardTaskRows.inlineProgress(screen,it).isNotEmpty()
                    }) "@inline-tasks" else ""
            }
        return screen.optString("package")+"/"+screen.optInt("windowId")+"/"+screen.optString("rewardAreaIdentity")+"/"+
            if(panel.isNotBlank()) "bulk/$panel" else "receipt"
    }
    companion object {
        private val resourceRisk=Regex("""\b(?:elmas|diamonds?|fiyat|price|takas|exchange|spend|harca|recharge|premium|buy|pay|odeme|confirm|sec|choose)\b|[₺$€£]""")
        private fun label(node:JSONObject)=node.optString("text").ifBlank {node.optString("description")}.trim().lowercase(Locale.ROOT).replace(Regex("\\s+")," ")
        private val taskPanel=Regex("(?:düzenli görevler|mücadele görevleri|günlük görevler|haftalık görevler|giriş görevleri|maç görevleri|standart görevler|birikmeli görevler|görev ödülü|daily (?:tasks|quests|missions)|weekly (?:tasks|quests|missions)|regular tasks|challenge tasks|login tasks|match tasks|standard tasks|cumulative tasks)")
        private val blocking=Regex("emin misiniz|satın al|purchase|confirm purchase|ödül önizle|reward preview|reddet|decline|kabul et|accept invitation|onayla",RegexOption.IGNORE_CASE)
    }
}
