package com.universal.agent.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ScreenCompletionTest {
    @Test fun onlyCloudSuccessClaimsAskForIndependentEvidence() = runBlocking {
        var calls = 0
        val review: suspend () -> ReviewDecision = {
            calls++
            ReviewDecision(true, "Item visible", "Saved to Downloads")
        }
        assertEquals(TaskResult.PARTIAL_SUCCESS, assessScreenCompletion(false, true, { fail(it) }, review))
        assertEquals(TaskResult.MODEL_ASSESSED, assessScreenCompletion(true, false, { fail(it) }, review))
        assertEquals(0, calls)
        assertEquals(TaskResult.MODEL_ASSESSED, assessScreenCompletion(true, true, { fail(it) }, review))
        assertEquals(1, calls)
    }

    @Test fun rejectionMissingEvidenceAndUnavailableVerifierAllStopTheStep() = runBlocking {
        val reviews = listOf<suspend () -> ReviewDecision>(
            { ReviewDecision(false, "Missing output file") },
            { ReviewDecision(true, "Trust me") },
            { error("transport unavailable") }
        )
        val messages = mutableListOf<String>()
        for (review in reviews) {
            val failure = runCatching { assessScreenCompletion(true, true, { messages.add(it) }, review) }.exceptionOrNull()
            assertEquals(TaskResult.FAILED, (failure as TaskFailure).result)
            assertEquals(messages.last(), failure.message)
        }
        assertEquals(3, messages.size)
        assertTrue(messages.first().contains("Missing output file"))
    }

    @Test fun stoppingDuringReviewDoesNotReportAFalseFailure() = runBlocking {
        val stop = CancellationException("Stopped")
        val failure = runCatching { assessScreenCompletion(true, true, { fail(it) }) { throw stop } }.exceptionOrNull()
        assertSame(stop, failure)
    }

    @Test fun reviewTraceDistinguishesAttemptsFromObservedResultsAndOmitsTypedText() {
        val trace = ScreenReviewTrace()
        val before = JSONObject().put("package", "example").put("nodes", JSONArray()
            .put(JSONObject().put("id", "a").put("editable", true).put("viewId", "search").put("text", "old value")))
        val after = JSONObject().put("package", "example").put("nodes", JSONArray()
            .put(JSONObject().put("id", "a").put("viewId", "search").put("text", "new value")))
        trace.record("type_text", JSONObject().put("id", "a").put("text", "new value"),
            JSONObject().put("ok", true).put("image", "image payload"), before, after)
        trace.record("tap_sequence", JSONObject(), JSONObject().put("ok", true)
            .put("completed", 2).put("requested", 5).put("targetLabel", "AC → 2"), after)
        trace.record("tap", JSONObject(), JSONObject().put("ok", false).put("error", "Target missing"), after)
        val lines = trace.snapshot()
        assertTrue(lines[0].contains("accepted type_text search UI changed=true"))
        assertFalse(lines[0].contains("value"))
        assertFalse(lines[0].contains("image payload"))
        assertTrue(lines[1].startsWith("PARTIAL tap_sequence 2/5"))
        assertTrue(lines[2].startsWith("FAILED tap Target missing"))
        repeat(17) { trace.add("Attempt $it " + "x".repeat(250)) }
        assertEquals(15, trace.snapshot().size)
        assertTrue(trace.snapshot().first().startsWith("Attempt 2 "))
        assertTrue(trace.snapshot().all { it.length <= 200 })
        assertEquals(3, lines.size)
    }
}
