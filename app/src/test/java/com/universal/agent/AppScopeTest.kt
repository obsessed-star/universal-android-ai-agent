package com.universal.agent

import com.universal.agent.ui.AppScope
import com.universal.agent.ui.AppScope.Resolution.*
import com.universal.agent.ui.AppScope.Target
import org.junit.Assert.*
import org.junit.Test

class AppScopeTest {
    private val youtube = Target("com.google.android.youtube", "YouTube")
    private val music = Target("com.google.android.apps.youtube.music", "YouTube Music")
    private val spotify = Target("com.spotify.music", "Spotify")
    private val chrome = Target("com.android.chrome", "Chrome")
    private val firefox = Target("org.mozilla.firefox", "Firefox")
    private val custom = Target("org.example.notes", "Açık Notlar")
    private val installed = listOf(youtube, music, spotify, chrome, firefox, custom)

    @Test fun explicitInstalledAppSkipsPickerButStillReturnsOnlyAScope() {
        for ((goal, app) in mapOf(
            "YouTube’da caz ara" to youtube, "YouTube Music'te caz ara" to music,
            "YouTube Müzik'te caz ara" to music, "Spotifyda çalma listesini aç" to spotify,
            "AÇIK NOTLAR’da başlığı bul" to custom, "Firefox ile bu sayfaya git" to firefox,
            "Chrome'da hava durumunu ara" to chrome)) {
            assertEquals(goal, Clear(app), AppScope.resolve(goal, installed))
        }
    }

    @Test fun asksForClarificationOnlyAmongMatchedApps() {
        val mixed = AppScope.resolve("YouTube mu Spotify mı, orada caz ara", installed)
        assertEquals(setOf(youtube, spotify), (mixed as Choose).candidates.toSet())
        val clone = Target("org.example.spotify", "Spotify")
        assertEquals(setOf(spotify, clone), (AppScope.resolve("Spotify'da ara", installed + clone) as Choose).candidates.toSet())
    }

    @Test fun noAppAndNoBrowserIntentNeverGuessesAnInstalledApp() {
        for (goal in listOf("Bir liste aç", "spotifyclone üzerinde ara", "Müzik seç", "Bilinmeyen uygulamayı aç")) {
            assertEquals(goal, Choose(emptyList()), AppScope.resolve(goal, installed))
        }
        assertTrue(AppScope.resolve("YouTube'da ara", listOf(chrome, spotify)) is Unavailable)
        assertTrue(AppScope.resolve("Firefox ile webde ara", listOf(chrome)) is Unavailable)
        val whatsapp = Target("com.whatsapp", "WhatsApp")
        assertEquals(Unavailable(listOf("WhatsApp")), AppScope.resolve("WhatsApp'ta ara", installed + whatsapp))
        assertEquals(Choose(listOf(spotify), listOf("WhatsApp")),
            AppScope.resolve("WhatsApp veya Spotify", installed + whatsapp))
    }

    @Test fun explicitWebCanSuggestInstalledChromeButCannotChooseAnUnavailableApp() {
        assertEquals(Clear(chrome), AppScope.resolve("İnternette hava durumunu ara", installed))
        assertEquals(Choose(emptyList()), AppScope.resolve("İnternette hava durumunu ara", listOf(firefox)))
        assertEquals(Clear(firefox), AppScope.resolve("Firefox ile internette ara", installed))
    }
}
