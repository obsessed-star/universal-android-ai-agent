package com.universal.agent

import android.media.AudioManager
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.DeviceControlIntent
import com.universal.agent.core.LocalAction
import com.universal.agent.core.RingVolume
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorExplicitVolumeTest {
    @Test fun explicitMediaDecreaseAffectsOnlyOneStepAndDenialWritesNothing() = runBlocking {
        val test = InstrumentationRegistry.getInstrumentation()
        assumeTrue(Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study") == "explicit-volume")
        val audio = test.targetContext.getSystemService(AudioManager::class.java)
        val media = AudioManager.STREAM_MUSIC
        val ring = AudioManager.STREAM_RING
        val original = audio.getStreamVolume(media)
        val originallyMuted = audio.isStreamMute(media)
        val ringer = audio.getStreamVolume(ring)
        val low = audio.getStreamMinVolume(media)
        val high = audio.getStreamMaxVolume(media)
        assertTrue(audio.mode == AudioManager.MODE_NORMAL && !audio.isVolumeFixed && high > maxOf(low,1) + 1)
        val safeStart = maxOf(maxOf(low,1) + 1, (low + high) / 2)
        val action = DeviceControlIntent.resolve("Videonun sesini bir kademe kıs")
        assertEquals(LocalAction.MEDIA_DOWN, action)
        assertNull(DeviceControlIntent.resolve("Sesi azalt"))
        try {
            audio.setStreamVolume(media, safeStart, 0)
            if(audio.isStreamMute(media)) audio.adjustStreamVolume(media, AudioManager.ADJUST_UNMUTE, 0)
            fun level() = RingVolume.Level(audio.getStreamVolume(media), high,
                audio.isVolumeFixed, audio.isStreamMute(media), false, minimum = low)
            var changes = 0
            val rejected = runCatching {
                RingVolume.raise(::level, { false }, {}, label = "Media volume",
                    media = true, lower = action == LocalAction.MEDIA_DOWN,
                    write = { changes++; audio.setStreamVolume(media,it,0) })
            }
            assertTrue(rejected.isFailure)
            assertEquals(0, changes)
            assertEquals(safeStart, audio.getStreamVolume(media))
            var disclosed = false
            val outcome = RingVolume.raise(::level, { prompt ->
                disclosed = prompt.contains("$safeStart/$high") && prompt.contains((safeStart - 1).toString() + "/" + high)
                true
            }, {}, label = "Media volume", media = true, lower = action == LocalAction.MEDIA_DOWN,
                write = { changes++; audio.setStreamVolume(media,it,0) })
            assertTrue(disclosed)
            assertEquals(1, changes)
            assertEquals(safeStart-1, audio.getStreamVolume(media))
            assertEquals(ringer, audio.getStreamVolume(ring))
            assertTrue(outcome.startsWith("Media volume decreased"))
        } finally {
            audio.setStreamVolume(media, original, 0)
            if(audio.isStreamMute(media) != originallyMuted) audio.adjustStreamVolume(media,
                if(originallyMuted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0)
        }
        assertEquals(original, audio.getStreamVolume(media))
        assertEquals(originallyMuted, audio.isStreamMute(media))
    }
}
