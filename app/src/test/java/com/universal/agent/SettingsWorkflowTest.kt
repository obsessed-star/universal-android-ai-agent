package com.universal.agent

import com.universal.agent.core.SettingsWorkflow
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SettingsWorkflowTest {
    @Test fun portableWorkflowRoundTripsOnlyIdNameAndSettingsSections() {
        val route = SettingsWorkflow.create("Kontrol", listOf("wifi", "display"))
        val decoded = SettingsWorkflow.read(route.export().toByteArray())
        assertEquals(route, decoded)
        assertEquals(setOf("version", "id", "name", "sections"), JSONObject(route.export()).keys().asSequence().toSet())
    }

    @Test fun importedWorkflowCannotChangePermissionsOrRequestOtherTools() {
        val route = SettingsWorkflow.create("Kontrol", listOf("wifi"))
        val unsafe = listOf(
            JSONObject(route.export()).put("accessMode", "FULL"),
            JSONObject(route.export()).put("sections", org.json.JSONArray().put("tap")),
            JSONObject(route.export()).put("version", 2),
            JSONObject(route.export()).put("sections", org.json.JSONArray().put(JSONObject().put("section", "wifi")))
        )
        unsafe.forEach { assertTrue(runCatching { SettingsWorkflow.read(it.toString().toByteArray()) }.isFailure) }
        assertTrue(runCatching { SettingsWorkflow.read(ByteArray(SettingsWorkflow.MAX_BYTES + 1)) }.isFailure)
    }
}
