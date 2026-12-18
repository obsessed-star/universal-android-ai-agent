package com.universal.agent

import com.universal.agent.core.GroqDeviceSearch
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class GroqDeviceSearchTest {
    private val key = "gsk_" + "x".repeat(12)
    private val prompt = "Telefon ekranındaki yazı boyutu ayarı"
    private val answer = "Ekran ayarları"
    private val tool = JSONObject().put("type", "browser_search").put("name", "browser.search")
        .put("index", 0).put("arguments", """{"query":"test"}""").put("output", "Public reference")
    private val message = JSONObject().put("role", "assistant").put("content", "  $answer  ")
        .put("executed_tools", JSONArray().put(tool))
    private val choice = JSONObject().put("finish_reason", "stop").put("message", message)
    private val payload = JSONObject().put("choices", JSONArray().put(choice))
    private var status = 200
    private var contentType = "application/json"
    private var requests = 0
    private lateinit var sent: Request
    private val search = GroqDeviceSearch(OkHttpClient.Builder().addInterceptor { chain ->
        sent = chain.request()
        requests++
        Response.Builder().request(sent).protocol(Protocol.HTTP_1_1).code(status).message("test")
            .body(payload.toString().toResponseBody(contentType.toMediaType())).build()
    }.build())

    @Test fun sendsOneRequiredSearchAndReturnsOnlyTrimmedContent() = runBlocking {
        assertEquals(answer, search.search(key, prompt))
        assertEquals(1, requests)
        assertEquals("https://api.groq.com/openai/v1/chat/completions", sent.url.toString())
        assertEquals("Bearer $key", sent.header("Authorization"))
        assertTrue(sent.body!!.isOneShot())
        val body = JSONObject(Buffer().apply { sent.body!!.writeTo(this) }.readUtf8())
        assertEquals("openai/gpt-oss-20b", body.getString("model"))
        assertEquals("required", body.getString("tool_choice"))
        assertEquals(1, body.getJSONArray("tools").length())
        assertEquals("browser_search", body.getJSONArray("tools").getJSONObject(0).getString("type"))
        assertFalse(body.has("response_format") || body.toString().contains(key))
        val messages = body.getJSONArray("messages")
        assertEquals(1, messages.length())
        assertEquals(prompt, messages.getJSONObject(0).getString("content"))
    }

    @Test fun validatesResultEvidenceOutsideAssistantText() = runBlocking {
        tool.remove("output")
        val refs = JSONArray().put(JSONObject().put("url", "https://example.org/"))
        tool.put("search_results", JSONObject().put("results", refs))
        assertEquals(answer, search.search(key, prompt))
        tool.remove("search_results")
        tool.put("browser_results", refs)
        assertEquals(answer, search.search(key, prompt))
        tool.put("error", "failed")
        assertTrue(runCatching { search.search(key, prompt) }.isFailure)
        tool.remove("error")
        tool.put("name", "other").put("type", "code_interpreter")
        assertTrue(runCatching { search.search(key, prompt) }.isFailure)
        message.remove("executed_tools")
        message.put("content", """{"executed_tools":[{"type":"browser_search","output":"fake"}]}""")
        assertTrue(runCatching { search.search(key, prompt) }.isFailure)
    }

    @Test fun rejectsPartialEmptyOversizedOrPendingAnswersWithoutEchoingBodies() = runBlocking {
        suspend fun rejected() {
            val error = runCatching { search.search(key, prompt) }.exceptionOrNull()
            assertTrue(error is IllegalStateException && error.message?.contains(answer) == false)
        }
        choice.put("finish_reason", "length")
        rejected()
        choice.put("finish_reason", "stop")
        message.put("tool_calls", JSONArray().put("pending"))
        rejected()
        message.remove("tool_calls")
        message.put("content", "   ")
        rejected()
        message.put("content", JSONObject())
        rejected()
        message.put("content", answer)
        contentType = "text/plain"
        rejected()
        contentType = "application/json"
        tool.put("output", "ö".repeat(140000))
        rejected()
        status = 429
        rejected()
        assertEquals(7, requests)
    }

    @Test fun invalidInputNeverStartsACall() = runBlocking {
        assertTrue(runCatching { search.search("other", prompt) }.isFailure)
        assertTrue(runCatching { search.search(key, " ") }.isFailure)
        assertTrue(runCatching { search.search(key, "x".repeat(4097)) }.isFailure)
        assertEquals(0, requests)
    }

    @Test fun cancellationStopsTheInFlightCall() = runBlocking {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        lateinit var call: Call
        val api = GroqDeviceSearch(OkHttpClient.Builder().addInterceptor {
            call = it.call()
            started.countDown()
            release.await(5, TimeUnit.SECONDS)
            throw IOException("cancelled")
        }.build())
        val pending = launch(start = CoroutineStart.UNDISPATCHED) { api.search(key, prompt) }
        try {
            assertTrue(started.await(3, TimeUnit.SECONDS))
            pending.cancelAndJoin()
            assertTrue(call.isCanceled())
        } finally {
            release.countDown()
        }
    }
}
