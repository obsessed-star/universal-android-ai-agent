package com.universal.agent

import com.universal.agent.security.CloudPrivacy
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CloudPrivacyTest {
    @Test fun sensitiveWindowsAreBlockedBeforeTheirContentCanBeSent() {
        assertTrue(CloudPrivacy.blockedPackage("com.whatsapp.w4b"))
        assertFalse(CloudPrivacy.blockedPackage("com.android.settings"))
        val screen = JSONObject().put("package", "com.android.settings")
            .put("nodes", JSONArray().put(JSONObject().put("description", "Kart numarası")))
        assertTrue(CloudPrivacy.blockedScreen(screen))
    }

    @Test fun redactsSensitiveValuesInProviderCopyButPreservesSelectors() {
        val node = JSONObject().put("id", "0.2").put("text", "test@example.invalid 1234 5678 1234 5678")
        val original = JSONObject().put("nodes", JSONArray().put(node))
        val redacted = CloudPrivacy.forProvider(original).getJSONArray("nodes").getJSONObject(0)
        assertEquals("0.2", redacted.getString("id"))
        assertEquals("[gizli e-posta] [gizli sayı]", redacted.getString("text"))
        assertTrue(node.getString("text").startsWith("test@"))
    }
}
