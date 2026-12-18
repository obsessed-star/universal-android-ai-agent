package com.universal.agent

import com.universal.agent.core.TaskFailure
import com.universal.agent.core.TaskResult
import com.universal.agent.security.ApprovalGate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class ApprovalDeadlineTest {
    @Test fun pendingOrLateApprovalExpiresWithoutAuthorizingAWrite() {
        runBlocking {
            val pending = CompletableDeferred<ApprovalGate.Review>()
            val alreadyLate = CompletableDeferred(ApprovalGate.Review(true))
            for (answer in listOf(pending, alreadyLate)) {
                val failure = runCatching { ApprovalGate.awaitReview(answer, 0) }.exceptionOrNull()
                assertTrue(failure is TaskFailure)
                assertEquals(TaskResult.APPROVAL_EXPIRED, (failure as TaskFailure).result)
            }
        }
    }

    @Test fun foregroundButtonStopsAcceptingAtTheDeadline() {
        var now = 99L
        val answers = mutableListOf<Boolean>()
        val dialog = ApprovalGate.ForegroundReview("title","summary",100L,{now}) {answers.add(it)}
        dialog.answer(false)
        now = 100L
        dialog.answer(true)
        now = 110L
        dialog.answer(true)
        assertEquals(listOf(false),answers)
    }

    @Test fun explicitReplyAndOuterTaskTimeoutRemainDistinct() {
        runBlocking {
            val rejected = CompletableDeferred(ApprovalGate.Review(false))
            assertFalse(ApprovalGate.awaitReview(rejected, 1000).approved)
            val approved = CompletableDeferred(ApprovalGate.Review(true, "fixture-option"))
            assertEquals("fixture-option", ApprovalGate.awaitReview(approved, 1000).alternative)
            val pending = CompletableDeferred<ApprovalGate.Review>()
            val failure = runCatching {
                withTimeout(25) { ApprovalGate.awaitReview(pending, 5000) }
            }.exceptionOrNull()
            assertTrue(failure is TimeoutCancellationException)
        }
    }
}