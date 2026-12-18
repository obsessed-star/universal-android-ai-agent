package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.AppScope
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

/** Regression probes for phrases outside the original acceptance examples. */
class Dev87CommandProbesTest {
    @Test fun newSettingsAndReadOnlyPhrasingResolveLocally() {
        val probes = mapOf(
            "Bluetooth ayarlarına git" to LightStep.Settings("bluetooth"),
            "Ekran ayarlarını göster" to LightStep.Settings("display"),
            "Lütfen uygulama ayarlarını göster" to LightStep.Settings("apps"),
            "Kablosuz ağ durumunu göster" to LightStep.Phone(PhoneTask.Action.WIFI_STATUS),
            "Cihazda ne kadar boş alan kaldı?" to LightStep.Phone(PhoneTask.Action.STORAGE_FREE),
            "Alarm listesini göster" to LightStep.Phone(PhoneTask.Action.ALARMS)
        )
        probes.forEach { (goal, step) ->
            assertEquals(goal, listOf(step), LightPlan.parse(goal))
            assertEquals(goal, TaskRouting.Route.DEVICE, TaskRouting.choose(goal, false, false))
        }
    }

    @Test fun newAdjustmentPhrasesDoNotConfuseMediaRingerOrDisplay() {
        val probes = mapOf(
            "Telefonun parlaklığını bir tık artır" to LocalAction.BRIGHTNESS_UP,
            "En yükseğe al medya sesini" to LocalAction.MEDIA_MAX,
            "Sesi %100 yap" to LocalAction.MEDIA_MAX,
            "Son ses yap zil sesini" to LocalAction.RING_MAX
        )
        probes.forEach { (goal, action) ->
            assertEquals(goal, listOf(LightStep.Local(action)), LightPlan.parse(goal))
            assertEquals(goal, TaskRouting.Route.DEVICE, TaskRouting.choose(goal, false, false))
        }
    }

    @Test fun doesNotPartiallyExecuteAnUnsupportedFollowUpOrInventSettingsValues() {
        for (goal in listOf("Kalan depolama alanını göster sonra mesaj gönder", "Sesi fulle sonra satın al")) {
            assertNull(goal, LightPlan.parse(goal))
            assertEquals(goal, TaskRouting.Route.FORMAT_REJECTED, TaskRouting.choose(goal, false, false))
        }
        for (goal in listOf("Parlaklığı %72 yap", "Sesi azalt", "Wi-Fi şifresini göster", "Zil sesini fulleme")) {
            assertNull(goal, LightPlan.parse(goal))
            assertEquals(goal, TaskRouting.Route.UNAVAILABLE, TaskRouting.choose(goal, false, false))
        }
    }

    @Test fun appScopeChecksNamedTargetOnNewAppRequests() {
        val music = AppScope.Target("com.google.android.apps.youtube.music", "YouTube Music")
        val yt = AppScope.Target("com.google.android.youtube", "YouTube")
        val spotify = AppScope.Target("com.spotify.music", "Spotify")
        val apps = listOf(music, yt, spotify)
        assertEquals(AppScope.Resolution.Clear(music), AppScope.resolve("YouTube Müzik üzerinden lo-fi ara", apps))
        assertEquals(AppScope.Resolution.Clear(spotify), AppScope.resolve("Spotify'dan çalışma listesi aç", apps))
        assertTrue(AppScope.resolve("YouTube veya Spotify, orada caz ara", apps) is AppScope.Resolution.Choose)
    }
}
