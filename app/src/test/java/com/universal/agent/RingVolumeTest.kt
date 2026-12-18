package com.universal.agent

import android.media.AudioDeviceInfo
import com.universal.agent.core.ActionDeclined
import com.universal.agent.core.RingVolume
import com.universal.agent.core.RingVolume.Level
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RingVolumeTest {
    @Test fun mediaDownUsesOneVerifiedStepAndCannotMute() = runBlocking {
        var state=RingVolume.Level(4,10,false,false,false)
        val writes=mutableListOf<Int>()
        fun write(value:Int){writes.add(value);state=state.copy(current=value)}
        assertTrue(RingVolume.raise({state},{it.contains("decrease by one step?")},{},
            "Media volume",media=true,lower=true,write=::write).contains("3/10"))
        assertEquals(listOf(3),writes)
        state=state.copy(current=1)
        assertTrue(RingVolume.raise({state},{error("Must not prompt to mute")},{},
            "Media volume",media=true,lower=true,write=::write).contains("lowest audible"))
        assertEquals(listOf(3),writes)
    }

    private val normal = Level(3, 7, fixed = false, muted = false, dnd = false)

    @Test fun writesExactlyOneApprovedIncrementAndChecksIt() = runBlocking {
        var level = normal
        val writes = mutableListOf<Int>()
        val result = RingVolume.raise({ level }, {
            assertTrue(it.contains("3/7 → 4/7"))
            assertTrue(writes.isEmpty())
            true
        }, {}) { writes.add(it); level = level.copy(current = it) }
        assertEquals(listOf(4), writes)
        assertTrue(result.contains("4/7"))
    }

    @Test fun refusesToUnmuteOrOverrideRestrictedModes() = runBlocking {
        for (level in listOf(normal.copy(muted = true), normal.copy(current = 0), normal.copy(restricted = true),
            normal.copy(fixed = true), normal.copy(dnd = true))) {
            val failure = runCatching {
                RingVolume.raise({ level }, { throw AssertionError("unexpected prompt") }, {}) { fail() }
            }.exceptionOrNull()
            assertTrue(failure is IllegalStateException)
        }
    }

    @Test fun declinedOrStaleApprovalDoesNotWrite() = runBlocking {
        val declined = runCatching { RingVolume.raise({ normal }, { false }, {}) { fail() } }
        assertTrue(declined.exceptionOrNull() is ActionDeclined)
        var level = normal
        val stale = runCatching {
            RingVolume.raise({ level }, { level = normal.copy(dnd = true); true }, {}) { fail() }
        }
        assertTrue(stale.exceptionOrNull() is IllegalStateException)
        var active = true
        val lost = runCatching {
            RingVolume.raise({ normal }, { active = false; true }, { check(active) }) { fail() }
        }
        assertTrue(lost.exceptionOrNull() is IllegalStateException)
    }

    @Test fun maxVolumeNeedsApprovalAndRefusesExternalOutput() = runBlocking {
        var level = normal
        val writes = mutableListOf<Int>()
        fun write(target: Int) { writes += target; level = level.copy(current = target) }
        val declined = runCatching { RingVolume.raise({ level }, { false }, {}, "Media volume", maximum = true, media = true, write = ::write) }
        assertTrue(declined.exceptionOrNull() is ActionDeclined)
        val switched = runCatching {
            RingVolume.raise({ level }, { level = level.copy(externalOutput = true); true },
                {}, "Media volume", maximum = true, media = true, write = ::write)
        }
        assertTrue(switched.isFailure)
        assertTrue(writes.isEmpty())
        val refused = runCatching { RingVolume.raise({ level }, { error("Unexpected prompt") }, {}, "Media volume", maximum = true, media = true, write = ::write) }
        assertTrue(refused.isFailure)
        level = normal
        val result = RingVolume.raise({ level }, { it.contains("3/7 → 7/7") }, {}, "Media volume", maximum = true, media = true, write = ::write)
        assertTrue(result.contains("7/7"))
        assertEquals(listOf(7), writes)
        assertTrue(RingVolume.raise({ level }, { error("Unexpected prompt") }, {}, "Media volume", maximum = true, media = true, write = ::write).contains("already"))
        assertEquals(listOf(7), writes)
    }

    @Test fun inactiveTelephonyPortDoesNotMasqueradeAsHeadphones() {
        val speaker = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        val phone = AudioDeviceInfo.TYPE_TELEPHONY
        val headphones = AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        val bluetooth = AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        assertTrue(RingVolume.speakerOnly(listOf(speaker, phone), listOf(speaker)))
        assertFalse(RingVolume.speakerOnly(listOf(speaker, phone), null))
        assertFalse(RingVolume.speakerOnly(listOf(speaker, phone), emptyList()))
        assertFalse(RingVolume.speakerOnly(listOf(speaker, phone), listOf(phone)))
        assertFalse(RingVolume.speakerOnly(listOf(speaker, headphones), listOf(speaker)))
        assertFalse(RingVolume.speakerOnly(listOf(speaker, bluetooth), listOf(bluetooth)))
    }

    @Test fun explicitMediaRequestCanRaiseZeroWithoutChangingRingerOrDnd() = runBlocking {
        var level = normal.copy(current = 0, muted = true)
        val result = RingVolume.raise({ level }, { it.contains("0/7 → 1/7") }, {},
            label = "Media volume", media = true) { target ->
            level = level.copy(current = target, muted = false)
        }
        assertEquals(1, level.current)
        assertTrue(result.contains("1/7"))
    }

    @Test fun ignoredWriteNeverReportsSuccess() = runBlocking {
        var count = 0
        val result = runCatching { RingVolume.raise({ normal }, { true }, {}) { count++ } }
        assertEquals(1, count)
        assertTrue(result.exceptionOrNull() is IllegalStateException)
    }
}
