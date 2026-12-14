package com.universal.agent

import com.universal.agent.core.LocalRunProgress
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