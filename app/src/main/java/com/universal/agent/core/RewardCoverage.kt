package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Observed navigation frontier. Assessments remain model assessments, never receipts. */
class RewardCoverage {
    private val areas=linkedMapOf<String,JSONObject>()
    private val observed=linkedMapOf<String,LinkedHashSet<String>>()
    private val observedRows=linkedMapOf<String,String>()
    private var catalogPackage=""
    private var overflow=false
    private var lastSelectedArea=""
    private var previousLocalLobby:JSONObject?=null
    private var localLobbyZeroDots=false
    private val verifiedLocalRoots=linkedSetOf<com.universal.agent.routine.RewardArrival.Kind>()

    internal fun recordVerifiedLocalRoot(kind:com.universal.agent.routine.RewardArrival.Kind) {
        if(kind in LocalCatalogEligibility.roots) verifiedLocalRoots.add(kind)
    }

    private fun locallyAuditedCatalog():Boolean=outerCatalogObserved && LocalCatalogEligibility.complete(
        verifiedLocalRoots, localLobbyZeroDots, nestedDots.validated(), remainingAttentionAreas().size,
        overflow, outerTabs.values.map {it.optBoolean("visited")}, menuLists.values.toList(),
        areas.values.map {it.optString("status")}
    )

    private fun resetLobbyProof() {
        previousLocalLobby=null
        localLobbyZeroDots=false
    }

    internal fun currentLobbyHasNoRedDots():Boolean = localLobbyZeroDots

    private fun observeLocalLobbyBadges(screen:JSONObject) {
        // Missing OCR or a modal is not a cleared dot. Recheck the independently recognized paired
        // lobby controls twice after navigation; never promote a trace of a hidden page to zero dots.
        if(!screen.optBoolean("rewardTextOnly") ||
            !com.universal.agent.routine.PipelineSession.usable(screen) ||
            com.universal.agent.routine.RewardInterruption.blocked(screen) ||
            RewardMenuCatalog.entries(screen).isNotEmpty() || RewardShopLayout.storefront(screen) ||
            RewardMailTabs.entries(screen).isNotEmpty()) {
            resetLobbyProof()
            return
        }
        val nodes=screen.getJSONArray("nodes")
        val rows=(0 until nodes.length()).map(nodes::getJSONObject)
        val routes=listOf("Mağaza","Etkinlikler").map { label ->
            rows.singleOrNull {it.optString("source")=="ocr" && it.optString("rewardLobbyRoute")==label &&
                it.optJSONArray("bounds")?.length()==4 && it.has("attentionBadge") && !it.optBoolean("attentionBadge")}
        }
        val mailbox=rows.singleOrNull { it.optString("source")=="local-shape" &&
            it.optString("id")=="shape.reward-mailbox" && it.optJSONArray("bounds")?.length()==4 &&
            it.opt("attentionBadge")==false }
        if(mailbox==null || routes.any {it==null} || rows.any {
            it.optBoolean("attentionBadge") || it.optBoolean("upperBannerBadge") || it.optBoolean("dailySurpriseBadge")
        }) {
            resetLobbyProof()
            return
        }
        val prior=previousLocalLobby
        if(prior===screen) return
        val width=screen.optInt("width"); val height=screen.optInt("height")
        localLobbyZeroDots=prior!=null && prior.optInt("windowId")==screen.optInt("windowId") &&
            width>0 && height>0 && prior.optInt("width")==width && prior.optInt("height")==height &&
            (routes+mailbox).all { fresh ->
                requireNotNull(fresh)
                val oldArray=prior.getJSONArray("nodes")
                val old=(0 until oldArray.length()).map(oldArray::getJSONObject).singleOrNull {
                    if(fresh===mailbox) it.optString("id")==fresh.optString("id") &&
                        it.optString("source")=="local-shape" && it.opt("attentionBadge")==false
                    else it.optString("rewardLobbyRoute")==fresh.optString("rewardLobbyRoute")
                }?.optJSONArray("bounds") ?: return@all false
                val freshBounds=fresh.getJSONArray("bounds")
                (0..3).all { i ->
                    kotlin.math.abs(old.optInt(i)-freshBounds.optInt(i)) <= (if(i%2==0) width else height)*.018
                }
            }
        previousLocalLobby=screen
    }
    private val aliases=linkedMapOf<String,String>()
    private data class MenuEntry(val label:String,val y:Int,val firstLine:String)
    private var previousMenu=emptyList<MenuEntry>()
    private val seenMenuCaptions=linkedMapOf<String,LinkedHashMap<String,MenuEntry>>()
    private var previousMenuPackage=""
    private var previousMenuGroup=""
    private val attention=linkedMapOf<String,Boolean>()
    private val nestedDots=ObservedRedDots()
    internal fun nestedDotCount(state:ObservedRedDots.State)=nestedDots.tally(state)

    internal fun confirmedLocalRewardMayChangeDots() {
        resetLobbyProof()
        nestedDots.invalidateClearEvidence()
        catalogPackage=""
    }

    internal fun localDotChecks()=JSONObject().put("lobbyClear",localLobbyZeroDots)
        .put("nestedPresent",nestedDots.tally(ObservedRedDots.State.PRESENT))
        .put("nestedUnknown",nestedDots.tally(ObservedRedDots.State.UNKNOWN))
        .put("nestedClear",nestedDots.tally(ObservedRedDots.State.CLEAR))
        .put("allObservedNestedClear",nestedDots.validated())
        .put("catalogAudited",catalogPackage.isNotBlank() || locallyAuditedCatalog())
        .put("localRootsVerified",verifiedLocalRoots.size)
        .put("localCatalogAudited",locallyAuditedCatalog())

    private fun observeNestedDots(screen:JSONObject, entries:List<JSONObject>, mailTabs:List<JSONObject>) {
        if(!screen.optBoolean("rewardTextOnly") ||
            !com.universal.agent.routine.PipelineSession.usable(screen) ||
            com.universal.agent.routine.RewardInterruption.blocked(screen)) {
            nestedDots.interrupt()
            return
        }
        val nodes=screen.getJSONArray("nodes")
        val read=linkedMapOf<String,Boolean?>()
        fun put(id:String, node:JSONObject) {
            val badge=node.opt("attentionBadge") as? Boolean
            read[id]=when {
                !read.containsKey(id) -> badge
                read[id]==true || badge==true -> true
                else -> null // Ambiguous duplicate must not serve as clear evidence.
            }
        }
        if(currentMenuGroup.isNotBlank()) for(n in entries) {
            val label=n.optString("rewardCatalogArea")
            if(label.isNotBlank()) put("event/$currentMenuGroup/"+caption(label),n)
        }
        for(n in mailTabs) {
            val label=n.optString("rewardCatalogArea")
            if(label.isNotBlank()) put("mail/"+caption(label),n)
        }
        if(RewardShopLayout.openDraws(screen)) for(n in RewardShopLayout.drawNavigation(screen)) {
            put("draw/"+RewardShopLayout.label(n),n)
        }
        for(i in 0 until nodes.length()) {
            val n=nodes.getJSONObject(i)
            if(n.optBoolean("rewardCategoryControl") && n.optString("source")=="local-shape" &&
                outerCatalogObserved && entries.size>=3){
                val b=n.optJSONArray("bounds") ?: continue
                if(b.length()!=4 || screen.optInt("width")<=0 || screen.optInt("height")<=0) continue
                val id=tabKey(screen,(b.optInt(0)+b.optInt(2))/2,(b.optInt(1)+b.optInt(3))/2)
                if(id in outerTabs) put("category/"+id,n)
            }
            val tab=n.optString("rewardTaskTab")
            if(tab.isNotBlank() && lastSelectedArea.isNotBlank() && n.optString("source")=="ocr")
                put("task/"+outerCategory+"/"+caption(lastSelectedArea)+"/"+caption(tab),n)
        }
        nestedDots.observe(screen,read)
    }
    private var bannerMarked=false
    private var dailySurpriseMarked=false
    private val menuLists=linkedMapOf<String,Boolean>()
    private var currentMenuGroup=""
    private var navigationVersion=0
    private var lastAssessmentNavigation=-1
    private var lastAssessmentArea=""
    private var outerCategory=""
    private var awaitingLocalEventCategory=false

    /** Called only after independently proving a lobby-to-Events transition. */
    internal fun beginVerifiedEventEntry() {
        if (!outerCatalogObserved) return
        outerCategory=""
        awaitingLocalEventCategory=true
        previousMenuGroup=""
        previousMenu=emptyList()
        pendingMenuEnd=null
        lastSelectedArea=""
    }
    private var outerCatalogRequired=false
    private var outerCatalogObserved=false
    private val outerTabs=linkedMapOf<String,JSONObject>()
    private val openedMailFolders=linkedSetOf<String>()
    private val exploredFreeTaskLists=linkedSetOf<Pair<String,String>>()
    fun needsOuterCatalog()=outerCatalogRequired && !outerCatalogObserved
    private fun tabKey(screen:JSONObject,x:Int,y:Int):String {
        val gx=x*50/screen.getInt("width");val gy=y*50/screen.getInt("height")
        return outerTabs.keys.singleOrNull {key->val p=key.split(',');
            kotlin.math.abs(p[0].toInt()-gx)<=1 && kotlin.math.abs(p[1].toInt()-gy)<=1} ?: "$gx,$gy"
    }
    fun recordOuterCatalog(screen:JSONObject,targets:JSONArray) {
        if(!outerCatalogRequired || RewardMenuCatalog.entries(screen).size<3) return
        val w=screen.optInt("width");val h=screen.optInt("height")
        val tabs=(0 until targets.length()).map {targets.getJSONObject(it)}.filter {
            it.optString("navigationCorner")=="left_edge" && it.optString("role") in setOf("navigate","unknown") &&
                it.optInt("x") in 0 until (w*.12).toInt() && it.optInt("y") in (h*.1).toInt()..(h*.9).toInt()
        }
        if(tabs.size<2 || tabs.maxOf {it.getInt("y")}-tabs.minOf {it.getInt("y")}<h*.1) return
        tabs.forEach {t->outerTabs.putIfAbsent(tabKey(screen,t.getInt("x"),t.getInt("y")),
            JSONObject().put("label",t.optString("label").take(80)).put("visited",false))}
        outerCatalogObserved=true;catalogPackage=""
    }
    private fun outerIssue():String? = if(!outerCatalogRequired) null else if(!outerCatalogObserved)
        "Outer event categories are not inspected; use inspect_navigation left_edge." else if(outerTabs.values.any {!it.getBoolean("visited")})
        "Observed outer event categories remain unvisited; inspect_navigation left_edge and explore each actual category." else null
    private val inspectedOverviews=linkedSetOf<String>()
    fun needsOverview(screen:JSONObject):Boolean = lastSelectedArea.isNotBlank() &&
        key(screen.optString("package"),lastSelectedArea) in areas &&
        key(screen.optString("package"),lastSelectedArea) !in inspectedOverviews &&
        RewardPanelLayout.bounds(screen)==null && !GameInterruptionDismissal.foregroundInvitation(screen) &&
        !PromotionDismissal.announcement(screen.optJSONArray("nodes") ?: JSONArray(),screen.optInt("width"),screen.optInt("height"))
    fun recordOverview(screen:JSONObject) {
        if(needsOverview(screen)) inspectedOverviews.add(key(screen.optString("package"),lastSelectedArea))
    }
    fun recordOuterNavigation(before:JSONObject,after:JSONObject,x:Int,y:Int) {
        if(before.optString("package")!=after.optString("package") || before.optInt("windowId")!=after.optInt("windowId") ||
            RewardMenuCatalog.entries(before).size<3 || RewardMenuCatalog.entries(after).size<3 || RewardMenuCatalog.sameViewport(before,after)) return
        outerCategory=tabKey(before,x,y) // Read-only identity, never a tap location.
        outerTabs[outerCategory]?.put("visited",true)
        lastSelectedArea="";catalogPackage=""
    }
    fun observedReceipt(pkg:String) {
        catalogPackage=""
        val id=key(pkg,lastSelectedArea)
        inspectedOverviews.remove(id)
        areas[id]?.remove("taskPanelAssessment")
        if(areas[id]?.optString("status") in setOf("exhausted","conditional")) areas[id]?.put("status","pending")
    }
    fun recordFreeTaskListEnd(header:String) {
        exploredFreeTaskLists.add(lastSelectedArea to header)
    }
    private fun group(screen:JSONObject):String? {
        val pkg=screen.optString("package")
        val prefix=pkg+"/"+screen.optInt("windowId")+"/"
        if(outerCategory.isNotBlank() && RewardMenuCatalog.entries(screen).isNotEmpty()) {
            val categoryGroup=menuLists.keys.singleOrNull {it.startsWith(prefix) && it.endsWith("/category:$outerCategory")}
            if(categoryGroup!=null) {
                val nodes=screen.getJSONArray("nodes")
                val selected=(0 until nodes.length()).map(nodes::getJSONObject).singleOrNull {
                    it.optBoolean("rewardCategoryControl") && it.optBoolean("rewardCategorySelected")
                }
                val b=selected?.optJSONArray("bounds")
                if(b!=null && tabKey(screen,(b.optInt(0)+b.optInt(2))/2,(b.optInt(1)+b.optInt(3))/2)==outerCategory)
                    return categoryGroup
            }
        }
        val base=RewardMenuCatalog.groupKey(screen) ?: return null
        val raw=if(outerCategory.isBlank()) base else "$base/category:$outerCategory"
        if(raw in menuLists) return raw
        // The same observed News pane alternates between Haber and Haberler
        // on successive OCR frames. The title alone cannot merge two catalogs.
        val equivalentNewsHeadings=setOf("haber","haberler")
        val notedHeading=raw.removePrefix(prefix).substringBefore("/category:")
        if(outerCategory.isNotBlank() && outerTabs[outerCategory]?.optBoolean("visited")==true &&
            notedHeading in equivalentNewsHeadings) {
            val fresh=RewardMenuCatalog.entries(screen)
            val alias=menuLists.keys.singleOrNull {known->
                known.startsWith(prefix) && known.endsWith("/category:$outerCategory") &&
                    known.removePrefix(prefix).substringBefore("/category:") in equivalentNewsHeadings &&
                    fresh.size>=3 && fresh.count { row ->
                        val y=row.getJSONArray("bounds").getInt(1)
                        seenMenuCaptions[known]?.values?.count {old->
                            kotlin.math.abs(y-old.y)<=12 && OcrCaptionIdentity.similar(row.optString("text"),old.label)
                        }==1
                    } >= kotlin.math.ceil(fresh.size*.8).toInt()
            }
            if(alias!=null) return alias
        }
        if(previousMenuGroup.startsWith(prefix) && previousMenuGroup.substringAfter("/category:","")==outerCategory &&
            RewardMenuCatalog.entries(screen).count { entry ->
                val label=entry.optString("text")
                val y=entry.getJSONArray("bounds").getInt(1)
                previousMenu.any {(text,oldY)->kotlin.math.abs(y-oldY)<screen.optInt("height")*.025 &&
                    OcrCaptionIdentity.similar(label,text)}
            }>=2) return previousMenuGroup
        val similar=menuLists.keys.filter {it.startsWith(prefix) &&
            it.substringAfter("/category:","")==raw.substringAfter("/category:","") &&
            OcrCaptionIdentity.similar(it.removePrefix(prefix).substringBefore("/category:"),raw.removePrefix(prefix).substringBefore("/category:"))}
        return similar.singleOrNull() ?: raw
    }
    private var pendingMenuEnd: Pair<String,JSONObject>?=null
    fun needsMenuEndConfirmation(args:JSONObject,screen:JSONObject):Boolean {
        val (id,previous)=pendingMenuEnd ?: return false
        return menuLists[id]!=true && group(screen)==id && RewardMenuCatalog.sameViewport(previous,screen) &&
            swipesMenu(args,screen)
    }
    private fun swipesMenu(args:JSONObject,screen:JSONObject):Boolean {
        val entries=RewardMenuCatalog.entries(screen)
        if(entries.isEmpty()) return false
        val left=entries.minOf {it.getJSONArray("bounds").getInt(0)}
        val right=entries.maxOf {it.getJSONArray("bounds").getInt(2)}
        return args.optInt("x",-1) in left..right && args.optInt("endX",-1) in left..right &&
            args.optInt("y")-args.optInt("endY")>=screen.optInt("height")*.2
    }
    fun recordMenuScroll(args:JSONObject,before:JSONObject,after:JSONObject) {
        val previous=pendingMenuEnd
        pendingMenuEnd=null
        val id=group(before) ?: return
        if(!swipesMenu(args,before)) return
        if(group(after)!=id || !RewardMenuCatalog.sameViewport(before,after)) {
            menuLists[id]=false
            return
        }
        if(previous?.first==id && RewardMenuCatalog.sameViewport(previous.second,before)) {
            menuLists[id]=true
        } else {
            pendingMenuEnd=id to JSONObject(after.toString())
            menuLists.putIfAbsent(id,false)
        }
    }
    private fun areaCaption(label:String):Boolean {
        val value=caption(label)
        if(value in setOf("ucretsiz","free","hepsini al","hepsini ai","tumunu al","collect all","claim all","topla","collect","claim")) return false
        if(value.matches(Regex("[0-9\\s.,/()%+?-]+"))) return false
        if(value.matches(Regex("(?:o?\\s*[0-9]+\\s*)(?:mucadele|challenge|draw|cekilis)"))) return false
        if(value.matches(Regex("(?:hedef|gunluk|haftalik|progress|target)\\s*[?( ]*[0-9]+\\s*/\\s*[0-9]+[)? ]*"))) return false
        return !(value.any(Char::isDigit) && Regex("(?:mac at|giris yap|play [0-9]+ matches?|log in)[.! ]*$").containsMatchIn(value))
    }
    private fun rawKey(pkg:String,label:String)=pkg+"/"+caption(label)
    private fun key(pkg:String,label:String)=aliases[rawKey(pkg,label)] ?: rawKey(pkg,label)
    private fun caption(value:String)=java.text.Normalizer.normalize(value.trim().lowercase(Locale.ROOT),java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"),"").replace('ı','i').replace(Regex("\\s+")," ").trimEnd(' ','?','!','.')
    private fun MenuEntry.matchesParagraph(other:MenuEntry):Boolean {
        val (short,long)=if(label.length<=other.label.length) this to other else other to this
        return short.label.length>=6 && caption(short.label)==caption(short.firstLine) &&
            caption(short.label)==caption(long.firstLine) && long.label.endsWith('.') &&
            caption(long.label)!=caption(long.firstLine)
    }
    private fun observedLabel(pkg:String,value:String,screen:JSONObject):String {
        if(observed[pkg]?.contains(value)==true) return value
        val nodes=screen.getJSONArray("nodes")
        val matches=(0 until nodes.length()).map {nodes.getJSONObject(it)}
            .filterNot {it.optBoolean("password") || it.optBoolean("editable")}
            .flatMap {listOf(it.optString("text"),it.optString("description"))}.map {it.trim()}
            .filter {it.isNotBlank() && caption(it)==caption(value) && observed[pkg]?.contains(it)==true}.distinct()
        require(matches.size==1) {"Area name was never observed uniquely in this app: $value"}
        return matches.single()
    }
    private fun add(pkg:String,label:String) {
        val id=key(pkg,label)
        if(id in areas) return
        if(areas.size>=96) {overflow=true;return}
        areas[id]=JSONObject().put("package",pkg).put("area",label).put("status","pending")
        // Discovering another room invalidates the earlier catalog-wide assessment.
        catalogPackage=""
    }
    fun observe(screen:JSONObject) {
        observeLocalLobbyBadges(screen)
        val nodes=screen.getJSONArray("nodes")
        if(screen.optString("package")=="com.mobile.legends") {
            val offer=PromotionDismissal.membershipOffer(nodes,screen.optInt("width"),screen.optInt("height"))
            if(offer!=null) {
                val selectedDraw=RewardShopLayout.drawNavigation(screen)
                    .any {OcrCaptionIdentity.similar(it.optString("text"),lastSelectedArea)}
                if(selectedDraw) areas[key(screen.getString("package"),lastSelectedArea)]?.put("status","conditional")
                    ?.put("observedEvidence",JSONArray().put(offer))
                nestedDots.interrupt()
                return
            }
        }
        if(GameInterruptionDismissal.foregroundInvitation(screen) || ExitConfirmationDismissal.mobileDataPrompt(screen) ||
            ExitConfirmationDismissal.exitPrompt(screen) ||
            PromotionDismissal.announcement(nodes,screen.optInt("width"),screen.optInt("height")) ||
            RewardReceiptDismissal.candidate(screen)!=null) {
            nestedDots.interrupt()
            return
        }
        pendingMenuEnd?.let { if(group(screen)!=it.first || !RewardMenuCatalog.sameViewport(it.second,screen)) pendingMenuEnd=null }
        RewardPanelLayout.bounds(screen)?.let {screen.put("rewardPanelBounds",it)}
        val pkg=screen.getString("package")
        val labels=observed.getOrPut(pkg) {linkedSetOf()}
        val entries=RewardMenuCatalog.entries(screen)
        val mailTabs=RewardMailTabs.entries(screen)
        if(pkg=="com.mobile.legends" && entries.size>=3) {
            outerCatalogRequired=true
            val observedTabs=(0 until nodes.length()).map(nodes::getJSONObject).filter {
                it.optBoolean("rewardCategoryControl") && it.optString("source")=="local-shape"
            }
            if(screen.optBoolean("rewardTextOnly")) {
                val localTabs=observedTabs.map {node ->
                    val b=node.getJSONArray("bounds")
                    JSONObject().put("navigationCorner","left_edge").put("role","navigate")
                        .put("x",(b.getInt(0)+b.getInt(2))/2).put("y",(b.getInt(1)+b.getInt(3))/2)
                        .put("label",node.optString("description"))
                }
                val discovering=needsOuterCatalog()
                if(discovering) recordOuterCatalog(screen,JSONArray(localTabs))
                val selected=observedTabs.indexOfFirst {it.optBoolean("rewardCategorySelected")}
                if(outerCatalogObserved && outerCategory.isBlank() && selected>=0 && observedTabs.count {it.optBoolean("rewardCategorySelected")}==1) {
                    val point=localTabs[selected]
                    val key=tabKey(screen,point.getInt("x"),point.getInt("y"))
                    val tab=outerTabs[key]
                    if(tab!=null) {
                        val provisional=group(screen)?.takeIf {id ->
                            outerCategory.isBlank() && id==previousMenuGroup && id in menuLists &&
                                entries.count {n-> previousMenu.any {(label,y)->
                                    key(pkg,label)==key(pkg,n.getString("text")) &&
                                        kotlin.math.abs(y-n.getJSONArray("bounds").getInt(1))<screen.optInt("height")*.025
                                }}>=2
                        }
                        // OCR can see the rail before its active highlight arrives. Recover the initial
                        // category only when the unchanged sidebar anchors that delayed observation.
                        // Once a category is known, only a verified navigation can switch it.
                        if(discovering || provisional!=null || awaitingLocalEventCategory) {
                            tab.put("visited",true)
                            outerCategory=key
                            val wasReentry=awaitingLocalEventCategory
                            awaitingLocalEventCategory=false
                            if(provisional!=null && !wasReentry) group(screen)?.takeIf {it!=provisional}?.let {resolved ->
                                menuLists[resolved]=menuLists.remove(provisional)==true
                                seenMenuCaptions.remove(provisional)?.let {seenMenuCaptions[resolved]=it}
                            }
                        }
                    }
                }
            }
            for(node in observedTabs) {
                if(!node.has("attentionBadge")) continue
                val b=node.optJSONArray("bounds") ?: continue
                val id=tabKey(screen,(b.getInt(0)+b.getInt(2))/2,(b.getInt(1)+b.getInt(3))/2)
                outerTabs[id]?.put("attentionBadge",node.getBoolean("attentionBadge"))
            }
        }
        val rootSurface=entries.isEmpty() && mailTabs.isEmpty() && RewardPanelLayout.bounds(screen)==null && !GameInterruptionDismissal.foregroundInvitation(screen) &&
            (0 until nodes.length()).map {RewardLobbyRoutes.caption(nodes.getJSONObject(it))}.filter {category.matches(it) && !taskCategory.matches(it)}.distinct().size>=2
        if(rootSurface) lastSelectedArea=""
        for(i in 0 until nodes.length()) {
            val node=nodes.getJSONObject(i)
            if(node.optBoolean("password") || node.optBoolean("editable")) continue
            for(text in listOf(node.optString("text"),node.optString("description"))) {
                val label=text.trim()
                if(label.isBlank() || label.length>100 || label=="[gizli alan]") continue
                labels.add(label)
                if(node.optString("id").isNotBlank()) observedRows[pkg+"/"+node.getString("id")]=label
                while(observedRows.size>600) observedRows.remove(observedRows.keys.first())
                // Only navigation/category captions, never arbitrary reward receipt text.
                val route=node.optString("rewardLobbyRoute").ifBlank {label}
                if(category.matches(route) && entries.isEmpty() && RewardPanelLayout.bounds(screen)==null &&
                    (rootSurface || lastSelectedArea.isBlank() || category.matches(lastSelectedArea))) add(pkg,route)
            }
        }
        while(labels.size>600) labels.remove(labels.first())
        currentMenuGroup=group(screen).orEmpty()
        if(currentMenuGroup.isNotBlank()) {
            if(currentMenuGroup !in menuLists && menuLists.size>=24) overflow=true else menuLists.putIfAbsent(currentMenuGroup,false)
        }
        val height=screen.optInt("height")
        val offsets=if(previousMenuPackage==pkg) entries.mapNotNull {n->
            val old=previousMenu.singleOrNull {key(pkg,it.label)==key(pkg,n.getString("text"))} ?: return@mapNotNull null
            n.getJSONArray("bounds").getInt(1)-old.y
        } else emptyList()
        val tolerance=height*.025
        val stationary=offsets.count {kotlin.math.abs(it)<tolerance}>=2
        val agreed=offsets.filter {delta->offsets.count {kotlin.math.abs(it-delta)<tolerance}>=2}.sorted()
        val shift=agreed.getOrNull(agreed.size/2)?.takeIf {
            agreed.last()-agreed.first()<tolerance && currentMenuGroup.isNotBlank() && currentMenuGroup==previousMenuGroup
        }
        val freshMenu=entries.map {MenuEntry(it.getString("text"),it.getJSONArray("bounds").getInt(1),it.optString("ocrFirstLine").ifBlank {it.getString("text")})}
        val remembered=seenMenuCaptions[currentMenuGroup]?.values.orEmpty()
        for(fresh in freshMenu) {
            if(key(pkg,fresh.label) in areas) continue
            val anchored=previousMenu.filter {old->
                (stationary && kotlin.math.abs(fresh.y-old.y)<tolerance && OcrCaptionIdentity.similar(old.label,fresh.label)) ||
                    (shift!=null && kotlin.math.abs(fresh.y-old.y-shift)<tolerance && old.matchesParagraph(fresh))
            }
            val abbreviated=remembered.filter {it.matchesParagraph(fresh)}
            val previous=(anchored+abbreviated).distinctBy {key(pkg,it.label)}.singleOrNull() ?: continue
            if(freshMenu.none {it!==fresh && key(pkg,it.label)==key(pkg,previous.label)})
                aliases[rawKey(pkg,fresh.label)]=key(pkg,previous.label)
        }
        entries.forEach {n-> val label=n.getString("text");labels.add(label)
            if(key(pkg,label) !in areas && currentMenuGroup.isNotBlank()) menuLists[currentMenuGroup]=false
            add(pkg,label)
            n.put("rewardCatalogArea",areas[key(pkg,label)]?.getString("area") ?: label)
        }
        val emptyMailbox=RewardMailTabs.emptyMessage(screen)
        val selectedMailbox=mailTabs.singleOrNull(RewardMailTabs::isSelected)
        mailTabs.forEach { node ->
            val label=node.optString("text").ifBlank {node.optString("description")}
            add(pkg,label)
            val area=areas[key(pkg,label)]
            node.put("rewardCatalogArea",area?.optString("area") ?: label)
            if(area!=null && node===selectedMailbox) {
                openedMailFolders.add(key(pkg,label))
                lastSelectedArea=area.getString("area")
                if(emptyMailbox!=null) area.put("status","exhausted").put("observedEvidence",JSONArray().put(emptyMailbox))
            }
        }
        // Root categories can have badges too, even outside an event sidebar.
        for(i in 0 until nodes.length()) {
            val n=nodes.getJSONObject(i);val label=n.optString("text").trim()
            if(pkg=="com.mobile.legends" && n.optString("source")=="ocr") {
                if(n.has("upperBannerBadge")) bannerMarked=n.getBoolean("upperBannerBadge")
                if(n.has("dailySurpriseBadge")) dailySurpriseMarked=n.getBoolean("dailySurpriseBadge")
            }
            if(key(pkg,label) in areas && n.has("attentionBadge") && !n.optBoolean("password") && !n.optBoolean("editable")) {
                val id=key(pkg,label);val badge=n.getBoolean("attentionBadge")
                if(badge && attention[id]==false && areas[id]?.optString("status") in setOf("exhausted","conditional")) {
                    areas[id]?.put("status","pending");catalogPackage=""
                }
                attention[id]=badge
            }
        }
        observeNestedDots(screen,entries,mailTabs)
        screen.put("rewardMenuEntries",JSONArray((entries+mailTabs).map {n->
            val label=n.optString("text").ifBlank {n.optString("description")}
            JSONArray().put(n.getString("id")).put(n.getString("rewardCatalogArea")).put(areas[key(pkg,label)]?.optString("status") ?: "pending")
                .put(lastSelectedArea.isNotBlank() && key(pkg,label)==key(pkg,lastSelectedArea))
        }))
        if(entries.isNotEmpty()) {
            previousMenu=freshMenu
            previousMenuPackage=pkg
            if(currentMenuGroup in menuLists && currentMenuGroup.isNotBlank()) {
                previousMenuGroup=currentMenuGroup
                val captions=seenMenuCaptions.getOrPut(currentMenuGroup) {linkedMapOf()}
                for(entry in freshMenu) if(captions.size<96) captions.putIfAbsent(rawKey(pkg,entry.label),entry)
            }
        }
    }
    fun recordNavigation(name:String,args:JSONObject,before:JSONObject) {
        if(name in setOf("tap","swipe","long_press","press_back","press_home","launch_app")) {
            navigationVersion++
            resetLobbyProof()
            nestedDots.interrupt()
        }
        if(name!="tap") return
        val nodes=before.optJSONArray("nodes") ?: JSONArray()
        val target=(0 until nodes.length()).map {nodes.getJSONObject(it)}.singleOrNull {it.optString("id")==args.optString("id")}
        target?.let { node ->
            val label=RewardLobbyRoutes.caption(node).ifBlank {node.optString("description")}
            if(RewardShopLayout.openDraws(before) && RewardShopLayout.drawNavigation(before).any {it===node}) {
                add(before.getString("package"),label)
                lastSelectedArea=label
            }
            if(node in RewardMailTabs.entries(before) || (category.matches(label) && (lastSelectedArea.isBlank() || !taskCategory.matches(label))))
                areas[key(before.getString("package"),label)]?.let {lastSelectedArea=it.getString("area")}
        }
        val entries=before.optJSONArray("rewardMenuEntries") ?: return
        for(i in 0 until entries.length()) {
            val row=entries.getJSONArray(i)
            if(row.getString(0)==args.optString("id")) lastSelectedArea=areas[key(before.getString("package"),row.getString(1))]?.optString("area") ?: row.getString(1)
        }
    }
    fun audit(args:JSONObject,screen:JSONObject):JSONObject {
        val pkg=screen.getString("package")
        val area=observedLabel(pkg,args.getString("area").trim(),screen)
        require(areaCaption(area)) {"Use a menu/event/tab caption as area; task counters and requirement sentences belong in evidence_ids, not discovered areas"}
        val status=args.getString("status")
        require(status in setOf("pending","exhausted","conditional","blocked","catalog")) {"Invalid coverage status"}
        val evidence=args.getJSONArray("evidence_ids")
        val nodes=screen.getJSONArray("nodes")
        val evidenceText=JSONArray()
        val sidebar=RewardMenuCatalog.entries(screen)
        val sidebarRight=sidebar.maxOfOrNull {it.getJSONArray("bounds").getInt(2)}
        var bodyEvidence=false
        for(i in 0 until evidence.length()) {
            val id=evidence.getString(i)
            val fresh=(0 until nodes.length()).map {nodes.getJSONObject(it)}
            val exact=fresh.singleOrNull {it.optString("id")==id}
            // Read-only audit evidence may survive OCR hash jitter ONLY when the
            // exact previously observed text is unique and still visible now.
            // This does not resolve or authorize any device action.
            val prior=observedRows[pkg+"/"+id]
            val node=exact ?: prior?.let {known->fresh.filterNot {it.optBoolean("password") || it.optBoolean("editable")}
                .singleOrNull {it.optString("text").trim()==known || it.optString("description").trim()==known}}
            require(node!=null && !node.optBoolean("password") && !node.optBoolean("editable")) {"Coverage evidence must identify a fresh visible row"}
            val text=(node!!.optString("text")+" "+node.optString("description")).trim()
            require(contentEvidence(node)) {"Coverage needs actual content; a game surface or punctuation is not evidence"}
            evidenceText.put(text.take(160))
            val bounds=node.optJSONArray("bounds")
            val panel=RewardPanelLayout.bounds(screen)
            val navigationOnly=areas.containsKey(key(pkg,node.optString("text"))) || category.matches(node.optString("text"))
            if(!navigationOnly && ((panel==null && sidebarRight==null) || (bounds!=null &&
                (if(panel!=null) bounds.getInt(0)>=panel.getInt(0) else bounds.getInt(0)>sidebarRight!!+screen.optInt("width")*.02)))) bodyEvidence=true
        }
        require(evidenceText.length()>0) {"Coverage evidence missing"}
        require(status !in setOf("exhausted","conditional") || bodyEvidence) {
            "A sidebar title or promotional badge cannot establish completion/eligibility. Inspect the inner task/content area and cite its fresh rows; otherwise keep this named event pending or blocked."
        }
        require(status!="exhausted" || attention[key(pkg,area)]!=true) {
            "A red attention badge still needs inspection. Claim remaining free rewards or record the observed unmet/paid/social requirement as conditional; never hide an unexplained badge with exhausted."
        }
        val discovered=args.optJSONArray("discovered") ?: JSONArray()
        val discoveredLabels=(0 until discovered.length()).map {observedLabel(pkg,discovered.getString(it).trim(),screen)}
        require(discoveredLabels.all {areaCaption(it)}) {"Discovered areas must be menu/event/tab captions; put task counters and conditions in evidence_ids"}
        discoveredLabels.forEach {add(pkg,it)}
        if(status=="catalog") {
            require(outerIssue()==null) {outerIssue().orEmpty()}
            require(areas.values.any {it.getString("package")==pkg}) {"Discover and audit reward areas before closing the catalog"}
            require(areas.values.none {it.getString("package")==pkg && it.getString("status") in setOf("pending","blocked")}) {
                "Reward catalog still has pending or blocked areas. Inspect their inner content before closing discovery."
            }
            require(bodyEvidence) {"A menu title alone cannot close reward discovery; cite fresh inner content evidence."}
            require(menuLists.values.all {it}) {"Scroll every observed menu list to its end before closing discovery."}
            catalogPackage=pkg
        } else {
            add(pkg,area)
            val panelOnly=RewardPanelLayout.bounds(screen)!=null && status in setOf("exhausted","conditional")
            areas[key(pkg,area)]?.put("status",if(panelOnly) "pending" else status)?.put("observedEvidence",evidenceText)
            if(panelOnly) areas[key(pkg,area)]?.put("taskPanelAssessment",status)
            else areas[key(pkg,area)]?.remove("taskPanelAssessment")
            lastAssessmentArea=area;lastAssessmentNavigation=navigationVersion
            if(panelOnly || status in setOf("pending","blocked")) catalogPackage=""
        }
        return JSONObject().put("ok",true).put("assessmentSource","model; evidence rows validated locally")
            .put("area",area).put("status",if(status=="catalog") status else areas[key(pkg,area)]?.optString("status") ?: status)
            .put("panelAssessment",areas[key(pkg,area)]?.optString("taskPanelAssessment").orEmpty())
            .put("discoveredCount",discovered.length())
    }
    fun remainingAttentionAreas():List<String> =
        areas.filterKeys {attention[it]==true}.values.map {it.getString("area")} +
            listOfNotNull("Üst etkinlik afişi".takeIf {bannerMarked},"Günlük Sürpriz".takeIf {dailySurpriseMarked}) +
            outerTabs.values.mapIndexedNotNull {index,tab->
                if(tab.optBoolean("attentionBadge")) "Etkinlik kategorisi ${index+1}" else null
            }

    internal fun canFinishLocalSweep(unconfirmedNavigation: Boolean, unconfirmedClaim: Boolean): Boolean =
        !unconfirmedNavigation && !unconfirmedClaim && locallyAuditedCatalog() &&
            completionIssue(requireNoAttention = true, requireLocalLobbyRecheck = true) == null

    fun completionIssue(requireNoAttention:Boolean=false,requireLocalLobbyRecheck:Boolean=false):String? {
        if(requireLocalLobbyRecheck && !currentLobbyHasNoRedDots())
            return "Return to the lobby and verify the visible reward dots are gone on two fresh readings."
        if(requireLocalLobbyRecheck && !nestedDots.validated())
            return "Nested reward dots still need a clear repeat reading; a hidden or unread row is not cleared."
        if(requireNoAttention) {
            val remaining=remainingAttentionAreas()
            if(remaining.isNotEmpty()) return "Red attention badges remain: "+remaining.joinToString()+
                ". Explain unmet requirements, but report verified=false for the requested zero-badge outcome."
        }
        if(overflow) return "Discovery exceeded the coverage ledger capacity; report incomplete."
        outerIssue()?.let {return it}
        if(menuLists.values.any {!it}) return "Observed event menu lists still have unverified ends; scroll the menu pane, not its task body."
        val catalogVerified=catalogPackage.isNotBlank() || requireLocalLobbyRecheck && locallyAuditedCatalog()
        if(areas.isEmpty() || !catalogVerified) return "Reward catalog discovery is not audited. Explore actual menu entries, event names, tabs, scrollable lists and follow-up rewards, then record the catalog audit."
        val unresolved=areas.values.filter {it.getString("status") in setOf("pending","blocked")}
        if(unresolved.isNotEmpty()) return "Unaudited or blocked reward areas: "+unresolved.joinToString {it.getString("area")}
        return null
    }
    fun context()=JSONObject().put("columns",JSONArray(listOf("package","area","status","observedEvidence")))
        .put("areas",JSONArray(areas.values.map {area->
            val evidence=area.optJSONArray("observedEvidence") ?: JSONArray()
            JSONArray().put(area.getString("package")).put(area.getString("area")).put(area.getString("status"))
                .put(JSONArray((0 until minOf(evidence.length(),2)).map {evidence.getString(it).take(80)}))
        })).put("catalogAudited",catalogPackage.isNotBlank())
        .put("assessmentSource","model; observed labels only").put("overflow",overflow)
        .put("lastSelectedArea",lastSelectedArea).put("lastSelectedAreaIsCompletionProof",false)
        .put("openedMailFolders",JSONArray(openedMailFolders.mapNotNull { id ->
            areas[id]?.let { JSONArray(listOf(it.getString("package"),it.getString("area"))) }
        }))
        .put("observedFreeTaskListEnds",JSONArray(exploredFreeTaskLists.map { (area, header) -> JSONArray(listOf(area,header)) }))
        .put("visuallyInspectedAreas",JSONArray(areas.filterKeys {it in inspectedOverviews}.values.map {it.getString("area")}))
        .put("outerCategoryCatalogRequired",outerCatalogRequired).put("outerCategoryCatalogObserved",outerCatalogObserved)
        .put("outerCategories",JSONArray(outerTabs.map {(grid,state)->JSONObject(state.toString()).put("grid",grid)
            .put("historicalMarkedChild",nestedDots.hasMarkedEventChild(grid))}))
        .put("currentAreaAlreadyAudited",lastSelectedArea.isNotBlank() && lastAssessmentArea==lastSelectedArea && lastAssessmentNavigation==navigationVersion)
        .put("taskPanelAssessments",JSONArray(areas.values.filter {it.has("taskPanelAssessment")}.map {
            JSONArray(listOf(it.getString("package"),it.getString("area"),it.getString("taskPanelAssessment"))) }))
        .put("attentionAreas",JSONArray(remainingAttentionAreas()))
        .put("localDotChecks",localDotChecks())
        .put("currentMenuGroup",currentMenuGroup).put("menuLists",JSONArray(menuLists.map {(id,end)->JSONObject().put("id",id).put("endObserved",end)}))
    companion object {
        fun contentEvidence(node:JSONObject):Boolean {
            val text=node.optString("text").ifBlank {node.optString("description")}.trim()
            return !node.optBoolean("password") && !node.optBoolean("editable") &&
                text!="[gizli alan]" && text.count {it.isLetterOrDigit()}>=2 &&
                text.lowercase(Locale.ROOT) !in setOf("game view","gameview","surfaceview","unitysurfaceview")
        }
        private val taskCategory=Regex("(?:görevler|quests?|missions?|tasks)",RegexOption.IGNORE_CASE)
        private val category=Regex("(?:günlük(?: görevler| ödüller)?|etkinlikler?|görevler|posta|gelen kutusu|mağaza|(?:yıldız )?üyelik|starlight|daily(?: tasks| rewards)?|events?|quests?|missions?|mail|inbox|shop|rewards)",RegexOption.IGNORE_CASE)
    }
}
