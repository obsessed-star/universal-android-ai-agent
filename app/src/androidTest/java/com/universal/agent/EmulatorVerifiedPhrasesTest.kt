package com.universal.agent

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.VerifiedPhrases
import org.junit.Assert.*
import org.junit.Test

class EmulatorVerifiedPhrasesTest {
    @Test fun hashedCacheEvictsAndClears() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "test_phrases_" + java.util.UUID.randomUUID()
        val isolated = object : ContextWrapper(app) {
            override fun getSharedPreferences(key: String, mode: Int) = app.getSharedPreferences(name, mode)
        }
        try {
            for (i in 0..64) VerifiedPhrases.remember(isolated, "Pil sorgusu $i", "BATTERY_LEVEL")
            assertNull(VerifiedPhrases.lookup(isolated, "Pil sorgusu 0"))
            assertEquals("BATTERY_LEVEL", VerifiedPhrases.lookup(isolated, "  PİL  sorgusu 64?"))
            val disk = app.getSharedPreferences(name, Context.MODE_PRIVATE).getString("entries", "")!!
            assertEquals(64, disk.lines().size)
            assertFalse(disk.contains("sorgusu"))
            VerifiedPhrases.clear(isolated)
            assertNull(VerifiedPhrases.lookup(isolated, "Pil sorgusu 64"))
        } finally {
            app.deleteSharedPreferences(name)
        }
    }
}
