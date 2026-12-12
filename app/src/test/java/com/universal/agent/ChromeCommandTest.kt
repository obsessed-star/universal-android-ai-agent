package com.universal.agent

import com.universal.agent.core.ChromeCommand
import com.universal.agent.core.ChromeTask
import com.universal.agent.core.ChromeTask.Action
import com.universal.agent.core.ChromeTask.Request
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ChromeCommandTest {
    @Test fun preservesExplicitArguments() {
        assertEquals(Request(Action.SEARCH, "Samsun Belediyesi"), ChromeTask.request("Chrome'da Samsun Belediyesi ara"))
        assertEquals(Request(Action.FIND,"Randevu"), ChromeTask.request("Chrome’da sayfada Randevu kelimesini bul"))
        assertEquals(Request(Action.URL,"https://example.org/AbC"),ChromeTask.request("Chrome'da https://example.org/AbC aç"))
        assertEquals(Request(Action.URL,"https://www.mhrs.gov.tr/"), ChromeTask.request("Chrome'da MHRS ana sayfasını aç"))
        assertEquals(Request(Action.SCROLL_DOWN), ChromeTask.request("Chrome'da sayfayı aşağı kaydır"))
        assertEquals(Request(Action.BACK), ChromeTask.request("Chrome'da önceki sayfaya dön"))
        listOf("Chrome'da http://test.com aç","Chrome'da https://user@example.com aç","Chrome'da https://127.0.0.1 aç",
            "Chrome'da https://local.internal aç","Chrome'da https://example.com:8888 aç", "Chrome'da geri dönme",
            "Chrome'da kahve ara sonra ödeme yap", "Chrome'da şunu\nara").forEach {assertNull(it,ChromeTask.request(it))}
    }

    @Test fun outcomesAreSpecificToRequestedPageOrQuery() {
        val url = Request(Action.URL, "https://example.org/Time")
        assertTrue(ChromeCommand.destinationMatches(url, "example.org/Time"))
        listOf("example.org.attacker.net/Time","example.org/time","http://example.org/Time","example.org/Time?q=5")
            .forEach {assertFalse(ChromeCommand.destinationMatches(url,it))}
        val search = Request(Action.SEARCH,"Samsun hava")
        assertTrue(ChromeCommand.destinationMatches(search,"https://www.google.com/search?q=Samsun+hava"))
        assertFalse(ChromeCommand.destinationMatches(search,"https://www.google.com/search?q=Samsun"))
        assertEquals(3,ChromeCommand.matchCount("1/3"))
        assertEquals(0,ChromeCommand.matchCount("0 of 0"))
        assertNull(ChromeCommand.matchCount("5/1"))
        assertNull(ChromeCommand.matchCount("loading"))
    }

    @Test fun scrollingNeedsVisibleContentMovingInTheRequestedDirection() {
        fun row(top:Int,id:String="")=JSONObject().put("text","Section").put("viewId",id)
            .put("bounds",JSONArray(listOf(0,top,120,top+20)))
        assertTrue(ChromeCommand.moved(listOf(row(550)),listOf(row(220)),true,1000))
        assertFalse(ChromeCommand.moved(listOf(row(550)),listOf(row(515)),true,1000))
        assertFalse(ChromeCommand.moved(listOf(row(550)),listOf(row(220)),false,1000))
        assertFalse(ChromeCommand.moved(listOf(row(550,"toolbar")),listOf(row(220,"toolbar")),true,1000))
    }
}
