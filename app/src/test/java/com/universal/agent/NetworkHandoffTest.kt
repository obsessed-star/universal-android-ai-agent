package com.universal.agent

import com.universal.agent.core.ConnectionStatus
import com.universal.agent.core.TaskFailure
import com.universal.agent.core.TaskResult
import org.junit.Assert.*
import org.junit.Test

class NetworkHandoffTest {
    @Test fun retriesHandoffAndDiscardsOldCapabilities() {
        val active = listOf("wifi", "cellular", "cellular", "cellular").iterator()
        val reads = mutableListOf<String>()
        val result = ConnectionStatus.stableSnapshot({ active.next() }) {
            reads += it
            it == "wifi"
        }
        assertEquals(listOf("wifi", "cellular"), reads)
        assertEquals(ConnectionStatus.Snapshot(true, false), result)
    }

    @Test fun rapidChangesReturnActionableFailureInsteadOfStaleStatus() {
        val active = listOf("wifi", "cellular", "cellular", "vpn").iterator()
        val error = assertThrows(TaskFailure::class.java) {
            ConnectionStatus.stableSnapshot({ active.next() }) { it }
        }
        assertEquals(TaskResult.HUMAN_INTERVENTION_REQUIRED, error.result)
        assertTrue(error.message.orEmpty().contains("network is changing"))
    }

    @Test fun offlineIsNotTheSameAsUnavailableCapabilities() {
        val offline = ConnectionStatus.stableSnapshot<String, Boolean>({ null }) { error("No network to read") }
        val unknown = ConnectionStatus.stableSnapshot<String, Boolean>({ "wifi" }) { null }
        assertEquals(ConnectionStatus.Snapshot<Boolean>(false, null), offline)
        assertEquals(ConnectionStatus.Snapshot<Boolean>(true, null), unknown)
    }

    @Test fun deniedNetworkStatusIsNotReportedAsDisconnected() {
        val error = assertThrows(TaskFailure::class.java) {
            ConnectionStatus.stableSnapshot<String, Boolean>({ throw SecurityException() }) { true }
        }
        assertEquals(TaskResult.HUMAN_INTERVENTION_REQUIRED, error.result)
        assertTrue(error.message.orEmpty().contains("blocked access"))
    }
}
