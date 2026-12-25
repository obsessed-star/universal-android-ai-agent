package com.universal.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrePlanResearchTest {
    @Test
    fun initialPlanResearchPromptIncludesDeviceSummaryAndCommand() {
        val device = "Android 13 (API 33) | Device: WayDroid x86_64 | Launcher: Trebuchet"
        val command = "hazir widget kullanma, ana ekrana canli dijital saat ekle"
        val prompt = LocalPlanRunner.buildInitialPlanResearchPrompt(device, command)

        assertTrue(prompt.contains("Search Google"))
        assertTrue(prompt.contains(device))
        assertTrue(prompt.contains(command))
        assertTrue(prompt.contains("limitation"))
    }

    @Test
    fun parseGeminiNativeTextExtractsGroundedParts() {
        val raw = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      {"text": "Trebuchet cannot embed raw HTML as a live widget."},
                      {"text": "Use a widget-host app or report the blocker."}
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = RemotePlan.parseGeminiNativeText(raw)
        assertEquals(
            "Trebuchet cannot embed raw HTML as a live widget.\nUse a widget-host app or report the blocker.",
            parsed
        )
    }

    @Test
    fun parseGeminiNativeTextReturnsNullForEmptyCandidates() {
        assertNull(RemotePlan.parseGeminiNativeText("""{"candidates":[]}"""))
    }

    @Test
    fun geminiSearchCandidateModelsPrioritizesSelectedAndActiveFlashModels() {
        val candidates = RemotePlan.geminiSearchCandidateModels("gemini-3.5-flash-lite")
        assertEquals("gemini-3.5-flash-lite", candidates[0])
        assertEquals("gemini-3.8-flash", candidates[1])
        assertTrue(!candidates.contains("gemini-2.5-pro"))
        assertTrue(!candidates.contains("gemini-2.5-flash"))
        assertEquals(candidates.distinct(), candidates)
    }

    @Test
    fun parseSearchQueriesHandlesPlainFencedDuplicatesAndMalformed() {
        assertEquals(
            listOf("Android 13 custom clock widget F-Droid", "Trebuchet launcher HTML widget limitation"),
            RemotePlan.parseSearchQueries(
                """{"queries":["Android 13 custom clock widget F-Droid","android 13 custom clock widget f-droid","Trebuchet launcher HTML widget limitation","third ignored"]}"""
            )
        )
        assertEquals(
            listOf("Android widget host app open source"),
            RemotePlan.parseSearchQueries("```json\n{\"queries\":[\"Android widget host app open source\"]}\n```")
        )
        assertEquals(emptyList<String>(), RemotePlan.parseSearchQueries("not json"))
    }

    @Test
    fun formatMultiQueryResultsDeduplicatesAndCapsLength() {
        val formatted = LocalWebLookup.formatMultiQueryResults(
            listOf(
                "q1" to listOf("Snippet A: hello", "Snippet B: world"),
                "q2" to listOf("snippet a: hello", "Snippet C: unique")
            ),
            maxTotalChars = 200
        )
        assertTrue(formatted.contains("[Query: q1]"))
        assertTrue(formatted.contains("[Query: q2]"))
        assertTrue(formatted.contains("- Snippet A: hello"))
        assertTrue(formatted.contains("- Snippet C: unique"))
        val countA = Regex("(?i)Snippet A: hello").findAll(formatted).count()
        assertEquals(1, countA)
    }

    @Test
    fun parsePlanReviewHandlesApprovedRejectedFencedAndMalformed() {
        val approved = RemotePlan.parsePlanReview("""{"approved":true,"critique":""}""")
        assertEquals(RemotePlan.PlanReviewDecision(true, ""), approved)

        val rejected = RemotePlan.parsePlanReview(
            "```json\n{\"approved\":false,\"critique\":\"HTML cannot be a live widget on Trebuchet; install a widget-host app first.\"}\n```"
        )
        assertEquals(
            RemotePlan.PlanReviewDecision(
                false,
                "HTML cannot be a live widget on Trebuchet; install a widget-host app first."
            ),
            rejected
        )

        assertNull(RemotePlan.parsePlanReview("invalid"))
    }
}
