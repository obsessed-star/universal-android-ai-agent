package com.universal.agent

import com.universal.agent.core.ActionDeclined
import com.universal.agent.core.RingVolume
import com.universal.agent.core.RingVolume.Level
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RingVolumeTest {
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
        for (level in listOf(normal.copy(muted = true), normal.copy(current = 0), normal.copy(current = 7),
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

    @Test fun ignoredWriteNeverReportsSuccess() = runBlocking {
        var count = 0
        val result = runCatching { RingVolume.raise({ normal }, { true }, {}) { count++ } }
        assertEquals(1, count)
        assertTrue(result.exceptionOrNull() is IllegalStateException)
    }
}
