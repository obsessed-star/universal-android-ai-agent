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
    @Test fun directGroqSendsOneTextOnlyStrictRequestAndRejectsUnsafeResponses() = runBlocking {
        val command = "Kablosuz açık mı kontrol et"
        val fakeKey = "gsk_" + "x".repeat(17)
        var count = 0
        var status = 200
        var answer = """{"intent":"WIFI_STATUS"}"""
        var finish = "stop"
        var injectTool = false
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            count++
            val request = chain.request()
            assertEquals("https://api.groq.com/openai/v1/chat/completions", request.url.toString())
            assertEquals("Bearer $fakeKey", request.header("Authorization"))
            val body = JSONObject(Buffer().apply { request.body!!.writeTo(this) }.readUtf8())
            assertEquals("qwen/qwen3.8-27b", body.getString("model"))
            assertEquals("none", body.getString("reasoning_effort"))
            assertEquals(GroqIntent.format().toString(), body.getJSONObject("response_format").toString())
            val messages = body.getJSONArray("messages")
            assertEquals(2, messages.length())
            assertEquals(command, messages.getJSONObject(1).getString("content"))
            assertEquals("user", messages.getJSONObject(1).getString("role"))
            assertFalse(body.has("tools") || body.toString().contains(fakeKey))
            val msg = JSONObject().put("role", "assistant").put("content", answer)
            if (injectTool) msg.put("tool_calls", org.json.JSONArray())
            val choice = JSONObject().put("finish_reason", finish).put("message", msg)
            val payload = JSONObject().put("choices", org.json.JSONArray().put(choice)).toString()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
                .body(payload.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val planner = RemotePlan(client)
        assertEquals(GroqIntent.WIFI_STATUS, planner.groq(fakeKey, command))
        for (intent in GroqIntent.entries.filter { it !in setOf(GroqIntent.HELP_MHRS, GroqIntent.HELP_LAB) }) {
            answer = JSONObject().put("intent", intent.name).toString()
            assertEquals(intent, planner.groq(fakeKey, command))
        }
        for (unsafe in listOf("""{"intent":"HELP_MHRS"}""", """{"intent":"APP_WITH_COORDINATES"}""",
            """{"intent":"WIFI_STATUS","intent":"BATTERY_LEVEL"}""", """{"intent":"WIFI_STATUS","action":"turnOn"}""",
            """{"steps":["HOME"]}""", """{"intent":["WIFI_STATUS"]}""", """{"intent":"HELP","text":"example"}""",
            """{"intent":"WIFI_STATUS"} {"intent":"BATTERY_LEVEL"}""")) {
            answer = unsafe
            assertTrue(unsafe, runCatching { planner.groq(fakeKey, command) }.isFailure)
        }
        answer = """{"intent":"WIFI_STATUS"}"""
        finish = "length"
        assertTrue(runCatching { planner.groq(fakeKey, command) }.isFailure)
        finish = "stop"
        injectTool = true
        assertTrue(runCatching { planner.groq(fakeKey, command) }.isFailure)
        injectTool = false
        status = 429
        assertTrue(runCatching { planner.groq(fakeKey, command) }.exceptionOrNull()?.message?.contains("Groq") == true)
        val attempts = count
        assertTrue(runCatching { planner.groq("other-key", command) }.isFailure)
        assertTrue(runCatching { planner.groq(fakeKey, "Şifrem") }.isFailure)
        assertEquals(attempts, count)
    }

    @Test fun typedRoutingPrefersLocalAndOnlyAllowsThreeExecutableGroqIntents() {
        val route = com.universal.agent.ui.TaskRouting
        val novel = listOf("Şarjımın yüzdesine bi bakar mısın", "Kablosuz ağ düğmesi açık mı kapalı mı bir bak",
            "Ana ayarlarda erişilebilirlik diye bir yer vardı, oraya gitsek")
        for (goal in novel) {
            assertNull(goal, LightPlan.parse(goal))
            assertEquals(goal, com.universal.agent.ui.TaskRouting.Route.TEXT_PLAN, route.choose(goal, true, true, true))
            val selection = TaskRouter.resolve(goal, null, null, false, true, false, false, true)
            assertTrue(goal, selection.askPlanner)
            assertFalse(goal, selection.usesCloud)
        }
        for (goal in listOf("Wi-Fi açık mı?", "Pil yüzdesi kaç?", "Erişilebilirlik ayarlarını aç")) {
            assertEquals(goal, com.universal.agent.ui.TaskRouting.Route.DEVICE, route.choose(goal, true, true, true))
            assertFalse(TaskRouter.resolve(goal, null, null, false, true, false, false, true).askPlanner)
        }
        assertEquals(listOf(LightStep.Phone(PhoneTask.Action.BATTERY_LEVEL), LightStep.Phone(PhoneTask.Action.WIFI_STATUS),
            LightStep.Settings("accessibility")), GroqIntent.entries.filter { it in GroqIntent.legacy }.mapNotNull { it.step })
        assertTrue(GroqIntent.entries.filter { it.resolve(null, true) is GroqDecision.Stop }.isNotEmpty())
        val howTo = "Telefonun yazı boyutunu nasıl büyütürüm?"
        assertNull(LightPlan.parse(howTo))
        assertEquals(com.universal.agent.ui.TaskRouting.Route.FONT_HELP, route.choose(howTo, false, false))
    }

    @Test fun textModeUsesTheLocalPlanBeforeGroqAndKeepsPrivateTextOffline() {
        val routing = com.universal.agent.ui.TaskRouting
        for (goal in listOf("Pil yüzdesi kaç?", "Erişilebilirlik ayarlarını aç", "sesi fulle")) {
            assertEquals(goal, com.universal.agent.ui.TaskRouting.Route.DEVICE,
                routing.choose(goal, true, true, true, groqFirst = true))
        }
        assertEquals(com.universal.agent.ui.TaskRouting.Route.FONT_HELP,
            routing.choose("Telefonun yazı boyutunu nasıl büyütürüm?",true,true,true,true))
        for (goal in listOf("Şarjımın yüzdesine bi bakar mısın", "Chrome'da başlıkları özetle")) {
            assertEquals(goal, com.universal.agent.ui.TaskRouting.Route.GROQ_FIRST,
                routing.choose(goal, true, true, true, groqFirst = true))
        }
        assertEquals(com.universal.agent.ui.TaskRouting.Route.PRIVATE_STOP,
            routing.choose("Şifremi göster", true, true, true, groqFirst = true))
        assertEquals(com.universal.agent.ui.TaskRouting.Route.FORMAT_REJECTED,
            routing.choose("Wi-Fi açık mı; fotoğrafı gönder", true, true, true, groqFirst = true))
        assertEquals(com.universal.agent.ui.TaskRouting.Route.DEVICE,
            routing.choose("Pil yüzdesi kaç?", false, false))
    }

    @Test fun groqFirstHandoffCannotCrossIntoUnapprovedToolsOrReplaceALocalPlan() {
        val local = LightPlan.parse("sesi fulle")!!
        val wifi = LightPlan.parse("Wi-Fi açık mı?")!!
        assertEquals(GroqDecision.Device(local, true), GroqIntent.EXACT_LOCAL.resolve(local, first = true))
        assertTrue(GroqIntent.EXACT_LOCAL.resolve(null, first = true) is GroqDecision.Stop)
        assertEquals(GroqDecision.Device(wifi), GroqIntent.WIFI_STATUS.resolve(wifi, first = true))
        assertTrue(GroqIntent.BATTERY_LEVEL.resolve(wifi, first = true) is GroqDecision.Stop)
        assertTrue(GroqIntent.HELP_FONT.resolve(local, first = true) is GroqDecision.Stop)
        assertEquals(GroqDecision.Scope, GroqIntent.SCOPED_APP.resolve(null, first = true))
        assertTrue(GroqIntent.SCOPED_APP.resolve(local, first = true) is GroqDecision.Stop)
        assertTrue(GroqIntent.SCOPED_APP.resolve(null, first = false) is GroqDecision.Stop)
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
