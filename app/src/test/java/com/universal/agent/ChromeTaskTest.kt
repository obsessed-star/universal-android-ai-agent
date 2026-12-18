package com.universal.agent

import com.universal.agent.core.ChromeTask
import com.universal.agent.core.LocalTaskPlanner
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ChromeTaskTest {
    @Test fun launchOnlyOnWholeCommands() {
        listOf("Tarayıcıyı aç", "İnternet tarayıcısını aç", "Chrome'u aç", "CHROME’U AÇ!",
            "Google Chrome aç", "open the browser", "Open Chrome").forEach {
            assertEquals(it, ChromeTask.Action.OPEN, ChromeTask.parse(it))
            assertTrue(LocalTaskPlanner.supports(it))
        }
        listOf("Yeni sekme aç", "Chrome'da yeni sekme aç", "Tarayıcıda yeni bir sekme aç", "Open a new tab in Chrome").forEach {
            assertEquals(it, ChromeTask.Action.NEW_TAB, ChromeTask.parse(it))
        }
        listOf("Chrome'u açma", "Chrome'u aç ve mesaj gönder", "Yeni gizli sekme aç",
            "Chrome'da eczane ara", "Firefox'u aç", "Wi-Fi ayarlarını aç", "Chrome ayarları", "Tarayıcıyı aç?").forEach {
            assertNull(it, ChromeTask.parse(it))
        }
        assertEquals("wifi", LocalTaskPlanner.section("Wi-Fi ayarlarını aç"))
        assertNull(LocalTaskPlanner.section("Chrome'u aç"))
    }

    @Test fun distinguishBrowserControlsFromPageText() {
        val menu = JSONObject().put("enabled",true).put("text","Yeni sekme")
        assertFalse(ChromeTask.isNewTabItem(menu))
        menu.put("viewId","com.android.chrome:id/menu_item_text")
        assertTrue(ChromeTask.isNewTabItem(menu))
        val box = JSONObject().put("viewId","com.android.chrome:id/search_box_text")
        assertFalse(ChromeTask.newTabVisible(listOf(box,menu)))
        assertTrue(ChromeTask.newTabVisible(listOf(box)))
        assertFalse(ChromeTask.isNewTabItem(menu.put("text","Yeni gizli sekme")))
        assertFalse(ChromeTask.isNewTabItem(menu.put("text","New tab").put("enabled",false)))
        assertFalse(ChromeTask.newTabVisible(listOf(JSONObject().put("text","Yeni sekme"))))
    }
}
