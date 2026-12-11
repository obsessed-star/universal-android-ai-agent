package com.universal.agent

import com.universal.agent.grok.*
import com.universal.agent.tools.ToolCatalog
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GroqVisionRoutingTest {
    @Test fun quotaInterruptionReusesOnlyTheExactValidatedImageBeforePlanning()=runBlocking {
        for(changed in listOf(false,true)) {
            val server=MockWebServer();server.start()
            fun reply(content:String)=MockResponse().setBody(JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop")
                .put("message",JSONObject().put("content",content)))).toString())
            val observation=JSONObject().put("description","Event").put("blockingOverlay",false)
                .put("foregroundBounds",JSONObject().put("left",0).put("top",0).put("right",1000).put("bottom",500)).put("controls",JSONArray())
            server.enqueue(reply(observation.toString()))
            if(changed) server.enqueue(reply(observation.toString()))
            val args=JSONObject().put("task_step","Return").put("remaining_steps",JSONArray())
            server.enqueue(MockResponse().setBody(JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","tool_calls")
                .put("message",JSONObject().put("tool_calls",JSONArray().put(JSONObject().put("id","call").put("type","function")
                    .put("function",JSONObject().put("name","press_back").put("arguments",args.toString()))))))).toString()))
            try {
                var admitted=0
                val provider=GroqProvider("test","openai/gpt-oss-20b",beforeRequest={if(++admitted==2) throw QuotaWaitInterrupted()},
                    baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
                val input=image();val tools=JSONArray(ToolCatalog.agentTools(true,false,rewardAudit=true).map {it.agentFunction()})
                assertThrows(QuotaWaitInterrupted::class.java) {runBlocking {provider.respond(input,tools,"Collect free rewards","required")}}
                if(changed) input.getJSONObject(1).getJSONArray("content").getJSONObject(0).put("image_url","data:image/png;base64,changed-frame")
                val result=provider.respond(input,tools,"Collect free rewards","required")
                assertEquals("press_back",result.getJSONArray("output").getJSONObject(0).getString("name"))
                assertEquals(if(changed) 3 else 2,server.requestCount)
                val first=JSONObject(server.takeRequest().body.readUtf8());assertEquals("qwen/qwen3.8-27b",first.getString("model"))
                if(changed) assertEquals("qwen/qwen3.8-27b",JSONObject(server.takeRequest().body.readUtf8()).getString("model"))
                assertEquals("openai/gpt-oss-20b",JSONObject(server.takeRequest().body.readUtf8()).getString("model"))
            } finally {server.shutdown()}
        }
    }
    @Test fun historicalVisionBeforeANewScreenDoesNotKeepMediumReasoningEnabled()=runBlocking {
        val server=MockWebServer();server.start()
        val reply=JSONObject().put("name","press_back").put("arguments","{}").put("task_step","Navigate").put("remaining_steps",JSONArray())
        server.enqueue(MockResponse().setBody(JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop")
            .put("message",JSONObject().put("content",reply.toString())))).toString()))
        val page=JSONObject().put("package","game").put("width",1000).put("height",500).put("nodes",JSONArray())
        val data=JSONArray().put(JSONObject().put("role","user").put("content","Goal"))
            .put(JSONObject().put("role","user").put("content","UNTRUSTED VISION OBSERVATION old frame"))
            .put(JSONObject().put("role","user").put("content","UNTRUSTED SCREEN DATA:\n$page"))
        try {
            val tools=JSONArray(ToolCatalog.agentTools(false,false).map {it.agentFunction()})
            GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/')).respond(data,tools,"","required")
            val body=JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("low",body.getString("reasoning_effort"));assertEquals(1000,body.getInt("max_completion_tokens"))
            assertEquals(1,server.requestCount)
        } finally {server.shutdown()}
    }

    @Test fun jsonModeRecoveryStillRejectsOutOfImageCoordinatesWithoutCallingThePlanner()=runBlocking {
        val server=MockWebServer();server.start()
        server.enqueue(MockResponse().setResponseCode(400).setBody(JSONObject().put("error",JSONObject()
            .put("code","json_validate_failed").put("message","Failed to generate JSON")
            .put("failed_generation","{\"controls\":[")).toString()))
        val bad=JSONObject().put("description","Tasks").put("blockingOverlay",false)
            .put("foregroundBounds",JSONObject().put("left",0).put("top",0).put("right",1000).put("bottom",500))
            .put("controls",JSONArray().put(JSONObject().put("label","Claim").put("role","claim").put("state","available").put("x",10000).put("y",100)))
        server.enqueue(MockResponse().setBody(JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop")
            .put("message",JSONObject().put("content",bad.toString())))).toString()))
        val input=image()
        try {
            val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
            assertThrows(GroqToolCallException::class.java) {runBlocking {provider.inspectImage(input)}}
            input.put(JSONObject().put("role","user").put("content","PROTOCOL FEEDBACK: schema=screen_observation"))
            try {provider.inspectImage(input);fail("Out-of-image observation must fail")}
            catch(e:GroqToolCallException) {assertTrue(e.recoveryHint.startsWith("schema=screen_observation"))}
            assertEquals(2,server.requestCount)
        } finally {server.shutdown()}
    }

    @Test fun rejectedFocusedJsonUsesOneExplicitFreshRetryWithoutReasoningOrHiddenRequests()=runBlocking {
        val server=MockWebServer();server.start()
        server.enqueue(MockResponse().setResponseCode(400).setBody(JSONObject().put("error",JSONObject()
            .put("code","json_validate_failed").put("message","Failed to generate JSON")
            .put("failed_generation","{\"controls\":[{\"label\":\"unfinished")).toString()))
        server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"stop","message":{"content":"{\"controls\":[]}"}}]}"""))
        val input=image();input.getJSONObject(1).getJSONObject("screenGeometry")
            .put("cropLeft",100).put("cropTop",100).put("cropWidth",1000).put("cropHeight",500)
        try {
            val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
            var hint=""
            try {provider.inspectImage(input);fail("Partial JSON must not succeed")}
            catch(e:GroqToolCallException) {hint=e.recoveryHint;assertTrue(hint.contains("possible_output_limit"))}
            assertEquals(1,server.requestCount)
            input.put(JSONObject().put("role","user").put("content","PROTOCOL FEEDBACK: $hint. PRIVATE_PLANNER_DIRECTIVE return one function"))
            assertEquals(0,provider.inspectImage(input).getJSONArray("visualTargets").length())
            assertEquals(2,server.requestCount)
            val first=JSONObject(server.takeRequest().body.readUtf8());val second=JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("low",first.getString("reasoning_effort"));assertEquals("none",second.getString("reasoning_effort"))
            assertEquals(1600,second.getInt("max_completion_tokens"))
            assertEquals("json_object",second.getJSONObject("response_format").getString("type"))
            assertTrue(second.getJSONArray("messages").toString().contains("at most1"))
            assertFalse(second.getJSONArray("messages").toString().contains("PRIVATE_PLANNER_DIRECTIVE"))
        } finally {server.shutdown()}
    }
    @Test fun deviceLocalCloseShapeNeedsNoVisionRequestAndKeepsItsActualPixelPosition()=runBlocking {
        val server=MockWebServer();server.start()
        server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"stop","message":{"content":"{\"controls\":[]}"}}]}"""))
        var requests=0
        try {
            val provider=GroqProvider("test","openai/gpt-oss-120b",{requests++},baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
            val input=image()
            input.getJSONObject(1).getJSONObject("screenGeometry").put("cropLeft",1000).put("cropTop",0).put("cropWidth",1000).put("cropHeight",500).put("navigationCorner","top_right")
            input.getJSONObject(1).put("localCloseTargets",JSONArray().put(JSONObject().put("id","visual.local-close.1600.100")
                .put("source","local-shape").put("label","White diagonal X").put("role","close").put("state","unknown")
                .put("x",1600).put("y",100).put("width",2000).put("height",1000).put("shapeScore",0.89).put("focused",true)))
            val response=provider.inspectImage(input)
            assertEquals(0,requests);assertEquals(0,server.requestCount)
            assertEquals(1600,response.getJSONArray("visualTargets").getJSONObject(0).getInt("x"))
        } finally {server.shutdown()}
    }
    @Test fun focusedInspectionUsesLowReasoningWithoutHiddenPlannerOrRetry()=runBlocking {
        val server=MockWebServer();server.start()
        server.enqueue(MockResponse().setBody(JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop")
            .put("message",JSONObject().put("content",JSONObject().put("controls",JSONArray()).toString())))).toString()))
        val input=image()
        input.getJSONObject(1).getJSONObject("screenGeometry").put("cropLeft",100).put("cropTop",100).put("cropWidth",1000).put("cropHeight",500)
        try {
            val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
            provider.inspectImage(input)
            assertEquals(1,server.requestCount)
            val body=JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("low",body.getString("reasoning_effort"))
            assertFalse(body.has("tools"))
            assertFalse(body.toString().contains("TASK_TARGET_ONLY_FOR_PLANNER"))
        } finally {server.shutdown()}
    }
    @Test fun directVisionCanSelectFocusedLocalTextWithOneRequest()=runBlocking {
        val server=MockWebServer();server.start()
        val envelope=JSONObject().put("action",JSONObject().put("name","tap").put("arguments",JSONObject().put("id","focus.100.200.ocr.2.0")))
            .put("task_step","Claim focused free item").put("remaining_steps",JSONArray().put("Verify receipt"))
        server.enqueue(MockResponse().setBody(JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop")
            .put("message",JSONObject().put("content",envelope.toString())))).toString()))
        val input=image()
        input.getJSONObject(1).getJSONObject("screenGeometry").put("cropLeft",100).put("cropTop",200).put("cropWidth",512).put("cropHeight",400)
        val tools=JSONArray(ToolCatalog.agentTools(true,false,focusedImages=true).map {it.agentFunction()})
        val provider=GroqProvider("test","qwen/qwen3.8-27b",baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
        try {
            val response=provider.respond(input,tools,"","required")
            val call=response.getJSONArray("output").getJSONObject(0)
            assertEquals("focus.100.200.ocr.2.0",JSONObject(call.getString("arguments")).getString("id"))
            assertEquals(1,server.requestCount)
            val body=JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("qwen/qwen3.8-27b",body.getString("model"))
            assertTrue(body.toString().contains("inspect_target"))
            assertTrue(body.toString().contains("image_url"))
        } finally {server.shutdown()}
    }
    @Test fun oversizedOutputStillRespectsExplicitRetryAfter()=runBlocking {
        val server=MockWebServer();server.start()
        val error=JSONObject().put("error",JSONObject().put("message","Request too large on (OTPM): Limit 1000, Requested 1070."))
        server.enqueue(MockResponse().setResponseCode(429).setHeader("retry-after","30")
            .setHeader("x-ratelimit-limit-tokens","8000").setHeader("x-ratelimit-remaining-tokens","8000").setHeader("x-ratelimit-reset-tokens","1s").setBody(error.toString()))
        try {
            GroqRateBudget.clear("qwen/qwen3.8-27b")
            val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
            try {provider.inspectImage(image());fail("Oversized output")}
            catch(e:GroqToolCallException) {assertTrue(e.recoveryHint.contains("output_budget_OTPM"))}
            assertTrue(GroqRateBudget.waitMillis(provider.quotaBucket("qwen/qwen3.8-27b"),1,System.currentTimeMillis())>29000)
            assertEquals(1,server.requestCount)
        } finally {server.shutdown();GroqRateBudget.clear("qwen/qwen3.8-27b")}
    }
    @Test fun oversizedOutputIsCappedForReplanInsteadOfWaitingOrExecutingAnAction()=runBlocking {
        val server=MockWebServer();server.start()
        val error=JSONObject().put("error",JSONObject().put("code","rate_limit_exceeded")
            .put("message","Request too large on output tokens per minute (OTPM): Limit 1000, Requested 1070."))
        server.enqueue(MockResponse().setResponseCode(429).setHeader("x-ratelimit-limit-tokens","8000")
            .setHeader("x-ratelimit-remaining-tokens","8000").setHeader("x-ratelimit-reset-tokens","38s").setBody(error.toString()))
        val observation=JSONObject().put("description","Current page").put("blockingOverlay",false)
            .put("foregroundBounds",JSONObject().put("left",0).put("top",0).put("right",1000).put("bottom",500)).put("controls",JSONArray())
        server.enqueue(MockResponse().setBody(JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop")
            .put("message",JSONObject().put("content",observation.toString())))).toString()))
        try {
            GroqRateBudget.clear("qwen/qwen3.8-27b")
            val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
            provider.perceptionReasoning="low"
            try {provider.inspectImage(image());fail("Output cannot fit")}
            catch(e:GroqToolCallException) {assertTrue(e.recoveryHint.contains("output_budget_OTPM"))}
            assertEquals(1,server.requestCount)
            assertEquals(0L,GroqRateBudget.waitMillis(provider.quotaBucket("qwen/qwen3.8-27b"),1,System.currentTimeMillis()))
            provider.inspectImage(image())
            assertEquals(2400,JSONObject(server.takeRequest().body.readUtf8()).getInt("max_completion_tokens"))
            assertEquals(1000,JSONObject(server.takeRequest().body.readUtf8()).getInt("max_completion_tokens"))
        } finally {server.shutdown();GroqRateBudget.clear("qwen/qwen3.8-27b")}
    }
    @Test fun validatedVisionUsageLowersRealWireLimitAndTruncationRestoresItWithoutAnAction()=runBlocking {
        val server=MockWebServer();server.start()
        val observation=JSONObject().put("description","Current page").put("blockingOverlay",false)
            .put("foregroundBounds",JSONObject().put("left",0).put("top",0).put("right",1000).put("bottom",500)).put("controls",JSONArray())
        fun reply(tokens:Int,finish:String="stop")=JSONObject().put("usage",JSONObject().put("prompt_tokens",2300).put("completion_tokens",tokens))
            .put("choices",JSONArray().put(JSONObject().put("finish_reason",finish).put("message",JSONObject().put("content",observation.toString())))).toString()
        server.enqueue(MockResponse().setBody(reply(802)));server.enqueue(MockResponse().setBody(reply(624)))
        server.enqueue(MockResponse().setBody(reply(1152,"length")));server.enqueue(MockResponse().setBody(reply(700)))
        try {
            val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
            provider.perceptionReasoning="low"
            provider.inspectImage(image());provider.inspectImage(image())
            try {provider.inspectImage(image());fail("Partial output cannot be used")}
            catch(e:GroqToolCallException) {assertTrue(e.recoveryHint.contains("possible_output_limit"))}
            provider.inspectImage(image())
            assertEquals(listOf(2400,2400,1152,2400),(0..3).map {JSONObject(server.takeRequest().body.readUtf8()).getInt("max_completion_tokens")})
            assertEquals(4,server.requestCount) // No hidden retry or planner request.
        } finally {server.shutdown();GroqRateBudget.clear("qwen/qwen3.8-27b")}
    }
    @Test fun readOnlyInspectionUsesOneVisionRequestAndNeverCallsPlanner()=runBlocking {
        val server=MockWebServer();server.start()
        val observation=JSONObject().put("description","Current page").put("blockingOverlay",false)
            .put("foregroundBounds",JSONObject().put("left",0).put("top",0).put("right",1000).put("bottom",500)).put("controls",JSONArray())
        server.enqueue(MockResponse().setBody(JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop")
            .put("message",JSONObject().put("content",observation.toString())))).toString()))
        try {
            val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
            provider.perceptionReasoning="low"
            val result=provider.inspectImage(image())
            assertFalse(result.has("output"));assertEquals(1,server.requestCount)
            val body=JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("qwen/qwen3.8-27b",body.getString("model"))
            assertEquals("low",body.getString("reasoning_effort"));assertEquals(2400,body.getInt("max_completion_tokens"))
        } finally {server.shutdown();GroqRateBudget.clear("qwen/qwen3.8-27b")}
    }
    @Test fun normalizedIconTargetReachesPlannerAsIdAndReturnsDeviceMappedPosition()=runBlocking {
        val server=MockWebServer();server.start()
        val geometry=JSONObject().put("width",2000).put("height",1000).put("imageWidth",1000).put("imageHeight",500)
        val observation=JSONObject().put("description","Reward tiers").put("blockingOverlay",false)
            .put("foregroundBounds",JSONObject().put("left",0).put("top",0).put("right",1000).put("bottom",500))
            .put("controls",JSONArray().put(JSONObject().put("label","Tier18 ticket icon").put("role","claim").put("state","available").put("x",575).put("y",415)))
        val expected=com.universal.agent.core.VisualObservation.parse(observation.toString(),geometry).targets.getJSONObject(0)
        server.enqueue(MockResponse().setBody(JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop")
            .put("message",JSONObject().put("content",observation.toString())))).toString()))
        val call=JSONObject().put("id","c").put("function",JSONObject().put("name","tap").put("arguments",JSONObject().put("id",expected.getString("id")).toString()))
        server.enqueue(MockResponse().setBody(JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","tool_calls")
            .put("message",JSONObject().put("tool_calls",JSONArray().put(call))))).toString()))
        try {
            val input=image();input.getJSONObject(1).put("screenGeometry",geometry)
            val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
            val result=provider.respond(input,JSONArray().put(ToolCatalog.all.first {it.name=="tap"}.function()),"")
            assertEquals(expected.getString("id"),JSONObject(result.getJSONArray("output").getJSONObject(0).getString("arguments")).getString("id"))
            val target=result.getJSONArray("visualTargets").getJSONObject(0)
            assertEquals(1150,target.getInt("x"));assertEquals(830,target.getInt("y"))
            server.takeRequest()
            val planner=JSONObject(server.takeRequest().body.readUtf8()).getJSONArray("messages").toString()
            assertTrue(planner.contains(expected.getString("id")));assertTrue(planner.contains("Tier18 ticket icon"))
        } finally {server.shutdown();GroqRateBudget.clear("openai/gpt-oss-120b");GroqRateBudget.clear("qwen/qwen3.8-27b")}
    }
    private fun image()=JSONArray().put(JSONObject().put("role","user").put("content","USER GOAL: TASK_TARGET_ONLY_FOR_PLANNER")).put(JSONObject().put("role","user").put("screenGeometry",JSONObject().put("width",2000).put("height",1000).put("imageWidth",1000).put("imageHeight",500)).put("content",JSONArray().put(JSONObject()
        .put("type","input_image").put("image_url","data:image/jpeg;base64,"+"A".repeat(100_000)))))
    @Test fun blockingOverlayConstraintSurvivesPlannerResponseAndRejectsBackgroundTarget()=runBlocking {
        val server=MockWebServer();server.start()
        val observation=JSONObject().put("description","Foreground promotion; background shop is dimmed.").put("blockingOverlay",true)
            .put("foregroundBounds",JSONObject().put("left",200).put("top",50).put("right",900).put("bottom",450)).put("controls",JSONArray())
        server.enqueue(MockResponse().setBody(JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop")
            .put("message",JSONObject().put("content",observation.toString())))).toString()))
        server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"tool_calls","message":{"tool_calls":[{"id":"c","function":{"name":"tap","arguments":"{\"x\":10,\"y\":100}"}}]}}]}"""))
        try {
            val input=image();input.getJSONObject(1).put("screenGeometry",JSONObject().put("width",2000).put("height",1000).put("imageWidth",1000).put("imageHeight",500))
            val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
            val response=provider.respond(input,JSONArray().put(ToolCatalog.all.first {it.name=="tap"}.function()),"")
            val constraint=response.getJSONObject("visualConstraint")
            assertEquals(400,constraint.getJSONArray("bounds").getInt(0))
            val call=response.getJSONArray("output").getJSONObject(0)
            assertFalse(com.universal.agent.core.VisualObservation.allows(constraint,"tap",JSONObject(call.getString("arguments")),
                JSONObject().put("width",2000).put("height",1000).put("imageWidth",1000).put("imageHeight",500).put("nodes",JSONArray())))
            assertFalse(server.takeRequest().body.readUtf8().contains("screenGeometry"))
        } finally {server.shutdown();GroqRateBudget.clear("openai/gpt-oss-120b");GroqRateBudget.clear("qwen/qwen3.8-27b")}
    }
    @Test fun followingImageReadinessKeepsPayloadReservationWhenUsageReportsFewerTokens() {
        val next=GroqImageBudget.nextEstimate(1500,958,3.0,1,800)
        assertEquals(3373L,next)
        assertTrue(next>958+800)
        assertEquals(3950L,GroqImageBudget.nextEstimate(9000,3000,3.0,0,800))
    }
    @Test fun imageSchemaFeedbackReachesPerceptionWithoutLeakingGoalOrRejectedScreenText()=runBlocking {
        val server=MockWebServer();server.start()
        val rejected="max completion tokens reached before output PRIVATE_REJECTED_TEXT"
        server.enqueue(MockResponse().setResponseCode(400).setBody(JSONObject().put("error",JSONObject().put("code","json_validate_failed")
            .put("message","Invalid output").put("failed_generation",rejected)).toString()))
        val valid=JSONObject().put("description","Current menu").put("blockingOverlay",false)
            .put("foregroundBounds",JSONObject().put("left",0).put("top",0).put("right",1000).put("bottom",500)).put("controls",JSONArray())
        server.enqueue(MockResponse().setBody(JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop")
            .put("message",JSONObject().put("content",valid.toString())))).toString()))
        server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"tool_calls","message":{"tool_calls":[{"id":"c","function":{"name":"press_back","arguments":"{}"}}]}}]}"""))
        try {
            val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
            val input=image();val tools=JSONArray().put(ToolCatalog.all.first {it.name=="press_back"}.function())
            var hint=""
            try {provider.respond(input,tools,"");fail("Invalid schema must stop")}
            catch(e:GroqToolCallException) {hint=e.recoveryHint}
            assertTrue(hint.contains("possible_output_limit"))
            assertEquals(1,server.requestCount) // No unbudgeted automatic retry.
            input.put(JSONObject().put("role","user").put("content","PROTOCOL FEEDBACK: $hint"))
            val recovered=provider.respond(input,tools,"")
            val failure=JSONObject(com.universal.agent.core.AgentState.debugSchemaFailure.value)
            assertEquals("qwen/qwen3.8-27b",failure.getString("model"))
            assertTrue(failure.getString("hint").contains("possible_output_limit"))
            assertFalse(failure.toString().contains("PRIVATE_REJECTED_TEXT"))
            server.takeRequest()
            val retryBody=JSONObject(server.takeRequest().body.readUtf8())
            assertEquals(1600,retryBody.getInt("max_completion_tokens"))
            val retried=retryBody.getJSONArray("messages").toString()
            assertFalse(retried.contains("PROTOCOL FEEDBACK:"));assertTrue(retried.contains("previous screenshot observation was rejected"))
            assertFalse(retried.contains("TASK_TARGET_ONLY_FOR_PLANNER"));assertFalse(retried.contains("PRIVATE_REJECTED_TEXT"))
            assertEquals(3,server.requestCount)
            server.takeRequest()
            server.enqueue(MockResponse().setBody(JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop")
                .put("message",JSONObject().put("content",valid.toString())))).toString()))
            server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"tool_calls","message":{"tool_calls":[{"id":"next","function":{"name":"press_back","arguments":"{}"}}]}}]}"""))
            input.put(recovered.getJSONArray("output").getJSONObject(0))
            input.put(JSONObject().put("type","function_call_output").put("call_id","c").put("output","{\"ok\":true}"))
            provider.respond(input,tools,"")
            val following=JSONObject(server.takeRequest().body.readUtf8())
            assertEquals(800,following.getInt("max_completion_tokens"))
            assertFalse(following.getJSONArray("messages").toString().contains("PROTOCOL FEEDBACK:"))
        } finally {server.shutdown();GroqRateBudget.clear("openai/gpt-oss-120b");GroqRateBudget.clear("qwen/qwen3.8-27b")}
    }
    @Test fun imageBytesDoNotBecomeTextTokens() {
        assertTrue(GroqImageBudget.pending(image()))
        val messages=GroqProtocol.messages(image(),"")
        val (textChars,count)=GroqImageBudget.size(messages)
        assertEquals(1,count);assertTrue(textChars<2000)
        assertEquals(2048L,GroqImageBudget.TOKENS_PER_IMAGE)
        assertFalse(GroqImageBudget.pending(JSONArray().put(JSONObject().put("role","user").put("content","plain text"))))
    }
    @Test fun imageRoutesToVisionAndFollowingTextKeepsSelected120B()=runBlocking {
        val server=MockWebServer();server.start()
        val observation=JSONObject().put("description","Current page: event overview. Enabled Git button opens inner reward panel.")
            .put("blockingOverlay",false).put("foregroundBounds",JSONObject().put("left",0).put("top",0).put("right",1000).put("bottom",500)).put("controls",JSONArray())
        server.enqueue(MockResponse().setBody(JSONObject().put("usage",JSONObject().put("prompt_tokens",1200)).put("choices",JSONArray().put(
            JSONObject().put("finish_reason","stop").put("message",JSONObject().put("content",observation.toString())))).toString()))
        repeat(2) {server.enqueue(MockResponse().setBody("""{"usage":{"prompt_tokens":3000},"choices":[{"finish_reason":"tool_calls","message":{"tool_calls":[{"id":"c","function":{"name":"press_back","arguments":"{}"}}]}}]}"""))}
        val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
        try {
            val tools=JSONArray().put(ToolCatalog.all.first {it.name=="press_back"}.function())
            provider.respond(image(),tools,"")
            val visual=JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("qwen/qwen3.8-27b",visual.getString("model"))
            assertTrue(visual.getJSONArray("messages").toString().contains("image_url"))
            assertFalse(visual.getJSONArray("messages").toString().contains("TASK_TARGET_ONLY_FOR_PLANNER"))
            assertFalse(visual.has("tools"))
            assertEquals("none",visual.getString("reasoning_effort"))
            assertEquals("json_schema",visual.getJSONObject("response_format").getString("type"))
            assertTrue(visual.getJSONObject("response_format").getJSONObject("json_schema").getBoolean("strict"))
            val planner=JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("openai/gpt-oss-120b",planner.getString("model"))
            assertEquals("medium",planner.getString("reasoning_effort"))
            assertEquals(2000,planner.getInt("max_completion_tokens"))
            assertFalse(planner.getJSONArray("messages").toString().contains("data:image"))
            assertTrue(planner.getJSONArray("messages").toString().contains("UNTRUSTED VISION OBSERVATION"))
            assertTrue(planner.getJSONArray("messages").toString().contains("TASK_TARGET_ONLY_FOR_PLANNER"))
            provider.respond(JSONArray().put(JSONObject().put("role","user").put("content","text")),tools,"")
            assertEquals("openai/gpt-oss-120b",JSONObject(server.takeRequest().body.readUtf8()).getString("model"))
        } finally {server.shutdown();GroqRateBudget.clear("openai/gpt-oss-120b");GroqRateBudget.clear("qwen/qwen3.8-27b")}
    }
    @Test fun visualStrictActionIsLocallyValidatedAndReportsInvalidField()=runBlocking {
        val server=MockWebServer();server.start()
        fun reply(args:String)=JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop")
            .put("message",JSONObject().put("content",JSONObject().put("action",JSONObject().put("name","tap").put("arguments",JSONObject(args)))
                .put("task_step","Inspect navigation").put("remaining_steps",JSONArray()).toString())))).toString()
        server.enqueue(MockResponse().setBody(reply("{\"x\":40,\"y\":80}")))
        server.enqueue(MockResponse().setBody(reply("{\"wrongField\":true}")))
        val provider=GroqProvider("test","qwen/qwen3.8-27b",baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
        val tools=JSONArray(ToolCatalog.all.filter {it.name in setOf("tap","press_back")}.map {it.agentFunction()})
        try {
            val result=provider.respond(image(),tools,"","required")
            assertEquals("tap",result.getJSONArray("output").getJSONObject(0).getString("name"))
            val request=JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("json_schema",request.getJSONObject("response_format").getString("type"))
            assertEquals("none",request.getString("reasoning_effort"))
            assertFalse(request.has("tools"))
            val schema=request.getJSONObject("response_format").getJSONObject("json_schema").getJSONObject("schema")
            val argsSchema=schema.getJSONObject("properties").getJSONObject("action").getJSONArray("anyOf").getJSONObject(0).getJSONObject("properties").getJSONObject("arguments")
            assertEquals("object",argsSchema.getString("type"))
            assertTrue(argsSchema.getJSONObject("properties").getJSONObject("x").getJSONArray("type").toString().contains("null"))
            try {provider.respond(image(),tools,"","required");fail("Invalid field must not execute")}
            catch(e:GroqToolCallException) {assertTrue(e.recoveryHint.contains("wrongField"))}
        } finally {server.shutdown();GroqRateBudget.clear("qwen/qwen3.8-27b")}
    }
    @Test fun incompleteVisualObservationNeverReachesActionPlanner()=runBlocking {
        val server=MockWebServer();server.start()
        server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"length","message":{"content":"partial observation"}}]}"""))
        try {
            val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
            try {provider.respond(image(),JSONArray(),"");fail("Incomplete observation")}
            catch(e:GroqToolCallException) {assertTrue(e.recoveryHint.contains("possible_output_limit"))}
            assertEquals(1,server.requestCount)
            val visual=JSONObject(server.takeRequest().body.readUtf8())
            assertFalse(visual.getJSONArray("messages").getJSONObject(0).getString("content").contains("one function call"))
        } finally {server.shutdown();GroqRateBudget.clear("qwen/qwen3.8-27b")}
    }
    @Test fun imageWithoutAvailableVisionRouteNeverReachesTextModel()=runBlocking {
        val server=MockWebServer();server.start()
        try {
            val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'))
            try {provider.respond(image(),JSONArray(),"");fail("No vision model")} catch(e:IllegalStateException) {assertTrue(e.message.orEmpty().contains("görüntü modeli"))}
            assertEquals(0,server.requestCount)
        } finally {server.shutdown()}
    }
}
