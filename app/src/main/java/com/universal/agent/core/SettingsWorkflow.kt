package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Version 1 can only request independently verifiable system Settings pages. */
data class SettingsWorkflow(val id: UUID, val name: String, val sections: List<String>) {
    init {
        require(name.isNotBlank() && name.length <= 60 && name.none(Char::isISOControl)) { "Workflow names must contain 1–60 characters" }
        require(sections.size in 1..MAX_STEPS && sections.all { it in LocalTaskPlanner.sections }) { "Unsupported workflow step" }
    }

    fun export(): String = JSONObject().put("version", 1).put("id", id.toString()).put("name", name)
        .put("sections", JSONArray(sections)).toString()

    companion object {
        const val MAX_STEPS = 12
        const val MAX_BYTES = 4_096
        fun create(name: String, sections: List<String>) = SettingsWorkflow(UUID.randomUUID(), name.trim(), sections.toList())

        fun read(bytes: ByteArray): SettingsWorkflow {
            require(bytes.size in 1..MAX_BYTES) { "Empty or oversized workflow file" }
            val item = JSONObject(bytes.toString(Charsets.UTF_8))
            require(item.keys().asSequence().toSet() == setOf("version", "id", "name", "sections") && item.opt("version") == 1) { "Unsupported workflow format" }
            val id = item.opt("id") as? String ?: error("Missing workflow ID")
            val name = item.opt("name") as? String ?: error("Missing workflow name")
            val sections = item.getJSONArray("sections")
            require(sections.length() in 1..MAX_STEPS)
            return SettingsWorkflow(UUID.fromString(id), name, (0 until sections.length()).map {
                sections.get(it) as? String ?: error("Invalid workflow step")
            })
        }
    }
}
