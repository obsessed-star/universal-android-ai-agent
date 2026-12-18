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
    @org.junit.Test fun inferredAppIsOnlyAnApprovedSuggestion() {
        val goal = "I need the scientific keypad"
        val hint = com.universal.agent.core.GroqAppHint.CALCULATOR
        assertEquals(GroqDecision.ScopeHint(hint),GroqIntent.decode("""{"intent":"TRY_CALCULATOR"}""").resolve(null,true,goal))
        assertTrue(GroqIntent.TRY_CALCULATOR.resolve(null,true,"Delete my calculation history") is GroqDecision.Stop)
        assertTrue(GroqIntent.TRY_CALCULATOR.resolve(null,false,goal) is GroqDecision.Stop)
        val calculator=com.universal.agent.ui.AppScope.Target("com.google.android.calculator","Calculator")
        assertEquals(GroqDecision.ScopeHint(hint),
            GroqIntent.CLARIFY.resolve(null,true,"I would like to see the sine and cosine keys"))
        assertEquals(com.universal.agent.ui.AppScope.Resolution.Clear(calculator),
            com.universal.agent.ui.AppScope.resolve("I would like to see the sine and cosine keys",listOf(calculator)))
        val chrome=com.universal.agent.ui.AppScope.Target("com.android.chrome","Chrome")
        assertEquals(com.universal.agent.ui.AppScope.Resolution.Clear(calculator),
            com.universal.agent.ui.AppScope.resolve(goal,listOf(calculator,chrome),hint))
        assertEquals(com.universal.agent.ui.AppScope.Resolution.Clear(chrome),
            com.universal.agent.ui.AppScope.resolve("Open a menu in Chrome",listOf(calculator,chrome),hint))
        assertEquals(com.universal.agent.ui.AppScope.Resolution.Choose(emptyList()),
            com.universal.agent.ui.AppScope.resolve(goal,listOf(chrome),hint))
    }
    @org.junit.Test fun unmappedReadOnlyAppMenuCanOfferGroqWithoutOverridingStops() {
        val goal = "In Calculator, open the scientific keypad"
        org.junit.Assert.assertEquals(GroqDecision.Scope, GroqIntent.UNSUPPORTED.resolve(null, true, goal))
        for (fresh in listOf("Bir baktiginda hangi tuslar var hesap makinesinde", "Can you help me find where the clock keeps the world time")) {
            org.junit.Assert.assertEquals(fresh, GroqDecision.Scope, GroqIntent.UNSUPPORTED.resolve(null,true,fresh))
        }
        org.junit.Assert.assertTrue(GroqIntent.BLOCKED.resolve(null,true,goal) is GroqDecision.Stop)
        org.junit.Assert.assertTrue(GroqIntent.NO_BUILT_IN_MATCH.resolve(null,true,"Delete the history in Calculator") is GroqDecision.Stop)
        org.junit.Assert.assertEquals(GroqDecision.Scope, GroqIntent.UNSUPPORTED.resolve(null, true, "Hesap Makinesi'nde bilimsel tus takimini ac"))
        org.junit.Assert.assertTrue(GroqIntent.UNSUPPORTED.resolve(null, true, "Chrome'da sifreleri goster") is GroqDecision.Stop)
        for (bad in listOf("In Chrome, open the passwords page", "In Calculator, open the menu and delete history",
                "In Calculator, do not open the scientific keypad", "In Settings, open the account permissions page")) {
            org.junit.Assert.assertTrue(bad, GroqIntent.UNSUPPORTED.resolve(null, true, bad) is GroqDecision.Stop)
        }
        org.junit.Assert.assertTrue(GroqIntent.UNSUPPORTED.resolve(null, false, goal) is GroqDecision.Stop)
        org.junit.Assert.assertEquals(GroqDecision.ScopeHint(com.universal.agent.core.GroqAppHint.CALCULATOR), GroqIntent.CLARIFY.resolve(null, true, goal))
    }
    @Test fun filteredGroqPickersCannotSwapTypesOrPickAnActualFile() {
        val audio="Telefonun icinden ses dosyasi secebilecegim Android secicisini getir."
        assertEquals(FilteredFilePicker.Kind.AUDIO,FilteredFilePicker.requestedKind(audio))
        assertEquals(GroqDecision.Device(listOf(checkNotNull(GroqIntent.PICK_AUDIO.step))),
            GroqIntent.PICK_AUDIO.resolve(null,true,audio))
        for(intent in listOf(GroqIntent.PICK_PDF,GroqIntent.PICK_IMAGE,GroqIntent.PICK_VIDEO))
            assertTrue(intent.resolve(null,true,audio) is GroqDecision.Stop)
        assertNull(FilteredFilePicker.requestedKind("PDF ve video secme ekranini ac"))
        assertNull(FilteredFilePicker.requestedKind("Bir ses dosyasi cal"))
        assertNull(VerifiedPhrases.fact(audio,listOf(checkNotNull(GroqIntent.PICK_AUDIO.step))))
    }
    @Test fun alarmAndDisplayFactsCannotChangeSettingsOrCreatePhraseShortcuts() {
        val queries=mapOf(
            GroqIntent.NEXT_ALARM_STATUS to "Telefonda kurulmus alarmlardan ilk calacak olani ne zaman acaba?",
            GroqIntent.MEDIA_MUTE_STATUS to "Video ve muziklerin sesi telefon tarafindan sessize alinmis olabilir mi bir bakar misin?",
            GroqIntent.BRIGHTNESS_LEVEL_STATUS to "Ekran su an hangi parlaklik kademesinde bir kontrol eder misin?",
            GroqIntent.SCREEN_ORIENTATION to "Telefon ekrani su anda enine mi boyuna mi duruyor bana soyle.",
            GroqIntent.LOCATION_STATUS to "Androidin konum servislerinin ana dugmesi su anda acik mi bir bakar misin?"
        )
        for((intent,goal)in queries){
            assertEquals(goal,com.universal.agent.ui.TaskRouting.Route.GROQ_FIRST,
                com.universal.agent.ui.TaskRouting.choose(goal,true,true,true,true))
            val plan=listOf(checkNotNull(intent.step) as LightStep.Phone)
            assertEquals(GroqDecision.Device(plan),intent.resolve(null,true,goal))
            assertNull(VerifiedPhrases.fact(goal,plan))
        }
        assertFalse(RemotePlan.eligible("Konumumu ve ev adresimi soyle."))
    }
    @Test fun connectionMeteringIsNotAQuotaOrASettingChange() {
        assertEquals("Android reports no active network connection",ConnectionStatus.meteredLabel(false,null))
        assertNull(ConnectionStatus.meteredLabel(true,null))
        assertEquals("Android treats this connection as metered",ConnectionStatus.meteredLabel(true,false))
        assertEquals("Android treats this connection as unmetered",ConnectionStatus.meteredLabel(true,true))
        val goal="Kullandigim interneti telefon kisitli yani kotali bir baglanti olarak mi goruyor?"
        assertEquals(com.universal.agent.ui.TaskRouting.Route.GROQ_FIRST,
            com.universal.agent.ui.TaskRouting.choose(goal,true,true,true,true))
        assertEquals(PhoneTask.Action.METERED_NETWORK,PhoneTask.spellingFallback("Baglanti kotali mi?"))
        assertNull(PhoneTask.spellingFallback("Baglanti kotali mi ve ayari degistir"))
        val read=LightStep.Phone(PhoneTask.Action.METERED_NETWORK)
        assertEquals(GroqDecision.Device(listOf(read)),GroqIntent.METERED_NETWORK.resolve(null,true,goal))
        assertNull(VerifiedPhrases.fact(goal,listOf(read)))
    }

    @Test fun newReadOnlyDeviceAnswersResolveToOneActionWithoutPhraseMemory() {
        val fixtures = listOf(
            Triple(GroqIntent.MEDIA_VOLUME_STATUS, PhoneTask.Action.MEDIA_VOLUME_STATUS,
                "Video izlerken kullandigim ses kademesi su an kacta acaba?"),
            Triple(GroqIntent.FONT_SCALE_STATUS, PhoneTask.Action.FONT_SCALE_STATUS,
                "Telefonun genel yazilari icin mevcut buyukluk yuzdesi nedir?"),
            Triple(GroqIntent.CLOCK_FORMAT, PhoneTask.Action.CLOCK_FORMAT,
                "Telefon saati sabah aksam seklinde mi yoksa yirmi dort saat olarak mi gosteriyor?"),
            Triple(GroqIntent.NIGHT_THEME_STATUS, PhoneTask.Action.NIGHT_THEME_STATUS,
                "Uygulamalarin geneline uygulanan telefonun koyu gorunumu su anda etkin mi?"),
            Triple(GroqIntent.STORAGE_TOTAL, PhoneTask.Action.STORAGE_TOTAL,
                "Bos yeri degil telefonun dahili depolamasinin tamaminda kac gigabayt var?")
        )
        for ((intent, action, goal) in fixtures) {
            assertEquals(goal,com.universal.agent.ui.TaskRouting.Route.GROQ_FIRST,
                com.universal.agent.ui.TaskRouting.choose(goal,true,true,true,true))
            val steps = listOf(LightStep.Phone(action))
            assertEquals(GroqDecision.Device(steps),intent.resolve(null,true,goal))
            assertTrue(LightPlan.preview(steps.single()).isNotBlank())
            assertNull(VerifiedPhrases.fact(goal,steps))
            assertTrue(intent.resolve(listOf(LightStep.Phone(PhoneTask.Action.BATTERY_LEVEL)),true,goal) is GroqDecision.Stop)
        }
    }

    @Test fun knownGroqFormatFailureRetriesOnceWithoutAcceptingExtraFields() = runBlocking {
        val formats = mutableListOf<String>()
        var retries = 0
        var unsafe = false
        val planner = RemotePlan(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = JSONObject(Buffer().apply { request.body!!.writeTo(this) }.readUtf8())
            val format = body.getJSONObject("response_format").getString("type")
            formats.add(format)
            val reply = if(format == "json_schema") {
                """{"error":{"code":"json_validate_failed","failed_generation":"ignored"}}"""
            } else {
                val text = if(unsafe) """{"intent":"NO_BUILT_IN_MATCH","package":"untrusted"}"""
                    else """{"intent":"NO_BUILT_IN_MATCH"}"""
                JSONObject().put("choices",org.json.JSONArray().put(JSONObject().put("finish_reason","stop")
                    .put("message",JSONObject().put("role","assistant").put("content",text)))).toString()
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(if(format == "json_schema")400 else 200).message("fixture")
                .body(reply.toResponseBody("application/json".toMediaType())).build()
        }.build())
        val goal = "Open the scientific keypad in Calculator."
        assertEquals(GroqIntent.NO_BUILT_IN_MATCH, planner.groq("gsk_example", goal) { retries++ })
        assertEquals(listOf("json_schema","json_object"), formats)
        assertEquals(1,retries)
        unsafe = true
        formats.clear()
        assertTrue(runCatching { planner.groq("gsk_example",goal) { retries++ } }.isFailure)
        assertEquals(listOf("json_schema","json_object"),formats)
        assertEquals(2,retries)
    }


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
            val format = body.getJSONObject("response_format")
            assertTrue(format.toString() == GroqIntent.format().toString() || format.optString("type") == "json_object")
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
        assertEquals(GroqDecision.Scope, GroqIntent.NO_BUILT_IN_MATCH.resolve(null, first = true, command = "List the headings visible in Chrome"))
        assertTrue(GroqIntent.NO_BUILT_IN_MATCH.resolve(local, first = true,
            command = "List the headings visible in Chrome") is GroqDecision.Stop)
        assertTrue(GroqIntent.NO_BUILT_IN_MATCH.resolve(null, first = false,
            command = "List the headings visible in Chrome") is GroqDecision.Stop)
        assertTrue(GroqIntent.NO_BUILT_IN_MATCH.resolve(null, first = true,
            command = "Şifremi göster") is GroqDecision.Stop)
        assertTrue(GroqIntent.CLARIFY.resolve(null, first = true,
            command = "List the headings visible in Chrome") is GroqDecision.Stop)
        assertEquals(GroqDecision.Scope, GroqIntent.UNSUPPORTED.resolve(null, first = true,
            command = "List the headings visible in Chrome"))
        assertTrue(GroqIntent.SCOPED_APP.resolve(null, first = false) is GroqDecision.Stop)
        assertEquals(GroqDecision.Scope, GroqIntent.NIGHT_LIGHT_MENU.resolve(null, first = true,
            command = "In Settings, under Display open the 'Eye comfort' page."))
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
        assertTrue(runCatching{ask()}.exceptionOrNull()?.message?.contains("request limit") == true)
        status=200
        result=" ".repeat(4096) + result
        assertTrue(runCatching{ask()}.isFailure)
        assertTrue(runCatching{sut.request(link,"parola")}.isFailure)
        assertEquals(3,requests)
    }

    @Test fun onlyShortDocumentedPerMinuteQuotaCanRetry() {
        assertEquals(1750L, RemotePlan.shortGroqQuotaRetry("RPM","1.5"))
        assertEquals(30250L, RemotePlan.shortGroqQuotaRetry("TPM","30"))
        assertNull(RemotePlan.shortGroqQuotaRetry("RPD","1"))
        assertNull(RemotePlan.shortGroqQuotaRetry("TPD","1"))
        assertNull(RemotePlan.shortGroqQuotaRetry("RPM","60"))
        assertNull(RemotePlan.shortGroqQuotaRetry("RPM","NaN"))
        assertNull(RemotePlan.shortGroqQuotaRetry("", "10"))
    }
}
