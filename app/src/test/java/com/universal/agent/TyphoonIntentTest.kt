package com.universal.agent

import com.universal.agent.core.GroqIntent
import com.universal.agent.core.RemotePlan
import com.universal.agent.core.RemotePlanUnavailable
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TyphoonIntentTest {
    @Test fun invalidFullToolIsNotRunAndNarrowsToOneAppCategoryRetry() = runBlocking {
        var calls = 0
        var notices = 0
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val sent = JSONObject(Buffer().apply {request.body!!.writeTo(this)}.readUtf8())
            val tools = sent.getJSONArray("tools")
            val codes = tools.getJSONObject(0).getJSONObject("function").getJSONObject("parameters")
                .getJSONObject("properties").getJSONObject("intent").getJSONArray("enum").toString()
            assertTrue(codes.contains("\"WIFI_STATUS\"") == (calls == 0))
            val tool = if(calls++ == 0) "open_stopwatch" else "select_intent"
            val function = JSONObject().put("name",tool).put("arguments",JSONObject().put("intent","TRY_CLOCK").toString())
            val call = JSONObject().put("type","function").put("function",function)
            val msg = JSONObject().put("role","assistant").put("tool_calls",JSONArray().put(call))
            val choice = JSONObject().put("finish_reason","tool_calls").put("message",msg)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(JSONObject().put("choices",JSONArray().put(choice)).toString().toResponseBody("application/json".toMediaType())).build()
        }.build()
        val intent = RemotePlan(http).groq("typhoon-mock.key","Please find the stopwatch controls",typhoon=true) {notices++}
        assertEquals(GroqIntent.TRY_CLOCK,intent)
        assertEquals(2,calls)
        assertEquals(1,notices)
    }

    @Test fun acceptsOneWhitelistedIntentAndRejectsOutOfScopeNativeTools() = runBlocking {
        var toolName = "select_intent"
        var intent = "TRY_CLOCK"
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("https://api.opentyphoon.ai/v1/chat/completions",request.url.toString())
            val sent = JSONObject(Buffer().apply {request.body!!.writeTo(this)}.readUtf8())
            assertEquals("select_intent",sent.getJSONArray("tools").getJSONObject(0).getJSONObject("function").getString("name"))
            assertFalse(sent.has("response_format"))
            val function=JSONObject().put("name",toolName).put("arguments",JSONObject().put("intent",intent).toString())
            val call=JSONObject().put("type","function").put("function",function)
            val choice=JSONObject().put("finish_reason","tool_calls")
                .put("message",JSONObject().put("role","assistant").put("tool_calls",JSONArray().put(call)))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(JSONObject().put("choices",JSONArray().put(choice)).toString().toResponseBody("application/json".toMediaType())).build()
        }.build()
        val planner=RemotePlan(http)
        suspend fun request() = planner.groq("typhoon-mock.key","Please find the stopwatch controls",targetOnly=true,typhoon=true)
        assertEquals(GroqIntent.TRY_CLOCK,request())
        toolName="open_settings"
        assertTrue(runCatching { request() }.exceptionOrNull() is RemotePlanUnavailable)
        toolName="select_intent"
        intent="WIFI_STATUS"
        assertTrue(runCatching { request() }.exceptionOrNull() is RemotePlanUnavailable)
    }
}
