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

    @Test fun newPhrasingUsesDirectSemanticPlanWithoutLooseningActionValidation() = runBlocking {
        val cases = linkedMapOf<String, String?>(
            "Çalan parçayı çok zor duyuyorum biraz daha belirgin olsun" to "MEDIA_UP",
            "Müzik ne kadar yükselebiliyorsa o kadar yükselsin" to "MEDIA_MAX",
            "Arandığımda çalan zil daha yüksek olsun" to "RING_UP",
            "Ekran loş kaldı biraz daha aydınlık olsun" to "BRIGHTNESS_UP",
            "Telefon çok karanlık kaldı biraz daha aydınlık olsa iyi olur" to "BRIGHTNESS_UP",
            "Kızım aradığında duymuyorum zil daha güçlü çalsın" to "RING_UP",
            "Videonun sesini duymakta zorlanıyorum biraz yükselsin" to "MEDIA_UP",
            "Ekranı göremiyorum" to null,
            "Yazılar çok küçük kaldı" to "FONT_UP"
        )
        val seen = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val body = JSONObject(Buffer().apply { req.body!!.writeTo(this) }.readUtf8())
            val messages = body.getJSONArray("messages")
            val goal = messages.getJSONObject(1).getString("content")
            seen += goal
            assertTrue(messages.getJSONObject(0).getString("content").contains("BRIGHTNESS_UP"))
            assertFalse(body.has("tools"))
            val codes = org.json.JSONArray()
            cases.getValue(goal)?.let { codes.put(it) }
            val text = JSONObject().put("steps", codes).toString()
            val msg = JSONObject().put("role", "assistant").put("content", text)
            val choice = JSONObject().put("finish_reason", "stop").put("message", msg)
            val payload = JSONObject().put("choices", org.json.JSONArray().put(choice)).toString()
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("fixture")
                .body(payload.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val fakeKey = "gsk_" + "x".repeat(17)
        for ((goal, code) in cases) {
            assertNull(goal, LightPlan.parse(goal))
            assertEquals(goal, com.universal.agent.ui.TaskRouting.Route.TEXT_PLAN,
                com.universal.agent.ui.TaskRouting.choose(goal, plannerReady = true, agentReady = true, directGroq = true))
            val route = TaskRouter.resolve(goal, null, null, false, true, false, false, true)
            assertTrue(goal, route.askPlanner)
            assertFalse(goal, route.usesCloud)
            val result = RemotePlan(client).groq(fakeKey, goal)
            if (code == null) {
                assertTrue(goal, result.isEmpty())
                continue
            }
            assertEquals(listOf(LightStep.Local(LocalAction.valueOf(code))), result)
            assertTrue(LightPlan.preview(result.single()).isNotBlank())
            assertTrue(runCatching { RemotePlan.decode("""{"steps":["$code"]}""") }.isFailure)
        }
        assertEquals(cases.keys.toList(), seen)
        for (plan in listOf("""{"steps":["MEDIA_MAX","HOME"]}""", """{"steps":["BRIGHTNESS_UP"],"value":90}""",
            """{"steps":["AUTO_BRIGHTNESS_OFF"]}""", """{"steps":["TAP"]}""")) {
            assertTrue(plan, runCatching { RemotePlan.decode(plan, directAdjustments = true) }.isFailure)
        }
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
