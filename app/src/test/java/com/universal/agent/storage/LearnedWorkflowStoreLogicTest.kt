package com.universal.agent.storage

import com.universal.agent.core.RemotePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnedWorkflowStoreLogicTest {
    private fun workflow(
        name: String,
        goalKey: String,
        templateGoal: String = "",
        paramSpecs: List<String> = emptyList(),
        actions: List<RecordedAction> = emptyList()
    ) = LearnedWorkflow(
        id = "wf1",
        name = name,
        appPackage = "com.example.app",
        appLabel = "Example",
        goalKey = goalKey,
        screenWidth = 1920,
        screenHeight = 1080,
        actions = actions,
        status = LearnedWorkflow.STATUS_VERIFIED,
        templateGoal = templateGoal,
        paramSpecs = paramSpecs
    )

    @Test
    fun hasMissingCriticalAction_rejectsMissingVerbs() {
        val openFiles = workflow("Files: Open Downloads", "open files downloads")
        assertTrue(LearnedWorkflowStore.hasMissingCriticalAction("Open Files Downloads and install Termux", openFiles))
        assertTrue(LearnedWorkflowStore.hasMissingCriticalAction("Open Files Downloads and delete old files", openFiles))
        assertTrue(LearnedWorkflowStore.hasMissingCriticalAction("download termux apk", openFiles))
        assertFalse(LearnedWorkflowStore.hasMissingCriticalAction("Open Files Downloads", openFiles))
    }

    @Test
    fun hasMissingCriticalAction_allowsMatchingVerbsAndParametricSkills() {
        val installWf = workflow("Files: Install APK", "open files install apk")
        assertFalse(LearnedWorkflowStore.hasMissingCriticalAction("Open Files and install APK", installWf))

        val calcSkill = workflow(
            name = "Calculator: @skill:calc_expr",
            goalKey = "@skill:calc_expr",
            templateGoal = "@skill:calc_expr",
            paramSpecs = listOf("expr_0:expr")
        )
        assertFalse(LearnedWorkflowStore.hasMissingCriticalAction("run calculation 24*15", calcSkill))
    }

    @Test
    fun describeActions_formatsRecordedActionsConcisely() {
        val actions = listOf(
            RecordedAction("tap", "{}", targetText = "Images", targetViewId = "android:id/title"),
            RecordedAction("tap", "{}", targetText = "", targetViewId = "com.android.deskclock:id/fab"),
            RecordedAction("type_text", """{"text":"https://example.com"}"""),
            RecordedAction(
                "tap_sequence",
                "{}",
                targetSequence = listOf("{{expr_0}}", "com.android.calculator2:id/eq|=")
            ),
            RecordedAction("swipe", "{}"),
            RecordedAction("press_back", "{}"),
            RecordedAction("tap", "{}", targetText = "Extra")
        )
        assertEquals(
            "tap(Images) -> tap(fab) -> type_text(https://example.com) -> tap_sequence([{{expr_0}}, =]) -> swipe -> press_back -> ...",
            LearnedWorkflowStore.describeActions(actions)
        )
        assertEquals("(empty)", LearnedWorkflowStore.describeActions(emptyList()))
    }

    @Test
    fun parseWorkflowVerificationDecisions_parsesCleanAndFencedJson() {
        val raw = """
            ```json
            {"decisions":[
              {"index":0,"approve":true,"reason":"exact calc match"},
              {"index":2,"approve":false,"reason":"Images != Downloads"}
            ]}
            ```
        """.trimIndent()
        val parsed = RemotePlan.parseWorkflowVerificationDecisions(raw)
        assertEquals(2, parsed.size)
        assertEquals(true to "exact calc match", parsed[0])
        assertEquals(false to "Images != Downloads", parsed[2])
        assertTrue(RemotePlan.parseWorkflowVerificationDecisions("not json").isEmpty())
    }
}
