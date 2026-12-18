package com.universal.agent

import com.universal.agent.security.CloudPrivacy
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CloudPrivacyTest {
    @Test fun sensitiveWindowsAreBlockedBeforeTheirContentCanBeSent() {
        listOf("com.google.android.gm", "com.android.email", "com.microsoft.office.outlook", "com.google.android.apps.messaging", "com.android.messaging", "com.samsung.android.messaging", "com.whatsapp", "org.telegram.messenger", "org.thoughtcrime.securesms", "com.android.contacts", "com.google.android.contacts", "com.whatsapp.w4b").forEach { pkg ->
            assertFalse(pkg, CloudPrivacy.blockedPackage(pkg))
            val screen = JSONObject().put("package", pkg)
                .put("nodes", JSONArray().put(JSONObject().put("text", "Example menu")))
            assertFalse(pkg, CloudPrivacy.blockedScreen(screen))
            assertTrue(pkg, CloudPrivacy.blockedScreen(screen.put("nodes",
                JSONArray().put(JSONObject().put("password", true)))))
        }
        assertTrue(CloudPrivacy.blockedPackage("com.android.vending.billing"))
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
