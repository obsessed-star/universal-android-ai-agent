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

    @Test fun mhrsHomepageNeedsTheOfficialHostAndPageEvidence() {
        val request = ChromeTask.request("Chrome'da MHRS ana sayfasını aç")!!
        val page = listOf(JSONObject().put("description","Randevu Al"))
        listOf("mhrs.gov.tr", "https://www.mhrs.gov.tr/", "mhrs.gov.tr/index.html").forEach {
            assertTrue(it, ChromeCommand.pageMatches(request, it, page))
        }
        listOf("mhrs.gov.tr.attacker.org", "https://x@mhrs.gov.tr/", "http://mhrs.gov.tr", "mhrs.gov.tr:8443",
            "sso.mhrs.gov.tr", "mhrs.gov.tr/vatandas/", "mhrs.gov.tr/?q=1").forEach {
            assertFalse(it, ChromeCommand.pageMatches(request, it, page))
        }
        assertFalse(ChromeCommand.pageMatches(request, "mhrs.gov.tr", listOf(JSONObject().put("text","loading"))))
        assertFalse(ChromeCommand.pageMatches(request, "mhrs.gov.tr", page + JSONObject().put("text","ERR_NAME_NOT_RESOLVED")))
        assertFalse(ChromeCommand.destinationMatches(Request(Action.URL,"https://www.example.org/"), "example.org"))
    }

    @Test fun nativeQueryAloneDoesNotProveAResultsPage() {
        val request = Request(Action.SEARCH, "Samsun çalışma")
        val results = listOf("Tümü", "Görseller").map { JSONObject().put("text", it) }
        val address = "google.com/search?q=Samsun+%C3%A7al%C4%B1%C5%9Fma"
        assertTrue(ChromeCommand.pageMatches(request, address, results))
        assertTrue(ChromeCommand.pageMatches(request, request.value, results))
        assertTrue(ChromeCommand.pageMatches(request, request.value,
            listOf(JSONObject().put("text", "Samsun çalışma - Google Search"))))
        assertFalse(ChromeCommand.pageMatches(request, request.value, listOf(JSONObject().put("text", request.value))))
        assertFalse(ChromeCommand.pageMatches(request, request.value, results + JSONObject().put("text","Bu siteye ulaşılamıyor")))
        assertFalse(ChromeCommand.pageMatches(request, address, results.map { it.put("source","ocr") }))
        assertFalse(ChromeCommand.pageMatches(request, address, listOf(JSONObject().put("text","Arama sonuçları").put("editable", true))))
    }

    @Test fun aQueryOnAnUnrelatedOrAmbiguousUrlIsNotSearchEvidence() {
        val request = Request(Action.SEARCH, "Samsun")
        listOf("google.com.attacker.org/search?q=Samsun", "https://x@google.com/search?q=Samsun",
            "google.com/signin?q=Samsun", "google.com/search?q=Ankara&q=Samsun",
            "google.com/search?q=Samsun#unrelated", "http://google.com/search?q=Samsun").forEach {
            assertFalse(it, ChromeCommand.destinationMatches(request, it))
        }
        assertTrue(ChromeCommand.destinationMatches(request, "duckduckgo.com/?q=Samsun"))
        assertTrue(ChromeCommand.destinationMatches(request, "www.google.com.tr/search?hl=tr&q=Samsun"))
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
