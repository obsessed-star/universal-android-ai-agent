package com.universal.agent.storage

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudWorkflowClientTest {
    private fun sampleWorkflow(
        id: String = "cf_1234",
        status: String = LearnedWorkflow.STATUS_VERIFIED,
        goalKey: String = "search product",
        actions: List<RecordedAction> = listOf(
            RecordedAction("type_text", """{"text":"{{query_0}}"}""", "Search", "id/search")
        )
    ) = LearnedWorkflow(
        id = id,
        name = "App: search {{query_0}}",
        appPackage = "com.example.shop",
        appLabel = "Shop",
        goalKey = goalKey,
        screenWidth = 1080,
        screenHeight = 2400,
        actions = actions,
        status = status,
        templateGoal = "search {{query_0}}",
        paramSpecs = listOf("query_0:text")
    )

    @Test fun rejectsUnverifiedGenericSensitiveAndLongLiteralWorkflows() {
        assertTrue(CloudWorkflowClient.isSafeToShare(sampleWorkflow()))
        assertFalse(CloudWorkflowClient.isSafeToShare(sampleWorkflow(status = LearnedWorkflow.STATUS_CANDIDATE)))
        assertFalse(CloudWorkflowClient.isSafeToShare(sampleWorkflow(goalKey = "tap")))
        assertFalse(CloudWorkflowClient.isSafeToShare(sampleWorkflow(actions = emptyList())))
        assertFalse(
            CloudWorkflowClient.isSafeToShare(
                sampleWorkflow(
                    actions = listOf(RecordedAction("type_text", """{"text":"my password is 123"}""", "Login", "id/pwd"))
                )
            )
        )
        assertFalse(
            CloudWorkflowClient.isSafeToShare(
                sampleWorkflow(
                    actions = listOf(RecordedAction("type_text", """{"text":"user@example.com"}""", "Email", "id/email"))
                )
            )
        )
        assertFalse(
            CloudWorkflowClient.isSafeToShare(
                sampleWorkflow(
                    actions = listOf(
                        RecordedAction(
                            "type_text",
                            """{"text":"this is a very long literal user message that should not be uploaded"}""",
                            "Note",
                            "id/body"
                        )
                    )
                )
            )
        )
    }

    @Test fun buildUpsertPayloadFiltersUnsafeEntries() {
        val raw = CloudWorkflowClient.buildUpsertPayload(
            listOf(
                sampleWorkflow(id = "ok1"),
                sampleWorkflow(id = "bad1", actions = listOf(RecordedAction("type_text", """{"text":"secret@mail.com"}""")))
            )
        )
        val arr = JSONObject(raw).getJSONArray("workflows")
        assertEquals(1, arr.length())
        assertEquals("ok1", arr.getJSONObject(0).getString("id"))
    }

    @Test fun parseSearchResponseDecodesValidWorkflowsAndFailsOpen() {
        val validJson = JSONObject()
            .put("ok", true)
            .put("workflows", JSONArray().put(sampleWorkflow(id = "cf_abcd").toJson()))
            .toString()
        val parsed = CloudWorkflowClient.parseSearchResponse(validJson)
        assertEquals(1, parsed.size)
        assertEquals("cf_abcd", parsed.first().id)
        assertEquals("com.example.shop", parsed.first().appPackage)
        assertTrue(CloudWorkflowClient.parseSearchResponse("not-json").isEmpty())
        assertTrue(CloudWorkflowClient.parseSearchResponse("""{"ok":false,"workflows":[]}""").isEmpty())
    }

    @Test fun guideShareFilterAndResponseParserWorkCleanly() {
        val safe = AppGuide("ag_1", "com.example.shop", "Shop", "navigation", "Use top-left close icon to return to the service selector")
        val short = AppGuide("ag_2", "com.example.shop", "Shop", "navigation", "Too short")
        val sensitive = AppGuide("ag_3", "com.example.shop", "Shop", "safety", "Enter user password or secret@example.com to continue")
        assertTrue(CloudWorkflowClient.isSafeGuideToShare(safe))
        assertFalse(CloudWorkflowClient.isSafeGuideToShare(short))
        assertFalse(CloudWorkflowClient.isSafeGuideToShare(sensitive))

        val payload = CloudWorkflowClient.buildGuideUpsertPayload(listOf(safe, short, sensitive))
        val arr = JSONObject(payload).getJSONArray("guides")
        assertEquals(1, arr.length())
        assertEquals("com.example.shop", arr.getJSONObject(0).getString("appPackage"))

        val searchBody = JSONObject()
            .put("ok", true)
            .put("guides", JSONArray().put(safe.toJson()))
            .toString()
        val parsed = CloudWorkflowClient.parseGuideSearchResponse(searchBody)
        assertEquals(1, parsed.size)
        assertEquals("ag_1", parsed.first().id)
        assertTrue(CloudWorkflowClient.parseGuideSearchResponse("bad-json").isEmpty())
    }

    @Test fun groupsPlannerSummaryByAppAndPlacesNoAppUnderGeneral() {
        val shopWf = sampleWorkflow(id = "wf_shop").copy(appPackage = "com.example.shop", appLabel = "Shop", updatedAt = 100L)
        val genWf = sampleWorkflow(id = "wf_gen").copy(appPackage = "", appLabel = "", name = "Save screenshot", updatedAt = 500L)
        val summary = LearnedWorkflowStore.formatGroupedSummary(listOf(genWf, shopWf))
        assertTrue(summary.contains("[Shop (com.example.shop)]"))
        assertTrue(summary.contains("[General]"))
        assertTrue(summary.indexOf("[Shop (com.example.shop)]") < summary.indexOf("[General]"))
        assertTrue(summary.contains("- id=wf_shop"))
        assertTrue(summary.contains("- id=wf_gen"))
        assertEquals("(none yet)", LearnedWorkflowStore.formatGroupedSummary(emptyList()))
    }
}
