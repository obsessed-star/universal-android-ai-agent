package com.universal.agent.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppGuideStoreTest {
    private fun createStore(clock: () -> Long = { 1000L }): AppGuideStore {
        var backing = "[]"
        return AppGuideStore(
            readRaw = { backing },
            writeRaw = { backing = it },
            nowMs = clock
        )
    }

    @Test fun recordsDeduplicatesAndRedactsPii() {
        var now = 1000L
        val store = createStore { now++ }
        val first = store.recordLocalTip(
            appPackage = "com.example.shop",
            appLabel = "Shop",
            category = "navigation",
            tip = "Use top-left close button to exit sub-section mail@example.com https://example.com/a?token=secret 05551234567"
        )
        assertNotNull(first)
        assertTrue(first!!.tip.contains("[email]"))
        assertTrue(first.tip.contains("?[redacted]"))
        assertTrue(first.tip.contains("[number]"))
        assertFalse(first.tip.contains("mail@example.com"))
        assertFalse(first.tip.contains("token=secret"))

        val second = store.recordLocalTip(
            appPackage = "com.example.shop",
            category = "navigation",
            tip = "Use top-left close button to exit sub-section mail@example.com https://example.com/a?token=secret 05551234567"
        )
        assertNotNull(second)
        assertEquals(1, store.all().size)
        assertEquals(2, store.all().first().successCount)
    }

    @Test fun rejectsSensitiveAndTooShortTips() {
        val store = createStore()
        assertNull(store.recordLocalTip("com.example.app", tip = "Too short"))
        assertNull(store.recordLocalTip("com.example.app", tip = "Never share your password on login screen"))
        assertNull(store.recordLocalTip("com.example.app", tip = "Use api key sk-1234567890abcdef for auth"))
        assertNull(store.recordLocalTip("com.example.app", tip = "Copy IBAN number from the payment screen"))
        assertTrue(store.all().isEmpty())
    }

    @Test fun prunesPerAppAndTotalAndPrefersStrongerRemoteGuides() {
        var now = 1000L
        val store = createStore { now++ }
        val labels = listOf("alpha", "beta", "gamma", "delta", "epsilon", "zeta", "theta", "iota", "kappa")
        for (label in labels) {
            store.recordLocalTip(
                appPackage = "com.example.app",
                tip = "Navigation $label tip for testing per-app pruning behavior"
            )
        }
        assertEquals(AppGuideStore.MAX_PER_APP, store.all().size)

        val remoteMerged = store.mergeRemote(
            listOf(
                AppGuide(
                    id = "ag_remote_1",
                    appPackage = "com.example.other",
                    category = "overlay",
                    tip = "Dismiss cookie banner directly before clicking apply controls",
                    successCount = 5,
                    failCount = 0,
                    updatedAtMs = 9999L
                )
            )
        )
        assertEquals(1, remoteMerged)
        assertEquals(AppGuideStore.MAX_PER_APP + 1, store.all().size)
        val sameRemoteWeaker = store.mergeRemote(
            listOf(
                AppGuide(
                    id = "ag_remote_1",
                    appPackage = "com.example.other",
                    category = "overlay",
                    tip = "Dismiss cookie banner directly before clicking apply controls",
                    successCount = 2,
                    failCount = 0,
                    updatedAtMs = 5000L
                )
            )
        )
        assertEquals(0, sameRemoteWeaker)
    }

    @Test fun promptContextFiltersOrdersByTrustAndFormatsCompactly() {
        val store = createStore { 2000L }
        store.mergeRemote(
            listOf(
                AppGuide("g1", "com.example.a", category = "navigation", tip = "Low trust navigation hint for screen A", successCount = 1, failCount = 1, updatedAtMs = 10),
                AppGuide("g2", "com.example.a", category = "overlay", tip = "High trust dismiss overlay hint for screen A", successCount = 6, failCount = 0, updatedAtMs = 20),
                AppGuide("g3", "com.example.a", category = "navigation", tip = "Deprecated noisy navigation hint for screen A", successCount = 1, failCount = 4, updatedAtMs = 30),
                AppGuide("g4", "com.example.b", category = "search", tip = "Unrelated app guide for package B", successCount = 10, failCount = 0, updatedAtMs = 40)
            )
        )
        val ctx = store.promptContext(listOf("com.example.a"), maxPerApp = 4, maxTotal = 6)
        assertTrue(ctx.contains("- [com.example.a] (overlay) High trust dismiss overlay hint for screen A"))
        assertTrue(ctx.contains("- [com.example.a] (navigation) Low trust navigation hint for screen A"))
        assertFalse(ctx.contains("Deprecated noisy"))
        assertFalse(ctx.contains("com.example.b"))
        assertTrue(ctx.indexOf("High trust") < ctx.indexOf("Low trust"))
    }

    @Test fun acceptsFilterAndCheckoutCategories() {
        val store = createStore { 3000L }
        val filterTip = store.recordLocalTip("com.example.shop", category = "filter", tip = "Apply price and mileage filters inside the filter panel")
        val checkoutTip = store.recordLocalTip("com.example.shop", category = "checkout", tip = "Open cart summary screen and stop before payment confirmation")
        assertEquals("filter", filterTip?.category)
        assertEquals("checkout", checkoutTip?.category)
    }
}
