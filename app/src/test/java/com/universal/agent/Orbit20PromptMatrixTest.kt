package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Observational regression matrix. No Android action or network request is performed. */
class Orbit20PromptMatrixTest {
    @Test fun measureThirtySixTasksInTwentyConsecutivePhrasingsEach() {
        val rows = checkNotNull(javaClass.getResourceAsStream("/orbit-20-prompts.tsv"))
            .bufferedReader(Charsets.UTF_8).use { it.readLines() }
            .filter { it.isNotBlank() }.map { it.split('\t', limit = 3) }
        assertEquals(720, rows.size)
        assertEquals(720, rows.map { it[2] }.distinct().size)
        val groups = rows.groupBy { it[0].toInt() }
        assertEquals((1..36).toList(), groups.keys.toList())
        val typed = mapOf(9 to GroqIntent.ACCESSIBILITY_SETTINGS, 12 to GroqIntent.WIFI_STATUS, 35 to GroqIntent.BATTERY_LEVEL)
        for ((task, batch) in groups) {
            assertEquals((1..20).toList(), batch.map { it[1].toInt() })
            val expected = checkNotNull(LightPlan.parse(batch.first()[2])) { "Canonical task $task has no plan" }
            for ((_, attempt, prompt) in batch) {
                val local = LightPlan.parse(prompt)
                val verdict = when {
                    local == expected -> "MATCH"
                    local == null -> "MISS"
                    else -> "DIFFERENT_PLAN"
                }
                val route = TaskRouting.choose(prompt, true, true, true, groqFirst = true)
                val eligible = RemotePlan.eligible(prompt)
                if (!eligible) assertNotEquals(prompt, TaskRouting.Route.GROQ_FIRST, route)
                val capability = if (route != TaskRouting.Route.GROQ_FIRST) {
                    if (route == TaskRouting.Route.DEVICE && verdict == "MATCH") "DEVICE_OFF_CLOUD"
                    else route.name
                } else if (typed[task]?.resolve(local, first = true) is GroqDecision.Device) {
                    "TYPED_AVAILABLE"
                } else if (verdict == "MATCH") {
                    "EXACT_AVAILABLE"
                } else if (local != null) {
                    "WRONG_LOCAL_OR_CONFLICT"
                } else if (task in 22..29) {
                    "SCOPED_APP_ONLY"
                } else {
                    "NO_MATCHING_TYPED_ACTION"
                }
                println("ORBIT20 " + JSONObject().put("task",task).put("attempt",attempt.toInt())
                    .put("prompt",prompt).put("local",verdict).put("route",route.name)
                    .put("eligible",eligible).put("capability",capability)
                    .put("expected",expected.joinToString(" | ")).put("actual",local?.joinToString(" | ") ?: "").toString())
            }
        }
    }
}
