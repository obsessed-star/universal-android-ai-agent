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
}
