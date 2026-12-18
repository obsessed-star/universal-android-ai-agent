package com.universal.agent

import com.universal.agent.grok.ClaudeProvider
import com.universal.agent.tools.ToolCatalog
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ClaudeProviderTest {
    private val tool get() = ToolCatalog.all.first { it.name == "get_device_info" }.function()
    private fun user(s: String) = JSONArray().put(JSONObject().put("role", "user").put("content", s))

    @Test fun nativeMessagesProtocolMapsToolsAndReceipts() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setBody("""{"stop_reason":"tool_use","content":[{"type":"tool_use","id":"toolu_1","name":"get_device_info","input":{}}]}"""))
            var requests = 0
            val claude = ClaudeProvider("sk-ant-test", beforeRequest = { requests++ },
                baseUrl = server.url("/v1").toString().trimEnd('/'))
            val input = user("Synthetic test only")
            val result = claude.respond(input, JSONArray().put(tool), "Return one function.",
                JSONObject().put("type", "function").put("name", "get_device_info"))
            val request = server.takeRequest()
            assertEquals("/v1/messages", request.path)
            assertEquals("sk-ant-test", request.getHeader("x-api-key"))
            assertEquals("2023-06-01", request.getHeader("anthropic-version"))
            assertNull(request.getHeader("Authorization"))
            val body = JSONObject(request.body.readUtf8())
            assertEquals(ClaudeProvider.MODEL, body.getString("model"))
            assertEquals("get_device_info", body.getJSONArray("tools").getJSONObject(0).getString("name"))
            assertTrue(body.getJSONArray("tools").getJSONObject(0).has("input_schema"))
            assertEquals("tool", body.getJSONObject("tool_choice").getString("type"))
            assertTrue(body.getJSONObject("tool_choice").getBoolean("disable_parallel_tool_use"))
            assertTrue(body.getString("system").startsWith("Return one function."))
            val call = result.getJSONArray("output").getJSONObject(0)
            assertEquals("function_call", call.getString("type"))
            assertEquals("toolu_1", call.getString("call_id"))

            input.put(call).put(JSONObject().put("type", "function_call_output").put("call_id", "toolu_1").put("output", "{\"ok\":true}"))
            server.enqueue(MockResponse().setBody("""{"stop_reason":"end_turn","content":[{"type":"text","text":"Done"}]}"""))
            val complete = claude.respond(input, JSONArray().put(tool), "Continue")
            assertEquals("Done", complete.getJSONArray("output").getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("text"))
            val messages = JSONObject(server.takeRequest().body.readUtf8()).getJSONArray("messages")
            val receipt = messages.getJSONObject(2).getJSONArray("content").getJSONObject(0)
            assertEquals("tool_result", receipt.getString("type"))
            assertEquals("toolu_1", receipt.getString("tool_use_id"))
            assertEquals(2, requests)
        }
    }

    @Test fun textPlannerOnlySendsTextAndNeverExposesErrorBody() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val claude = ClaudeProvider("sk-ant-test", baseUrl = server.url("/v1").toString().trimEnd('/'))
            server.enqueue(MockResponse().setBody("""{"stop_reason":"end_turn","content":[{"type":"text","text":"setting"}]}"""))
            assertEquals("setting", claude.completeText("Synthetic text", "Reply with a label."))
            val request = JSONObject(server.takeRequest().body.readUtf8())
            assertFalse(request.has("tools"))
            assertEquals("Synthetic text", request.getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("text"))
            server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"private error body"}}"""))
            val failure = runCatching { claude.completeText("Synthetic text", "Reply with a label.") }.exceptionOrNull()
            assertEquals("Claude rejected the saved API key (401).", failure?.message)
        }
    }
}
