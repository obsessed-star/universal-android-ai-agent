package com.universal.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewReadingsTest {
    private val observation = "Foreground: com.android.chrome\nbbc.com"
    private val request = ReviewRequest(
        originalGoal = "Open Chrome, go to bbc.com, and tell me the battery percentage",
        stepGoal = "Type bbc.com in Chrome address bar",
        observation = observation,
        actions = listOf("type_text"),
        claim = "",
        completed = listOf("Check the battery percentage → Battery at 93%"),
        finalStep = true,
        priorEvidence = listOf("Storage free: 42 GB")
    )

    @Test fun acceptsReadingsFromCurrentObservationCompletedAndPriorEvidence() {
        val reply = """{"verified":true,"reason":"All done","evidence":"bbc.com","readings":["bbc.com","Battery at 93%","Storage free: 42 GB"]}"""
        val decision = RemotePlan.parseReviewDecision(reply, observation, request)
        requireNotNull(decision)
        assertTrue(decision.verified)
        assertEquals(listOf("bbc.com", "Battery at 93%", "Storage free: 42 GB"), decision.readings)
    }

    @Test fun rejectsReadingsAbsentFromAllEvidenceAndRedactedValues() {
        val missingReply = """{"verified":true,"reason":"All done","evidence":"bbc.com","readings":["Battery at 50%"]}"""
        val missingDecision = RemotePlan.parseReviewDecision(missingReply, observation, request)
        requireNotNull(missingDecision)
        assertFalse(missingDecision.verified)

        val redactedReply = """{"verified":true,"reason":"All done","evidence":"bbc.com","readings":["[redacted]"]}"""
        val redactedDecision = RemotePlan.parseReviewDecision(redactedReply, observation, request)
        requireNotNull(redactedDecision)
        assertFalse(redactedDecision.verified)
    }
}
