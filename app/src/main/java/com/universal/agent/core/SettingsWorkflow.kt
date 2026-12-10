package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Version 1 can only request independently verifiable system Settings pages. */
data class SettingsWorkflow(val id: UUID, val name: String, val sections: List<String>) {
    init {
        require(name.isNotBlank() && name.length <= 60 && name.none(Char::isISOControl)) { "Akış adı 1–60 karakter olmalı" }
        require(sections.size in 1..MAX_STEPS && sections.all { it in LocalTaskPlanner.sections }) { "Desteklenmeyen akış adımı" }
    }

    fun export(): String = JSONObject().put("version", 1).put("id", id.toString()).put("name", name)
        .put("sections", JSONArray(sections)).toString()

    companion object {
        const val MAX_STEPS = 12
        const val MAX_BYTES = 4_096
        fun create(name: String, sections: List<String>) = SettingsWorkflow(UUID.randomUUID(), name.trim(), sections.toList())

        fun read(bytes: ByteArray): SettingsWorkflow {
            require(bytes.size in 1..MAX_BYTES) { "Akış dosyası çok büyük veya boş" }
            val item = JSONObject(bytes.toString(Charsets.UTF_8))
            require(item.keys().asSequence().toSet() == setOf("version", "id", "name", "sections") && item.opt("version") == 1) { "Desteklenmeyen akış biçimi" }
            val id = item.opt("id") as? String ?: error("Akış kimliği eksik")
            val name = item.opt("name") as? String ?: error("Akış adı eksik")
            val sections = item.getJSONArray("sections")
            require(sections.length() in 1..MAX_STEPS)
            return SettingsWorkflow(UUID.fromString(id), name, (0 until sections.length()).map {
                sections.get(it) as? String ?: error("Geçersiz akış adımı")
            })
        }
    }
}
