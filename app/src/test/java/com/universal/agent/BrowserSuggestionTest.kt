package com.universal.agent

import com.universal.agent.ui.BrowserSuggestion
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserSuggestionTest {
    @Test fun browserGoalsSuggestChrome() {
        listOf(
            "Chrome’da saatleri bul", "Google Chrome'u aç!", "Tarayıcıyı aç",
            "İnternette hava durumunu ara", "Web'de nöbetçi eczaneyi bul", "MHRS web sitesini aç",
            "Search the web for weather", "Find opening hours in Chrome", "Open the browser",
            "https://example.org/path?q=test", "www.example.com aç", "Open example.org", "mhrs.gov.tr adresine git"
        ).forEach { assertTrue(it, BrowserSuggestion.matches(it)) }
    }

    @Test fun otherAppsAndAmbiguousSearchLeaveChoiceToUser() {
        listOf(
            "Ayarları aç", "İnternet ayarlarını göster", "Ahmet'i ara", "Spotify'da müzik ara",
            "Play Store'da Chrome ara", "YouTube'da web tasarımı ara", "search contacts",
            "Firefox ile internette ara", "Open https://example.com in Edge", "Brave tarayıcıyı aç",
            "WhatsApp ile https://example.com paylaş", "Send example.com to Alice", "Open Google Maps",
            "Find my address in Google Maps", "Search Google Play for a browser"
        ).forEach { assertFalse(it, BrowserSuggestion.matches(it)) }
    }
}
