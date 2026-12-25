package com.universal.agent.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MistakeLessonStoreTest {

    private fun newStore(clock: () -> Long = { 1_000L }): Pair<MistakeLessonStore, () -> String> {
        var backing = "[]"
        val store = MistakeLessonStore(
            readRaw = { backing },
            writeRaw = { backing = it },
            nowMs = clock
        )
        return store to { backing }
    }

    @Test
    fun recordsDeduplicatesAndIncrementsHits() {
        var t = 1_000L
        val (store, _) = newStore { t }

        val first = store.recordMistake(
            appPackage = "com.example.shop",
            obstacle = "STRATEGY",
            mistake = "Tapped sort before filtering irrelevant items",
            lesson = "Inspect results and narrow category if mismatched"
        )
        assertNotNull(first)
        assertEquals(1, first!!.hits)

        t = 2_000L
        val second = store.recordMistake(
            appPackage = "com.example.shop",
            obstacle = "STRATEGY",
            mistake = "Tapped sort before filtering irrelevant items.",
            lesson = "Verify matching item type before adding"
        )
        assertNotNull(second)
        assertEquals(1, store.all().size)
        assertEquals(2, second!!.hits)
        assertEquals("Verify matching item type before adding", second.lesson)
    }

    @Test
    fun verifiedRecoveryPromotesLessonAndSortOrder() {
        var t = 1_000L
        val (store, _) = newStore { t }

        store.recordMistake("com.example.app", "VISION", "First mistake", "old lesson")
        t = 2_000L
        store.recordMistake("com.example.app", "STRATEGY", "Repeated issue")
        t = 3_000L
        store.recordMistake("com.example.app", "STRATEGY", "Repeated issue")
        t = 4_000L
        val recovered = store.recordRecovery("com.example.app", "VISION", "Use top search icon instead")
        assertNotNull(recovered)
        assertEquals(1, recovered!!.verifiedFixes)

        val ctx = store.promptContext(listOf("com.example.app"), maxEntries = 6)
        val lines = ctx.lines()
        assertEquals(2, lines.size)
        assertTrue(lines.first().contains("[verified fix]"))
        assertTrue(lines.first().contains("Use top search icon instead"))
        assertTrue(lines[1].contains("Repeated issue"))
    }

    @Test
    fun sanitizesEmailsLongNumbersUrlQueriesAndSecrets() {
        val (store, raw) = newStore()

        val saved = store.recordMistake(
            appPackage = "com.example.mail",
            obstacle = "TEXT",
            mistake = "Failed for user@example.com phone 5551234567 url https://shop.test/pay?token=abc123&uid=9",
            lesson = "Do not leak api_key=sk-secret999 or password: mypass"
        )
        assertNotNull(saved)
        val blob = raw()
        assertFalse(blob.contains("user@example.com"))
        assertFalse(blob.contains("5551234567"))
        assertFalse(blob.contains("token=abc123"))
        assertFalse(blob.contains("sk-secret999"))
        assertFalse(blob.contains("mypass"))
        assertTrue(saved!!.mistake.contains("[email]"))
        assertTrue(saved.mistake.contains("[number]"))
        assertTrue(saved.mistake.contains("?[redacted]"))
        assertTrue(saved.lesson.contains("[redacted]"))
    }

    @Test
    fun enforcesPerAppAndTotalBounds() {
        var t = 1_000L
        val (store, _) = newStore { t++ }

        repeat(9) { i ->
            store.recordMistake("com.app.one", "STRATEGY", "unique mistake alpha $i")
        }
        assertEquals(MistakeLessonStore.MAX_PER_APP, store.all().count { it.appPackage == "com.app.one" })

        repeat(12) { appIdx ->
            repeat(5) { errIdx ->
                store.recordMistake("com.app.x$appIdx", "VISION", "distinct fault $appIdx item $errIdx")
            }
        }
        assertTrue(store.all().size <= MistakeLessonStore.MAX_TOTAL)
        assertEquals(MistakeLessonStore.MAX_TOTAL, store.all().size)
    }
}
