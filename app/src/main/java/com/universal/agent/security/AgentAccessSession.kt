package com.universal.agent.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

enum class AgentAccessMode(val label: String) {
    DEFAULT("Default Access"),
    HUMAN("Human-in-the-loop"),
    FULL("Full Access")
}

internal data class ActionAuthorization(val sessionId: UUID, val revision: Long, val mode: AgentAccessMode)

/** All work starts on the main dispatcher. Grants exist only for this process and session. */
internal class AgentAccessSession {
    private val state = MutableStateFlow(ActionAuthorization(UUID.randomUUID(), 0, AgentAccessMode.DEFAULT))
    val current: StateFlow<ActionAuthorization> = state.asStateFlow()

    fun changeMode(mode: AgentAccessMode): Boolean {
        val granted = state.value
        if (granted.mode == mode) return false
        state.value = granted.copy(revision = granted.revision + 1, mode = mode)
        return true
    }

    fun end() {
        state.value = ActionAuthorization(UUID.randomUUID(), 0, AgentAccessMode.DEFAULT)
    }
}

internal object AgentActionPolicy {
    private val sensitive = setOf("create_document", "save_file", "open_file", "rename_file")
    private val interactive = setOf("tap", "long_press", "swipe", "type_text", "press_back", "press_home", "open_settings", "launch_app")

    fun requiresApproval(mode: AgentAccessMode?, action: String, navigationSearch: Boolean = false): Boolean {
        if (action in sensitive || action == "type_text" && !navigationSearch) return true
        return when (mode) {
            // A sequence is approved one tap at a time in HUMAN.
            AgentAccessMode.HUMAN -> action in interactive
            AgentAccessMode.DEFAULT -> action == "long_press" || action == "tap_sequence"
            AgentAccessMode.FULL, null -> false
        }
    }
}
