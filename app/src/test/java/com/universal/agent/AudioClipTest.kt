package com.universal.agent
import com.universal.agent.core.AudioClip
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class AudioClipTest {
    @Test fun naturalSecondsAndMinutesStillUseTheSameSafetyBounds() {
        assertEquals(AudioClip.Range(2,5), AudioClip.parse("Ses kaydının 2. saniyesinden 5. saniyesine kadar kes"))
        assertEquals(AudioClip.Range(0,30), AudioClip.parse("Ses kaydının ilk yarım dakikasını kes"))
        assertEquals(AudioClip.Range(0,120), AudioClip.parse("Ses kaydının ilk 2 dakikasını ayır"))
        assertNull(AudioClip.parse("Ses kaydının ilk 3 dakikasını kes"))
        assertNull(AudioClip.parse("Ses kaydının 5. saniyesinden 2. saniyesine kadar kes"))
        assertNull(AudioClip.parse("Ses kaydının ilk yarım dakikasını kes ve paylaş"))
    }

    @Test fun recognizesRangesAndBeginningsInTurkish(){
        val variants=mapOf(
            "Ses kaydının 00:02 ile 00:05 arasını kes" to AudioClip.Range(2,5),
            "Ses kaydından 0:02-0:05 arasını ayır" to AudioClip.Range(2,5),
            "Ses kaydını kes: 00:01 – 00:04" to AudioClip.Range(1,4),
            "Bu ses dosyasının ilk 2 saniyesini çıkar" to AudioClip.Range(0,2),
            "Ses kaydnın ilk 4 saniyesini kes" to AudioClip.Range(0,4),
            "Kaydın 00:30 - 01:03 arasını klip yap" to AudioClip.Range(30,63),
            "Lütfen ses kaydının ilk 15 saniyesini ayrı kaydet" to AudioClip.Range(0,15),
            "Ses klibi oluştur: 01:02 ile 01:07" to AudioClip.Range(62,67))
        for((s,want) in variants){
            assertEquals(s,want,AudioClip.parse(s))
            assertEquals(s,TaskRouting.Route.AUDIO_CLIP,TaskRouting.choose(s,true,true,true,true))
        }
    }
    @Test fun rejectsBadBoundsAndMixedActions(){
        assertNull(AudioClip.parse("Ses kaydını kes: 00:10-00:05"))
        assertNull(AudioClip.parse("Ses kaydını kes: 00:60-01:03"))
        assertNull(AudioClip.parse("Ses kaydının ilk 121 saniyesini kes"))
        assertNull(AudioClip.parse("Ses kaydının ilk 2 saniyesini kes ve paylaş"))
        assertEquals("00:02 – 01:05",AudioClip.Range(2,65).label())
    }
}