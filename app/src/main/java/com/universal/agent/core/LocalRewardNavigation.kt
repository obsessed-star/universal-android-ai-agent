package com.universal.agent.core

import com.universal.agent.routine.rows
import org.json.JSONArray
import org.json.JSONObject

/** One-shot visible task navigation, never a claim, combat action, coordinate or recorded route. */
class LocalRewardNavigation(
    private val lobbyOrder: List<String>? = null,
    private val taskEntries: Set<String> = setOf("gorevler","tasks","quests","missions","gunluk gorevler","daily tasks")
) {
    private fun catalogCaption(node:JSONObject)=node.optString("rewardCatalogArea").ifBlank {RewardLobbyRoutes.caption(node)}
    private val attempted=linkedSetOf<String>()
    private val deferred=linkedSetOf<String>()
    private val attemptedCategories=linkedSetOf<String>()
    private var returnedFromEventCatalog=false
    private var retriedMarkedEvents=false
    private var retriedRail=false
    private var retriedMarkedSidebar=false
    private var returnedFromShop=false
    private var returnedFromMailbox=false
    private val visitedDrawMenu=linkedSetOf<String>()
    fun outerCandidate(goal:String,screen:JSONObject,coverage:JSONObject=JSONObject()):JSONObject? {
        if(!TaskMemory.requiresRewardCoverage(goal) || !screen.optBoolean("rewardTextOnly") ||
            screen.optString("package")!="com.mobile.legends" || RewardMenuCatalog.entries(screen).size<3 ||
            GameInterruptionDismissal.foregroundInvitation(screen) || RewardReceiptDismissal.candidate(screen)!=null ||
            FreeRewardGuard.restrictedScene(goal,screen)!=null) return null
        val rows=screen.getJSONArray("nodes")
        val candidate=orderOuterCategoryRows(screen,coverage,(0 until rows.length()).map(rows::getJSONObject)).firstOrNull {node ->
            val id=node.optString("id")
            node.optBoolean("rewardCategoryControl") && node.optString("source")=="local-shape" &&
                (id !in attemptedCategories || retriedMarkedEvents && !retriedRail &&
                    (node.opt("attentionBadge")==true || markedChildRecheck(screen,coverage,node))) &&
                !node.optBoolean("rewardCategorySelected") && !node.optBoolean("excludedFromRewardScope") &&
                FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id",id),screen)==null
        } ?: return null
        return JSONObject().put("id",candidate.getString("id"))
    }
    internal fun markedChildRecheck(screen:JSONObject,coverage:JSONObject,node:JSONObject):Boolean {
        if(!retriedMarkedEvents || retriedRail || returnedFromEventCatalog ||
            coverage.optJSONObject("localDotChecks")?.optInt("localRootsVerified")!=3 ||
            node.optString("source")!="local-shape" || !node.optBoolean("rewardCategoryControl") ||
            node.optBoolean("rewardCategorySelected")) return false
        val selected=screen.rows().singleOrNull {it.optString("source")=="local-shape" &&
            it.optBoolean("rewardCategoryControl") && it.optBoolean("rewardCategorySelected")} ?: return false
        val known=observedCategoryGrids(coverage)
        val origin=matchedCategoryGrid(screen,selected,known) ?: return false
        val destination=matchedCategoryGrid(screen,node,known) ?: return false
        if(!origin.third || !destination.third || origin==destination ||
            !coverage.optString("currentMenuGroup").endsWith("/category:"+origin.first+","+origin.second)) return false
        val rows=coverage.optJSONArray("outerCategories") ?: return false
        return (0 until rows.length()).map(rows::getJSONObject).singleOrNull {
            it.optString("grid")==destination.first.toString()+","+destination.second
        }?.optBoolean("historicalMarkedChild")==true
    }

    internal fun orderOuterCategoryRows(screen:JSONObject,coverage:JSONObject,rows:List<JSONObject>):List<JSONObject> {
        val known=observedCategoryGrids(coverage)
        // A red dot changes priority, not eligibility.
        return rows.sortedWith(compareBy<JSONObject> {matchedCategoryGrid(screen,it,known)?.third==true}
            .thenByDescending {it.optBoolean("attentionBadge")})
    }
    private fun observedCategoryGrids(coverage:JSONObject):List<Triple<Int,Int,Boolean>> {
        val known=coverage.optJSONArray("outerCategories") ?: return emptyList()
        return (0 until known.length()).map(known::getJSONObject).mapNotNull { entry ->
            val point=entry.optString("grid").split(',')
            if(point.size!=2) null
            else point[0].toIntOrNull()?.let {x -> point[1].toIntOrNull()?.let {y -> Triple(x,y,entry.optBoolean("visited"))} }
        }
    }
    private fun matchedCategoryGrid(screen:JSONObject,row:JSONObject,known:List<Triple<Int,Int,Boolean>>):Triple<Int,Int,Boolean>? {
        val w=screen.optInt("width");val h=screen.optInt("height")
        val bounds=row.optJSONArray("bounds") ?: return null
        if(w<=0 || h<=0 || bounds.length()!=4 || !row.optBoolean("rewardCategoryControl") ||
            row.optString("source")!="local-shape") return null
        val gx=(bounds.getInt(0)+bounds.getInt(2))/2*50/w
        val gy=(bounds.getInt(1)+bounds.getInt(3))/2*50/h
        return known.singleOrNull {(x,y,_)->kotlin.math.abs(x-gx)<=1 && kotlin.math.abs(y-gy)<=1}
    }

    fun markOuterAttempt(args:JSONObject) {
        if(retriedMarkedEvents) retriedRail=true
        attemptedCategories.add(args.getString("id"))
    }
    fun canReturnToLobby(goal:String,screen:JSONObject,coverage:JSONObject):Boolean {
        if(returnedFromEventCatalog || !TaskMemory.requiresRewardCoverage(goal) || !screen.optBoolean("rewardTextOnly") ||
            screen.optString("package")!="com.mobile.legends" || RewardMenuCatalog.entries(screen).size<3 ||
            GameInterruptionDismissal.foregroundInvitation(screen) || RewardReceiptDismissal.candidate(screen)!=null ||
            ExitConfirmationDismissal.mobileDataPrompt(screen) || FreeRewardGuard.restrictedScene(goal,screen)!=null) return false
        val nodes=screen.getJSONArray("nodes")
        val categories=(0 until nodes.length()).map(nodes::getJSONObject)
            .filter {it.optBoolean("rewardCategoryControl") && it.optString("source")=="local-shape"}
        if(categories.size<2) return false
        val group=coverage.optString("currentMenuGroup")
        val menus=coverage.optJSONArray("menuLists") ?: return false
        val listed=(0 until menus.length()).map(menus::getJSONObject)
        val current=listed.singleOrNull {it.optString("id")==group} ?: return false
        if(current.optBoolean("endObserved") &&
            categories.all {it.optString("id") in attemptedCategories || it.optBoolean("rewardCategorySelected")}) return true
        // RewardProposal only calls this once eligible routes and scrolls are exhausted.
        // A partially audited catalog must not starve the independent Shop and Mail roots.
        // Returning leaves all open menu ends, red dots and pending areas untouched.
        if(!coverage.optBoolean("outerCategoryCatalogObserved")) return false
        val known=observedCategoryGrids(coverage)
        if(known.size!=categories.size || known.any {!it.third}) return false
        val matched=categories.mapNotNull {matchedCategoryGrid(screen,it,known)}
        return matched.toSet()==known.toSet() && matched.size==known.size &&
            known.any {(x,y,_)->group.endsWith("/category:$x,$y")} &&
            listed.any {it.optBoolean("endObserved")}

    }
    fun markReturnedToLobby() { returnedFromEventCatalog=true }
    fun canLeaveShop(goal:String,screen:JSONObject):Boolean =
        !returnedFromShop && TaskMemory.requiresRewardCoverage(goal) && screen.optBoolean("rewardTextOnly") &&
            shopView(screen) && !GameInterruptionDismissal.foregroundInvitation(screen) &&
            RewardReceiptDismissal.candidate(screen)==null && FreeRewardGuard.restrictedScene(goal,screen)==null

    fun shopView(screen:JSONObject):Boolean {
        if(!RewardShopLayout.storefront(screen)) return false
        val nodes=screen.optJSONArray("nodes") ?: return false
        val rows=(0 until nodes.length()).map(nodes::getJSONObject)
        return RewardShopLayout.openDraws(screen) || (rows.any {fold(it.optString("text")) in setOf("one cikanlar","featured")} &&
            rows.any {fold(it.optString("text")) in setOf("kahramanlar","heroes")})
    }
    fun markLeftShop() { returnedFromShop=true }
    fun canLeaveMailbox(goal:String,screen:JSONObject,coverage:JSONObject):Boolean {
        if(returnedFromMailbox || !TaskMemory.requiresRewardCoverage(goal) || !screen.optBoolean("rewardTextOnly") ||
            GameInterruptionDismissal.foregroundInvitation(screen) || RewardReceiptDismissal.candidate(screen)!=null ||
            ExitConfirmationDismissal.exitPrompt(screen)) return false
        val folders=RewardMailTabs.entries(screen)
        val areas=coverage.optJSONArray("areas") ?: return false
        val checked=(0 until areas.length()).map(areas::getJSONArray).filter {it.optString(2)=="exhausted"}
        return folders.isNotEmpty() && folders.all {folder ->
            wasOpenInMailbox(folder,screen,coverage) || identity(folder,screen,coverage) in attempted ||
                checked.any {it.optString(0)==screen.optString("package") && it.optString(1)==catalogCaption(folder)}
        }
    }
    private fun wasOpenInMailbox(folder:JSONObject,screen:JSONObject,coverage:JSONObject):Boolean {
        val opened=coverage.optJSONArray("openedMailFolders") ?: return false
        return (0 until opened.length()).map(opened::getJSONArray).any { row ->
            row.optString(0)==screen.optString("package") && row.optString(1)==catalogCaption(folder)
        }
    }
    fun markLeftMailbox() { returnedFromMailbox=true }
    fun defer(args:JSONObject,screen:JSONObject,coverage:JSONObject) {
        val nodes=screen.optJSONArray("nodes") ?: return
        val node=(0 until nodes.length()).map {nodes.getJSONObject(it)}.singleOrNull {it.optString("id")==args.optString("id")} ?: return
        deferred.add(identity(node,screen,coverage))
    }
    private val lobbyRetries=linkedSetOf<String>()
    fun deferUnverifiedArrival(args:JSONObject,before:JSONObject,after:JSONObject,coverage:JSONObject,accepted:Boolean) {
        val target=before.rows().singleOrNull {it.optString("id")==args.optString("id")}
        val route=target?.optString("rewardLobbyRoute").orEmpty()
        fun paired(screen:JSONObject)=listOf("Mağaza","Etkinlikler").map {label ->
            screen.rows().singleOrNull {it.optString("rewardLobbyRoute")==label && it.optString("source")=="ocr"}
        }
        val prior=paired(before)
        val next=paired(after)
        val w=before.optInt("width"); val h=before.optInt("height")
        val unchanged=accepted && route in setOf("Mağaza","Etkinlikler") &&
            com.universal.agent.routine.PipelineSession.usable(before) &&
            com.universal.agent.routine.PipelineSession.usable(after) &&
            !com.universal.agent.routine.RewardInterruption.blocked(before) &&
            !com.universal.agent.routine.RewardInterruption.blocked(after) &&
            window(before)==window(after) && w>0 && h>0 && w==after.optInt("width") && h==after.optInt("height") &&
            RewardShopLayout.storefront(after).not() && RewardMenuCatalog.entries(after).isEmpty() &&
            prior.zip(next).all { (a,b) ->
                val x=a?.optJSONArray("bounds"); val y=b?.optJSONArray("bounds")
                x?.length()==4 && y?.length()==4 && (0..3).all {i ->
                    kotlin.math.abs(x.optInt(i)-y.optInt(i))<=if(i%2==0) w*.017 else h*.017
                }
            }
        // One fresh retry of a paired lobby navigation target only, never a claim or an uncertain screen.
        if(target!=null && markedEventsRecheck(before,coverage,target)) {
            retriedMarkedEvents=true
            defer(args,before,coverage)
            return
        }
        if(unchanged && lobbyRetries.add(window(before)+"/"+route)) return
        defer(args,before,coverage)
    }
    private val catalogReturns=linkedSetOf<String>()
    private val resolvedReturns=linkedSetOf<String>()
    fun needsResolvedAreaReturn(goal:String,screen:JSONObject,coverage:JSONObject):Boolean {
        if(!TaskMemory.requiresRewardCoverage(goal) || returnKey(screen,coverage) in resolvedReturns ||
            RewardPanelLayout.bounds(screen)!=null || RewardMenuCatalog.entries(screen).isNotEmpty() ||
            GameInterruptionDismissal.foregroundInvitation(screen) || FreeRewardGuard.restrictedScene(goal,screen)!=null) return false
        val area=coverage.optString("lastSelectedArea")
        val areas=coverage.optJSONArray("areas") ?: return false
        if(area.isBlank() || (0 until areas.length()).map {areas.getJSONArray(it)}.none {
            it.optString(0)==screen.optString("package") && it.optString(1)==area && it.optString(2) in setOf("conditional","exhausted","blocked")
        }) return false
        // A known sidebar is the parent destination. Never back out of an unknown root.
        val lists=coverage.optJSONArray("menuLists") ?: return false
        if((0 until lists.length()).none {lists.getJSONObject(it).optString("id").startsWith(window(screen)+"/")}) return false
        val nodes=screen.optJSONArray("nodes") ?: return false
        val rows=(0 until nodes.length()).map {nodes.getJSONObject(it)}
        if(rows.any {it.optBoolean("password") || it.optBoolean("editable") ||
            Regex("emin misiniz|onayla|confirm",RegexOption.IGNORE_CASE).containsMatchIn(it.optString("text"))}) return false
        return rows.any {OcrCaptionIdentity.similar(it.optString("text"),area)}
    }
    fun markResolvedAreaReturned(screen:JSONObject,coverage:JSONObject) {resolvedReturns.add(returnKey(screen,coverage))}
    private var scrollAttempts=0
    private val rejectedSwipes=linkedSetOf<String>()
    private val taskListScrolls=mutableMapOf<String,Int>()
    private val stationaryTaskLists=mutableMapOf<String,Int>()
    private fun taskListKey(screen:JSONObject,coverage:JSONObject,view:RewardTaskList.Viewport) =
        window(screen)+"/"+coverage.optString("lastSelectedArea").ifBlank {view.header}+"/"+view.header

    fun taskListSwipe(goal:String,screen:JSONObject,coverage:JSONObject):JSONObject? {
        if(!TaskMemory.requiresRewardCoverage(goal) || !screen.optBoolean("rewardTextOnly")) return null
        val view=RewardTaskList.read(screen) ?: return null
        val key=taskListKey(screen,coverage,view)
        if((stationaryTaskLists[key] ?: 0)>=2 || (taskListScrolls[key] ?: 0)>=6) return null
        return view.swipe().takeIf {
            swipeIdentity(it,coverage.optString("currentMenuGroup")) !in rejectedSwipes &&
                FreeRewardGuard.rejection(goal,"swipe",it,screen)==null
        }
    }

    fun recordTaskListSwipe(before:JSONObject,after:JSONObject,coverage:JSONObject,accepted:Boolean):String? {
        val old=RewardTaskList.read(before) ?: return null
        val key=taskListKey(before,coverage,old)
        taskListScrolls[key]=(taskListScrolls[key] ?: 0)+1
        val fresh=RewardTaskList.read(after)
        val stationary=accepted && fresh!=null && old.header==fresh.header &&
            RewardMenuCatalog.sameViewport(before,after) && old.sameRows(fresh)
        val repeats=if(stationary) (stationaryTaskLists[key] ?: 0)+1 else 0
        stationaryTaskLists[key]=repeats
        return old.header.takeIf {repeats==2 && fresh?.tone=="gray"}
    }
    private fun swipeIdentity(args:JSONObject,group:String):String =
        group + listOf("x","y","endX","endY").joinToString("/") {(args.optInt(it)/18).toString()}
    fun deferSwipe(args:JSONObject,coverage:JSONObject) {
        rejectedSwipes.add(swipeIdentity(args,coverage.optString("currentMenuGroup")))
    }
    fun scrollCandidate(goal:String,screen:JSONObject,coverage:JSONObject):JSONObject? {
        if(!TaskMemory.requiresRewardCoverage(goal) || scrollAttempts>=24 || FreeRewardGuard.restrictedScene(goal,screen)!=null ||
            GameInterruptionDismissal.foregroundInvitation(screen) || RewardReceiptDismissal.candidate(screen)!=null) return null
        val nodes=screen.optJSONArray("nodes") ?: return null
        if((0 until nodes.length()).any {nodes.getJSONObject(it).optBoolean("password") || nodes.getJSONObject(it).optBoolean("editable")}) return null
        val menu=RewardMenuCatalog.entries(screen)
        if(menu.size<3 || candidate(goal,screen,coverage)!=null) return null
        val group=coverage.optString("currentMenuGroup")
        if(group.isBlank()) return null
        val lists=coverage.optJSONArray("menuLists") ?: return null
        if((0 until lists.length()).any {lists.getJSONObject(it).optString("id")==group && lists.getJSONObject(it).optBoolean("endObserved")}) return null
        val areas=coverage.optJSONArray("areas") ?: return null
        if(menu.any {n->
            val pending=(0 until areas.length()).map {areas.getJSONArray(it)}.singleOrNull {
                fold(it.getString(1))==fold(catalogCaption(n))}?.optString(2).let {it==null || it=="pending"}
            pending && (!screen.optBoolean("rewardTextOnly") ||
                (identity(n,screen,coverage) !in attempted && identity(n,screen,coverage) !in deferred &&
                    fold(catalogCaption(n))!=fold(coverage.optString("lastSelectedArea")) &&
                    !n.optBoolean("excludedFromRewardScope") &&
                    FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id",n.getString("id")),screen)==null))
        }) return null
        val left=menu.minOf {it.getJSONArray("bounds").getInt(0)};val right=menu.maxOf {it.getJSONArray("bounds").getInt(2)}
        val h=screen.optInt("height");val top=menu.minOf {it.getJSONArray("bounds").getInt(1)}
        val bottom=menu.maxOf {it.getJSONArray("bounds").getInt(3)}
        val start=minOf(bottom+(h*.02).toInt(),(h*.92).toInt());val end=maxOf(top,(h*.13).toInt())
        val inset=(h*.08).toInt()
        for ((from,to) in listOf(start to end, (start-inset) to end, start to (end+inset), (start-inset) to (end+inset))) {
            if(from-to<h*.2) continue
            for(x in listOf((left+right)/2,left+(right-left)/5,right-(right-left)/5)) {
                val args=JSONObject().put("x",x).put("endX",x).put("y",from).put("endY",to).put("milliseconds",350)
                if(swipeIdentity(args,group) !in rejectedSwipes && FreeRewardGuard.rejection(goal,"swipe",args,screen)==null)
                    return args
            }
        }
        return null
    }
    private fun window(screen:JSONObject)=screen.optString("package")+"/"+screen.optInt("windowId")
    private fun returnKey(screen:JSONObject,coverage:JSONObject)=window(screen)+"/"+fold(coverage.optString("lastSelectedArea"))+
        (RewardMemoryCard.identity(screen)?.let {"/memory:$it"} ?: "")
    fun needsCatalogReturn(goal:String,screen:JSONObject,coverage:JSONObject):Boolean {
        if(!TaskMemory.requiresRewardCoverage(goal) || returnKey(screen,coverage) in catalogReturns ||
            GameInterruptionDismissal.foregroundInvitation(screen) ||
            FreeRewardGuard.restrictedScene(goal,screen)!=null) return false
        if(RewardMemoryCard.foreground(screen)) return true
        if(RewardPanelLayout.bounds(screen)==null) return false
        // Go/Enter can open the task drawer directly. Seeing that drawer already
        // counts as visiting its Tasks route; do not reopen it from the overview.
        attempted.add(window(screen)+"/"+fold(coverage.optString("lastSelectedArea"))+"/@tasks")
        val array=screen.optJSONArray("nodes") ?: return false
        val nodes=(0 until array.length()).map {array.getJSONObject(it)}
        if((coverage.optJSONArray("areas")?.length() ?: 0)==0 &&
            (!screen.optBoolean("rewardTextOnly") || nodes.none {
                FreeRewardGuard.bulkClaimCaption(it.optString("text")) && it.optString("rewardButtonTone")=="gold"
            })) return true
        val gray=nodes.singleOrNull {it.optString("rewardButtonTone")=="gray" && FreeRewardGuard.bulkClaimCaption(it.optString("text"))}
        val tabs=nodes.filter {routeCaption(it) in com.universal.agent.control.RewardPixels.taskTabs}
        if(gray!=null && tabs.isEmpty() && (coverage.optBoolean("currentAreaAlreadyAudited") ||
                (screen.optBoolean("rewardTextOnly") && RewardTaskRows.inlineProgress(screen,gray).isNotEmpty()))) return true
        // Return once after visiting observed task tabs. This is navigation only:
        // unseen rows and milestones remain pending, never auto-audited as complete.
        val pointPanelWithoutBulk=RewardPanelLayout.selectedPointTab(screen)!=null &&
            nodes.none {FreeRewardGuard.bulkClaimCaption(it.optString("text"))}
        return (gray!=null || pointPanelWithoutBulk) && tabs.size>=2 && tabs.all {it.optString("rewardTabState")=="selected" ||
            it.optBoolean("selected") || identity(it,screen,coverage) in attempted}
    }
    fun markCatalogReturned(screen:JSONObject,coverage:JSONObject=JSONObject()) {catalogReturns.add(returnKey(screen,coverage))}
    fun freshPointTaskRoute(goal:String,before:JSONObject,after:JSONObject,coverage:JSONObject):JSONObject? {
        if(!RewardMenuCatalog.sameViewport(before,after)) return null
        val next=candidate(goal,after,coverage) ?: return null
        val rows=after.getJSONArray("nodes")
        return next.takeIf { (0 until rows.length()).map(rows::getJSONObject).any {
            it.optString("id")==next.optString("id") && it.optString("rewardTaskEntry")=="adventure-points"
        } }
    }
    private fun fold(s:String)=java.text.Normalizer.normalize(s.lowercase(java.util.Locale.ROOT),java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"),"").replace('ı','i').replace(Regex("\\s+")," ").trim()
    private fun taskCaption(s:String)=fold(s).replace(Regex("^[a-z0-9]\\s+(?=(?:gorevler|tasks|quests|missions)$)"),"")
    private fun routeCaption(node:JSONObject)=node.optString("rewardTaskEntry").ifBlank {
        node.optString("rewardTaskTab").ifBlank {taskCaption(catalogCaption(node))}
    }
    private fun identity(node:JSONObject,screen:JSONObject,coverage:JSONObject):String {
        val caption=routeCaption(node)
        val route=if(listOf("gorevler","tasks","quests","missions").any {oneOcrError(caption,it)}) "@tasks" else caption
        val area=when {
            caption in rootMenus -> "@root"
            node.has("rewardCatalogArea") -> "@catalog"
            else -> fold(coverage.optString("lastSelectedArea"))
        }
        return screen.optString("package")+"/"+screen.optInt("windowId")+"/"+area+"/"+route
    }
    private fun oneOcrError(a:String,b:String):Boolean {
        if(kotlin.math.abs(a.length-b.length)>1) return false
        if(a.length==b.length) return a.indices.count {a[it]!=b[it]}<=1
        val shorter=if(a.length<b.length) a else b;val longer=if(a.length<b.length) b else a
        return longer.indices.any {longer.removeRange(it,it+1)==shorter}
    }
    private fun markedEventsRecheck(screen:JSONObject,coverage:JSONObject,node:JSONObject):Boolean =
        returnedFromEventCatalog && !retriedMarkedEvents && screen.optBoolean("rewardTextOnly") &&
            screen.optString("package")=="com.mobile.legends" &&
            com.universal.agent.routine.PipelineSession.usable(screen) &&
            !com.universal.agent.routine.RewardInterruption.blocked(screen) &&
            coverage.optJSONObject("localDotChecks")?.optInt("localRootsVerified")==3 &&
            fold(node.optString("rewardLobbyRoute"))=="etkinlikler" && node.optString("source")=="ocr" &&
            node.opt("attentionBadge")==true && screen.rows().count {
                it.optString("source")=="ocr" && fold(it.optString("rewardLobbyRoute"))=="magaza"
            }==1

    private fun mayRecheckMarkedSidebar(node:JSONObject,screen:JSONObject,coverage:JSONObject):Boolean {
        if(!retriedMarkedEvents || retriedMarkedSidebar || returnedFromEventCatalog ||
            !screen.optBoolean("rewardTextOnly") || screen.optString("package")!="com.mobile.legends" ||
            coverage.optJSONObject("localDotChecks")?.optInt("localRootsVerified")!=3 ||
            node.optString("source")!="ocr" || node.opt("attentionBadge")!=true ||
            identity(node,screen,coverage) !in attempted || identity(node,screen,coverage) in deferred) return false
        val selected=screen.rows().singleOrNull {
            it.optString("source")=="local-shape" && it.optBoolean("rewardCategoryControl") &&
                it.optBoolean("rewardCategorySelected")
        } ?: return false
        if(selected.opt("attentionBadge")!=true) return false
        val grid=matchedCategoryGrid(screen,selected,observedCategoryGrids(coverage)) ?: return false
        if(!grid.third || !coverage.optString("currentMenuGroup").endsWith("/category:${grid.first},${grid.second}")) return false
        return RewardMenuCatalog.entries(screen).count {
            it.opt("attentionBadge")==true && fold(catalogCaption(it))==fold(catalogCaption(node))
        }==1
    }

    fun candidate(goal:String,screen:JSONObject,coverage:JSONObject):JSONObject? {
        if(!TaskMemory.requiresRewardReceipt(goal) || TaskMemory.singleRewardRequested(goal) || attempted.size>=64 ||
            RewardMemoryCard.foreground(screen) || FreeRewardGuard.restrictedScene(goal,screen)!=null ||
            GameInterruptionDismissal.foregroundInvitation(screen)) return null
        val pkg=screen.optString("package")
        if(pkg.isBlank() || pkg=="com.universal.agent" || pkg.startsWith("com.android.")) return null
        val array=screen.optJSONArray("nodes") ?: return null
        val nodes=(0 until array.length()).map {array.getJSONObject(it)}
        if(PromotionDismissal.announcement(array,screen.optInt("width"),screen.optInt("height"))) return null
        if(nodes.any {it.optBoolean("editable") || it.optBoolean("password")}) return null
        if (RewardReceiptDismissal.drawReceiptHeading(screen)!=null) return null
        if(shopView(screen)) {
            if(!screen.optBoolean("rewardTextOnly") || RewardReceiptDismissal.candidate(screen)!=null ||
                ExitConfirmationDismissal.exitPrompt(screen)) return null
            val next=RewardShopLayout.drawNavigation(screen).firstOrNull {node->
                !node.optBoolean("rewardDrawSelected") && RewardShopLayout.label(node) !in visitedDrawMenu &&
                    identity(node,screen,coverage) !in deferred &&
                    FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id",node.getString("id")),screen)==null
            }
            return next?.let {JSONObject().put("id",it.getString("id"))}
        }
        if(nodes.any {Regex("emin misiniz|onayla|confirm|satın al|purchase|tebrikler",RegexOption.IGNORE_CASE).containsMatchIn(it.optString("text"))}) return null
        val menu=RewardMenuCatalog.entries(screen)
        if(menu.size>=3 && coverage.optBoolean("outerCategoryCatalogRequired") && !coverage.optBoolean("outerCategoryCatalogObserved") &&
            !screen.optBoolean("rewardTextOnly")) return null
        if(menu.size<3 && nodes.any {Regex("ödül ön.?izle|reward preview",RegexOption.IGNORE_CASE).containsMatchIn(it.optString("text"))}) return null
        val edge=menu.maxOfOrNull {it.getJSONArray("bounds").getInt(2)}
        val selected=coverage.optString("lastSelectedArea")
        val routes=nodes.filter {n->
            val text=routeCaption(n);val b=n.optJSONArray("bounds")
            val tasks=text in taskEntries || text in com.universal.agent.control.RewardPixels.taskTabs ||
                (menu.size>=3 && text.length>=5 && listOf("gorevler","tasks","quests","missions").any {oneOcrError(text,it)})
            val enter=text in setOf("git","go","enter") && selected.isNotBlank() &&
                (fold(selected).contains("ucretsiz") || fold(selected).contains("free") ||
                    (pkg=="com.mobile.legends" && menu.size>=3 && OcrCaptionIdentity.similar(selected,"Kayan Yıldız Tırmanışı")))
            val pointTasks=pkg=="com.mobile.legends" && menu.size>=3 && text=="adventure-points"
            (tasks || enter || pointTasks) && b!=null && (edge==null || b.getInt(0)>edge+screen.optInt("width")*.02) &&
                n.optBoolean("enabled",true) && !n.optBoolean("selected") && !n.optBoolean("checked") && n.optString("rewardTabState")!="selected" &&
                !n.optBoolean("excludedFromRewardScope") && !n.optBoolean("focusedLocalText") &&
                n.optString("id").isNotBlank() && identity(n,screen,coverage) !in attempted && identity(n,screen,coverage) !in deferred &&
                FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id",n.getString("id")),screen)==null
        }
        // Prefer a fresh, unambiguous marked route over blind choices; a badge
        // cannot turn a shop tile, claim button or paid action into a route.
        val markedRoutes=routes.filter {it.optBoolean("attentionBadge")}
        if(markedRoutes.size==1 && pkg=="com.mobile.legends") return JSONObject().put("id",markedRoutes.single().getString("id"))
        if(routes.size==1 && (pkg!="com.mobile.legends" || menu.isNotEmpty() ||
                selected.isNotBlank() || RewardPanelLayout.bounds(screen)!=null)) {
            return JSONObject().put("id",routes.single().getString("id"))
        }
        if(routes.size>1 && RewardPanelLayout.bounds(screen)!=null && screen.optBoolean("rewardTextOnly") &&
            nodes.any {it.optString("rewardTabState")=="selected" && routeCaption(it) in com.universal.agent.control.RewardPixels.taskTabs}) {
            routes.firstOrNull {it.optString("rewardTabState")=="other"}?.let {return JSONObject().put("id",it.getString("id"))}
        }
        if(routes.size>1 && (menu.isNotEmpty() || RewardPanelLayout.bounds(screen)!=null)) return null
        if(RewardPanelLayout.bounds(screen)!=null) return null
        val areas=coverage.optJSONArray("areas") ?: JSONArray()
        fun status(label:String)=(0 until areas.length()).map {areas.getJSONArray(it)}
            .singleOrNull {fold(it.getString(1))==fold(label)}?.optString(2) ?: "pending"
        val mailTabs=RewardMailTabs.entries(screen)
        if(mailTabs.isNotEmpty()) {
            if(RewardMailTabs.compensationDetail(screen)) return null
            if(com.universal.agent.routine.DailyGoal.allowsMailRead(goal)) {
                RewardMailTabs.markReadTarget(screen)?.let { row ->
                    val args=JSONObject().put("id",row.getString("id"))
                    if(identity(row,screen,coverage) !in attempted && identity(row,screen,coverage) !in deferred &&
                        FreeRewardGuard.rejection(goal,"tap",args,screen)==null) return args
                }
            }
            RewardMailTabs.compensationRoute(screen)?.let { row ->
                val args=JSONObject().put("id",row.getString("id"))
                if(identity(row,screen,coverage) !in attempted && identity(row,screen,coverage) !in deferred &&
                    FreeRewardGuard.rejection(goal,"tap",args,screen)==null) return args
            }
            if(!screen.optBoolean("rewardTextOnly") &&
                mailTabs.any {fold(catalogCaption(it))==fold(selected) && status(catalogCaption(it))=="pending"}) return null
            return mailTabs.sortedByDescending {it.optBoolean("attentionBadge")}.firstOrNull {node ->
                val label=catalogCaption(node)
                node.optBoolean("enabled",true) && !RewardMailTabs.isSelected(node) && !node.optBoolean("checked") &&
                    !wasOpenInMailbox(node,screen,coverage) &&
                    status(label)=="pending" && identity(node,screen,coverage) !in attempted && identity(node,screen,coverage) !in deferred &&
                    FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id",node.getString("id")),screen)==null
            }?.let {JSONObject().put("id",it.getString("id"))}
        }
        val current=menu.firstOrNull {fold(catalogCaption(it))==fold(selected)}
        if(menu.isNotEmpty()) {
            if(current!=null && status(selected)=="pending" && !screen.optBoolean("rewardTextOnly")) return null
            val next=menu.sortedByDescending {it.optBoolean("attentionBadge")}.firstOrNull {n->n!==current && !n.optBoolean("excludedFromRewardScope") &&
                !com.universal.agent.routine.RewardArrival.alreadyShowingSidebar(screen,n) &&
                status(catalogCaption(n))=="pending" &&
                (identity(n,screen,coverage) !in attempted || mayRecheckMarkedSidebar(n,screen,coverage)) &&
                identity(n,screen,coverage) !in deferred &&
                FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id",n.getString("id")),screen)==null}
            return next?.let {JSONObject().put("id",it.getString("id"))}
        }
        val rootCandidates=(lobbyOrder ?: rootMenus).mapNotNull {caption->
            if(caption in shopLabels && returnedFromShop) return@mapNotNull null
            if(caption in setOf("posta","mail") && returnedFromMailbox) return@mapNotNull null
            val candidates=nodes.filter {n->fold(RewardLobbyRoutes.caption(n))==caption && n.optBoolean("enabled",true) && !n.optBoolean("selected") &&
                !n.optBoolean("checked") && !n.optBoolean("excludedFromRewardScope") && !n.optBoolean("focusedLocalText") &&
                n.optJSONArray("bounds")!=null && n.optString("id").isNotBlank() &&
                (markedEventsRecheck(screen,coverage,n) ||
                    status(RewardLobbyRoutes.caption(n))=="pending" && identity(n,screen,coverage) !in attempted) &&
                identity(n,screen,coverage) !in deferred && FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id",n.getString("id")),screen)==null}
            candidates.singleOrNull()
        }
        val localShop=rootCandidates.firstOrNull {fold(RewardLobbyRoutes.caption(it)) in shopLabels}
            .takeIf {pkg=="com.mobile.legends" && screen.optBoolean("rewardTextOnly")}
        val localMailbox=rootCandidates.firstOrNull {it.optString("id")=="shape.reward-mailbox"}
            .takeIf {pkg=="com.mobile.legends" && screen.optBoolean("rewardTextOnly")}
        // Red dots change the order of already guard-validated root destinations, not the
        // set of allowed actions, and unmarked roots remain eligible for the coverage sweep.
        val markedRoot=rootCandidates.firstOrNull {
            it.optString("source")=="ocr" && it.optString("rewardLobbyRoute").isNotBlank() &&
                it.opt("attentionBadge")==true
        }.takeIf {pkg=="com.mobile.legends" && screen.optBoolean("rewardTextOnly")}
        val nextRoot=if (lobbyOrder != null) markedRoot ?: rootCandidates.firstOrNull()
            else localShop ?: localMailbox ?: if(pkg=="com.mobile.legends") rootCandidates.firstOrNull {it.optBoolean("attentionBadge")}
            ?: rootCandidates.firstOrNull() else rootCandidates.firstOrNull()
        return nextRoot?.let {JSONObject().put("id",it.getString("id"))}
    }
    fun record(name:String,args:JSONObject,screen:JSONObject,coverage:JSONObject) {
        if(name=="swipe") {scrollAttempts++;return}
        if(name!="tap") return
        val nodes=screen.optJSONArray("nodes") ?: return
        val node=(0 until nodes.length()).map {nodes.getJSONObject(it)}.singleOrNull {it.optString("id")==args.optString("id")} ?: return
        if(markedEventsRecheck(screen,coverage,node)) {
            retriedMarkedEvents=true
            returnedFromEventCatalog=false
            // Allow just the marked rail on the focused revisit; the other categories
            // and all previous unresolved evidence remain in the ledger.
            retriedRail=false
        }
        if(mayRecheckMarkedSidebar(node,screen,coverage)) retriedMarkedSidebar=true
        if(RewardShopLayout.drawNavigation(screen).any {it===node}) visitedDrawMenu.add(RewardShopLayout.label(node))
        attempted.add(identity(node,screen,coverage))
        while(attempted.size>64) attempted.remove(attempted.first())
    }
    companion object {
        internal fun allowsRoot(label: String) = label in rootMenus
        private val shopLabels=setOf("magaza","shop")
        private val rootMenus=listOf("etkinlikler","events","gunluk oduller","daily rewards","gunluk gorevler","daily tasks",
            "gelen kutusu","inbox","posta","mail","magaza","shop","yildiz uyelik","uyelik","starlight")
    }
}
