package com.universal.agent.core

import com.universal.agent.storage.RecordedAction
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class IndependentVerifierTest {
    @Test fun incompleteStepsCannotAdvanceOrFinish() {
        val progress = VerifiedProgress()
        assertThrows(TaskFailure::class.java) { progress.finish(0) }
        assertThrows(TaskFailure::class.java) {
            progress.confirm(0, "Create", ReviewDecision(false, "Only searched"))
        }
        assertThrows(TaskFailure::class.java) {
            progress.confirm(0, "Create", ReviewDecision(true, "Only a claim"))
        }
        assertThrows(IllegalStateException::class.java) {
            progress.confirm(1, "Home", ReviewDecision(true, "OK", "Launcher"))
        }
        assertTrue(progress.completed.isEmpty())
        progress.confirm(0, "Create", ReviewDecision(true, "Verified readback", "notes.html"))
        assertEquals(TaskResult.PARTIAL_SUCCESS, assertThrows(TaskFailure::class.java) { progress.finish(2) }.result)
        progress.confirm(1, "Open", ReviewDecision(true, "Opened", "Notes page"))
        assertEquals(TaskResult.SUCCESS, progress.finish(2))
        assertEquals(2, progress.completed.size)
    }

    @Test fun doesNotLearnNavigationOnlyOrLossyRecordings() {
        val home = RecordedAction("press_home", "{}")
        assertFalse(IndependentVerifier.canLearn(listOf(home, home), true))
        val search = listOf(RecordedAction("type_text", "{}"), RecordedAction("tap", "{}", "Search"))
        assertFalse(IndependentVerifier.canLearn(search, false))
        assertTrue(IndependentVerifier.canLearn(search, true))
    }

    @Test fun nonZeroExitAndTimeoutCannotPassWithText() {
        assertFalse(IndependentVerifier.shellSucceeded(LocalShellRunner.ShellResult(1, "Permission denied", false)))
        assertFalse(IndependentVerifier.shellSucceeded(LocalShellRunner.ShellResult(0, "unfinished", true)))
        assertTrue(IndependentVerifier.shellSucceeded(LocalShellRunner.ShellResult(0, "done", false)))
    }

    @Test fun modelWebAndShellCannotBorrowLocalReceipts() {
        val cases = listOf(LightStep.Ai("Create"), LightStep.Workflow("abc"), LightStep.Web("query"), LightStep.Shell("id"))
        cases.forEach { assertFalse(IndependentVerifier.localReceipt(it, "OK").verified) }
        val local = LightStep.Phone(PhoneTask.Action.HOME)
        assertTrue(IndependentVerifier.localReceipt(local, "Home screen opened").verified)
        assertFalse(IndependentVerifier.localReceipt(local, " ").verified)
        assertFalse(IndependentVerifier.localReceipt(local, "Incomplete: Home").verified)
    }

    @Test fun observationUsesVisibleLabelsNotInputOrPasswordContents() {
        val nodes = JSONArray()
            .put(JSONObject().put("password", true).put("text", "secret text"))
            .put(JSONObject().put("editable", true).put("text", "typed text"))
            .put(JSONObject().put("visible", false).put("text", "hidden"))
            .put(JSONObject().put("text","Bluetooth").put("checkable",true).put("checked",false))
        val facts = IndependentVerifier.observation(JSONObject().put("package","settings").put("nodes",nodes))
        assertEquals("Foreground: settings\nBluetooth checked=false", facts)
        assertEquals("", IndependentVerifier.observation(JSONObject()))
    }
}
