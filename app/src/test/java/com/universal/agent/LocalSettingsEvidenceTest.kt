package com.universal.agent

import com.universal.agent.core.LocalTaskPlanner
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LocalSettingsEvidenceTest {
    private val settings = "com.android.settings"

    private fun screen(label: String, viewId: String, visiblePackage: String = settings, clickable: Boolean = false): JSONObject =
        JSONObject().put("package", visiblePackage).put("nodes", JSONArray().put(
            JSONObject().put("description", label).put("viewId", viewId).put("clickable", clickable)
        ))

    @Test fun directAndPoliteRequestsOpenOnlyTheNamedPage() {
        val requests = mapOf(
            "Ayarları aç" to "general",
            "Telefonumun ses ayarlarını aç" to "sound",
            "Ses ve titreşim ayarlarına git" to "sound",
            "Lütfen erişilebilirlik ayarlarını göster" to "accessibility",
            "ERİŞİLEBİLİRLİK AYARLARINI AÇ" to "accessibility",
            "Tüm uygulamaları göster" to "apps",
            "Uygulama listesini açar mısın?" to "apps",
            "İnternet ayarlarını göster" to "wifi",
            "WI-FI ayarlarını aç" to "wifi",
            "Kablosuz ağ ayarlarına gir" to "wifi",
            "Depolama alanı ayarlarını açabilir misin?" to "storage",
            "Ekran  ayarlarını   aç!" to "display",
            "Bana Bluetooth ayarlarını göster" to "bluetooth"
        )
        requests.forEach { (command, section) ->
            assertEquals(command, section, LocalTaskPlanner.section(command))
            assertTrue(command, LocalTaskPlanner.supports(command))
        }
    }

    @Test fun accessibilityMenuRequestsOpenOnlyTheSettingsPage() {
        listOf(
            "erişebilirlik menüsünü aç", "Erişilebilirlik menüsünü aç",
            "ERİŞİLEBİLİRLİK MENÜSÜNÜ AÇ", "erisebilirlik menusunu ac",
            "Bana erişilebilirlik bölümünü göster", "Telefonumdaki erişilebilirlik ekranını açar mısın?",
            "Erişebilirlik ayarlarına git"
        ).forEach { command ->
            assertEquals(command, listOf(com.universal.agent.core.LightStep.Settings("accessibility")),
                com.universal.agent.core.LightPlan.parse(command))
        }
        listOf("Erişilebilirlik menüsünü açma", "Erişilebilirlik menüsü kısayolunu aç",
            "Erişilebilirlik menüsünü etkinleştir", "TalkBack'i aç", "Erişebilirlik iznini aç",
            "Erişilebilirlik menüsünü aç ve TalkBack'i aç").forEach { command ->
            assertFalse(command, LocalTaskPlanner.supports(command))
        }
    }

    @Test fun settingChangesAndRequestsForHelpNeverCountAsOpeningAPage() {
        listOf(
            "Erişilebilirlik iznini aç", "Erişilebilirliği aç", "Sesi aç", "Ses ayarlarını açma",
            "Ses ayarlarını aç ve sesi kapat", "Uygulama ayarlarını aç ve sil", "Wi-Fi açık mı?",
            "Telefonun zil sesini nasıl yükseltirim?", "Mobil veri ayarlarını aç",
            "Yazı boyutu ayarlarını aç", "Ayarları açmayı göster", "Telefondaki uygulamaları sil",
            "Chrome'da ses ayarlarını aç", "Bilinmeyen ayarları aç"
        ).forEach { assertNull(it, LocalTaskPlanner.section(it)) }
    }

    @Test fun nx799jTitlesMustBeTrustedNonClickableHeadingsForTheRequestedPage() {
        val resource = "$settings:id/base_sink_page_primary_title"
        for ((section, label) in listOf(
            "apps" to "Tüm uygulamalar", "apps" to "All apps",
            "sound" to "Ses ve titreşim", "sound" to "Sound & vibration",
            "accessibility" to "Erişilebilirlik", "accessibility" to "Accessibility"
        )) {
            val page = screen("", resource)
            page.getJSONArray("nodes").getJSONObject(0).put("text", label)
            assertTrue(label, LocalTaskPlanner.verify(section, settings, page))
            assertFalse(LocalTaskPlanner.verify("general", settings, page))
            assertFalse(LocalTaskPlanner.verify(section, settings, screen(label, resource, "other.settings")))
            assertFalse(LocalTaskPlanner.verify(section, settings, screen(label, resource, clickable = true)))
            assertFalse(LocalTaskPlanner.verify(section, settings, screen(label, "android:id/title")))
            assertFalse(LocalTaskPlanner.verify(section, settings, screen(label, "other:id/base_sink_page_primary_title")))
            assertFalse(LocalTaskPlanner.verify(section, settings, screen(label, "$settings:id/item/base_sink_page_primary_title")))
            assertFalse(LocalTaskPlanner.verify(section, settings, screen(label, "")))
        }
    }

    @Test fun requiresExactPackageAndRequestedHeading() {
        val display = screen("Display", "$settings:id/collapsing_toolbar")
        assertTrue(LocalTaskPlanner.verify("display", settings, display))
        assertFalse(LocalTaskPlanner.verify("storage", settings, display))
        assertFalse(LocalTaskPlanner.verify("display", settings, display.put("package", "untrusted.settings")))
    }

    @Test fun visibleListItemsAndClickableMatchesDoNotProveNavigation() {
        assertFalse(LocalTaskPlanner.verify("display", settings, screen("Display", "android:id/title")))
        assertFalse(LocalTaskPlanner.verify("display", settings, screen("Display", "$settings:id/collapsing_toolbar", clickable = true)))
        assertFalse(LocalTaskPlanner.verify("display", settings, screen("Display", "untrusted:id/collapsing_toolbar")))
    }

    @Test fun composeAppListRequiresTheHeadingAndControlsInTheSameBar() {
        val apps = screen("All apps", "")
        val nodes = apps.getJSONArray("nodes")
        nodes.getJSONObject(0).put("id", "0.2.3")
        nodes.put(JSONObject().put("id", "0.2.1.0").put("description", "Navigate up"))
        val search = JSONObject().put("id", "0.3.0").put("description", "Search")
        nodes.put(search)
        assertFalse(LocalTaskPlanner.verify("apps", settings, apps))
        search.put("id", "0.2.2.0")
        assertTrue(LocalTaskPlanner.verify("apps", settings, apps))
    }

    @Test fun redMagicTitleStillRequiresTheExactSystemPackageAndSection() {
        val redMagic = screen("Ekran", "$settings:id/base_sink_page_primary_title")
        assertTrue(LocalTaskPlanner.verify("display", settings, redMagic))
        assertTrue(LocalTaskPlanner.verify("wifi", settings, screen("Kablosuz", "$settings:id/base_sink_page_primary_title")))
        assertFalse(LocalTaskPlanner.verify("wifi", settings, redMagic))
        assertFalse(LocalTaskPlanner.verify("bluetooth", settings, redMagic))
        assertFalse(LocalTaskPlanner.verify("display", settings, redMagic.put("package", "third.party.settings")))
    }

    @Test fun rootSearchBarAndLocalizedHeadingsAreScopedToTheirSections() {
        val home = screen("Search Settings", "$settings:id/search_bar_title")
        assertTrue(LocalTaskPlanner.verify("general", settings, home))
        assertFalse(LocalTaskPlanner.verify("wifi", settings, home))
        assertTrue(LocalTaskPlanner.verify("storage", settings, screen("Depolama", "$settings:id/collapsing_toolbar")))
        assertTrue(LocalTaskPlanner.verify("wifi", settings, screen("Internet", "$settings:id/collapsing_toolbar")))
    }
}
