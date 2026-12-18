package com.universal.agent

import com.universal.agent.core.LocalScreenshot
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LocalScreenshotTest {
    private fun screen(label: String, pkg: String = "com.android.chrome", password: Boolean = false) =
        JSONObject().put("package", pkg).put("windowId", 4).put("nodes",
            JSONArray().put(JSONObject().put("text", label).put("password", password)))

    @Test fun permitsVisiblePublicPage() {
        assertTrue(LocalScreenshot.eligible(screen("Ziyaret saatleri")))
    }

    @Test fun rejectsMissingOrUnreadableTarget() {
        assertFalse(LocalScreenshot.eligible(screen("Ekran").put("windowId", -1)))
        assertFalse(LocalScreenshot.eligible(screen("Ekran").put("nodes", JSONArray())))
        assertFalse(LocalScreenshot.eligible(screen("Ekran", "")))
    }

    @Test fun appNameAloneDoesNotBlockCommunicationApps() {
        for (pkg in listOf("com.google.android.gm", "com.whatsapp", "com.whatsapp.w4b", "com.google.android.contacts")) {
            assertTrue(pkg, LocalScreenshot.eligible(screen("Example menu", pkg)))
            assertFalse(pkg, LocalScreenshot.eligible(screen("Example secret field", pkg, password = true)))
        }
    }

    @Test fun stillRefusesProtectedFormsAndHealthPages() {
        for (pkg in listOf("com.android.vending.billing", "tr.gov.saglik.MHRSMOBIL", "com.android.systemui")) {
            assertFalse(pkg, LocalScreenshot.eligible(screen("Ekran", pkg)))
        }
        assertFalse(LocalScreenshot.eligible(screen("hidden", password = true)))
        assertFalse(LocalScreenshot.eligible(screen("Giriş"), "https://enabiz.gov.tr/"))
        assertFalse(LocalScreenshot.eligible(screen("Giriş"), "mhrs.gov.tr/vatandas/"))
        for (text in listOf("Ödemeyi onayla", "MHRS", "e-Nabız", "e-Devlet", "Tahlillerim",
            "Parolanızı girin", "Doğrulama kodu", "Kart numarası")) {
            assertFalse(text, LocalScreenshot.eligible(screen(text)))
        }
    }
}
