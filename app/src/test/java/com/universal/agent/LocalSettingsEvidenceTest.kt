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
