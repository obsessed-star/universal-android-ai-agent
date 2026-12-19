package com.universal.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemoteReviewTest {
    private val observation = "Notes • Saved “Ödev” • 13:52"

    @Test fun acceptsEvidenceQuotedFromTheCurrentObservation() {
        val reply = """{"verified":true,"reason":"The requested note was saved.","evidence":"Saved “Ödev”"}"""
        val expected = ReviewDecision(true, "The requested note was saved.", "Saved “Ödev”")
        assertEquals(expected, RemotePlan.parseReviewDecision(reply, observation))
        assertEquals(expected, RemotePlan.parseReviewDecision("```json\n$reply\n```", observation))
    }

    @Test fun keepsTheReasonForRejectingAnIncompleteTask() {
        val reply = """{"verified":false,"reason":"Open the saved note and check its contents."}"""
        assertEquals(
            ReviewDecision(false, "Open the saved note and check its contents."),
            RemotePlan.parseReviewDecision(reply, observation)
        )
    }

    @Test fun rejectsClaimsWithoutGroundingInTheObservation() {
        for (reply in listOf(
            """{"verified":true,"reason":"The executor said so."}""",
            """{"verified":true,"reason":"Finished.","evidence":"   "}""",
            """{"verified":true,"reason":"Found it.","evidence":"Saved “Meeting”"}"""
        )) {
            assertEquals(false, RemotePlan.parseReviewDecision(reply, observation)?.verified)
        }
    }

    @Test fun malformedOrAmbiguousRepliesCannotApprove() {
        for (reply in listOf(
            "",
            """{"verified":"true","reason":"Saved","evidence":"Ödev"}""",
            """{"verified":true,"reason":"  ","evidence":"Ödev"}""",
            """{"verified":true,"evidence":"Ödev"}""",
            """{"verified":false,"verified":true,"reason":"Saved","evidence":"Ödev"}""",
            """{"verified":true,"reason":"Saved","evidence":"Ödev"} {"verified":false}"""
        )) {
            assertNull(RemotePlan.parseReviewDecision(reply, observation))
        }
    }
}
