package com.universal.agent.routine

import com.universal.agent.core.*
import com.universal.agent.security.CheckoutGuard
import org.json.JSONObject
import kotlin.math.abs

/** Recognizers supply evidence; an accepted tap or arbitrary OCR change does not. */
internal object RewardArrival {
    enum class Kind { BANG_BANG_CARD, HISTORY_EXIT, MAIL, FOLDER, MAIL_ATTACHMENT, MAIL_DETAIL_EXIT, MAIL_READ, EVENTS, TASKS, SHOP, SHOP_DRAW_MENU, SHOP_DRAW_TAB, SHOP_EXIT, EVENTS_EXIT, MAIL_EXIT, CATEGORY, SIDEBAR, UNKNOWN }
    enum class Evidence { DESTINATION_MATCHED, OVERLAY_BLOCKED, WRONG_CATEGORY, NO_EVIDENCE }
    data class Destination(val kind: Kind, val label: String, val source: String,
                           val railIndex: Int = -1, val railSize: Int = 0)
    private val mail = setOf("posta","mail","mailbox","gelen kutusu","inbox")
    private val events = setOf("etkinlikler","events","gunluk oduller","daily rewards")
    private val eventHeadings = events + setOf("daily events","10yildonumu","10 yil donumu","10.yildonumu","10. yil donumu")
    private val shop = setOf("magaza","shop")
    private val genericTasks = setOf("gorevler","tasks","quests","missions","adventure-points")
    private fun caption(node: JSONObject) = fold(node.optString("rewardTaskEntry").ifBlank {
        node.optString("rewardTaskTab").ifBlank {
            node.optString("rewardCatalogArea").ifBlank { RewardLobbyRoutes.caption(node) }
        }
    })
    private fun selected(node: JSONObject) = node.optBoolean("selected") || node.optBoolean("checked") ||
        node.optString("rewardTabState") == "selected"
    private fun rail(screen: JSONObject) = screen.rows().filter {
        it.optString("source") == "local-shape" && it.optBoolean("rewardCategoryControl") &&
            it.optJSONArray("bounds")?.length() == 4
    }.sortedBy { it.getJSONArray("bounds").optInt(1) }
    private fun sidebar(screen: JSONObject) = RewardMenuCatalog.entries(screen).map(::caption).filter(String::isNotBlank).toSet()
    private fun session(screen: JSONObject) = screen.optString("package")+"/"+screen.optInt("windowId",-1)
    fun shouldDefer(evidence: Evidence) = evidence != Evidence.OVERLAY_BLOCKED
    fun isNavigation(detector: Detector) = detector == Detector.ROUTE || detector == Detector.CATEGORY
    fun isExitProof(destination:Destination?)=destination?.kind in setOf(Kind.SHOP_EXIT,Kind.EVENTS_EXIT,Kind.MAIL_EXIT,Kind.MAIL_DETAIL_EXIT,Kind.HISTORY_EXIT)
    private fun lobbyRoots(screen:JSONObject)=setOf("magaza","etkinlikler").all { label ->
        screen.rows().count { fold(it.optString("rewardLobbyRoute")).replace('ı','i')==label && it.optString("source")=="ocr" }==1
    }

    internal fun verifiedBenchmarkLobby(screen:JSONObject):Boolean =
        PipelineSession.usable(screen) && lobbyRoots(screen) && !RewardInterruption.blocked(screen) &&
            !RewardShopLayout.storefront(screen) && RewardMailTabs.entries(screen).isEmpty() &&
            !eventPanel(screen) && sidebar(screen).isEmpty() && RewardPanelLayout.bounds(screen)==null

    fun expected(detector: Detector, screen: JSONObject, target: JSONObject?): Destination? {
        if (!PipelineSession.usable(screen)) return null
        if (detector == Detector.RETURN) {
            if (RewardHistoryOverlay.visible(screen)) return Destination(Kind.HISTORY_EXIT,"history-exit",session(screen))
            if (RewardShopLayout.storefront(screen))
                return Destination(Kind.SHOP_EXIT,"shop-exit",session(screen))
            if (RewardMailTabs.compensationDetail(screen))
                return Destination(Kind.MAIL_DETAIL_EXIT,"mail-detail-exit",session(screen))
            if (RewardMailTabs.entries(screen).size>=2)
                return Destination(Kind.MAIL_EXIT,"mail-exit",session(screen))
            if (eventPanel(screen) || sidebar(screen).size>=3 && rail(screen).count {it.optBoolean("rewardCategorySelected")}==1)
                return Destination(Kind.EVENTS_EXIT,"events-exit",session(screen))
        }
        if (!isNavigation(detector) || target == null) return null
        val id = target.optString("id")
        val bound = screen.rows().singleOrNull { id.isNotBlank() && it.optString("id") == id } ?: return null
        if (bound.opt("bounds")?.toString() != target.opt("bounds")?.toString() ||
            caption(bound) != caption(target) || !bound.optBoolean("enabled", true)) return null
        val args = JSONObject().put("id", id)
        val markRead=bound===RewardMailTabs.markReadTarget(screen)
        // Mode authorization is applied by proposal and fresh/replay guards. This method only classifies evidence.
        val goal=if(markRead) DailyGoal.withMailRead else DailyGoal.text
        if (CheckoutGuard.actionRejection("tap",args,screen) != null ||
            FreeRewardGuard.rejection(goal,"tap",args,screen) != null) return null
        val label = caption(bound)
        val source = session(screen)
        if (detector == Detector.CATEGORY) {
            val rail = rail(screen)
            val index = rail.indexOf(bound)
            if (index < 0 || rail.size < 2 || rail.count {it.optBoolean("rewardCategorySelected")} != 1 || bound.optBoolean("rewardCategorySelected") || sidebar(screen).size < 3) return null
            return Destination(Kind.CATEGORY,label,source,index,rail.size)
        }
        if(com.universal.agent.control.BangBangCard.target(screen)===bound)
            return Destination(Kind.BANG_BANG_CARD,id,source)
        if(markRead) {
            val folder=RewardMailTabs.selectedUnreadFolder(screen) ?: return null
            return Destination(Kind.MAIL_READ,caption(folder),source)
        }
        val kind = when {
            bound in RewardMailTabs.entries(screen) -> Kind.FOLDER
            bound===RewardMailTabs.compensationRoute(screen) -> Kind.MAIL_ATTACHMENT
            bound in RewardShopLayout.drawNavigation(screen) ->
                if(RewardShopLayout.openDraws(screen)) Kind.SHOP_DRAW_TAB else Kind.SHOP_DRAW_MENU
            label in mail -> Kind.MAIL
            label in events -> Kind.EVENTS
            label in shop -> Kind.SHOP
            bound in RewardMenuCatalog.entries(screen) -> Kind.SIDEBAR
            label in genericTasks || label in com.universal.agent.control.RewardPixels.taskTabs -> Kind.TASKS
            else -> Kind.UNKNOWN
        }
        return Destination(kind,if(kind==Kind.SHOP_DRAW_MENU) "draw-menu" else label,source)
    }


    private fun eventPanel(screen:JSONObject):Boolean {
        val entries=RewardMenuCatalog.entries(screen)
        if(entries.size<3) return false
        val title=RewardMenuCatalog.groupKey(screen)?.substringAfterLast('/')?.let(::fold)
        if(title in eventHeadings) return true
        // Seasonal artwork can replace the standard Events heading. Require the
        // independent category rail and the right-hand task tabs as well as the list.
        val rail=rail(screen)
        if(rail.size<2 || rail.count {it.optBoolean("rewardCategorySelected")}!=1) return false
        val tabs=screen.rows().filter { node ->
            val b=node.optJSONArray("bounds") ?: return@filter false
            node.optString("source")=="ocr" && !node.optBoolean("focusedLocalText") &&
                b.optInt(0) >= screen.optInt("width")*.48 && b.optInt(1) < screen.optInt("height")*.24 &&
                caption(node) in com.universal.agent.control.RewardPixels.taskTabs
        }.map(::caption).distinct()
        if (tabs.size>=2) return true
        // This verified game lobby route can land on the seasonal login page rather than the storefront.
        val seasonalLogin = entries.singleOrNull { caption(it).trimEnd('.')=="toplam 200 arkadas jetonu almak icin giris yap" }
        if(seasonalLogin!=null && alreadyShowingSidebar(screen,seasonalLogin)) return true
        // Art-led event pages can land on a promotional preview before showing task tabs.
        // Keep the independent sidebar and selected rail requirements above. The CTA is read-only evidence.
        val w=screen.optInt("width"); val h=screen.optInt("height")
        fun has(x:ClosedFloatingPointRange<Double>, y:ClosedFloatingPointRange<Double>, match:(String)->Boolean) =
            screen.rows().any { node ->
                val b=node.optJSONArray("bounds")
                b!=null && node.optString("source")=="ocr" && !node.optBoolean("focusedLocalText") &&
                    b.optInt(0)/w.toDouble() in x && b.optInt(1)/h.toDouble() in y &&
                    match(fold(node.optString("text")))
            }
        // Full-height seasonal hub: only classify the destination, never a shop action.
        if (has(.09.. .13,.14.. .19) { OcrCaptionIdentity.similar(it,"avatar son hava bukucu etkinlik magazasi") } &&
            has(.89.. .97,.20.. .29) { OcrCaptionIdentity.similar(it,"etkinlik magazasi") } &&
            has(.72.. .80,.52.. .60) { it == "aang zilong" } &&
            has(.71.. .80,.80.. .88) { it.contains("arkadas jetonlari kazan") }) return true
        val eventDates=Regex("""[0-9o]{1,2}/[0-9o]{1,2}\s*[-–]\s*[0-9o]{1,2}/[0-9o]{1,2}""")
        return has(0.28..0.64,.02..0.15) { eventDates.matches(it) } &&
            has(0.28..0.55,.72..0.91) { it.trimEnd(':') in setOf("odul on izlemesi","odul onizlemesi","reward preview","rewards preview") } &&
            has(0.69..0.91,.74..0.95) { it in setOf("git","go") }
    }

    /** Narrow aliases for event pages whose panel title differs from the sidebar caption. */
    fun alreadyShowingSidebar(screen:JSONObject, target:JSONObject):Boolean {
        if(!PipelineSession.usable(screen) || RewardInterruption.blocked(screen)) return false
        val label=caption(target).replace('ı','i')
        // The Avatar campaign paints its page title at the far right; the generic
        // heading matcher cannot bind it to the longer sidebar caption. This is
        // read-only destination proof, not permission to open a store action.
        if(label in setOf("avatar: son hava bukucu etkinlik magazasi","avatar son hava bukucu etkinlik magazasi")) {
            val w=screen.optInt("width"); val h=screen.optInt("height")
            if(w<=0 || h<=0) return false
            fun fields(x:ClosedFloatingPointRange<Double>,y:ClosedFloatingPointRange<Double>,test:(String)->Boolean)=
                screen.rows().filter {n->
                    val b=n.optJSONArray("bounds")
                    b?.length()==4 && n.optString("source")=="ocr" && !n.optBoolean("focusedLocalText") &&
                        b.optInt(0)/w.toDouble() in x && b.optInt(1)/h.toDouble() in y && test(fold(n.optString("text")).replace('ı','i'))
                }
            val sidebarMatch=fields(.08.. .18,.24.. .46) {OcrCaptionIdentity.similar(it,label)}
            val title=fields(.88.. .98,.14.. .34) {OcrCaptionIdentity.similar(it,"etkinlik magazasi")}
            val costume=fields(.66.. .87,.47.. .65) {it.startsWith("aang zilong") && it.contains("kostum")}
            val counter=Regex("""^etkinlik suresi [0-9o]+/[0-9o]+$""")
            val meters=fields(.46.. .86,.84.. .96) {counter.matches(it)}
            return sidebarMatch.size==1 && title.size==1 && costume.size==1 && meters.size>=2 &&
                meters.map {it.getJSONArray("bounds").getInt(0)}.sorted().let {it.last()-it.first()>w*.12}
        }
        if(sidebar(screen).size<3 || rail(screen).count {it.optBoolean("rewardCategorySelected")}!=1) return false
        val w=screen.optInt("width")
        val h=screen.optInt("height")
        fun visible(x:ClosedFloatingPointRange<Double>,y:ClosedFloatingPointRange<Double>,match:(String)->Boolean) =
            screen.rows().any { node ->
                val b=node.optJSONArray("bounds")
                b!=null && node.optString("source")=="ocr" && !node.optBoolean("focusedLocalText") &&
                    b.optInt(0)/w.toDouble() in x && b.optInt(1)/h.toDouble() in y &&
                    match(fold(node.optString("text")).replace('ı','i'))
            }
        if(label=="buyuk takim bulusmasi") {
            val title=Regex("""^buyuk takim bulusmasi(?:[ .!]*[e]? ?[0-9]{1,3}g [0-9]{1,2}sa)?$""")
            return visible(.24.. .36,.07.. .19){title.matches(it)} &&
                visible(.77.. .87,.86.. .97){it=="macera puani topla"} &&
                visible(.84.. .95,.59.. .70){it=="hizli davet"}
        }
        if(label in setOf("dostlar ciftligi","farmpals","farm pals"))
            return eventPanel(screen) && visible(.30.. .61,.06.. .22) {it in setOf("farmpals","farm pals")}
        if(label !in setOf("toplam 200 arkadas jetonu almak icin giris yap.",
            "toplam 200 arkadas jetonu almak icin giris yap")) return false
        return visible(.62.. .82,.09.. .22) {it in setOf("ucretsiz oduller","free rewards")} &&
            visible(.24.. .53,.86.. .98) {it.contains("arkadas jetonu") && it.contains("her gun giris yap")} &&
            screen.rows().count { n ->
                val b=n.optJSONArray("bounds")
                val text=fold(n.optString("text")).replace('ı','i')
                b!=null && n.optString("source")=="ocr" && !n.optBoolean("focusedLocalText") &&
                    b.optInt(0)>w*.60 && b.optInt(1)>h*.20 && b.optInt(3)<h*.73 &&
                    Regex("""^\(tek sefer\) toplamda [0-9]{1,2} gun boyunca giris yap[.!]?$""").matches(text)
            }>=2
    }

    internal fun revalidatedDeferredDrawRoute(before:JSONObject,fresh:JSONObject,args:JSONObject):Boolean {
        if(!PipelineSession.usable(before) || !PipelineSession.usable(fresh) ||
            RewardInterruption.blocked(before) || RewardInterruption.blocked(fresh) ||
            !RewardShopLayout.openDraws(before) || !RewardShopLayout.openDraws(fresh)) return false
        val id=args.optString("id")
        if(id.isBlank() || ScreenConsistency.canExecute("tap",before,fresh,args)) return false
        val original=before.rows().singleOrNull {it.optString("id")==id} ?: return false
        val intended=expected(Detector.ROUTE,before,original) ?: return false
        return intended.kind==Kind.SHOP_DRAW_TAB &&
            RewardShopLayout.drawNavigation(fresh).count {expected(Detector.ROUTE,fresh,it)==intended}==1
    }

    fun evidence(detector: Detector, before: JSONObject, after: JSONObject, target: JSONObject?): Evidence {
        val want=expected(detector,before,target) ?: return Evidence.NO_EVIDENCE
        if (!PipelineSession.usable(after) || want.source != session(after) || before === after)
            return Evidence.NO_EVIDENCE
        if (RewardInterruption.blocked(after) && !(want.kind==Kind.BANG_BANG_CARD && com.universal.agent.control.BangBangCard.receipt(after))) return Evidence.OVERLAY_BLOCKED
        val found=when(want.kind) {
            Kind.HISTORY_EXIT -> RewardHistoryOverlay.closed(before,after)
            Kind.BANG_BANG_CARD -> target!=null && com.universal.agent.control.BangBangCard.progress(before,after,target)
            Kind.MAIL -> RewardMailTabs.entries(before).isEmpty() && RewardMailTabs.entries(after).isNotEmpty()
            Kind.FOLDER -> RewardMailTabs.entries(before).filter(RewardMailTabs::isSelected).none {caption(it)==want.label} &&
                RewardMailTabs.entries(after).filter(RewardMailTabs::isSelected).singleOrNull()?.let(::caption)==want.label
            Kind.MAIL_READ -> RewardMailTabs.entries(after).singleOrNull(RewardMailTabs::isSelected)
                ?.let {caption(it)==want.label && it.opt("attentionBadge")==false} == true
            Kind.MAIL_ATTACHMENT -> !RewardMailTabs.compensationDetail(before) && RewardMailTabs.compensationDetail(after)
            Kind.EVENTS -> !eventPanel(before) && eventPanel(after)
            Kind.SHOP -> !RewardShopLayout.storefront(before) && RewardShopLayout.storefront(after) &&
                (RewardShopLayout.drawNavigation(after).isNotEmpty() || after.rows().any {
                    it.optString("source")=="ocr" && it.optJSONArray("bounds")?.optInt(1,0)?.let { y -> y > after.optInt("height")*.11 }==true &&
                    caption(it) in setOf("one cikan","featured","hazirlik","preparation","cekilis","draw","kahraman","hero")
                })
            Kind.TASKS -> {
                val tabs=after.rows().filter { it.optString("source")=="ocr" && selected(it) &&
                    caption(it) in com.universal.agent.control.RewardPixels.taskTabs }
                val specific=want.label !in genericTasks
                val drawer=RewardPanelLayout.bounds(after)!=null
                val newDrawer=RewardPanelLayout.bounds(before)==null
                if(specific) tabs.singleOrNull()?.let(::caption)==want.label && after.rows().any {
                    it.optString("source")=="ocr" && RewardTaskRows.progress(it.optString("text")).isNotEmpty()
                } && (newDrawer || before.rows().none { selected(it) && caption(it)==want.label })
                else drawer && newDrawer &&
                    (want.label!="adventure-points" || RewardPanelLayout.selectedPointTab(after)!=null)
            }
            Kind.SHOP_DRAW_MENU -> !RewardShopLayout.openDraws(before) && RewardShopLayout.openDraws(after)
            Kind.SHOP_DRAW_TAB -> {
                fun active(s:JSONObject):Boolean = RewardShopLayout.openDraws(s) && s.rows().any { node ->
                    val box=node.optJSONArray("bounds")
                    node.optString("source")=="ocr" && box!=null && box.optInt(0)>s.optInt("width")*.28 &&
                        box.optInt(1)<s.optInt("height")*.34 && caption(node)==want.label
                }
                fun marked(s:JSONObject) = RewardShopLayout.drawNavigation(s).singleOrNull {
                    it.optBoolean("rewardDrawSelected") && it.optString("source")=="ocr"
                }?.let(::caption)
                val was=marked(before)
                val now=marked(after)
                if(now!=null) {
                    // The current unique highlight proves where we are even if OCR or animation
                    // suppressed the previous highlight. A different/unchanged known tab still fails.
                    now==want.label && was!=want.label && !active(before)
                } else !active(before) && active(after)
            }
            Kind.SHOP_EXIT -> !RewardShopLayout.storefront(after) && (
                after.rows().any { it.optString("rewardLobbyRoute").let(::fold) in shop } &&
                    after.rows().any { it.optString("rewardLobbyRoute").let(::fold) in events } ||
                RewardMenuCatalog.entries(after).size>=3 && RewardMenuCatalog.groupKey(after)!=null
            )
            Kind.MAIL_DETAIL_EXIT -> RewardMailTabs.compensationDetail(before) &&
                !RewardMailTabs.compensationDetail(after) && RewardMailTabs.entries(after).size>=2 &&
                RewardMailTabs.compensationRoute(after)!=null
            Kind.EVENTS_EXIT, Kind.MAIL_EXIT -> lobbyRoots(after) &&
                !RewardShopLayout.storefront(after) && RewardMailTabs.entries(after).isEmpty() &&
                !eventPanel(after) && sidebar(after).isEmpty() && RewardPanelLayout.bounds(after)==null
            Kind.CATEGORY -> {
                val current=rail(after)
                val initial=rail(before)
                val active=current.withIndex().singleOrNull { it.value.optBoolean("rewardCategorySelected") }
                if(active!=null && active.index!=want.railIndex) return Evidence.WRONG_CATEGORY
                current.size==want.railSize && active?.index==want.railIndex &&
                    initial.zip(current).all { (old,new) ->
                        abs(old.getJSONArray("bounds").optInt(1)-new.getJSONArray("bounds").optInt(1)) <= after.optInt("height")*.035
                    } && sidebar(after).size>=3 && (sidebar(after)-sidebar(before)).size>=2
            }
            Kind.SIDEBAR -> {
                val w=after.optInt("width");val h=after.optInt("height")
                fun contentTitle(s:JSONObject) = s.rows().any {
                    val b=it.optJSONArray("bounds")
                    it.optString("source")=="ocr" && b!=null && b.optInt(0)>w*.31 && b.optInt(1)<h*.32 &&
                        OcrCaptionIdentity.similar(caption(it),want.label)
                }
                val aliasArrival=target!=null && !alreadyShowingSidebar(before,target) && alreadyShowingSidebar(after,target)
                aliasArrival || (!contentTitle(before) && contentTitle(after) && (RewardMenuCatalog.entries(after).size>=3 ||
                    RewardPanelLayout.bounds(after)!=null))
            }
            Kind.UNKNOWN -> false
        }
        return if(found) Evidence.DESTINATION_MATCHED else Evidence.NO_EVIDENCE
    }
}
