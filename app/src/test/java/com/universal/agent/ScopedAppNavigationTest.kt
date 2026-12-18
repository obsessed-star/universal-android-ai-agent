package com.universal.agent

import com.universal.agent.core.ScopedAppNavigation
import com.universal.agent.core.TaskMemory
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ScopedAppNavigationTest {
    @Test fun exactNamedMenuWinsOverWrongModelCategoryWithoutGrantingNewActions() {
        val scope = ScopedAppNavigation
        val camera = "Show me the grid guide in the camera menus without turning it on."
        val maps = "Show me where to choose a map layer like satellite view."
        val bookmarks = "Chrome'da yer işaretlerinin listesine git"
        assertEquals(ScopedAppNavigation.ReadDestination.CAMERA_GRID_CONTROLS, scope.readDestination(camera))
        assertEquals(ScopedAppNavigation.ReadDestination.MAPS_LAYERS, scope.readDestination(maps))
        assertEquals(ScopedAppNavigation.ReadDestination.CHROME_BOOKMARKS, scope.readDestination(bookmarks))
        assertEquals(com.universal.agent.core.GroqDecision.ScopeHint(com.universal.agent.core.GroqAppHint.CAMERA),
            com.universal.agent.core.GroqIntent.TRY_SETTINGS.resolve(null, true, camera))
        assertEquals(com.universal.agent.core.GroqDecision.ScopeHint(com.universal.agent.core.GroqAppHint.SETTINGS),
            com.universal.agent.core.GroqIntent.TRY_SETTINGS.resolve(null, true, "Show me settings."))
        assertNull(scope.readDestination("Show me where to choose a map layer and enable Traffic."))
        assertNull(scope.readDestination("Open the bookmarks menu in Chrome and delete the first entry."))
    }

    @Test fun installedAppsRequiresTheActualAllAppsHeading() {
        val target=com.universal.agent.core.ScopedSettingsSurface.INSTALLED_APPS
        val heading=JSONObject().put("viewId","com.android.settings:id/toolbar_title")
        val snap=JSONObject().put("package","com.android.settings").put("height",1080)
            .put("nodes",JSONArray().put(heading).put(JSONObject().put("text","private app label")))
        assertFalse(target.matches(snap))
        heading.put("text","Apps")
        assertFalse(target.matches(snap))
        heading.put("text","App info")
        assertFalse(target.matches(snap))
        heading.put("text","All apps")
        assertTrue(target.matches(snap))
        assertEquals(0,target.modelScreen(snap).getJSONArray("nodes").length())
    }

    private fun screen(label: String, toggle: Boolean = false, window: Int = 2) =
        JSONObject().put("windowId",window).put("nodes",JSONArray().put(JSONObject()
            .put("id","0.1").put("text",label).put("enabled",true).put("clickable",true)
            .put("checkable",toggle)))

    @Test fun onlyFreshNavigationControlsAreAllowed() {
        val id = JSONObject().put("id","0.1")
        val weekly = screen("Haftalık Görevler")
        assertNull(ScopedAppNavigation.rejection("tap",id,weekly,weekly))
        assertNotNull(ScopedAppNavigation.rejection("tap",JSONObject().put("x",12).put("y",6),weekly,weekly))
        assertNotNull(ScopedAppNavigation.rejection("tap",id,weekly,screen("Günlük Görevler")))
        assertNotNull(ScopedAppNavigation.rejection("tap",id,weekly,screen("Haftalık Görevler",window=3)))
        for (label in listOf("Hepsini Al", "Collect all", "Allow", "Send", "Delete")) {
            val risky = screen(label)
            assertNotNull(label,ScopedAppNavigation.rejection("tap",id,risky,risky))
        }
        val toggle = screen("Bluetooth",toggle=true)
        assertNotNull(ScopedAppNavigation.rejection("tap",id,toggle,toggle))
        assertNotNull(ScopedAppNavigation.rejection("type_text",id,weekly,weekly))
        assertFalse(TaskMemory.requiresRewardReceipt("Open the weekly tasks section without claiming anything."))
        assertTrue(ScopedAppNavigation.safelyOfferSettingsPage(
            "In Settings, under Display open the Dark mode page so I can see the evening schedule."))
        assertFalse(ScopedAppNavigation.safelyOfferSettingsPage(
            "In Settings, under Display open the Dark mode page and enable it."))
        assertTrue(TaskMemory.requiresRewardReceipt("Collect free weekly rewards without claiming paid rewards."))
    }

    @Test fun unambiguousStopwatchRequestUsesOnlyTheTabAndRecognizesTurkishClock() {
        val scope=ScopedAppNavigation
        val goal=ScopedAppNavigation.ReadDestination.CLOCK_STOPWATCH
        assertEquals(goal,scope.readDestination("Please find the stopwatch controls"))
        assertEquals(goal,scope.readDestination("Kronometre ekranını aç"))
        assertNull(scope.readDestination("Find the stopwatch controls and start it"))
        assertNull(scope.readDestination("Find the stopwatch controls in Chrome"))
        val pkg=scope.targetPackage(goal)
        val rows=JSONArray()
        fun row(id: String, caption:String, viewId:String, description:Boolean=false)=JSONObject()
            .put("id",id).put(if(description) "description" else "text",caption)
            .put("viewId","$pkg:id/$viewId").put("clickable",true).put("enabled",true)
            .put("bounds",JSONArray(listOf(10,20,68,90)))
        rows.put(row("tab","Kronometre","stopwatch_tab")).put(row("private","Personal alarm","alarm_title"))
        rows.put(row("start","Başlat","start_button"))
        val screen=JSONObject().put("package",pkg).put("nodes",rows)
        assertFalse(scope.matchesReadDestination(goal,screen))
        assertTrue(scope.offeredReadControl(goal,screen,"tab"))
        assertFalse(scope.offeredReadControl(goal,screen,"start"))
        assertFalse(scope.namedReadScreen(goal,screen).toString().contains("Personal alarm"))
        rows.put(row("body","Kronometre","circleView",description=true))
        assertTrue(scope.matchesReadDestination(goal,screen))
        assertFalse(scope.offeredReadControl(goal,screen,"body"))
    }

    @Test fun namedAppReadExcludesPrivateLabelsAndDoesNotAcceptParentPage() {
        val scope=ScopedAppNavigation
        val goal=scope.readDestination("Show me the site security screen for the current page in Chrome.")
        assertEquals(ScopedAppNavigation.ReadDestination.CHROME_SECURITY,goal)
        assertNull(scope.readDestination("Open the Timer tab in the Clock app and start it."))
        assertNull(scope.readDestination("In Chrome, open Cookies and site data and clear it."))
        assertNull(scope.readDestination("In Chrome, open both the site security and cookies and site data."))
        val pkg="com.android.chrome"
        val rows=JSONArray().put(JSONObject().put("id","1").put("text","Connection is secure")
            .put("viewId","$pkg:id/location_bar_status_icon").put("clickable",true).put("enabled",true)
            .put("bounds",JSONArray(listOf(1,2,3,4))))
            .put(JSONObject().put("id","2").put("text","private page content"))
        val snap=JSONObject().put("package",pkg).put("nodes",rows)
        assertFalse(scope.matchesReadDestination(checkNotNull(goal),snap))
        val limited=scope.namedReadScreen(goal,snap)
        assertFalse(limited.toString().contains("private page content"))
        val wire=com.universal.agent.grok.GroqProtocol.compactScreen(limited)
        assertEquals(1,wire.getJSONArray("rows").length())
        rows.put(JSONObject().put("id","3").put("viewId","$pkg:id/page_info_truncated_url").put("text","example.org"))
            .put(JSONObject().put("id","4").put("viewId","$pkg:id/page_info_connection_row").put("clickable",true)
                .put("enabled",true).put("bounds",JSONArray(listOf(1,2,3,4))))
        assertFalse(scope.offeredReadControl(goal,snap,"1"))
        assertTrue(scope.offeredReadControl(goal,snap,"4"))
        rows.put(JSONObject().put("viewId","$pkg:id/page_info_subpage_title").put("text","Security"))
            .put(JSONObject().put("viewId","$pkg:id/certificate_details_button"))
        assertTrue(scope.matchesReadDestination(goal,snap))
        assertFalse(scope.safeReadControl(ScopedAppNavigation.ReadDestination.CLOCK_STOPWATCH,"START","start_button"))
        assertFalse(scope.safeReadControl(ScopedAppNavigation.ReadDestination.CHROME_COOKIES,"Delete data","delete"))
    }

    @Test fun mapsLayerPanelIsNotASettingToggle() {
        val scope=ScopedAppNavigation
        val parent=JSONObject().put("id","0.4").put("enabled",true).put("clickable",true).put("checkable",true)
        val child=JSONObject().put("id","0.4.0").put("actionId","0.4").put("enabled",true).put("description","Layers")
        val screen=JSONObject().put("package","com.google.android.apps.maps").put("windowId",4)
            .put("nodes",JSONArray().put(parent).put(child))
        val action=JSONObject().put("id","0.4.0")
        assertNull(scope.rejection("tap",action,screen,screen))
        val bad=JSONObject(screen.toString())
        bad.getJSONArray("nodes").getJSONObject(1).put("description","Traffic")
        assertNotNull(scope.rejection("tap",action,bad,bad))
        val panel=JSONObject(screen.toString())
        val rows=panel.getJSONArray("nodes")
        listOf("Map type","Map details","Satellite","Terrain").forEach {rows.put(JSONObject().put("text",it))}
        assertTrue(scope.matchesReadDestination(ScopedAppNavigation.ReadDestination.MAPS_LAYERS,panel))
        assertNotNull(scope.rejection("tap",action,panel,panel))
    }

    @Test fun photoCollectionTabDoesNotAuthorizeCollectingOrDeleting() {
        val pkg="com.google.android.apps.photos"
        val scope=ScopedAppNavigation
        val tab=JSONObject().put("id","0.1").put("enabled",true).put("clickable",true)
            .put("viewId","$pkg:id/tab_collections").put("description","Collections")
        val screen=JSONObject().put("package",pkg).put("windowId",5).put("nodes",JSONArray().put(tab))
        val action=JSONObject().put("id","0.1")
        assertNull(scope.rejection("tap",action,screen,screen))
        val other=JSONObject(screen.toString()).put("package","com.mobile.legends")
        assertNotNull(scope.rejection("tap",action,other,other))
        val named=ScopedAppNavigation.ReadDestination.PHOTOS_TRASH
        assertNull(scope.readDestination("Open and empty the Trash in Google Photos."))
        val rows=screen.getJSONArray("nodes")
        rows.put(JSONObject().put("id","0.2").put("description","Empty trash"))
        assertFalse(scope.offeredReadControl(named,screen,"0.2"))
        assertFalse(scope.namedReadScreen(named,screen).toString().contains("Empty trash"))
    }

    @Test fun cityPickerCanOpenWithoutAddingAWorldClock() {
        val pkg="zte.com.cn.alarmclock"
        val node=JSONObject().put("id","0.2").put("clickable",true).put("enabled",true)
            .put("description","add world clock").put("viewId","$pkg:id/add_button_global_time")
            .put("bounds",JSONArray(listOf(1,2,3,4)))
        val screen=JSONObject().put("package",pkg).put("windowId",1).put("nodes",JSONArray().put(node))
        val scope=ScopedAppNavigation
        val action=JSONObject().put("id","0.2")
        assertNull(scope.rejection("tap",action,screen,screen))
        node.put("viewId","$pkg:id/select_city").put("description","Paris")
        assertNotNull(scope.rejection("tap",action,screen,screen))
        assertFalse(scope.offeredReadControl(ScopedAppNavigation.ReadDestination.CLOCK_CITY_PICKER,screen,"0.2"))
    }

    @Test fun settingsSurfacesAreReadOnlyAndDoNotShareDeviceLabels() {
        val surface=com.universal.agent.core.ScopedSettingsSurface.Companion
        val cast=surface.fromCommand("Ayarlarda ekran yansitma seceneklerini goster.")
        assertEquals(com.universal.agent.core.ScopedSettingsSurface.CAST,cast)
        assertNull(surface.fromCommand("Ayarlarda ekran yansitma sayfasini ac ve baglan."))
        assertNull(surface.fromCommand("Ayarlarda alarm izin listesini ac ve izin ver."))
        val page=JSONObject().put("package","com.android.settings").put("height",1200).put("nodes",JSONArray()
            .put(JSONObject().put("text","Cast").put("viewId","com.android.settings:id/base_sink_page_primary_title"))
            .put(JSONObject().put("text","Private device name")))
        assertTrue(checkNotNull(cast).matches(page))
        assertFalse(cast.modelScreen(page).toString().contains("Private device name"))
        assertFalse(cast.matches(JSONObject(page.toString()).put("package","com.example.other")))
        val androidHeading=JSONObject().put("package","com.android.settings").put("nodes",JSONArray()
            .put(JSONObject().put("description","Printing").put("viewId","com.android.settings:id/collapsing_toolbar")))
        assertTrue(com.universal.agent.core.ScopedSettingsSurface.PRINT.matches(androidHeading))
        assertFalse(cast.matches(androidHeading))
    }

    @Test fun scopedGroqAdmissionDoesNotSleepThroughDailyQuota() {
        val guard=com.universal.agent.grok.GroqProvider.Companion
        guard.checkAdmissionDelay(1500L,45_000L)
        guard.checkAdmissionDelay(45_000L,45_000L)
        val failure=runCatching{guard.checkAdmissionDelay(83_232_000L,45_000L)}.exceptionOrNull()
        assertTrue(failure is com.universal.agent.core.TaskFailure)
        assertTrue(failure?.message.orEmpty().contains("before another model request"))
    }

    @Test fun accessibilityScopesOpenPagesButDoNotToggleOrPair() {
        val surfaces=com.universal.agent.core.ScopedSettingsSurface.Companion
        assertEquals(com.universal.agent.core.ScopedSettingsSurface.HEARING_DEVICES,
            surfaces.fromCommand("Ayarlarda isitme cihazlari sayfasini goster."))
        assertEquals(com.universal.agent.core.ScopedSettingsSurface.MAGNIFICATION,
            surfaces.fromCommand("Ayarlarda ekran buyutme ayarlarini ac."))
        assertNull(surfaces.fromCommand("Ayarlarda isitme cihazlari sayfasini ac ve eslestir."))
        assertNull(surfaces.fromCommand("Ayarlarda renkleri ters cevirme ekranini ac ve kapat."))
    }
}
