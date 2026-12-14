package com.universal.agent

import com.universal.agent.core.LocalRunProgress
import com.universal.agent.core.TaskResult
import com.universal.agent.core.resultAfterTaskFailure
import org.junit.Assert.*
import org.junit.Test

class LocalRunProgressTest {
    @Test fun retainsOnlyVerifiedResultsAndDistinguishesUnstartedSteps() {
        val progress = LocalRunProgress(3)
        progress.begin()
        progress.complete("Wi-Fi açık")
        progress.begin()
        assertEquals("1/3 adım doğrulandı • Wi-Fi açık • 2. adım tamamlanmadı: Chrome açılamadı • 1 adım başlatılmadı",
            progress.interrupted("Chrome açılamadı"))
    }

    @Test fun recoverableFailureIsPartialOnlyAfterALocalStepWasVerified() {
        val blocked = TaskResult.HUMAN_INTERVENTION_REQUIRED
        assertEquals(TaskResult.PARTIAL_SUCCESS, resultAfterTaskFailure(blocked, 1, true))
        assertEquals(blocked, resultAfterTaskFailure(blocked, 0, true))
        assertEquals(blocked, resultAfterTaskFailure(blocked, 1, false))
        assertEquals(TaskResult.PARTIAL_SUCCESS, resultAfterTaskFailure(null, 1, true))
        assertEquals(TaskResult.FAILED, resultAfterTaskFailure(null, 0, true))
        for (priority in listOf(TaskResult.PERMISSION_REVOKED, TaskResult.UNSAFE_STATE,
            TaskResult.SESSION_EXPIRED, TaskResult.APPROVAL_EXPIRED, TaskResult.TIMEOUT)) {
            assertEquals(priority, resultAfterTaskFailure(priority, 2, true))
        }
    }

    @Test fun permissionChangeBeforeTheNextStepDoesNotClaimItWasAttempted() {
        val progress = LocalRunProgress(3)
        progress.begin()
        progress.complete("Ayarlar açıldı")
        val result = progress.interrupted("Yetki değişti")
        assertTrue(result.contains("1/3"))
        assertTrue(result.contains("2 adım başlatılmadı"))
        assertFalse(result.contains("2. adım tamamlanmadı"))
    }
}