package com.universal.agent

import com.universal.agent.control.DailySurprisePixels
import com.universal.agent.core.FreeRewardGuard
import com.universal.agent.core.LocalRewardActions
import com.universal.agent.core.RewardLobbyRoutes
import com.universal.agent.core.RewardReceiptDismissal
import com.universal.agent.core.TaskMemory
import com.universal.agent.routine.Detector
import com.universal.agent.routine.PipelineSession
import com.universal.agent.routine.RewardPipeline
import com.universal.agent.routine.rows
import com.universal.agent.security.CheckoutGuard
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Synthetic frames and real decision code. No emulator, Android runtime or provider. */
class PipelineEvidenceTest {
    private val asset = "src/main/assets/pipelines/mlbb-daily.json"
    private val raw = listOf(File(asset), File("app", asset)).first { it.isFile }.readText()
    private val spec = RewardPipeline.parse(raw)
    private val goal = "MLBB günlük ödüllerini topla"

    private fun row(id: String, text: String, y: Int, x: Int = 500, half: Int = 70) = JSONObject()
        .put("id", id).put("text", text).put("source", "ocr")
        .put("bounds", JSONArray(listOf(x - half, y - 10, x + half, y + 10)))
    private fun page(vararg rows: JSONObject) = JSONObject()
        .put("package", "com.mobile.legends").put("observationMode", "on-device OCR")
        .put("windowId", 8).put("width", 1000).put("height", 1000).put("nodes", JSONArray(rows.toList()))
    private fun tasks(count: Int = 2, tone: String = "gold") = page(
        row("title", "Günlük Görevler", 100, 680), row("login", "Oyuna giriş yap. (1/1)", 213, 650),
        row("help", "Başkalarına yardım et. (0/1)", 405, 685, 105),
        row("bulk", "Hepsini Al", 883, 886, 51).put("rewardButtonTone", tone),
        row("count", "Kendin Pazarlık Kalan Hak: $count", 877, 483, 42))
    private fun receipt(item: String = "Savaş Puanı") = page(
        row("heading", "Alınan Ödüller", 126), row("qty", "30", 414),
        row("item", item, 528), row("ok", "Tamam", 895))
    private fun JSONObject.node(id: String) = rows().single { it.getString("id") == id }
    private fun JSONObject.add(node: JSONObject) = apply { getJSONArray("nodes").put(node) }

    private fun claim(before: JSONObject, after: JSONObject, accepted: Boolean = true,
                      target: JSONObject? = before.node("bulk")): Boolean {
        val session = PipelineSession(spec)
        val rule = checkNotNull(session.match(Detector.BULK, before))
        val result = session.observe(rule, before, after, accepted, target)
        assertEquals(if (result) 1 else 0, session.receipts)
        return result
    }

    @Test fun verifiedBulkRequiresAnAcceptedActionAndFreshResult() {
        val before = tasks()
        val selected = LocalRewardActions(spec.taskTitles).candidate(goal, before)!!
        assertEquals("bulk", selected.getString("id"))
        assertNull(CheckoutGuard.actionRejection("tap", selected, before))
        assertNull(FreeRewardGuard.rejection(goal, "tap", selected, before))
        val after = receipt()
        val observed = TaskMemory().apply { observe(after) }
        assertTrue(observed.hasRewardReceipt())
        assertTrue(observed.rewardReceiptIdentities().isNotEmpty())
        assertTrue(claim(before, after))
        assertFalse(claim(before, after, accepted = false))
        assertFalse(claim(before, after, target = null))
        assertFalse(claim(before, tasks()))
        assertFalse(claim(before, tasks().add(row("fps", "60 FPS", 30))))
        assertFalse(claim(before, tasks(tone = "gray")))
    }

    @Test fun namedCounterIncreaseRequiresTheEarnedGoldToGrayTransition() {
        assertTrue(claim(tasks(), tasks(3, "gray")))
        assertFalse(claim(tasks(), tasks(3, "gold")))
        assertFalse(claim(tasks(), tasks(1, "gray")))
        assertFalse(claim(tasks(), tasks(3, "gray").apply { node("count").put("text", "X3") }))
    }

    @Test fun aPreExistingReceiptCannotBeCreditedAgainEvenWhenOcrChanges() {
        val before = receipt().add(tasks().node("bulk"))
        assertTrue(TaskMemory().apply { observe(before) }.hasRewardReceipt())
        assertFalse(claim(before, receipt("Savaş Puanı x30")))
    }

    @Test fun bareHeadingsAndBackgroundLabelsDoNotProveAReward() {
        for (title in listOf("Tebrikler!", "Alınan Ödüller", "Rewards received")) {
            val heading = row("header", title, 130)
            assertFalse(title, claim(tasks(), page(heading)))
            for (noise in listOf("Tamam!", "Onayla", "60 FPS"))
                assertFalse("$title / $noise", claim(tasks(), page(heading, row("noise", noise, 495))))
            assertFalse(title, claim(tasks(), page(heading, row("sidebar", "Görevler", 510, 95))))
        }
        assertFalse(claim(tasks(), page(row("near", "Ödülleri Al", 146), row("item", "Elmas", 475))))
    }

    @Test fun foreignWindowsCheckoutAndUntrustedFramesCannotProveAnAction() {
        val checkout = receipt().add(row("payment", "Satın almayı onayla", 710))
        assertTrue(CheckoutGuard.isCheckout(checkout))
        for (frame in listOf(checkout, receipt().put("package", "another.app"),
            receipt().put("observationMode", "remote"), receipt().apply { remove("windowId") },
            receipt().apply { rows().forEach { it.put("source", "ai") } },
            receipt().apply { node("item").put("editable", true) },
            receipt().apply { node("item").put("password", true) })) {
            assertNull(PipelineSession(spec).match(Detector.BULK, frame))
            assertFalse(claim(tasks(), frame))
        }
        assertFalse(claim(tasks(), receipt().put("windowId", 9)))
    }

    @Test fun postActionReceiptCannotLaunderAnAbsentOrPaidControl() {
        val before = tasks().add(row("paid", "Elmas Al", 620, 830))
        val selector = JSONObject().put("id", "paid")
        assertNotNull(CheckoutGuard.actionRejection("tap", selector, before))
        assertNotNull(FreeRewardGuard.rejection(goal, "tap", selector, before))
        assertFalse(claim(before, receipt(), target = before.node("paid")))
        assertFalse(claim(before, receipt(), target = row("missing", "Ücretsiz", 650)))
        assertFalse(claim(before, receipt(), target = row("paid", "Ücretsiz", 620, 830)))
    }

    @Test fun dailyRecognitionRequiresExactOcrAndHonorsExclusions() {
        val session = PipelineSession(spec)
        fun panel(title: String) = page(row("daily", title, 355))
        assertNotNull(session.match(Detector.CHEST, panel("GÜNLÜK SÜRPRİZ!")))
        assertNull(session.match(Detector.CHEST, panel("Daily Surprise preview")))
        assertNull(session.match(Detector.CHEST, panel("Daily Surprise").add(row("paid", "Buy now", 600))))
        val forged = panel("Daily Surprise").add(row("other", "Tasks", 110))
        forged.node("daily").put("source", "local-shape")
        assertNull(session.match(Detector.CHEST, forged))
    }

    @Test fun dailyPanelRequiresPixelEvidenceAndReceiptInterruptPreservesNextSteps() {
        val session = PipelineSession(spec)
        val actions = LocalRewardActions(spec.taskTitles)
        val lobby = page(row("shop", "Mağaza", 267, 90, 28), row("events", "Etkinlikler", 335, 90, 29))
            .put("width", 1380).put("height", 640)
        val pixels = IntArray(1380 * 640)
        fun badge(cx: Int, cy: Int) {
            for (y in -5..5) for (x in -5..5) if (x*x + y*y <= 25)
                pixels[(cy + y) * 1380 + cx + x] = 0xffcc2351.toInt()
        }
        for (top in listOf(87, 153)) for (y in top until top + 51)
            for (x in 65..201) pixels[y * 1380 + x] = 0xff2e97c0.toInt()
        badge(201, 87)
        RewardLobbyRoutes.annotate(1380, 640, lobby.getJSONArray("nodes"))
        DailySurprisePixels.annotate(1380, 640, pixels, lobby.getJSONArray("nodes"), spec.dailyTitles)
        assertEquals(DailySurprisePixels.BANNER, actions.candidate(goal, lobby)?.optString("id"))
        val panel = page(row("total", "Toplam Ödüller", 259, 293), row("daily", "Günlük Sürpriz", 355, 293),
            row("premium", "Premium Tedarik", 451, 293)).put("width", 1380).put("height", 640)
        val banner = session.match(Detector.BANNER, lobby)!!
        assertFalse(session.observe(banner, lobby, panel, true, lobby.node(DailySurprisePixels.BANNER)))
        pixels.fill(0)
        for (y in 311..329) for (x in 282..303) pixels[y * 1380 + x] = 0xffeed688.toInt()
        badge(317, 301)
        DailySurprisePixels.annotate(1380, 640, pixels, panel.getJSONArray("nodes"), spec.dailyTitles)
        assertTrue(panel.node("daily").getBoolean("dailySurpriseBadge"))
        assertEquals(DailySurprisePixels.CHEST, actions.candidate(goal, panel)?.optString("id"))
        assertTrue(session.observe(banner, lobby, panel, true, lobby.node(DailySurprisePixels.BANNER)))
        assertEquals(0, session.receipts)
        assertNull(session.match(Detector.BULK, panel))
        val chest = session.match(Detector.CHEST, panel)!!
        val prize = page(row("title", "Alınan Ödüller", 90, 690), row("item", "Savaş Puanı", 330, 690),
            row("dismiss", "Tamam", 530, 690)).put("width", 1380).put("height", 640)
        assertTrue(session.observe(chest, panel, prize, true, panel.node(DailySurprisePixels.CHEST)))
        assertEquals(1, session.receipts)
        val interrupt = session.match(Detector.RECEIPT, prize)!!
        val dismiss = RewardReceiptDismissal.candidate(prize)!!
        assertTrue(session.observe(interrupt, prize, panel, true, prize.node(dismiss.getString("id"))))
        assertNull(session.match(Detector.CHEST, panel))
        assertNotNull(session.match(Detector.RETURN, panel))
        assertEquals(1, session.receipts)
    }

    private fun JSONObject.step(id: String) = getJSONArray("steps").let { a ->
        (0 until a.length()).map(a::getJSONObject).single { it.getString("id") == id }
    }
    private fun invalid(edit: JSONObject.() -> Unit) {
        val rawSpec = JSONObject(raw).apply(edit).toString()
        assertThrows(IllegalArgumentException::class.java) { RewardPipeline.parse(rawSpec) }
    }

    @Test fun graphCannotWidenCapabilitiesWeakenProofOrRunUnbounded() {
        invalid { put("package", "another.app") }
        invalid { put("maxSteps", 121) }
        invalid { step("bulk").put("maxHits", 0) }
        invalid { step("chest").put("action", "launch_app") }
        invalid { step("bulk").put("verify", "changed") }
        invalid { step("banner").put("x", 450) }
        invalid { step("banner").put("next", JSONArray().put("missing")) }
        invalid { getJSONArray("interrupts").put("bulk") }
        invalid { getJSONArray("steps").put(step("resource")) }
        invalid { getJSONArray("steps").put(JSONObject(step("route").toString()).put("id", "orphan")) }
        invalid { getJSONArray("dailyTitles").put("Buy now") }
        invalid {
            put("start", JSONArray().put("route"))
            put("interrupts", JSONArray().put("receipt"))
            put("steps", JSONArray().put(step("route")).put(step("receipt")))
        }
    }

    @Test fun failedObservationsConsumeBudgetsWithoutAdvancingOrCrediting() {
        val limited = JSONObject(raw).apply {
            step("bulk").put("maxHits", 1)
            put("maxSteps", 2)
        }
        val session = PipelineSession(RewardPipeline.parse(limited.toString()))
        val before = tasks()
        assertFalse(session.observe(session.match(Detector.BULK, before)!!, before, tasks(), true, before.node("bulk")))
        assertNull(session.match(Detector.BULK, before))
        assertFalse(session.observe(session.match(Detector.RETURN, before)!!, before, tasks(), false, null))
        assertNull(session.match(Detector.RETURN, before))
        assertNull(session.match(Detector.RECEIPT, receipt()))
        assertEquals(0, session.receipts)
    }

    @Test fun nextTaskTabNeedsTheSameTiersAndAnIncreasedBalance() {
        fun track(wasLogin: Boolean, count: Int, lastTier: Int = 170): JSONObject {
            val page = tasks().apply {
                node("title").put("text","Giriş Görevleri").put("rewardTabState", if (wasLogin) "selected" else "other")
                node("count").put("text","X$count")
            }
            page.add(row("match","Maç Görevleri",100,868).put("rewardTabState", if (wasLogin) "other" else "selected"))
            listOf(20,40,60,lastTier).forEachIndexed { i, n -> page.add(row("t$i",n.toString(),879,570+68*i,12)) }
            return page
        }
        val old = track(true,190)
        assertTrue(claim(old,track(false,210)))
        assertFalse(claim(old,track(false,190)))
        assertFalse(claim(old,track(false,210,180)))
        assertFalse(claim(old,track(true,210)))
    }

    @Test fun splitUseAndRepeatNeverBecomeAcknowledgementTargets() {
        val won = page(row("heading","Tebrikler! Bu Ödülü Kazandın",102),
            row("item","Deneme Paketi",542),row("ack","Onayla",859,350),row("use","Kullan",859,650))
        assertEquals("ack",RewardReceiptDismissal.candidate(won)?.getString("id"))
        won.node("ack").put("text","1 Daha")
        assertNull(RewardReceiptDismissal.candidate(won))
        won.node("ack").put("text","Onayla")
        won.add(row("price","Satın alma onayı",700))
        assertNull(RewardReceiptDismissal.candidate(won))
        assertFalse(claim(tasks(),page(row("ticker","Tebrikler!",110,740,32),row("noise","Kahramanlar",430))))
    }

    @Test fun blockedDecisionCountersAreRecordedButNeverReplayEvidence() {
        val directory = java.nio.file.Files.createTempDirectory("orbit-decision-counts").toFile()
        try {
            val trace = com.universal.agent.routine.RoutineTrace(directory, spec.revision)
            repeat(2) { trace.blocked(com.universal.agent.routine.RoutineTrace.Block.FRESH_PROPOSAL_REJECTED) }
            trace.blocked(com.universal.agent.routine.RoutineTrace.Block.NO_PROPOSAL)
            trace.frame(tasks())
            trace.finish(com.universal.agent.core.TaskResult.TIMEOUT, 0, 0)
            val lines = directory.listFiles()!!.single().readLines()
            val counts = JSONObject(lines.last()).getJSONObject("decisionBlocks")
            assertEquals(2, counts.length())
            assertEquals(2, counts.getInt("FRESH_PROPOSAL_REJECTED"))
            assertEquals(1, counts.getInt("NO_PROPOSAL"))
            val replay = com.universal.agent.routine.OfflineReplay.evaluate(lines.asSequence(), spec)
            assertEquals(0, replay.attempts)
            assertEquals(0, replay.verified)
            assertFalse(replay.reconstructedLocalCatalog)
        } finally {
            directory.listFiles()?.forEach { it.delete() }
            directory.delete()
        }
    }

    @Test fun replayDoesNotTrustReportedClearanceWithoutIndependentCoverage() {
        val directory = java.nio.file.Files.createTempDirectory("orbit-audit").toFile()
        try {
            val trace = com.universal.agent.routine.RoutineTrace(directory,spec.revision)
            trace.frame(tasks())
            trace.finish(com.universal.agent.core.TaskResult.TIMEOUT,0,0,
                JSONObject().put("lobbyClear",true).put("allObservedNestedClear",true).put("localCatalogAudited",true))
            val result=directory.listFiles()!!.single().useLines { com.universal.agent.routine.OfflineReplay.evaluate(it,spec) }
            assertFalse(result.reconstructedLobbyClear)
            assertFalse(result.reconstructedNestedClear)
            assertFalse(result.reconstructedLocalCatalog)
        } finally {
            directory.listFiles()?.forEach { it.delete() }
            directory.delete()
        }
    }

    @Test fun traceRequiresCompletePairsAndRechecksBothDecisionAndProof() {
        val before = tasks()
        val directory = java.nio.file.Files.createTempDirectory("orbit-test").toFile()
        try {
            val trace = com.universal.agent.routine.RoutineTrace(directory,spec.revision)
            val args = checkNotNull(LocalRewardActions(spec.taskTitles).candidate(goal,before))
            trace.frame(before)
            trace.begin(checkNotNull(PipelineSession(spec).match(Detector.BULK,before)),before,args,JSONObject())
            trace.result(receipt(),true,true)
            trace.finish(com.universal.agent.core.TaskResult.PARTIAL_SUCCESS,0,1)
            val lines = directory.listFiles()!!.single().readLines()
            fun replay(data: List<String>) = com.universal.agent.routine.OfflineReplay.evaluate(data.asSequence(),spec)
            assertEquals(1,replay(lines).receipts)
            assertEquals(0,replay(lines).changed)
            assertEquals("PARTIAL_SUCCESS", replay(lines).result)
            val uncredited = lines.toMutableList()
            uncredited[3] = JSONObject(uncredited[3]).put("accepted",false).put("verified",false).toString()
            uncredited[4] = JSONObject(uncredited[4]).put("receipts",0).put("result","SUCCESS").toString()
            assertEquals(0,replay(uncredited).receipts)
            assertTrue("A failed claim cannot substantiate a successful run", replay(uncredited).changed > 0)
            assertThrows(IllegalArgumentException::class.java) { replay(lines.dropLast(1)) }
            val stale = lines.toMutableList()
            stale[3] = JSONObject(stale[3]).put("after",before).toString()
            assertTrue(replay(stale).changed > 0)
            val forged = lines.toMutableList()
            forged[2] = JSONObject(forged[2]).put("args",JSONObject().put("id","help")).toString()
            assertTrue(replay(forged).changed > 0)
        } finally {
            directory.listFiles()?.forEach { it.delete() }
            directory.delete()
        }
    }


    @Test fun finalTimeoutRetainsEarlierReceiptsButNeverCreditsAnInterruptedTap() {
        val before=tasks()
        val args=checkNotNull(LocalRewardActions(spec.taskTitles).candidate(goal,before))
        val dir=java.nio.file.Files.createTempDirectory("orbit-timeout-case").toFile()
        try {
            val trace=com.universal.agent.routine.RoutineTrace(dir,spec.revision)
            trace.frame(before)
            val claim=checkNotNull(PipelineSession(spec).match(Detector.BULK,before))
            trace.begin(claim,before,args,JSONObject())
            trace.result(receipt(),true,true)
            trace.begin(claim,before,args,JSONObject())
            trace.finish(com.universal.agent.core.TaskResult.TIMEOUT,0,1)
            val lines=dir.listFiles()!!.single().readLines()
            fun replay(data:List<String>)=com.universal.agent.routine.OfflineReplay.evaluate(data.asSequence(),spec)
            assertEquals("TIMEOUT", replay(lines).result)
            assertEquals(1,replay(lines).receipts)
            assertEquals(1,replay(lines).verified)
            assertEquals(2,replay(lines).attempts)
            val falseFinish=lines.toMutableList()
            falseFinish[falseFinish.lastIndex]=JSONObject(falseFinish.last()).put("result","SUCCESS").toString()
            assertThrows(IllegalArgumentException::class.java) { replay(falseFinish) }
            assertThrows(IllegalArgumentException::class.java) { replay(lines.dropLast(1)) }
        } finally { dir.deleteRecursively() }
    }
}
