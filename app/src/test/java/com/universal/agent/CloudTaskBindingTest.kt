package com.universal.agent

import com.universal.agent.core.CloudTaskBinding
import org.junit.Assert.*
import org.junit.Test

class CloudTaskBindingTest {
    @Test fun backupChangesOnlyTheRequestBinding() {
        val primary = CloudTaskBinding("zai", "glm-4.6v-flash")
        val request = primary.copy(provider = "typhoon", model = "typhoon-v2.5-30b-a3b-instruct")
        assertEquals("zai", primary.provider)
        assertEquals("zai", request.primary)
        assertEquals("typhoon", request.provider)
        assertTrue(request.matches("zai", "glm-4.6v-flash", request.model, true))
    }

    @Test fun appHandoffCannotOutliveProviderModelOrConsentChange() {
        val request = CloudTaskBinding("zai", "glm-4.6v-flash", "typhoon", "typhoon-v2.5-30b-a3b-instruct")
        assertFalse(request.matches("typhoon", request.model, request.model, true))
        assertFalse(request.matches("zai", "glm-4.7-flash", request.model, true))
        assertFalse(request.matches("zai", "glm-4.6v-flash", "typhoon-v2.1", true))
        assertFalse(request.matches("zai", "glm-4.6v-flash", request.model, false))
    }
}
