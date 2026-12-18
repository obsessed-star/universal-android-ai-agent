package com.universal.agent

import com.universal.agent.core.ScopedSearchCommand
import org.junit.Assert.*
import org.junit.Test

class ScopedSearchCommandTest {
    @Test fun explicitQueriesUseTheExactText() {
        assertEquals(ScopedSearchCommand.Request("YouTube","kotlin  basics 2026"),
            ScopedSearchCommand.parse("Search in YouTube for \"kotlin  basics 2026\""))
        assertEquals(ScopedSearchCommand.Request("WhatsApp","Hayatımın Anlamı"),
            ScopedSearchCommand.parse("WhatsApp içinde \"Hayatımın Anlamı\" ara"))
    }

    @Test fun rejectsCompoundAndUnauthenticatedEditorTargets() {
        assertNull(ScopedSearchCommand.parse("Search in WhatsApp for \"Example\" then send"))
        assertNull(ScopedSearchCommand.parse("Search in YouTube for \"  \""))
        assertTrue(ScopedSearchCommand.allowedField("com.whatsapp","com.whatsapp:id/search_src_text"))
        assertFalse(ScopedSearchCommand.allowedField("com.whatsapp","com.whatsapp:id/entry"))
        assertFalse(ScopedSearchCommand.allowedField("com.whatsapp","org.other:id/search_src_text"))
    }
}
