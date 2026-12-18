package com.universal.agent

import com.universal.agent.routine.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class RewardNavigationProofTest {
    private val spec = RewardPipeline.parse(File("src/main/assets/pipelines/mlbb-daily.json").readText())
    private fun node(id: String, label: String, x: Int, y: Int) = JSONObject()
        .put("id", id).put("text", label).put("source", "ocr")
        .put("bounds", JSONArray(listOf(x-32,y-14,x+32,y+14)))
    private fun screen(vararg nodes: JSONObject) = JSONObject()
        .put("package", RewardPipeline.PACKAGE).put("windowId", 5).put("width",1000).put("height",700)
        .put("observationMode","on-device OCR").put("nodes",JSONArray(nodes.toList()))
    private fun observe(
        before: JSONObject, after: JSONObject, target: JSONObject,
        accepted: Boolean = true, detector: Detector = Detector.ROUTE
    ): Boolean {
        val s = PipelineSession(spec)
        val proof = s.observe(checkNotNull(s.match(detector,before)),before,after,accepted,target)
        assertEquals(0,s.receipts)
        return proof
    }
    @Test fun compactLobbyWithoutBannersUsesTheProvenPairedRail() {
        val shop=node("shop","Mağaza",157,260).put("bounds",JSONArray(listOf(104,250,211,273)))
        val event=node("event","Etkinlikler",156,391).put("bounds",JSONArray(listOf(103,382,215,405)))
        val rows=JSONArray().put(shop).put(event)
        com.universal.agent.core.RewardLobbyRoutes.annotate(2688,1216,rows)
        assertTrue(shop.has("rewardLobbyRoute"))
        assertTrue(event.has("rewardLobbyRoute"))
        shop.remove("rewardLobbyRoute")
        event.remove("rewardLobbyRoute")
        event.put("bounds",JSONArray(listOf(103,420,215,443)))
        com.universal.agent.core.RewardLobbyRoutes.annotate(2688,1216,rows)
        assertFalse(shop.has("rewardLobbyRoute"))
        assertFalse(event.has("rewardLobbyRoute"))
    }

    @Test fun recordedPipelineSupportsExplicitMailReadWithoutMatchingUnrelatedCommands() {
        val goal = com.universal.agent.routine.DailyGoal
        assertTrue(goal.usesRecordedPipeline(goal.text))
        assertTrue(goal.usesRecordedPipeline(goal.withMailRead))
        assertTrue(goal.allowsMailRead(goal.withMailRead))
        assertFalse(goal.allowsMailRead(goal.text))
        assertFalse(goal.usesRecordedPipeline(goal.withMailRead + " extra"))
        assertFalse(goal.usesRecordedPipeline("mark all as read"))
    }

    @Test fun markMailReadRequiresExplicitPermissionAndNoAvailableBulkClaim() {
        val folder=node("system","Sistem",99,182).put("rewardTabState","selected").put("attentionBadge",true)
        val mark=node("mark","Tümünü Okundu İşaretle",705,622)
        val bulk=node("bulk","Hepsini Al",868,622).put("rewardButtonTone","gray")
        val inbox=screen(node("mail","POSTA",195,33),folder,node("inbox","Gelen Kutusu",100,321),mark,bulk)
            .put("rewardTextOnly",true)
        val args=JSONObject().put("id","mark")
        val guard=com.universal.agent.core.FreeRewardGuard
        assertNotNull(guard.rejection(DailyGoal.text,"tap",args,inbox))
        assertNull(guard.rejection(DailyGoal.withMailRead,"tap",args,inbox))
        assertEquals("mark",com.universal.agent.core.LocalRewardNavigation().candidate(DailyGoal.withMailRead,inbox,JSONObject())?.optString("id"))
        val after=JSONObject(inbox.toString())
        after.getJSONArray("nodes").getJSONObject(1).put("attentionBadge",false)
        assertTrue(observe(inbox,after,mark))
        assertFalse(PipelineSession.claimEvidence(inbox,after,mark))
        bulk.put("rewardButtonTone","gold")
        assertNotNull(guard.rejection(DailyGoal.withMailRead,"tap",args,inbox))
        bulk.remove("rewardButtonTone")
        assertNotNull(guard.rejection(DailyGoal.withMailRead,"tap",args,inbox))
        bulk.put("rewardButtonTone","gray")
        mark.put("text","Hepsini Sil")
        assertNotNull(guard.rejection(DailyGoal.withMailRead,"tap",args,inbox))
    }

    @Test fun knownSystemAttachmentNeedsMatchingDetailAndIndividualGoldButton() {
        val title="MLBB Rising Open Para Biriminin Kaldırılması hk."
        val labels=arrayOf(node("mail","POSTA",195,33),
            node("system","Sistem",100,182).put("rewardTabState","selected"),
            node("inbox","Gelen Kutusu",100,321))
        val row=node("letter",title,472,238)
        val list=screen(*labels,row).put("rewardTextOnly",true)
        val heading=node("headline",title,500,75)
        val copy=node("description","200 MLBB Rising Open Jetonunu senin için Bilete dönüştürdük.",505,235)
        val amount=node("amount","200",624,621)
        val take=node("take","Al",719,600).put("rewardButtonTone","gold")
        val detail=screen(*labels,heading,copy,amount,take).put("rewardTextOnly",true)
        assertEquals(row,com.universal.agent.core.RewardMailTabs.compensationRoute(list))
        assertTrue(observe(list,detail,row))
        assertEquals(take,com.universal.agent.core.RewardMailTabs.individualCompensationClaim(detail))
        val plan=com.universal.agent.core.RewardProposal(DailyGoal.text,detail,JSONObject(),
            com.universal.agent.core.LocalRewardActions(spec.taskTitles),com.universal.agent.core.LocalRewardNavigation(),
            com.universal.agent.core.GameInterruptionDismissal(),PipelineSession(spec))
        assertEquals(Detector.BULK,plan.detector)
        assertEquals("take",plan.arguments?.getString("id"))
        // Closing a letter can mark it read, but is not a verified reward receipt.
        assertFalse(PipelineSession.claimEvidence(detail,list,take))
        assertNull(com.universal.agent.core.RewardMailTabs.individualCompensationClaim(screen(*labels,heading,take)))
        val wrong=JSONObject(detail.toString())
        wrong.getJSONArray("nodes").getJSONObject(5).put("text","300")
        assertNull(com.universal.agent.core.RewardMailTabs.individualCompensationClaim(wrong))
        take.put("rewardButtonTone","gray")
        assertNull(com.universal.agent.core.RewardMailTabs.individualCompensationClaim(detail))
    }

    @Test fun alreadyClaimedCompensationLetterCanCloseWithoutCountingAReward() {
        val title="MLBB Rising Open Para Biriminin Kaldirilmasi hk."
        val labels=arrayOf(node("mail","POSTA",195,33),
            node("system","Sistem",100,182).put("rewardTabState","selected"),
            node("inbox","Gelen Kutusu",100,321))
        val row=node("letter",title,472,238)
        val list=screen(*labels,row).put("rewardTextOnly",true)
        val heading=node("headline",title,500,76)
        val copy=node("description","200 MLBB Rising Open Jetonunu senin icin Bilete donusturecegiz.",490,254)
        val detail=screen(*labels,heading,copy,node("amount","200",624,621),
            node("delete","Sil",719,600)).put("rewardTextOnly",true)
        assertTrue(observe(list,detail,row))
        assertNull(com.universal.agent.core.RewardMailTabs.individualCompensationClaim(detail))
        val plan=com.universal.agent.core.RewardProposal(DailyGoal.withMailRead,detail,JSONObject(),
            com.universal.agent.core.LocalRewardActions(spec.taskTitles),com.universal.agent.core.LocalRewardNavigation(),
            com.universal.agent.core.GameInterruptionDismissal(),PipelineSession(spec))
        assertEquals(Detector.RETURN,plan.detector)
        assertTrue(plan.mailDetailReturn)
        assertFalse(plan.mailboxReturn)
        assertEquals(RewardArrival.Evidence.DESTINATION_MATCHED,RewardArrival.evidence(Detector.RETURN,detail,list,null))
        assertEquals(RewardArrival.Evidence.NO_EVIDENCE,RewardArrival.evidence(Detector.RETURN,detail,detail,null))
    }

    @Test fun mixedCurrencyHistoryMustCloseBeforeBackgroundNavigation() {
        val page=listOf(node("daily","Gunluk",180,35),node("history","Gecmis",520,35),
            node("vault","Yildiz Tozu Kasasi",143,136))
        val selection=node("pick","Sec",722,371)
        val pay=node("paid","Elmas Yatir, Yeni Kahramani Al",142,234)
        val popup=listOf(node("heading","Gecmis",495,123),
            node("storage","Gecici Depolama",477,196),node("earn","Kazan",270,196),node("cost","Maliyet",377,195),
            node("footer","Sure dolarsa otomatik olarak Yildiz Tozu Kristalleri alirsin.",490,583),selection,pay)
        val covered=screen(*(page+popup).toTypedArray()).put("rewardTextOnly",true)
        val exposed=screen(*(page+pay).toTypedArray()).put("rewardTextOnly",true)
        val p=com.universal.agent.core.RewardProposal(DailyGoal.text,covered,JSONObject(),
            com.universal.agent.core.LocalRewardActions(spec.taskTitles),com.universal.agent.core.LocalRewardNavigation(),
            com.universal.agent.core.GameInterruptionDismissal(),PipelineSession(spec))
        assertTrue(p.historyReturn)
        assertEquals(Detector.RETURN,p.detector)
        assertTrue(com.universal.agent.core.RewardHistoryOverlay.closed(covered,exposed))
        assertEquals(RewardArrival.Evidence.DESTINATION_MATCHED,RewardArrival.evidence(Detector.RETURN,covered,exposed,null))
        val guard=com.universal.agent.core.FreeRewardGuard
        assertNotNull(guard.rejection(DailyGoal.text,"tap",JSONObject().put("id","pick"),covered))
        assertNotNull(guard.rejection(DailyGoal.text,"tap",JSONObject().put("id","paid"),exposed))
        assertNull(guard.rejection(DailyGoal.text,"press_back",JSONObject(),covered))
    }

    @Test fun exhaustedReplayNeedsAFullIndependentAuditAndEveryAttemptVerified() {
        assertTrue(OfflineReplay.terminalSuccessProof(12,12,true))
        assertFalse(OfflineReplay.terminalSuccessProof(12,12,false))
        assertFalse(OfflineReplay.terminalSuccessProof(12,11,true))
        assertFalse(OfflineReplay.terminalSuccessProof(0,0,true))
    }

    @Test fun emptyRewardLedgerCannotFinishALocalSweepEvenWithoutPendingActions() {
        val coverage = com.universal.agent.core.RewardCoverage()
        org.junit.Assert.assertFalse(coverage.canFinishLocalSweep(false, false))
        for (kind in com.universal.agent.core.LocalCatalogEligibility.roots) coverage.recordVerifiedLocalRoot(kind)
        org.junit.Assert.assertFalse(coverage.canFinishLocalSweep(false, false))
        org.junit.Assert.assertFalse(coverage.canFinishLocalSweep(true, false))
        org.junit.Assert.assertFalse(coverage.canFinishLocalSweep(false, true))
    }

    @Test fun advertOrAnimationDoesNotVerifyMailNavigation() {
        val target = node("lobbyMail","Mail",110,330)
        val before = screen(target,node("lobby","Events",100,390))
        assertFalse(observe(before,screen(node("ad","Official trailer",500,330),node("cta","Follow",795,550)),target))
        assertFalse(observe(before,screen(target,node("lobby","Events",100,390),node("fps","59 FPS",550,20)),target))
    }
    @Test fun mailboxNeedsPanelAndCorrectFolder() {
        val target = node("lobbyMail","Mail",110,330)
        val before = screen(target)
        val inbox = node("currentInbox","Inbox",120,260).put("rewardTabState","selected")
        val system = node("currentSystem","System",120,180)
        val panel = screen(node("newTitle","Mail",120,55),inbox,system)
        assertTrue(observe(before,panel,target))
        assertFalse(observe(before,panel,target,false))
        assertFalse(observe(before,JSONObject(panel.toString()).put("windowId",6),target))
        assertFalse(observe(panel,screen(node("changedTitle","Mail",120,55),inbox,system,node("different","New text",470,130)),system))
        val changed = screen(node("changedTitle","Mail",120,55),node("newInbox","Inbox",120,260),
            node("newSystem","System",120,180).put("rewardTabState","selected"))
        assertTrue(observe(panel,changed,system))
    }


    @Test fun delayedInitialCategoryHighlightNeedsStableSidebarAndNeverChangesKnownCategory() {
        val coverage=com.universal.agent.core.RewardCoverage()
        fun observe(selected:Set<Int>, panel:String) {
            val shapes=(0..2).map { i ->
                node("rail$i","",45,150+i*90).put("source","local-shape")
                    .put("rewardCategoryControl",true).put("rewardCategorySelected",i in selected)
            }
            val rows=listOf("Alpha Journey","Shining Memories","Autumn Festival").mapIndexed { i, label ->
                node("menu$i","$panel $label",160,160+i*125).put("ocrLineCount",2)
            }
            val title=node("heading","Events overview",170,45)
            coverage.observe(screen(*(shapes+rows+title).toTypedArray()).put("rewardTextOnly",true))
        }
        fun visited()=coverage.context().getJSONArray("outerCategories").let { tabs ->
            (0 until tabs.length()).filter { tabs.getJSONObject(it).getBoolean("visited") }
        }
        observe(emptySet(),"Initial")
        assertEquals(emptyList<Int>(),visited())
        observe(setOf(0,1),"Initial")
        assertEquals(emptyList<Int>(),visited())
        observe(setOf(0),"Different")
        assertEquals(emptyList<Int>(),visited())
        observe(setOf(0),"Different")
        assertEquals(listOf(0),visited())
        observe(setOf(1),"Different")
        assertEquals(listOf(0),visited())
    }

    @Test fun unvisitedCategoryPrecedesRedRevisitButRedStillOrdersUnvisited() {
        fun ring(id:String,y:Int, red:Boolean)=node(id,"",48,y).put("source","local-shape")
            .put("rewardCategoryControl",true).put("attentionBadge",red)
        val marked=ring("first",140,true)
        val reached=ring("second",280,false)
        val missing=ring("third",420,false)
        val rows=listOf(marked,reached,missing)
        val s=screen(*rows.toTypedArray())
        fun state(grid:String, visited:Boolean)=JSONObject().put("grid",grid).put("visited",visited)
        fun order(vararg prior:JSONObject):List<String> = com.universal.agent.core.LocalRewardNavigation()
            .orderOuterCategoryRows(s,JSONObject().put("outerCategories",JSONArray(prior.toList())),rows)
            .map {it.getString("id")}
        assertEquals(listOf("third","first","second"),order(state("2,10",true),state("2,20",true),state("2,30",false)))
        assertEquals(listOf("first","third","second"),order(state("2,10",false),state("2,20",true)))
        assertEquals(listOf("first","third","second"),order(state("2,10",true),state("2,11",false),state("2,20",true)))
        assertEquals(listOf("first","second","third"),order())
    }

    @Test fun categoryRequiresTheExpectedUniqueSelectionAndNewSidebarContent() {
        fun rail(prefix:String, selected:List<Int>, suffix:String):JSONObject {
            val rows=(0..2).map { i ->
                node(prefix+i,"",45,150+i*90).put("source","local-shape")
                    .put("rewardCategoryControl",true).put("rewardCategorySelected",i in selected)
            } + (0..2).map { i ->
                node("menu$i","Original event $i $suffix",160,160+i*125).put("ocrLineCount",2)
            }
            return screen(*rows.toTypedArray())
        }
        val before=rail("before",listOf(0),"first")
        val target=before.rows()[1]
        fun result(after:JSONObject)=observe(before,after,target,detector=Detector.CATEGORY)
        assertTrue(result(rail("jitter",listOf(1),"second")))
        assertFalse(result(rail("jitter",listOf(2),"second")))
        assertFalse(result(rail("jitter",listOf(1,2),"second")))
        assertFalse(result(rail("jitter",listOf(1),"first")))
    }

    @Test fun unknownModalBlocksRecognizedTaskInBothInitialAndFreshFrames() {
        val claim=node("bulk","Collect All",860,630).put("rewardButtonTone","gold")
        val before=screen(node("heading","Daily Tasks",720,75),node("done","Login (1/1)",680,220),claim)
        val interrupted=JSONObject(before.toString()).also {
            it.getJSONArray("nodes").put(node("cover","Prompt",500,310).put("modal",true))
        }
        val session=PipelineSession(spec)
        val rewards=com.universal.agent.core.LocalRewardActions(spec.taskTitles)
        val nav=com.universal.agent.core.LocalRewardNavigation(spec.lobbyOrder,spec.taskEntries)
        val interruptions=com.universal.agent.core.GameInterruptionDismissal()
        fun proposed(s:JSONObject)=com.universal.agent.core.RewardProposal(DailyGoal.text,s,JSONObject(),rewards,nav,interruptions,session)
        assertEquals(Detector.BULK,proposed(before).detector)
        assertTrue(proposed(interrupted).coveringLayer)
        assertNull(proposed(interrupted).detector)
        assertNull(proposed(interrupted).arguments)
    }

    @Test fun eligibleInterruptsFollowJsonOrderAndNotCandidateIterationOrder() {
        val frame=screen(node("first","Close",830,190),node("second","OK",540,510))
        val first=JSONObject().put("id","first")
        val second=JSONObject().put("id","second")
        val choices=linkedMapOf(Detector.RECEIPT to second,Detector.PROMOTION to first)
        assertEquals(Detector.PROMOTION,RewardInterruption.select(PipelineSession(spec),frame,choices)?.first)
        val doc=JSONObject(File("src/main/assets/pipelines/mlbb-daily.json").readText())
        doc.put("interrupts",JSONArray(listOf("receipt","promotion","invite","exit")))
        val reversed=RewardPipeline.parse(doc.toString())
        assertEquals(Detector.RECEIPT,RewardInterruption.select(PipelineSession(reversed),frame,choices)?.first)
        assertEquals(Detector.RECEIPT,RewardInterruption.select(PipelineSession(reversed),frame,
            linkedMapOf(Detector.PROMOTION to first,Detector.RECEIPT to second))?.first)
    }

    @Test fun loweringMaxHitsIsAllowedButWeakeningRewardEvidenceIsNot() {
        val doc=JSONObject(File("src/main/assets/pipelines/mlbb-daily.json").readText())
        val steps=doc.getJSONArray("steps")
        val bulk=(0 until steps.length()).map(steps::getJSONObject).single {it.getString("id")=="bulk"}
        bulk.put("maxHits",12)
        assertEquals(12,RewardPipeline.parse(doc.toString()).steps.single {it.id=="bulk"}.maxHits)
        bulk.put("verify","changed")
        assertThrows(IllegalArgumentException::class.java) { RewardPipeline.parse(doc.toString()) }
        bulk.put("verify","reward").put("action","launch_app")
        assertThrows(IllegalArgumentException::class.java) { RewardPipeline.parse(doc.toString()) }
    }


    @Test fun centeredCollectionAdvertisementIsBlockingEvenWithoutARecognizedCloseButton() {
        fun ocr(id:String, text:String, bounds:List<Int>)=JSONObject().put("id",id).put("text",text)
            .put("source","ocr").put("bounds",JSONArray(bounds))
        val shop=ocr("shop","Mağaza",listOf(103,486,212,518))
        val event=ocr("events","Etkinlikler",listOf(103,623,216,643))
        val header=ocr("headline","Aralık Zarif Koleksiyon",listOf(638,197,2052,311))
        val go=ocr("go","Go",listOf(1323,1012,1416,1067))
        val collector=ocr("collector","Collector",listOf(614,492,728,530))
        val badge=ocr("badge","LuckyBox",listOf(1946,455,2071,491))
        fun frame(vararg rows:JSONObject)=JSONObject().put("package",RewardPipeline.PACKAGE)
            .put("windowId",5).put("width",2688).put("height",1216)
            .put("observationMode","on-device OCR").put("nodes",JSONArray(rows.toList()))
        val foreground=frame(shop,event,header,go,collector,badge)
        assertTrue(RewardInterruption.blocked(foreground))
        assertFalse(RewardInterruption.blocked(frame(shop,event,header,collector,badge)))
        val p=com.universal.agent.core.RewardProposal(DailyGoal.text,foreground,JSONObject(),
            com.universal.agent.core.LocalRewardActions(spec.taskTitles),
            com.universal.agent.core.LocalRewardNavigation(spec.lobbyOrder,spec.taskEntries),
            com.universal.agent.core.GameInterruptionDismissal(),PipelineSession(spec))
        assertNull(p.detector)
        assertNull(p.arguments)
        assertFalse(observe(frame(shop,event),foreground,event))
    }

    @Test fun seasonalPreviewNeedsSidebarRailDatesPreviewAndNoOverlay() {
        fun f(id:String, label:String, x:Int,y:Int,w:Int=100,lines:Int=1) = node(id,label,x,y)
            .put("bounds",JSONArray(listOf(x,y,x+w,y+25))).put("ocrLineCount",lines)
        val entry=f("entry","Etkinlikler",40,310)
        val before=screen(entry)
        val menu=(0..4).map { k -> f("menu$k","Seasonal example $k",102,100+k*95,100,2) }
        val rail=(0..2).map { k -> f("rail$k","",50,116+k*95,12).put("source","local-shape")
            .put("rewardCategoryControl",true).put("rewardCategorySelected",k==0) }
        val dates=f("dates","12/04 - o1/17",444,35)
        val preview=f("preview","Ödül Ön İzlemesi:",337,573)
        val cta=f("cta","Git",800,595)
        val rows=menu+rail+listOf(dates,preview,cta)
        fun withRows(items:List<JSONObject>)=screen(*items.toTypedArray())
        assertTrue(observe(before,withRows(rows),entry))
        assertFalse(observe(before,withRows(rows-dates),entry))
        assertFalse(observe(before,withRows(rows-preview),entry))
        assertFalse(observe(before,withRows(rows-cta),entry))
        assertFalse(observe(before,withRows(rows-rail.toSet()),entry))
        assertFalse(observe(before,withRows(rows+f("overlay","Prompt",400,190).put("modal",true)),entry))
    }

    @Test fun clearedBulkContinuesInspectionButIsNeverAReceipt() {
        fun f(id:String,label:String,x:Int,y:Int) = node(id,label,x+32,y)
        val title=f("title","Example Team Gathering 23g 9sa",300,83)
        val freshTitle=f("title","Example Team Gathering 28g 9sa",300,83)
        val tab=f("tab","Standart Görevler",645,84).put("rewardTaskTab","standart gorevler").put("rewardTabState","selected")
        val switched=JSONObject(tab.toString()).put("rewardTaskTab","birikmeli gorevler")
        val login=f("login","(Daily) Log in to the game.",680,152)
        val finished=f("done","1/1",680,188)
        val taskOne=f("team","(Daily) Play with a teammate.",680,249)
        val taskTwo=f("week","(Weekly) Play a team match.",680,354)
        val incompleteOne=f("zero","O/1",680,286)
        val incompleteTwo=f("zero2","O/2",680,381)
        val bulk=f("claim","Hepsini Al",810,615).put("rewardButtonTone","gold")
        val b=screen(title,tab,login,finished,taskOne,taskTwo,incompleteOne,incompleteTwo,bulk)
        val a=screen(freshTitle,tab,taskOne,taskTwo,incompleteOne,incompleteTwo)
        assertTrue(com.universal.agent.core.RewardTaskRows.bulkClearedWithoutReceipt(b,a,bulk))
        assertFalse(com.universal.agent.core.RewardTaskRows.bulkClearedWithoutReceipt(b,screen(freshTitle,switched,taskOne,taskTwo,incompleteOne,incompleteTwo),bulk))
        assertFalse(com.universal.agent.core.RewardTaskRows.bulkClearedWithoutReceipt(b,screen(freshTitle,tab,taskOne,taskTwo,incompleteOne,incompleteTwo,bulk),bulk))
        assertFalse(com.universal.agent.core.RewardTaskRows.bulkClearedWithoutReceipt(b,screen(freshTitle,tab),bulk))
        assertFalse(com.universal.agent.core.RewardTaskRows.bulkClearedWithoutReceipt(b,screen(freshTitle,tab,taskOne,taskTwo,incompleteOne,incompleteTwo,finished),bulk))
        val session=PipelineSession(spec)
        assertFalse(session.observe(checkNotNull(session.match(Detector.BULK,b)),b,a,true,bulk))
        assertTrue(session.unconfirmedClaim)
        assertEquals(0,session.receipts)
    }

    @Test fun graySeasonalBulkLetsInspectionContinueWithoutCountingAReward() {
        fun f(id:String,label:String,x:Int,y:Int) = node(id,label,x+32,y)
        val header=f("header","Free rewards",660,109)
        val footer=f("footer","Log in every day to earn friendship tokens.",300,654)
        val gold=f("bulk","Collect All",815,630).put("rewardButtonTone","gold")
        val gray=JSONObject(gold.toString()).put("rewardButtonTone","gray")
        val p3=f("p3","3/3",890,162); val p4=f("p4","4/4",890,284)
        val p6=f("p6","5/6",890,162); val p7=f("p7","5/7",890,284)
        fun task(day:Int,y:Int)=f("day$day","(One-time) Log in for $day days.",660,y)
        val before=screen(header,footer,gold,p3,p4,task(3,202),task(4,318))
        val after=screen(header,footer,gray,p6,p7,task(6,202),task(7,318))
        val stillGold=screen(header,footer,gold,p6,p7,task(6,202),task(7,318))
        val missingContext=screen(header,gray,p6,p7,task(6,202),task(7,318))
        assertTrue(com.universal.agent.core.RewardTaskRows.bulkClearedWithoutReceipt(before,after,gold))
        assertFalse(com.universal.agent.core.RewardTaskRows.bulkClearedWithoutReceipt(before,stillGold,gold))
        assertFalse(com.universal.agent.core.RewardTaskRows.bulkClearedWithoutReceipt(before,missingContext,gold))
        assertFalse(PipelineSession.claimEvidence(before,after,gold))
    }

    @Test fun recordedAvatarEventShopRequiresItsBrandAndIndependentPanelAnchors() {
        fun row(id:String,label:String,x:Int,y:Int,width:Int=85,lines:Int=1) = node(id,label,x,y)
            .put("bounds",JSONArray(listOf(x,y,x+width,y+22))).put("ocrLineCount",lines)
        val target=row("avatar","Avatar: Son Hava Bükücü Etkinlik Mağazası",102,215,90,3)
        val menu=listOf(row("farm","Dostlar Ciftligi",102,122,69,2),target,
            row("coin","Arkadaş Jetonu Hediyesi",102,328,90,2),row("schedule","Öne Çıkanlar Takvimi",102,427,85,2))
        val before=screen(*menu.toTypedArray())
        val title=row("shop-label","Etkiniik Mağazası",909,164,54)
        val costume=row("costume","Aang Zilong’un Yeni Kostümü",739,377,105)
        val one=row("meter1","Etkinlik Süresi O/250",504,632)
        val two=row("meter2","Etkinlik Süresi 75/200",731,632)
        val reached=menu+listOf(title,costume,one,two)
        fun after(rows:List<JSONObject>)=screen(*rows.toTypedArray())
        assertTrue(observe(before,after(reached),target))
        for(required in listOf(title,costume,one,two)) assertFalse(observe(before,after(reached-required),target))
        assertFalse(observe(after(reached),after(reached),target))
        assertFalse(observe(before,after(reached+row("modal","Prompt",450,220).put("modal",true)),target))
    }

    @Test fun fullHeightAvatarHubProvesEventsEntryOnlyWithAllAnchors() {
        fun row(id:String,label:String,x:Int,y:Int,lines:Int=1) = node(id,label,x,y)
            .put("bounds",JSONArray(listOf(x,y,x+91,y+25))).put("ocrLineCount",lines)
        val entry=row("events","Etkinlikler",40,255).put("rewardLobbyRoute","Etkinlikler")
        val before=screen(entry)
        val menu=listOf(row("avatar","Avatar: Son Hava Bukucu Etkinlik Magazasi",100,108,3),
            row("coin","Arkadas Jetonu Hediyesi",100,220,2),row("schedule","One Cikanlar Takvimi",100,327,2),
            row("farm","Dostlar Ciftligi",100,444,2))
        val rail=(0..2).map {i -> row("rail$i","",55,120+i*115).put("source","local-shape")
            .put("rewardCategoryControl",true).put("rewardCategorySelected",i==0)}
        val required=listOf(row("title","Etkinlik Magazasi",909,163),row("costume","Aang Zilong",740,378),
            row("footer","Giris Yaparak Kolayca Arkadas Jetonlari Kazan",727,576))
        fun end(rows: List<JSONObject>) = screen(*rows.toTypedArray())
        assertTrue(observe(before,end(menu+rail+required),entry))
        for (anchor in required+menu.first()) assertFalse(observe(before,end(menu+rail+required-anchor),entry))
        assertFalse(observe(before,end(menu+required),entry))
    }

    @Test fun teamEventCountdownAndPointDrawerProveDifferentDestinations() {
        fun f(id:String,label:String,x:Int,y:Int,lines:Int=1) = node(id,label,x,y)
            .put("bounds",JSONArray(listOf(x,y,x+100,y+24))).put("ocrLineCount",lines)
        val target=f("team","Buyuk Takim Bulusmasi",100,220,2)
        val menu=listOf(target,f("m1","Dostlar Ciftligi",102,124,2),f("m2","One Cikanlar Takvimi",102,348,2),f("m3","Baska Etkinlik",102,474,2))
        val rail=(0..2).map {i -> f("rail$i","",56,119+i*113).put("source","local-shape")
            .put("rewardCategoryControl",true).put("rewardCategorySelected",i==0)}
        val base=menu+rail
        fun frame(s:List<JSONObject>)=screen(*s.toTypedArray())
        val point=f("point","Macera Puani topla",797,632).put("rewardTaskEntry","adventure-points")
        val header=f("head","Buyuk Takim Bulusmasi E22g 23sa",269,65)
        val invite=f("invite","Hizli Davet",862,442)
        val landing=base+listOf(point,header,invite)
        val ready=frame(landing)
        assertTrue(observe(frame(base),ready,target))
        assertFalse(observe(frame(base),frame(landing-invite),target))
        val taskTabs=listOf(f("tab1","Duzenli Gorevler",625,70).put("rewardTabState","selected"),
            f("tab2","Birikmeli Gorevler",810,70).put("rewardTabState","other"))
        val bulk=f("bulk","Hepsini Al",835,618).put("rewardButtonTone","gold")
        val milestones=listOf(50,150,250,350).mapIndexed {i,n->f("tier$i",n.toString(),390+i*72,640)}
        val drawer=frame(base+listOf(header,bulk)+milestones+taskTabs)
        assertNull(com.universal.agent.core.RewardPanelLayout.bounds(ready))
        assertNotNull(com.universal.agent.core.RewardPanelLayout.bounds(drawer))
        assertTrue(observe(ready,drawer,point))
        assertFalse(observe(ready,frame(base+listOf(header,bulk)+milestones+taskTabs.dropLast(1)),point))
    }

    @Test fun loginBonusSidebarNeedsMatchingHeadingFooterAndTwoLoginRows() {
        fun f(id:String, label:String, x:Int,y:Int,lines:Int=1) = node(id,label,x,y)
            .put("bounds",JSONArray(listOf(x,y,x+110,y+23))).put("ocrLineCount",lines)
        val target=f("login","Toplam 200 Arkadaş Jetonu almak için giriş yap.",102,210,2)
        val menu=listOf(target)+listOf(110,320,430).mapIndexed { i,y -> f("m$i","Season menu $i",102,y,2) }
        val rail=(0..2).map {i -> f("rail$i","",50,110+i*100).put("source","local-shape")
            .put("rewardCategoryControl",true).put("rewardCategorySelected",i==0)}
        val base=menu+rail
        val heading=f("free","Ücretsiz Ödüller",680,105)
        val footer=f("footer","Arkadaş Jetonu almak için her gün giriş yap.",278,655)
        val first=f("row1","(Tek Sefer) Toplamda 6 gün boyunca giriş yap.",643,167)
        val second=f("row2","(Tek Sefer) Toplamda 7 gün boyunca giriş yap.",643,296)
        fun frame(items:List<JSONObject>)=screen(*items.toTypedArray())
        val before=frame(base)
        val content=base+listOf(heading,footer,first,second)
        assertTrue(observe(before,frame(content),target))
        assertFalse(observe(before,frame(content-footer),target))
        val lobbyEntry=f("events","Etkinlikler",43,300).put("rewardLobbyRoute","Etkinlikler")
        val lobby=frame(listOf(lobbyEntry))
        assertTrue(observe(lobby,frame(content),lobbyEntry))
        assertFalse(observe(lobby,frame(content-footer),lobbyEntry))
        assertFalse(observe(before,frame(content-second),target))
        assertFalse(observe(frame(content),frame(content),target))
        assertFalse(observe(before,frame(content+f("overlay","Prompt",450,220).put("modal",true)),target))
    }

    @Test fun stackedStarlightPromotionBlocksLobbyWithOrWithoutReadableClose() {
        fun n(id:String,t:String,b:List<Int>)=JSONObject().put("id",id).put("text",t).put("source","ocr")
            .put("bounds",JSONArray(b))
        fun f(vararg nodes:JSONObject)=screen(*nodes).put("width",2688).put("height",1216)
        val shop=n("shop","Mağaza",listOf(104,487,211,518))
        val event=n("events","Etkinlikler",listOf(103,621,213,643))
        val header=n("header","YILDIZ ÜYELİK KARTI KAZANMA ŞANSI",listOf(1015,139,1684,183))
        val title=n("title","YILDIZ ÜYELİK SANDIĞI",listOf(664,190,2026,385))
        val guarantee=n("details","50 Çekiliş içinde Yildız Üyelik Karti Garanti",listOf(1062,915,1624,959))
        val provenX=n("shape.promotion-close","",listOf(2260,133,2294,165))
            .put("source","local-shape").put("shapeScore",.95).put("enabled",true)
        val withX=f(shop,event,header,title,guarantee,provenX)
        val withoutX=f(shop,event,header,title,guarantee)
        assertTrue(RewardInterruption.blocked(withX))
        assertTrue(RewardInterruption.blocked(withoutX))
        assertEquals("shape.promotion-close",com.universal.agent.core.PromotionDismissal.candidate(withX)?.optString("id"))
        assertNull(com.universal.agent.core.PromotionDismissal.candidate(withoutX))
        assertFalse(RewardInterruption.blocked(f(shop,event,title,guarantee)))
        assertFalse(observe(f(shop,event),withoutX,event))
    }

    @Test fun pairedLobbyOcrAliasesRequireBothObservedControlsInTheRecordedRail() {
        fun run(shopY:Int,eventY:Int,duplicate:Boolean=false):JSONArray {
            fun n(id:String,text:String,x:Int,y:Int)=JSONObject().put("id",id).put("text",text).put("source","ocr")
                .put("bounds",JSONArray(listOf(x,y,x+107,y+29)))
            val nodes=JSONArray().put(n("shop","Mač za",112,shopY)).put(n("events","Etkiler",102,eventY))
            if(duplicate) nodes.put(n("other","Mağ za",108,shopY+2))
            com.universal.agent.core.RewardLobbyRoutes.annotate(2688,1216,nodes)
            return nodes
        }
        val real=run(486,619)
        assertEquals("Mağaza",real.getJSONObject(0).getString("rewardLobbyRoute"))
        assertEquals("Etkinlikler",real.getJSONObject(1).getString("rewardLobbyRoute"))
        assertFalse(run(470,680).getJSONObject(0).has("rewardLobbyRoute"))
        assertFalse(run(486,619,true).getJSONObject(0).has("rewardLobbyRoute"))
    }

    @Test fun benchmarkStartNeedsProvenUncoveredLobby() {
        val shop=node("shop","Shop",60,280).put("rewardLobbyRoute","Shop")
        val events=node("events","Events",60,365).put("rewardLobbyRoute","Events")
        assertFalse(RewardArrival.verifiedBenchmarkLobby(screen(shop,events)))
        shop.put("rewardLobbyRoute","Mağaza")
        events.put("rewardLobbyRoute","Etkinlikler")
        assertTrue(RewardArrival.verifiedBenchmarkLobby(screen(shop,events)))
        assertFalse(RewardArrival.verifiedBenchmarkLobby(screen(events)))
        assertFalse(RewardArrival.verifiedBenchmarkLobby(screen(shop,events,node("overlay","Offer",510,410).put("modal",true))))
        assertFalse(RewardArrival.verifiedBenchmarkLobby(screen(shop,events).put("package","example.game")))
    }

    @Test fun exactlyOneFreshRetryForAnUnchangedLobbyRoute() {
        fun lobby():JSONObject=screen(
            node("shop","Mağaza",100,281).put("rewardLobbyRoute","Mağaza"),
            node("events","Etkinlikler",100,363).put("rewardLobbyRoute","Etkinlikler"))
            .put("rewardTextOnly",true)
        val goal=com.universal.agent.routine.DailyGoal.text
        val ctx=JSONObject()
        val from=lobby()
        val otherWindow=lobby().put("windowId",6)
        val nav=com.universal.agent.core.LocalRewardNavigation(listOf("etkinlikler"),spec.taskEntries)
        val supposed=checkNotNull(nav.candidate(goal,from,ctx))
        assertEquals("events",supposed.getString("id"))
        nav.deferUnverifiedArrival(supposed,from,lobby(),ctx,true)
        assertEquals("events",nav.candidate(goal,from,ctx)?.getString("id"))
        nav.deferUnverifiedArrival(supposed,from,lobby(),ctx,true)
        assertNull(nav.candidate(goal,from,ctx))
        val separate=com.universal.agent.core.LocalRewardNavigation(listOf("etkinlikler"),spec.taskEntries)
        separate.deferUnverifiedArrival(supposed,from,otherWindow,ctx,true)
        assertNull(separate.candidate(goal,from,ctx))
    }

    @Test fun luckyStarPaidCarouselBlocksBothRootsAndRequiresPixelClose() {
        fun n(id:String,t:String,b:List<Int>)=JSONObject().put("id",id).put("text",t).put("source","ocr")
            .put("bounds",JSONArray(b))
        val shop=n("shop","Mağaza",listOf(104,487,211,518))
        val event=n("events","Etkinlikler",listOf(103,621,213,643))
        val title=n("title","Süper Şanslı Yildız ♡",listOf(1087,70,1706,141))
        val c1=n("c1","%65 İNDİRİM",listOf(1005,288,1134,387))
        val c2=n("c2","%47 ÎNDİRİM DENE",listOf(1429,288,1687,392))
        val c3=n("c3","%70, İNDİRİM",listOf(1820,289,1957,386))
        fun f(vararg ns:JSONObject)=screen(*ns).put("width",2688).put("height",1216)
        val overlay=f(shop,event,title,c1,c2,c3)
        assertFalse(RewardInterruption.blocked(f(shop,event,title,c1,c2)))
        assertTrue(RewardInterruption.blocked(overlay))
        assertFalse(observe(f(shop,event),overlay,event))
        assertNull(com.universal.agent.core.PromotionDismissal.candidate(overlay))
        val nav=com.universal.agent.core.LocalRewardNavigation()
        val proposals=com.universal.agent.core.RewardProposal(DailyGoal.text,overlay,JSONObject(),
            com.universal.agent.core.LocalRewardActions(spec.taskTitles),nav,
            com.universal.agent.core.GameInterruptionDismissal(),PipelineSession(spec))
        assertTrue(proposals.coveringLayer)
        assertNull(proposals.detector)
    }

    @Test fun completedMatchRowsMayRotateWithGrayButtonButNeverProveReceipt() {
        fun f(id:String,label:String,x:Int,y:Int)=node(id,label,x+32,y)
        val tab=f("tab","Maç Görevleri",818,109).put("rewardTaskTab","mac gorevleri").put("rewardTabState","selected")
        val other=f("other","Giriş Görevleri",650,109).put("rewardTaskTab","giris gorevleri").put("rewardTabState","other")
        val gold=f("collect","Hepsini Al",860,630).put("rewardButtonTone","gold")
        val gray=JSONObject(gold.toString()).put("rewardButtonTone","gray")
        val fixed=f("same","(Günlük) 4 maç at.",642,335)
        val prior=screen(tab,other,gold,f("p1","1/1",900,161),f("p2","2/2",900,246),
            f("r1","(Günlük) 1 maç at.",642,170),f("r2","(Günlük) 2 maç at.",642,230),fixed)
        val replacement=listOf(f("p3","2/4",900,161),f("p4","8/10",900,246),fixed,
            f("r3","(Her Cuma sıfırlanır) 10 maç at.",642,302),f("r4","(Her Cuma sıfırlanır) 15 maç at.",642,398))
        val later=screen(*(listOf(tab,other,gray)+replacement).toTypedArray())
        assertTrue(com.universal.agent.core.RewardTaskRows.bulkClearedWithoutReceipt(prior,later,gold))
        assertFalse(PipelineSession.claimEvidence(prior,later,gold))
        assertFalse(com.universal.agent.core.RewardTaskRows.bulkClearedWithoutReceipt(prior,
            screen(*(listOf(tab,gray)+replacement).toTypedArray()),gold))
    }

    @Test fun postActionFrameKeepsLocalModeButForeignOrUnobservedFramesDoNot() {
        fun lobby()=screen(
            node("shop","Mağaza",92,281).put("rewardLobbyRoute","Mağaza").put("attentionBadge",false),
            node("event","Etkinlikler",95,359).put("rewardLobbyRoute","Etkinlikler").put("attentionBadge",false),
            node("shape.reward-mailbox","Posta",875,45).put("source","local-shape").put("attentionBadge",false)
        )
        val coverage=com.universal.agent.core.RewardCoverage()
        fun mark(frame:JSONObject,enabled:Boolean=true)=
            com.universal.agent.core.ScreenRunObservation.markRewardMode(frame,enabled)
        val post=mark(lobby())
        assertTrue(post.getBoolean("rewardTextOnly"))
        coverage.observe(post)
        coverage.observe(post)
        assertFalse(coverage.currentLobbyHasNoRedDots())
        coverage.observe(mark(lobby()))
        assertTrue(coverage.currentLobbyHasNoRedDots())
        assertFalse(mark(lobby().put("package","other.app")).getBoolean("rewardTextOnly"))
        assertFalse(mark(lobby().put("observationMode","not OCR")).getBoolean("rewardTextOnly"))
        assertFalse(mark(lobby(),false).getBoolean("rewardTextOnly"))
        coverage.observe(mark(lobby().put("observationMode","not OCR")))
        assertFalse(coverage.currentLobbyHasNoRedDots())
    }

    @Test fun clearingLobbyDotsRequiresTwoFreshUncoveredObservations() {
        fun lobby(badge:Boolean=false,missing:Boolean=false,modal:Boolean=false):JSONObject {
            val shop=node("shop","Mağaza",92,281).put("rewardLobbyRoute","Mağaza").put("attentionBadge",badge)
            val event=node("event","Etkinlikler",95,359).put("rewardLobbyRoute","Etkinlikler")
            if(!missing) event.put("attentionBadge",false)
            val mailbox=node("shape.reward-mailbox","Posta",875,45).put("source","local-shape").put("attentionBadge",false)
            val rows=listOf(shop,event,mailbox)+if(modal) listOf(node("modal","Popup",500,275).put("modal",true)) else emptyList()
            return screen(*rows.toTypedArray()).put("rewardTextOnly",true)
        }
        val coverage=com.universal.agent.core.RewardCoverage()
        val first=lobby()
        coverage.observe(first)
        coverage.observe(first)
        assertFalse(coverage.currentLobbyHasNoRedDots())
        coverage.observe(lobby())
        assertTrue(coverage.currentLobbyHasNoRedDots())
        // A clear lobby is not yet a full, independently audited catalog.
        assertNotNull(coverage.completionIssue(true,requireLocalLobbyRecheck=true))
        coverage.observe(lobby(missing=true))
        assertFalse(coverage.currentLobbyHasNoRedDots())
        coverage.observe(lobby())
        coverage.observe(lobby(modal=true))
        assertFalse(coverage.currentLobbyHasNoRedDots())
        coverage.observe(lobby())
        coverage.observe(lobby(badge=true))
        assertFalse(coverage.currentLobbyHasNoRedDots())
        coverage.observe(lobby())
        coverage.observe(lobby())
        assertTrue(coverage.currentLobbyHasNoRedDots())
        val marked=lobby()
        marked.getJSONArray("nodes").getJSONObject(2).put("attentionBadge",true)
        coverage.observe(marked)
        assertFalse(coverage.currentLobbyHasNoRedDots())
        val missingMail=lobby()
        missingMail.getJSONArray("nodes").remove(2)
        coverage.observe(missingMail)
        coverage.observe(JSONObject(missingMail.toString()))
        assertFalse(coverage.currentLobbyHasNoRedDots())
        coverage.observe(lobby())
        assertFalse(coverage.currentLobbyHasNoRedDots())
        coverage.observe(lobby())
        assertTrue(coverage.currentLobbyHasNoRedDots())
        coverage.recordNavigation("press_back",JSONObject(),lobby())
        assertFalse(coverage.currentLobbyHasNoRedDots())
    }

    @Test fun nestedRedDotIsRetainedThroughMissingFramesAndNeedsTwoClearReads() {
        val dots=com.universal.agent.core.ObservedRedDots()
        val key="event/category/entry"
        val present=com.universal.agent.core.ObservedRedDots.State.PRESENT
        val unknown=com.universal.agent.core.ObservedRedDots.State.UNKNOWN
        val clear=com.universal.agent.core.ObservedRedDots.State.CLEAR
        val first=Any()
        dots.observe(first,mapOf(key to true))
        assertEquals(1,dots.tally(present))
        dots.observe(Any(),emptyMap())
        dots.observe(Any(),mapOf(key to null))
        assertEquals(1,dots.tally(present))
        val fresh=Any()
        dots.observe(fresh,mapOf(key to false))
        dots.observe(fresh,mapOf(key to false))
        assertEquals(1,dots.tally(present))
        dots.interrupt()
        dots.observe(Any(),mapOf(key to false))
        assertEquals(1,dots.tally(present))
        dots.observe(Any(),mapOf(key to false))
        assertEquals(1,dots.tally(clear))
        assertTrue(dots.validated())
        dots.observe(Any(),mapOf("unknown nested tab" to null))
        assertEquals(1,dots.tally(unknown))
        assertFalse(dots.validated())
        dots.observe(Any(),mapOf(key to true))
        assertEquals(1,dots.tally(present))
    }

    @Test fun leavingMailOrEventsNeedsUncoveredLobbyNotJustAnyChange() {
        val mail=screen(node("title","Mail",120,55),node("inbox","Inbox",130,190),
            node("system","System",120,270))
        val events=screen(*(0..3).map { k ->
            node("e$k","Season menu $k",160,120+k*110).put("ocrLineCount",2)
        }.toTypedArray(),*
            (0..2).map { k ->node("rail$k","",40,116+k*105).put("source","local-shape")
                .put("rewardCategoryControl",true).put("rewardCategorySelected",k==0)
            }.toTypedArray())
        val expected=listOf(mail to RewardArrival.Kind.MAIL_EXIT,events to RewardArrival.Kind.EVENTS_EXIT)
        fun lobby(vararg rows:JSONObject)=screen(
            node("shop","Mağaza",90,281).put("rewardLobbyRoute","Mağaza"),
            node("event","Etkinlikler",94,359).put("rewardLobbyRoute","Etkinlikler"),*rows)
        for((before,kind) in expected) {
            assertEquals(kind,RewardArrival.expected(Detector.RETURN,before,null)?.kind)
            fun verifies(after:JSONObject):Boolean {
                val s=PipelineSession(spec)
                return s.observe(checkNotNull(s.match(Detector.RETURN,before)),before,after,true,null).also {
                    assertEquals(0,s.receipts)
                }
            }
            assertTrue(verifies(lobby()))
            assertFalse(verifies(lobby(node("modal","Overlay",500,200).put("modal",true))))
            assertFalse(verifies(screen(node("other","Settings",400,220))))
        }
    }

    @Test fun centerRewardReceiptCanCloseOverKnownExchangeTabButNotAPaymentPrompt() {
        fun n(id:String,value:String,b:List<Int>)=JSONObject().put("id",id).put("text",value)
            .put("source","ocr").put("bounds",JSONArray(b))
        val head=n("title","Alınan Ödüller",listOf(1162,141,1527,191))
        val qty=n("qty","1",listOf(1403,614,1422,643))
        val item=n("item","Festival ticket",listOf(1248,675,1440,738))
        val ok=n("ok","Tamam",listOf(1279,1070,1408,1100))
        val behind=n("behind","Odül Takasi Turnuva Isinmalari",listOf(1765,135,2258,174))
        val other=n("bulk","Hepsini Al",listOf(2325,1081,2460,1114))
        fun f(vararg nodes:JSONObject)=screen(*nodes).put("width",2688).put("height",1216)
        val clean=f(head,qty,item,ok,behind,other)
        assertEquals("ok",com.universal.agent.core.RewardReceiptDismissal.candidate(clean)?.optString("id"))
        assertNull(com.universal.agent.core.RewardReceiptDismissal.candidate(f(head,item,ok,behind,other)))
        val actualPurchase=n("pay","Satın almayı onayla",listOf(1170,411,1517,490))
        assertNull(com.universal.agent.core.RewardReceiptDismissal.candidate(f(head,qty,item,ok,behind,actualPurchase)))
        val falseCenter=n("unsafe","Ödül Takası Turnuva Isınmaları",listOf(1130,391,1590,445))
        assertNull(com.universal.agent.core.RewardReceiptDismissal.candidate(f(head,qty,item,ok,falseCenter)))
    }

    @Test fun aNewVerifiedRewardRequiresRecheckingEarlierClearDots() {
        val dots=com.universal.agent.core.ObservedRedDots()
        val clear=com.universal.agent.core.ObservedRedDots.State.CLEAR
        val unknown=com.universal.agent.core.ObservedRedDots.State.UNKNOWN
        val present=com.universal.agent.core.ObservedRedDots.State.PRESENT
        val read=mapOf("visited tab" to false,"another tab" to true)
        dots.observe(Any(),read)
        dots.observe(Any(),read)
        assertEquals(1,dots.tally(clear))
        dots.invalidateClearEvidence()
        assertEquals(0,dots.tally(clear))
        assertEquals(1,dots.tally(unknown))
        assertEquals(1,dots.tally(present))
        dots.observe(Any(),read)
        assertEquals(0,dots.tally(clear))
        dots.observe(Any(),read)
        assertEquals(1,dots.tally(clear))
    }

    @Test fun observedRedRootIsVisitedFirstButUnmarkedRootsStillNeedCoverage() {
        val shop=node("shop","Mağaza",90,281).put("rewardLobbyRoute","Mağaza").put("attentionBadge",false)
        val events=node("event","Etkinlikler",94,359).put("rewardLobbyRoute","Etkinlikler").put("attentionBadge",true)
        val before=screen(shop,events).put("rewardTextOnly",true)
        val nav=com.universal.agent.core.LocalRewardNavigation(listOf("magaza","etkinlikler"),spec.taskEntries)
        val context=JSONObject()
        val first=checkNotNull(nav.candidate(DailyGoal.text,before,context))
        assertEquals("event",first.getString("id"))
        nav.record("tap",first,before,context)
        assertEquals("shop",nav.candidate(DailyGoal.text,before,context)?.getString("id"))
        events.remove("attentionBadge")
        val fresh=com.universal.agent.core.LocalRewardNavigation(listOf("magaza","etkinlikler"),spec.taskEntries)
        assertEquals("shop",fresh.candidate(DailyGoal.text,before,context)?.getString("id"))
    }

    @Test fun markedEventsCanBeRecheckedOnceAfterAllThreeRealRoots() {
        val shop=node("shop","Mağaza",70,240).put("rewardLobbyRoute","Mağaza").put("attentionBadge",false)
        val events=node("events","Etkinlikler",70,320).put("rewardLobbyRoute","Etkinlikler").put("attentionBadge",true)
        val lobby=screen(shop,events).put("rewardTextOnly",true)
        val nav=com.universal.agent.core.LocalRewardNavigation(listOf("etkinlikler","magaza"))
        val goal=com.universal.agent.routine.DailyGoal.text
        val coverage=JSONObject().put("localDotChecks",JSONObject().put("localRootsVerified",2))
            .put("areas",JSONArray().put(JSONArray(listOf("com.mobile.legends","Mağaza","exhausted"))))
        val target=JSONObject().put("id","events")
        nav.record("tap",target,lobby,coverage)
        nav.markReturnedToLobby()
        assertNull(nav.candidate(goal,lobby,coverage))
        coverage.getJSONObject("localDotChecks").put("localRootsVerified",3)
        events.put("attentionBadge",false)
        assertNull(nav.candidate(goal,lobby,coverage))
        events.put("attentionBadge",true)
        assertEquals("events",nav.candidate(goal,lobby,coverage)?.getString("id"))
        nav.record("tap",target,lobby,coverage)
        nav.markReturnedToLobby()
        assertNull(nav.candidate(goal,lobby,coverage))
    }

    @Test fun markedPendingSidebarGetsOneRecheckOnlyAfterProvenEventsReentry() {
        val shop=node("shop","Ma\u011faza",70,240).put("rewardLobbyRoute","Ma\u011faza").put("attentionBadge",false)
        val events=node("events","Etkinlikler",70,320).put("rewardLobbyRoute","Etkinlikler").put("attentionBadge",true)
        val lobby=screen(shop,events).put("rewardTextOnly",true)
        val nav=com.universal.agent.core.LocalRewardNavigation(listOf("etkinlikler","magaza"))
        val goal=DailyGoal.text
        val rail=node("rail0","",60,140).put("source","local-shape").put("rewardCategoryControl",true)
            .put("rewardCategorySelected",true).put("attentionBadge",true)
        val marked=node("marked","Farm pals",160,160).put("ocrLineCount",2).put("attentionBadge",true)
        val other=node("other","Island notice",160,285).put("ocrLineCount",2)
        val finalRow=node("final","Seasonal gallery",160,410).put("ocrLineCount",2)
        val pane=screen(rail,marked,other,finalRow,node("title","Events overview",170,45)).put("rewardTextOnly",true)
        val areas=JSONArray().put(JSONArray(listOf("com.mobile.legends","Farm pals","pending")))
            .put(JSONArray(listOf("com.mobile.legends","Island notice","exhausted")))
            .put(JSONArray(listOf("com.mobile.legends","Seasonal gallery","exhausted")))
        val coverage=JSONObject().put("localDotChecks",JSONObject().put("localRootsVerified",3))
            .put("outerCategories",JSONArray().put(JSONObject().put("grid","3,10").put("visited",true)))
            .put("areas",areas).put("currentMenuGroup","com.mobile.legends/5/events/category:3,10")
        val markedArgs=JSONObject().put("id","marked")
        nav.record("tap",JSONObject().put("id","events"),lobby,coverage)
        nav.record("tap",markedArgs,pane,coverage)
        assertNull(nav.candidate(goal,pane,coverage))
        nav.markReturnedToLobby()
        nav.record("tap",JSONObject().put("id","events"),lobby,coverage)
        marked.put("attentionBadge",false)
        assertNull(nav.candidate(goal,pane,coverage))
        marked.put("attentionBadge",true)
        rail.put("rewardCategorySelected",false)
        assertNull(nav.candidate(goal,pane,coverage))
        rail.put("rewardCategorySelected",true)
        assertEquals("marked",nav.candidate(goal,pane,coverage)?.getString("id"))
        nav.record("tap",markedArgs,pane,coverage)
        assertNull(nav.candidate(goal,pane,coverage))
    }

    @Test fun verifiedMarkedEventChildAllowsOneBoundedCategoryRevisit() {
        val dots=com.universal.agent.core.ObservedRedDots()
        val key="event/com.mobile.legends/5/news/category:3,20/battle notice"
        dots.observe(Any(),mapOf(key to true))
        assertTrue(dots.hasMarkedEventChild("3,20"))
        assertFalse(dots.hasMarkedEventChild("3,2"))
        dots.observe(Any(),mapOf(key to false))
        assertTrue(dots.hasMarkedEventChild("3,20"))
        dots.observe(Any(),mapOf(key to false))
        assertFalse(dots.hasMarkedEventChild("3,20"))

        val events=node("events","Etkinlikler",70,320).put("rewardLobbyRoute","Etkinlikler").put("attentionBadge",true)
        val shop=node("shop","Ma\u011faza",70,240).put("rewardLobbyRoute","Ma\u011faza").put("attentionBadge",false)
        val lobby=screen(events,shop).put("rewardTextOnly",true)
        val origin=node("a","",60,140).put("source","local-shape").put("rewardCategoryControl",true).put("rewardCategorySelected",true)
        val target=node("b","",60,280).put("source","local-shape").put("rewardCategoryControl",true).put("attentionBadge",false)
        val pane=screen(origin,target).put("rewardTextOnly",true)
        val nav=com.universal.agent.core.LocalRewardNavigation()
        val first=JSONObject().put("grid","3,10").put("visited",true)
        val marked=JSONObject().put("grid","3,20").put("visited",true).put("historicalMarkedChild",true)
        val state=JSONObject().put("localDotChecks",JSONObject().put("localRootsVerified",3))
            .put("outerCategories",JSONArray(listOf(first,marked))).put("currentMenuGroup","com.mobile.legends/5/events/category:3,10")
        val args=JSONObject().put("id","events")
        nav.record("tap",args,lobby,state)
        assertFalse(nav.markedChildRecheck(pane,state,target))
        nav.markReturnedToLobby()
        nav.record("tap",args,lobby,state)
        assertTrue(nav.markedChildRecheck(pane,state,target))
        marked.put("historicalMarkedChild",false)
        assertFalse(nav.markedChildRecheck(pane,state,target))
        marked.put("historicalMarkedChild",true)
        nav.markOuterAttempt(JSONObject().put("id","b"))
        assertFalse(nav.markedChildRecheck(pane,state,target))
    }

    @Test fun offlineCatalogCannotCloseOnAZeroDotSnapshotAlone() {
        val expected=com.universal.agent.core.LocalCatalogEligibility.roots
        fun eligible(roots:Set<RewardArrival.Kind> = expected,lobby:Boolean=true,nested:Boolean=true,
                     marked:Int=0,categories:List<Boolean> = listOf(true,true),
                     ends:List<Boolean> = listOf(true,true),areas:List<String> = listOf("exhausted","conditional"),
                     overflow:Boolean=false)=com.universal.agent.core.LocalCatalogEligibility.complete(
            roots,lobby,nested,marked,overflow,categories,ends,areas)
        assertTrue(eligible())
        assertFalse(eligible(roots=expected-RewardArrival.Kind.MAIL))
        assertFalse(eligible(lobby=false))
        assertFalse(eligible(nested=false))
        assertFalse(eligible(marked=1))
        assertFalse(eligible(categories=listOf(true,false)))
        assertFalse(eligible(ends=listOf(true)))
        assertFalse(eligible(ends=listOf(true,false)))
        assertFalse(eligible(areas=listOf("exhausted","pending")))
        assertFalse(eligible(areas=listOf("blocked")))
        assertFalse(eligible(overflow=true))
    }

}
