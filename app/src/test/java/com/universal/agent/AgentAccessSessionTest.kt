package com.universal.agent

import com.universal.agent.security.AgentAccessMode
import com.universal.agent.security.AgentAccessSession
import com.universal.agent.security.AgentActionPolicy
import org.junit.Assert.*
import org.junit.Test

class AgentAccessSessionTest {
    @Test fun fullAccessSurvivesMultipleActionsButNeverTheNextSession() {
        val session = AgentAccessSession()
        val initial = session.current.value
        assertEquals(AgentAccessMode.DEFAULT, initial.mode)
        assertTrue(session.changeMode(AgentAccessMode.FULL))
        val full = session.current.value
        assertEquals(initial.sessionId, full.sessionId)
        assertFalse(session.changeMode(AgentAccessMode.FULL))
        assertEquals(full, session.current.value)
        session.end()
        assertEquals(AgentAccessMode.DEFAULT, session.current.value.mode)
        assertNotEquals(full.sessionId, session.current.value.sessionId)
        assertEquals(AgentAccessMode.DEFAULT, AgentAccessSession().current.value.mode)
    }

    @Test fun aModeChangeInvalidatesAnOldAuthorizationEvenIfModeChangesBack() {
        val session = AgentAccessSession()
        val pending = session.current.value
        session.changeMode(AgentAccessMode.HUMAN)
        session.changeMode(AgentAccessMode.DEFAULT)
        assertEquals(pending.sessionId, session.current.value.sessionId)
        assertNotEquals(pending, session.current.value)
    }

    @Test fun humanModeReviewsEachMutationAndAllowsReadOnlyObservation() {
        for (operation in listOf("tap", "swipe", "long_press", "press_back", "press_home", "launch_app", "open_settings", "type_text")) {
            assertTrue(operation, AgentActionPolicy.requiresApproval(AgentAccessMode.HUMAN, operation, navigationSearch = true))
        }
        assertFalse(AgentActionPolicy.requiresApproval(AgentAccessMode.HUMAN, "get_ui_hierarchy"))
        assertFalse(AgentActionPolicy.requiresApproval(AgentAccessMode.HUMAN, "tap_sequence"))
    }

    @Test fun fullAccessSkipsOnlyOptionalApprovals() {
        assertTrue(AgentActionPolicy.requiresApproval(AgentAccessMode.DEFAULT, "long_press"))
        assertTrue(AgentActionPolicy.requiresApproval(AgentAccessMode.DEFAULT, "tap_sequence"))
        assertFalse(AgentActionPolicy.requiresApproval(AgentAccessMode.DEFAULT, "tap"))
        assertFalse(AgentActionPolicy.requiresApproval(AgentAccessMode.FULL, "long_press"))
        for (operation in listOf("save_file", "create_document", "open_file", "rename_file", "type_text")) {
            for (mode in AgentAccessMode.entries + listOf(null)) {
                assertTrue(operation, AgentActionPolicy.requiresApproval(mode, operation))
            }
        }
    }
}
