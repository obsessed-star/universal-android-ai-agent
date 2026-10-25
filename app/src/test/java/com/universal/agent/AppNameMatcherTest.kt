package com.universal.agent

import com.universal.agent.tools.AppNameMatcher
import org.junit.Assert.*
import org.junit.Test

class AppNameMatcherTest {
    @Test fun abbreviationsDiscoverRealLabelsWithoutGameAliases() {
        assertTrue(AppNameMatcher.matches("MLBB", "Mobile Legends: Bang Bang", "com.mobile.legends"))
        assertTrue(AppNameMatcher.matches("codm", "Call of Duty Mobile", "game.example"))
        assertTrue(AppNameMatcher.matches("mlbb", "Mobile Legends: Bang Bang Global", "game.example"))
        assertFalse(AppNameMatcher.matches("MLBB", "Mobile Banking", "bank.example"))
        assertFalse(AppNameMatcher.matches("bb", "Mobile Legends: Bang Bang", "game.example"))
    }
    @Test fun ordinaryQueriesAndTurkishNamesRemainSearchable() {
        assertTrue(AppNameMatcher.matches("", "Saat", "clock.example"))
        assertTrue(AppNameMatcher.matches("mobile.legends", "Game", "com.mobile.legends"))
        assertTrue(AppNameMatcher.matches("cagri", "Çağrı Kaydı", "example.app"))
        assertTrue(AppNameMatcher.matches("İŞ", "İş Bankası", "example.bank"))
        assertTrue(AppNameMatcher.matches("mobilelegends", "Mobile Legends: Bang Bang", "game.example"))
        assertFalse(AppNameMatcher.matches("z", "Mobile Legends", "game.example"))
        assertFalse(AppNameMatcher.matches("unknown", "Saat", "clock.example"))
    }
}
