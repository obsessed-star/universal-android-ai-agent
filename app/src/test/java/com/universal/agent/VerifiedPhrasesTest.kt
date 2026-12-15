package com.universal.agent

import com.universal.agent.core.VerifiedPhrases.key
import org.junit.Assert.*
import org.junit.Test

class VerifiedPhrasesTest {
    @Test fun preservesMeaningAndHashesOnlyNormalizedCommands() {
        val hash = key("  IŞIK   sevİyesi?! ")
        assertEquals(key("ışık seviyesi"), hash)
        assertTrue(hash!!.matches(Regex("[a-f0-9]{64}")))
        assertNotEquals(key("ışık seviyesi artır"), hash)
        assertNotEquals(key("1.5"), key("15"))
        assertNull(key(" ?! "))
    }
}
