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
}
