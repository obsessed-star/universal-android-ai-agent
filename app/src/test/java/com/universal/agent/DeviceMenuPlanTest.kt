package com.universal.agent

import com.universal.agent.core.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DeviceMenuPlanTest {
    private val pkg = "com.android.settings"
    private fun response(vararg steps: String) = JSONObject().put("path", JSONArray(steps.toList())).toString()

    @Test fun profileOnlyAcceptsFixedTopicsAndPrintableFields() {
        val p = PhoneProfile("nubia", "NX799J\n", "16", "tr-TR")
        val prompt = DeviceMenuPlan.question(p, "brightness")
        assertTrue("NX799J · Android 16 · tr-TR" in prompt)
        assertFalse("NX799J\n" in prompt)
        assertThrows(NoSuchElementException::class.java) { DeviceMenuPlan.question(p,"private input") }
    }

    @Test fun differentDevicesCanUseDifferentMenuTitles() {
        assertEquals(listOf("Bağlantılar","Wi-Fi"),DeviceMenuPlan.decode("wifi",response("Bağlantılar","Wi-Fi")))
        assertEquals(listOf("Network & internet","Internet"),DeviceMenuPlan.decode("wifi",response("Network & internet","Internet")))
        assertEquals(listOf("Display","Font size"),DeviceMenuPlan.decode("font",response("Display","Font size")))
        assertEquals(listOf("Pil"),DeviceMenuPlan.decode("battery",response("Pil")))
    }

    @Test fun fallbackUsesOnlyFixedLocalTitlesAndPreservesProvenance() {
        assertEquals(DeviceMenuPlan.Route(listOf("Pil"), false), DeviceMenuPlan.route("battery", "tr-TR", null))
        assertEquals(DeviceMenuPlan.Route(listOf("Notifications"), false),
            DeviceMenuPlan.route("notifications", "en", response("Delete notifications")))
        assertEquals(DeviceMenuPlan.Route(listOf("Pil"), true),
            DeviceMenuPlan.route("battery", "tr-TR", response("Battery")))
        assertNull(DeviceMenuPlan.route("battery", "de-DE", null))
        assertNull(DeviceMenuPlan.route("font", "en-US", null))
    }

    @Test fun doNotExecuteUnknownActionsOrCrossTaskResults() {
        for (bad in listOf(response(),response("Hesaplar","Wi-Fi"),response("Kişiler"),response("Wi-Fi aç"),
            response("Turn on Wi-Fi"),response("Wi-Fi","Wi-Fi"),response("Sistem","Sistem","Wi-Fi"),
            response("https://example.com/Wi-Fi"),"""{"path":["Wi-Fi"],"tap":true}""")) {
            assertTrue(bad,runCatching { DeviceMenuPlan.decode("wifi",bad) }.isFailure)
        }
    }

    @Test fun scrollsOnlyTheInnermostUnambiguousList() {
        fun scroll(id: String)=JSONObject().put("id",id).put("enabled",true).put("scrollable",true)
        val nodes = JSONArray().put(scroll("0.1")).put(scroll("0.1.4.3"))
        val page = JSONObject().put("nodes",nodes)
        assertEquals("0.1.4.3",DeviceMenuPlan.scrollId(page))
        nodes.put(scroll("0.1.5"))
        assertNull(DeviceMenuPlan.scrollId(page))
    }

    @Test fun verifiesOnlyCompleteSettingsFingerprintsWhenTheHeadingIsMissing() {
        fun title(text: String) = JSONObject().put("text", text).put("viewId", "android:id/title")
        val nodes = JSONArray().put(title("Bildirim geçmişi")).put(title("Uygulama bildirimleri"))
        val page = JSONObject().put("package", pkg).put("nodes", nodes)
        assertFalse(DeviceMenuPlan.verifiedPage(page, pkg, "notifications"))
        val lock = title("Kilit ekranında bildirimler")
        nodes.put(lock)
        assertTrue(DeviceMenuPlan.verifiedPage(page, pkg, "notifications"))
        assertFalse(DeviceMenuPlan.verifiedPage(page, "other", "notifications"))
        lock.put("source", "ocr")
        assertFalse(DeviceMenuPlan.verifiedPage(page, pkg, "notifications"))

        val battery = JSONArray().put(title("Battery usage")).put(title("Battery Saver"))
        page.put("nodes",battery)
        assertFalse(DeviceMenuPlan.verifiedPage(page, pkg, "battery"))
        battery.put(JSONObject().put("viewId","$pkg:id/usage_summary"))
        assertTrue(DeviceMenuPlan.verifiedPage(page, pkg, "battery"))
        assertFalse(DeviceMenuPlan.verifiedPage(page, pkg, "notifications"))
    }

    @Test fun requireOneTrustedNonToggleRowAndItsActualParent() {
        val parent = JSONObject().put("id","0.1").put("clickable",true).put("enabled",true)
        val title = JSONObject().put("id","0.1.1").put("actionId","0.1").put("enabled",true)
            .put("viewId","android:id/title").put("text","Pil")
        val nodes = JSONArray().put(parent).put(title)
        val page = JSONObject().put("package",pkg).put("nodes",nodes)
        fun row() = DeviceMenuPlan.row(page,pkg,"Pil")
        assertEquals("0.1",row())
        assertEquals("Pil",DeviceMenuPlan.alternative(page,pkg,"battery"))
        assertNull(DeviceMenuPlan.alternative(page,pkg,"notifications"))
        title.put("text","Bildirim ve durum çubuğu")
        assertEquals("Bildirim ve durum çubuğu",DeviceMenuPlan.alternative(page,pkg,"notifications"))
        title.put("text","Bildirimleri kapat")
        assertNull(DeviceMenuPlan.alternative(page,pkg,"notifications"))
        title.put("text","Pil")
        assertNull(DeviceMenuPlan.row(page,"other","Pil"))
        title.put("source","ocr")
        assertNull(row())
        title.remove("source")
        parent.put("checkable",true)
        assertNull(row())
        parent.put("checkable",false)
        nodes.put(title)
        assertNull(row())
    }
}
