package com.universal.agent

import com.universal.agent.core.*
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RemotePlanTest {
    @Test fun directGroqUsesOneTextOnlyCallAndChecksEveryAction() = runBlocking {
        val command = "Kablosuz açık mı kontrol et"
        val fakeKey = "gsk_" + "x".repeat(17)
        var count = 0
        var status = 200
        var text = """{"steps":["WIFI_STATUS"]}"""
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            count++
            val request = chain.request()
            assertEquals("https://api.groq.com/openai/v1/chat/completions", request.url.toString())
            assertEquals("Bearer $fakeKey", request.header("Authorization"))
            val body = JSONObject(Buffer().apply { request.body!!.writeTo(this) }.readUtf8())
            assertEquals("openai/gpt-oss-20b", body.getString("model"))
            assertEquals(2, body.getJSONArray("messages").length())
            assertEquals(command,body.getJSONArray("messages").getJSONObject(1).getString("content"))
            assertFalse(body.has("tools") || body.toString().contains(fakeKey))
            val msg = JSONObject().put("role","assistant").put("content",text)
            val choice = JSONObject().put("finish_reason","stop").put("message",msg)
            val payload = JSONObject().put("choices",org.json.JSONArray().put(choice)).toString()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("test")
                .body(payload.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val planner = RemotePlan(client)
        assertEquals(listOf(LightPlan.suggestion("WIFI_STATUS")),planner.groq(fakeKey,command))
        text = """{"steps":["HOME","TAP"]}"""
        assertTrue(runCatching {planner.groq(fakeKey,command)}.isFailure)
        status = 429
        assertTrue(runCatching {planner.groq(fakeKey,command)}.exceptionOrNull()?.message?.contains("Groq") == true)
        assertTrue(runCatching {planner.groq("other-key",command)}.isFailure)
        assertTrue(runCatching {planner.groq(fakeKey,"Şifrem")}.isFailure)
        assertEquals(3,count)
    }

    private val key = "b".repeat(64)
    private val link = RemotePlan.link("https://planner.example", key)

    @Test fun onlySendPlainNonSensitiveTextToPairedServer() {
        assertTrue(RemotePlan.eligible("Telefonun ses menüsü nerede?"))
        listOf("MHRS numaram","Şifrem şu","Tahlillerimi göster","https://example.com","mail@example.org",
            "Kartım nerede","Kodum 4567","hey\nHOME","A".repeat(241),"Bunu gönder","Chrome'u açma")
            .forEach { assertFalse(it,RemotePlan.eligible(it)) }
        listOf("http://example.org","https://example.com/path","https://a:b@example.org","https://ex.org?q=q")
            .forEach { assertTrue(runCatching {RemotePlan.link(it,key)}.isFailure) }
        assertFalse(link.toString().contains(key))
    }

    @Test fun validatesTheEntirePlanBeforeDoingAnything() {
        assertEquals(2,RemotePlan.decode("""{"steps":["SOUND","HOME"]}""").size)
        assertTrue(RemotePlan.decode("""{"steps":[]}""").isEmpty())
        listOf("""{"steps":["HOME","URL"]}""","""{"steps":["HOME","HOME"]}""",
            """{"steps":["HOME","WIFI","APPS","SOUND"]}""","""{"steps":[{"id":"HOME"}]}""",
            """{"steps":["WIFI"],"text":"buy"}""","""{"error":"oops"}""")
            .forEach { assertTrue(it,runCatching { RemotePlan.decode(it) }.isFailure) }
    }

    @Test fun transportSendsOnlyCommandAndRejectsUntrustedReplies() = runBlocking {
        var requests = 0
        var result = """{"steps":["DISPLAY"]}"""
        var status = 200
        val sut = RemotePlan(OkHttpClient.Builder().addInterceptor { chain ->
            val req=chain.request()
            requests++
            assertEquals("Bearer $key",req.header("Authorization"))
            assertEquals("https://planner.example/.netlify/functions/orbit-plan",req.url.toString())
            val data=JSONObject(Buffer().apply {req.body!!.writeTo(this)}.readUtf8())
            assertEquals(1,data.length())
            assertEquals("Ekran menüsünü istiyorum",data.getString("command"))
            Response.Builder().request(req).code(status).protocol(Protocol.HTTP_1_1).message("Fixture")
                .body(result.toResponseBody("application/json".toMediaType())).build()
        }.build())
        suspend fun ask() = sut.request(link,"Ekran menüsünü istiyorum")
        assertEquals(listOf(LightStep.Settings("display")),ask())
        status=429
        assertTrue(runCatching{ask()}.exceptionOrNull()?.message?.contains("istek sınırına") == true)
        status=200
        result=" ".repeat(4096) + result
        assertTrue(runCatching{ask()}.isFailure)
        assertTrue(runCatching{sut.request(link,"parola")}.isFailure)
        assertEquals(3,requests)
    }
}
