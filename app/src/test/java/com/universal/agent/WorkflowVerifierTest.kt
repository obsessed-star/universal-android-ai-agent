package com.universal.agent

import com.universal.agent.core.WorkflowVerifier
import com.universal.agent.storage.LearnedWorkflow
import com.universal.agent.storage.RecordedAction
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WorkflowVerifierTest {
    @Test fun rejectsDynamicVideoTitleTapWithoutStableViewId() {
        val action = RecordedAction(
            tool = "tap",
            argsJson = """{"x":914,"y":558}""",
            targetText = "Yarım Saattir Flörtümün Bana Ne Yazdığını Anlamaya Çalışıyorum DEDİ - play Short",
            targetViewId = ""
        )
        val check = WorkflowVerifier.checkDurability(action, "Tap on the Shorts tab")
        assertFalse(check.durable)
        assertEquals("dynamic_content_target", check.reason)
    }

    @Test fun acceptsStableTabTap() {
        val action = RecordedAction(
            tool = "tap",
            argsJson = """{"x":456,"y":2545}""",
            targetText = "Shorts",
            targetViewId = ""
        )
        val check = WorkflowVerifier.checkDurability(action, "Tap on the Shorts tab")
        assertTrue(check.durable)
        assertEquals("stable_control", check.reason)
    }

    @Test fun rejectsUnlabeledCoordinateOnlyTap() {
        val action = RecordedAction(
            tool = "tap",
            argsJson = """{"x":500,"y":600}""",
            targetText = "",
            targetViewId = ""
        )
        val check = WorkflowVerifier.checkDurability(action, "Tap button")
        assertFalse(check.durable)
        assertEquals("unlabeled_coordinate_tap", check.reason)
    }

    @Test fun swipeDurabilityAndScreenChangeDetection() {
        val swipe = RecordedAction("swipe", """{"x":608,"y":1800,"endX":608,"endY":700,"milliseconds":250}""")
        assertTrue(WorkflowVerifier.checkDurability(swipe, "Swipe up").durable)

        val ui = JSONObject()
            .put("package", "com.google.android.youtube")
            .put("windowId", 1)
            .put("nodes", JSONArray().put(JSONObject().put("text", "Shorts").put("bounds", JSONArray("[0,0,100,100]"))))
        val sameLuma = ByteArray(100) { 100.toByte() }
        assertFalse(WorkflowVerifier.screenChanged(ui, ui, sameLuma, sameLuma.copyOf()))

        val changedLuma = ByteArray(100) { if (it < 10) 160.toByte() else 100.toByte() }
        assertTrue(WorkflowVerifier.screenChanged(ui, ui, sameLuma, changedLuma))
        assertFalse(WorkflowVerifier.screenChanged(null, null, null, null))
    }

    @Test fun learnedWorkflowRoundTripsStatusAndFailCountWithDefaults() {
        val wf = LearnedWorkflow(
            id = "abcd1234",
            name = "YouTube: Swipe up",
            appPackage = "com.google.android.youtube",
            appLabel = "YouTube",
            goalKey = "swipe up next",
            screenWidth = 1216,
            screenHeight = 2688,
            actions = listOf(RecordedAction("swipe", """{"x":608,"y":1800,"endX":608,"endY":700}""")),
            useCount = 3,
            status = LearnedWorkflow.STATUS_CANDIDATE,
            failCount = 1
        )
        val restored = LearnedWorkflow.fromJson(wf.toJson().toString())
        assertEquals(LearnedWorkflow.STATUS_CANDIDATE, restored.status)
        assertEquals(1, restored.failCount)

        val legacyJson = wf.toJson().apply { remove("status"); remove("failCount") }
        val legacy = LearnedWorkflow.fromJson(legacyJson.toString())
        assertEquals(LearnedWorkflow.STATUS_VERIFIED, legacy.status)
        assertEquals(0, legacy.failCount)
    }

    @Test fun rejectsDynamicCountTargetWithGenericViewId() {
        val action = RecordedAction(
            tool = "tap",
            argsJson = """{"x":300,"y":1400}""",
            targetText = "See all 157 apps",
            targetViewId = "android:id/title"
        )
        val check = WorkflowVerifier.checkDurability(action, "Open all apps")
        assertFalse(check.durable)
        assertEquals("dynamic_count_target", check.reason)
    }

    @Test fun canonicalGoalPreservesSingleDigits() {
        val key = com.universal.agent.storage.LearnedWorkflowStore.canonicalGoal("Tap 1, 2, 3, 4, 5, 6")
        assertTrue("Expected digits preserved in '$key'", key.contains("1") && key.contains("6"))
        assertNotEquals("tap", key)
    }

    @Test fun plannerSanityGateRejectsLocalOnlyFalsePositives() {
        val clockCmd = "Open the Clock app, then go to the Timer tab, then set a timer, then start the timer, then pause the timer, then reset the timer"
        val badClockPlan = listOf(
            com.universal.agent.core.LightStep.Settings("general"),
            com.universal.agent.core.LightStep.Settings("apps"),
            com.universal.agent.core.LightStep.Local(com.universal.agent.core.LocalAction.SCREENSHOT),
            com.universal.agent.core.LightStep.Phone(com.universal.agent.core.PhoneTask.Action.HOME)
        )
        assertFalse(com.universal.agent.core.RemotePlan.isPlausibleHybridPlan(clockCmd, badClockPlan))

        val goodClockPlan = listOf(
            com.universal.agent.core.LightStep.Ai("Open Clock", "Clock"),
            com.universal.agent.core.LightStep.Ai("Go to Timer tab", "Clock"),
            com.universal.agent.core.LightStep.Ai("Set timer", "Clock"),
            com.universal.agent.core.LightStep.Ai("Start timer", "Clock")
        )
        assertTrue(com.universal.agent.core.RemotePlan.isPlausibleHybridPlan(clockCmd, goodClockPlan))
    }

    @Test fun hasRichUiTreeReturnsTrueForNativeAppsAndFalseForVisualOrSparseScreens() {
        val richNodes = JSONArray()
        for (i in 0 until 4) {
            richNodes.put(
                JSONObject()
                    .put("text", "Button $i")
                    .put("viewId", "com.android.calculator2:id/btn_$i")
                    .put("clickable", true)
            )
        }
        val calculatorScreen = JSONObject()
            .put("package", "com.android.calculator2")
            .put("nodes", richNodes)
        assertTrue(WorkflowVerifier.hasRichUiTree(calculatorScreen))

        val tiktokScreen = JSONObject()
            .put("package", "com.zhiliaoapp.musically")
            .put("nodes", richNodes)
        assertFalse(WorkflowVerifier.hasRichUiTree(tiktokScreen))

        val sparseScreen = JSONObject()
            .put("package", "com.android.calculator2")
            .put("nodes", JSONArray().put(JSONObject().put("text", "Only One").put("clickable", true)))
        assertFalse(WorkflowVerifier.hasRichUiTree(sparseScreen))
        assertFalse(WorkflowVerifier.hasRichUiTree(null))
    }

    @Test fun chunkedPlannerSanityGateAcceptsAppChunksAndRejectsCollapsedMultiApp() {
        val multiAppCmd = "Open Chrome and search weather, then open Calculator and compute 47 times 23, then open Notepad and save a note"
        val chunkedGood = listOf(
            com.universal.agent.core.LightStep.Ai("Search weather in Chrome", "Chrome"),
            com.universal.agent.core.LightStep.Ai("Compute 47 times 23 in Calculator", "Calculator"),
            com.universal.agent.core.LightStep.Ai("Create and save a note in Notepad", "Notepad")
        )
        assertTrue(com.universal.agent.core.RemotePlan.isPlausibleHybridPlan(multiAppCmd, chunkedGood))

        val collapsedBad = listOf(
            com.universal.agent.core.LightStep.Ai("Search weather in Chrome", "Chrome"),
            com.universal.agent.core.LightStep.Ai("Open Calculator", "Calculator")
        )
        assertFalse(com.universal.agent.core.RemotePlan.isPlausibleHybridPlan(multiAppCmd, collapsedBad))
    }

    @Test fun detectLoopWarnsAndBreaksOnRepeatedControlAndPeriodicCycles() {
        val tapToggle = WorkflowVerifier.actionSignature(
            "tap",
            JSONObject().put("id", "0.10"),
            targetViewId = "com.google.android.calculator:id/toggle_mode",
            targetText = "switch to radians"
        )
        assertEquals(WorkflowVerifier.LoopStatus.NONE, WorkflowVerifier.detectLoop(listOf(tapToggle)))
        assertEquals(WorkflowVerifier.LoopStatus.WARN_ESCALATE, WorkflowVerifier.detectLoop(listOf(tapToggle, tapToggle)))
        assertEquals(WorkflowVerifier.LoopStatus.BREAK, WorkflowVerifier.detectLoop(listOf(tapToggle, tapToggle, tapToggle)))

        val swipeUp = WorkflowVerifier.actionSignature(
            "swipe",
            JSONObject().put("x", 600).put("y", 1800).put("endX", 600).put("endY", 600)
        )
        assertEquals(WorkflowVerifier.LoopStatus.NONE, WorkflowVerifier.detectLoop(List(3) { swipeUp }))
        assertEquals(WorkflowVerifier.LoopStatus.WARN_ESCALATE, WorkflowVerifier.detectLoop(List(4) { swipeUp }))
        assertEquals(WorkflowVerifier.LoopStatus.BREAK, WorkflowVerifier.detectLoop(List(6) { swipeUp }))

        val cycle3 = listOf("tap|add", "type_text|num|1", "tap|save")
        assertEquals(WorkflowVerifier.LoopStatus.WARN_ESCALATE, WorkflowVerifier.detectLoop(cycle3 + cycle3))
        assertEquals(WorkflowVerifier.LoopStatus.BREAK, WorkflowVerifier.detectLoop(cycle3 + cycle3 + listOf("tap|add")))
    }

    @Test fun checkSequenceDurabilityRejectsLoopingActionSequences() {
        val loopActions = List(6) {
            RecordedAction("swipe", """{"x":600,"y":1800,"endX":600,"endY":600}""")
        }
        val loopCheck = WorkflowVerifier.checkSequenceDurability(loopActions)
        assertFalse(loopCheck.durable)
        assertEquals("repetitive_loop_sequence", loopCheck.reason)

        val tooLongActions = List(13) { i ->
            RecordedAction("tap", """{"id":"btn_$i"}""", targetText = "Btn $i", targetViewId = "id/btn_$i")
        }
        val lenCheck = WorkflowVerifier.checkSequenceDurability(tooLongActions)
        assertFalse(lenCheck.durable)
        assertEquals("sequence_too_long", lenCheck.reason)

        val cleanActions = listOf(
            RecordedAction("tap", """{"id":"a"}""", targetText = "Search", targetViewId = "id/search"),
            RecordedAction("type_text", """{"id":"b","text":"Everest"}""", targetText = "Input", targetViewId = "id/input"),
            RecordedAction("tap", """{"id":"c"}""", targetText = "Go", targetViewId = "id/go")
        )
        assertTrue(WorkflowVerifier.checkSequenceDurability(cleanActions).durable)
    }

    @Test fun shouldPreserveExistingProtectsVerifiedWorkflowFromCandidateOrBackRecovery() {
        val verifiedPlus = LearnedWorkflow(
            id = "3ed03e7f",
            name = "Notepad: Tap '+'",
            appPackage = "cn.nubia.notepad.preset",
            appLabel = "Notepad",
            goalKey = "tap button create new note",
            screenWidth = 1216,
            screenHeight = 2688,
            actions = listOf(RecordedAction("tap", """{"id":"0.0.7"}""", targetViewId = "id/fab_main_add_new_btn")),
            useCount = 3,
            status = LearnedWorkflow.STATUS_VERIFIED,
            failCount = 0
        )
        val candidateOther = verifiedPlus.copy(
            actions = listOf(RecordedAction("tap", """{"id":"0.1"}""", targetViewId = "id/other")),
            status = LearnedWorkflow.STATUS_CANDIDATE
        )
        assertTrue(com.universal.agent.storage.LearnedWorkflowStore.shouldPreserveExisting(verifiedPlus, candidateOther))

        val backRecovery = verifiedPlus.copy(
            actions = listOf(
                RecordedAction("press_back", "{}"),
                RecordedAction("tap", """{"id":"0.3"}""", targetViewId = "id/save")
            ),
            status = LearnedWorkflow.STATUS_VERIFIED
        )
        assertTrue(com.universal.agent.storage.LearnedWorkflowStore.shouldPreserveExisting(verifiedPlus, backRecovery))

        val cleanUpgrade = verifiedPlus.copy(
            actions = listOf(RecordedAction("tap", """{"id":"0.0.7"}""", targetViewId = "id/fab_main_add_new_btn")),
            status = LearnedWorkflow.STATUS_VERIFIED
        )
        assertFalse(com.universal.agent.storage.LearnedWorkflowStore.shouldPreserveExisting(verifiedPlus, cleanUpgrade))
    }

    @Test fun coalesceConsecutiveAiStepsMergesUnmatchedSameAppAndKeepsWorkflowMatches() {
        val steps = listOf(
            com.universal.agent.core.LightStep.Ai("Open Notepad", "Notepad"),
            com.universal.agent.core.LightStep.Ai("Create note", "Notepad"),
            com.universal.agent.core.LightStep.Ai("Type title", "Notepad"),
            com.universal.agent.core.LightStep.Ai("Save note", "Notepad"),
            com.universal.agent.core.LightStep.Ai("Open Chrome", "Chrome")
        )
        val coalesced = com.universal.agent.core.RemotePlan.coalesceConsecutiveAiSteps(
            steps,
            hasStoredMatch = { app, goal -> app == "Notepad" && goal == "Open Notepad" }
        )
        assertEquals(3, coalesced.size)
        assertEquals("Open Notepad", (coalesced[0] as com.universal.agent.core.LightStep.Ai).goal)
        assertEquals(
            "Create note; then Type title; then Save note",
            (coalesced[1] as com.universal.agent.core.LightStep.Ai).goal
        )
        assertEquals("Chrome", (coalesced[2] as com.universal.agent.core.LightStep.Ai).app)
    }

    @Test fun orderCandidatesByHealthDeprioritizesCooledDownAndSkipsTpdProviders() {
        val now = 1_000_000L
        val cooldowns = mapOf(
            "groq" to now + 30 * 60_000L, // hard TPD cooldown
            "typhoon" to now + 60_000L // soft cooldown
        )
        val ordered = com.universal.agent.core.LocalPlanRunner.orderCandidateIdsByHealth(
            ids = listOf("groq", "zai", "typhoon"),
            runDeprioritized = setOf("typhoon"),
            nowMs = now,
            cooldowns = cooldowns
        )
        assertEquals(listOf("zai", "typhoon"), ordered)

        val allHard = com.universal.agent.core.LocalPlanRunner.orderCandidateIdsByHealth(
            ids = listOf("groq", "zai"),
            runDeprioritized = emptySet(),
            nowMs = now,
            cooldowns = mapOf("groq" to now + 30 * 60_000L, "zai" to now + 30 * 60_000L)
        )
        assertEquals(listOf("groq", "zai"), allHard)
    }

    @Test fun plannerSanityGateRejectsOpenOnlyCollapseOnMultiActionCommand() {
        val calcCmd = "Open Calculator, calculate 47 times 23, clear the display, then calculate 150 plus 275"
        val collapsed = listOf(com.universal.agent.core.LightStep.Ai("Open Calculator", "Calculator"))
        assertFalse(com.universal.agent.core.RemotePlan.isPlausibleHybridPlan(calcCmd, collapsed))
        val simpleOpen = "Open Calculator"
        assertTrue(com.universal.agent.core.RemotePlan.isPlausibleHybridPlan(simpleOpen, collapsed))
    }

    @Test fun alwaysRoutesToAiPlannerWhenConfigured() {
        val multiAppWithSettings = "Open Calculator and calculate 12 times 8, then open Browser, then open Settings and check Display settings"
        val uiRoute = com.universal.agent.ui.TaskRouting.choose(
            multiAppWithSettings,
            plannerReady = true,
            agentReady = true,
            directGroq = true,
            groqFirst = true
        )
        assertEquals(com.universal.agent.ui.TaskRouting.Route.GROQ_FIRST, uiRoute)

        val coreRoute = com.universal.agent.core.TaskRouter.resolve(
            multiAppWithSettings,
            targetPackage = null,
            workflow = null,
            allowLocalRewards = false,
            allowTextPlan = true,
            cloud = false,
            cloudReady = true,
            plannerReady = true
        )
        assertTrue(coreRoute.askPlanner)
        assertFalse(coreRoute.rejectList)
        assertNull(coreRoute.steps)

        val groqFirstRoute = com.universal.agent.core.TaskRouter.resolve(
            multiAppWithSettings,
            targetPackage = null,
            workflow = null,
            allowLocalRewards = false,
            allowTextPlan = false,
            cloud = false,
            cloudReady = true,
            plannerReady = true,
            groqFirst = true
        )
        assertTrue(groqFirstRoute.askPlanner)
        assertFalse(groqFirstRoute.rejectList)
        assertNull(groqFirstRoute.steps)
    }

    @Test fun resolveLiveNodeIdMatchesExactViewIdThenResourceSuffixThenText() {
        val nodes = JSONArray()
            .put(JSONObject().put("id", "live_0").put("viewId", "com.android.calculator2:id/digit_4").put("text", "4"))
            .put(JSONObject().put("id", "live_1").put("viewId", "com.android.calculator2:id/op_mul").put("description", "multiply"))
            .put(JSONObject().put("id", "live_2").put("viewId", "com.android.deskclock:id/tab").put("text", "Timer"))

        // Exact viewId match
        assertEquals("live_0", WorkflowVerifier.resolveLiveNodeId(nodes, "com.android.calculator2:id/digit_4", ""))
        // Cross-OEM :id/<name> suffix match (Google Calculator -> AOSP Calculator)
        assertEquals("live_0", WorkflowVerifier.resolveLiveNodeId(nodes, "com.google.android.calculator:id/digit_4", ""))
        assertEquals("live_1", WorkflowVerifier.resolveLiveNodeId(nodes, "op_mul", ""))
        // Fallback to case-insensitive text / description match
        assertEquals("live_2", WorkflowVerifier.resolveLiveNodeId(nodes, "com.other.clock:id/missing", "timer"))
        assertEquals("live_1", WorkflowVerifier.resolveLiveNodeId(nodes, "", "MULTIPLY"))
        // Missing target returns null
        assertNull(WorkflowVerifier.resolveLiveNodeId(nodes, "com.other:id/nope", "Nonexistent"))
        assertNull(WorkflowVerifier.resolveLiveNodeId(null, "id/a", "A"))
    }

    @Test fun recordedActionRoundTripsTargetSequenceWithBackwardCompatibility() {
        val seqAction = RecordedAction(
            tool = "tap_sequence",
            argsJson = """{"ids":["0.1","0.2"]}""",
            targetSequence = listOf("com.android.calculator2:id/digit_4|4", "com.android.calculator2:id/eq|equals")
        )
        val restored = RecordedAction.fromJson(seqAction.toJson())
        assertEquals(seqAction.targetSequence, restored.targetSequence)

        val legacyJson = JSONObject()
            .put("tool", "tap")
            .put("argsJson", """{"id":"0.1"}""")
            .put("targetText", "Save")
            .put("targetViewId", "id/save")
        val legacy = RecordedAction.fromJson(legacyJson)
        assertTrue(legacy.targetSequence.isEmpty())
    }

    @Test fun extractsRequestedInstallAppNamesAndRejectsGenericNouns() {
        assertEquals("termux", WorkflowVerifier.extractRequestedInstallApp("Download and install Termux"))
        assertEquals("firefox", WorkflowVerifier.extractRequestedInstallApp("Install Firefox app"))
        assertEquals("termux", WorkflowVerifier.extractRequestedInstallApp("Termux yükle"))
        assertNull(WorkflowVerifier.extractRequestedInstallApp("Download the APK"))
        assertNull(WorkflowVerifier.extractRequestedInstallApp("Open Calculator and compute 47*23"))
    }
}
