package com.universal.agent

import android.media.AudioManager
import com.universal.agent.core.AudioStatus
import com.universal.agent.core.LightPlan
import com.universal.agent.core.LightStep
import com.universal.agent.core.PhoneTask.Action
import org.junit.Assert.*
import org.junit.Test

class AudioStatusTest {
    @Test fun reportsAndroidStepsAndMuteWithoutGuessing() {
        assertEquals("Medya sesi: 3/15 kademe", AudioStatus.level("Medya sesi", 3, 0, 15, false))
        assertEquals("Zil sesi: 5/7 kademe (sessizde)", AudioStatus.level("Zil sesi", 5, 0, 7, true))
        assertNull(AudioStatus.level("Medya sesi", 18, 0, 15, false))
        assertNull(AudioStatus.level("Zil sesi", -1, 0, 7, false))
        assertEquals("Telefonun zil modu: titreşimde", AudioStatus.ringer(AudioManager.RINGER_MODE_VIBRATE))
        assertEquals("Telefonun zil modu: sessiz", AudioStatus.ringer(AudioManager.RINGER_MODE_SILENT))
        assertNull(AudioStatus.ringer(-1))
    }

    @Test fun distinguishesMuteFlagZeroLevelAndEnabledAudio() {
        assertEquals("Medya sesi sessize alınmış", AudioStatus.mediaMute(5, 0, 15, true))
        assertEquals("Medya sesi 0 kademede", AudioStatus.mediaMute(0, 0, 15, false))
        assertEquals("Medya sesi açık (5/15 kademe)", AudioStatus.mediaMute(5, 0, 15, false))
        assertNull(AudioStatus.mediaMute(-1, 0, 15, true))
    }

    @Test fun mediaMuteQuestionsStaySeparateFromTheRingerAndFromChanges() {
        fun action(text: String) = (LightPlan.parse(text)?.singleOrNull() as? LightStep.Phone)?.action?.name
        assertEquals("MEDIA_MUTE_STATUS", action("Video sesi kapalı mı?"))
        assertEquals("MEDIA_MUTE_STATUS", action("Muzigin sesi acik mi?"))
        assertEquals("MEDIA_MUTE_STATUS", action("Medya sessize alınmış mı?"))
        assertEquals("RINGER_MODE_STATUS", action("Telefon sessizde mi?"))
        assertEquals("RINGER_MODE_STATUS", action("Telefonun zil modu ne?"))
        assertEquals("RINGER_MODE_STATUS", action("Telefon zil modu ne?"))
        assertEquals(listOf(LightStep.Phone(Action.MEDIA_MUTE_STATUS), LightStep.Phone(Action.RINGER_MODE_STATUS)),
            LightPlan.parse("1. Medya sessize alınmış mı? 2. Telefonun zil modu ne?"))
        assertNull(LightPlan.parse("Video sesi kapalı mı? Müzik sesini aç"))
        assertEquals(listOf(LightStep.Local(com.universal.agent.core.LocalAction.MEDIA_UP)), LightPlan.parse("Medya sesini aç ?"))
    }

    @Test fun readOnlyVolumeQuestionsDoNotChangeSettingsOrConfuseStreams() {
        val media = LightStep.Phone(Action.MEDIA_VOLUME_STATUS)
        val ring = LightStep.Phone(Action.RING_VOLUME_STATUS)
        assertEquals(listOf(media), LightPlan.parse("Muzik sesi kacta?"))
        assertEquals(listOf(ring), LightPlan.parse("Zil sesi kaçta?"))
        assertEquals(listOf(LightStep.Phone(Action.RINGER_MODE_STATUS)), LightPlan.parse("Telefon sessizde mi?"))
        assertEquals(listOf(media, ring), LightPlan.parse("Medya sesi kaç?\nZil sesi kaçta?"))
        assertNull(LightPlan.parse("Sesi değiştir"))
        assertNull(LightPlan.parse("Medya sesi kaç?; Zil sesini fulle"))
    }
}