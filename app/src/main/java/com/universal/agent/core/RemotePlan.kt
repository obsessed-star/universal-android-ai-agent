package com.universal.agent.core

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.delay
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.json.JSONArray
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private class GroqReplyFormat(val reason: String = "intent") : IllegalArgumentException("Invalid model reply")

internal class RemotePlanUnavailable(message: String, val retryFormat: Boolean = false,
    val quotaKind:String="", val retryAfterMillis:Long=0, val isQuota:Boolean=false, val unusableReply:Boolean=false, val diagnostic:String="") : IllegalStateException(message)

/** Paired planners return a short legacy plan. Groq returns one bounded intent. */
internal class RemotePlan(private val client: OkHttpClient = transport) {
    data class Link(val url: HttpUrl, val token: String) {
        override fun toString() = "Planner(${url.host})"
    }

    companion object {
        internal fun shortGroqQuotaRetry(kind:String, retryAfter:String?):Long? {
            if(kind !in setOf("RPM","TPM","ITPM","OTPM"))return null
            val seconds=retryAfter?.toDoubleOrNull()?.takeIf{it.isFinite() && it in 0.01..45.0} ?: return null
            return kotlin.math.ceil(seconds*1000).toLong()+250
        }
        const val GROQ_MODEL = com.universal.agent.grok.GroqModels.QWEN
        private const val GROQ_ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"
        private val transport by lazy {
            OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS)
                .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
        }
        fun link(site: String, token: String): Link {
            val base = site.trim().toHttpUrlOrNull()
            require(base != null && base.isHttps && base.username.isEmpty() && base.password.isEmpty() &&
                base.query == null && base.fragment == null && base.encodedPath == "/") { "Enter an HTTPS site address only." }
            require(token.matches(Regex("[0-9a-fA-F]{64}"))) { "Check the 64-character pairing code." }
            return Link(base.newBuilder().addPathSegments(".netlify/functions/orbit-plan").build(),token)
        }

        private val sensitive = Regex("""\b(?:(?:şifre|sifre|parola|password|otp|banka|kart|p[iı]n|[iı]ban|kred[iı]|hesabım|adresim|kimliğim|gizli|mesaj|sms|e-?posta|notlarım|rehberim|pasaport|hasta|saglik|konumum|mhrs|tahlil|sağlık|kimlik|e-?nabız|telefon numara|[iı]me[iı]|seri numara|serial number|doğrulama kodu|ödeme|satın|gönder|sil|açma|yapma|istemiyorum)\p{L}*)\b""")
        fun eligible(command: String): Boolean = eligibleNormalized(EverydayWording.rewrite(command))

        private fun eligibleNormalized(command: String): Boolean =!TextQr.isRequest(command) && (PhotoPair.parse(command)==null) && !ShiftLedger.isRequest(command) && !ParcelTracking.isRequest(command) && !LocalReminder.isRequest(command) && PhotoPrivacy.parse(command)==null && !GroceryList.isRequest(command) && !ZipPreview.matches(command) && !CalendarInvite.matches(command) && !MapLookup.isRequest(command) && !PhotoText.matches(command) && !AudioClip.isRequest(command) && !ScreenDimming.matches(command) && !BatteryTemperatureRequest.matches(command) && !CurrentKeyboard.matches(command) && !ScreenshotQr.matches(command) && !FileCompare.matches(command) && InstalledAppVersion.parse(command)==null && !ContactDraft.isRequest(command) && !LinkQr.isRequest(command) && LockNoticePrivacy.parse(command)==null && !PhotoTakenTime.matches(command) && BackupCheck.parse(command)==null && AppPermissionHelp.parse(command)==null && !HeadphoneHelp.matches(command) && PhotoRotation.parse(command)==null && DownloadFinder.parse(command)==null && TrashGuide.parse(command)==null && !DialDraft.isRequest(command) && !DailyAlarm.isRequest(command) && AppNotificationHelp.parse(command)==null && !DailyTimer.isRequest(command) && !PdfSlice.isRequest(command) && !PhotoPdf.matchesMultiple(command) && !PhotoPdf.matches(command) && !PhotoCopy.isRequest(command) && !AttachmentLimit.isRequest(command) && !ImageFacts.isRequest(command) && !TextFileReader.isRequest(command) && !TextFileExport.isRequest(command) && !RandomChoice.isRequest(command) && !TextRedaction.isRequest(command) && !SmsDraftCommand.isRequest(command) && !CalendarDraftCommand.isRequest(command) && !CommandCatalog.isRequest(command) && !NoteCommand.isRequest(command) && !LargePrintCommand.isRequest(command) && !RingerHelp.matches(command) && !ChargeHelp.matches(command) && !InternetHelp.matches(command) && !DeviceStatusSummary.matches(command) && !SpeechCommand.isRequest(command) && !LocalTextTools.isRequest(command) && DirectSettingsPages.parse(command) == null && command.isNotBlank() && command.length <= 4000

        fun decode(raw: String): List<LightStep> {
            val json = JSONObject(raw)
            require(json.length() == 1)
            val codes = json.getJSONArray("steps")
            require(codes.length() in 0..3)
            return (0 until codes.length()).map { index ->
                val id = codes.get(index) as? String ?: error("Invalid step")
                requireNotNull(LightPlan.suggestion(id))
            }.also { require(it.distinct().size == it.size) }
        }
    }

    suspend fun request(link: Link, command: String): List<LightStep> {
        require(eligible(command))
        val payload = JSONObject().put("command", command).toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url(link.url).header("Authorization", "Bearer ${link.token}").post(payload).build()
        return send(request, 2049L, ::decode)
    }

    suspend fun planHybrid(settings: com.universal.agent.storage.SecureSettings, command: String, learnedWorkflows: String = ""): List<LightStep>? {
        val key = settings.readKey()
        if (key.isBlank()) return null
        val model = settings.model
        val providerId = settings.providerId
        val workflowSection = if (learnedWorkflows.isNotBlank()) learnedWorkflows else "(none yet)"
        val systemPrompt = """You are Orbit's multi-step task planner for Android. Decompose the user's request into an ordered JSON plan where built-in phone actions use "local" steps, previously learned workflows use "workflow" steps, and new in-app UI interactions use "ai" steps.
Respond ONLY with valid JSON (no markdown, no explanation):
{"steps":[{"type":"local","intent":"<CODE>"},{"type":"workflow","id":"<ID>","app":"<AppName>","goal":"<goal>"},{"type":"ai","app":"<AppName>","goal":"<single clear step on screen>"}]}

Saved reusable workflows on this device (prefer {"type":"workflow","id":"<id>","app":"<app>","goal":"<goal>"} whenever one matches!):
$workflowSection

Allowed "local" intent codes:
- SCREENSHOT: take and save a screenshot of the currently visible screen to Pictures/Screenshots
- PHOTOS: open the gallery / Google Photos / screenshots location
- HOME: go to Android home screen
- CAMERA: open camera
- CONTACTS: open contacts
- ALARMS: open alarms
- WIFI_STATUS, BATTERY_LEVEL, STORAGE_FREE
- OPEN_SETTINGS, WIFI_SETTINGS, BLUETOOTH_SETTINGS, DISPLAY_SETTINGS, SOUND_SETTINGS, ACCESSIBILITY_SETTINGS, APP_SETTINGS, STORAGE_SETTINGS
- QUICK_SETTINGS_PANEL, NOTIFICATION_PANEL
- BRIGHTNESS_UP, MEDIA_UP, MEDIA_DOWN
- CHROME_OPEN, CHROME_NEW_TAB

Rules:
- Use 1 to 16 steps in exact execution order.
- For "take screenshot of first 3 videos in TikTok, swipe 2 videos, take screenshot of 2 more videos, then open screenshots", emit alternating steps like:
  {"steps":[
    {"type":"ai","app":"TikTok","goal":"Open TikTok and make sure the first video is visible on screen"},
    {"type":"local","intent":"SCREENSHOT"},
    {"type":"ai","app":"TikTok","goal":"Swipe up to the next video"},
    {"type":"local","intent":"SCREENSHOT"},
    {"type":"ai","app":"TikTok","goal":"Swipe up to the next video"},
    {"type":"local","intent":"SCREENSHOT"},
    {"type":"ai","app":"TikTok","goal":"Swipe up to skip 1 video"},
    {"type":"ai","app":"TikTok","goal":"Swipe up to skip 1 more video"},
    {"type":"ai","app":"TikTok","goal":"Swipe up to the next video"},
    {"type":"local","intent":"SCREENSHOT"},
    {"type":"ai","app":"TikTok","goal":"Swipe up to the next video"},
    {"type":"local","intent":"SCREENSHOT"},
    {"type":"local","intent":"PHOTOS"}
  ]}
- If a saved workflow above matches a step, emit {"type":"workflow","id":"...","app":"...","goal":"..."} instead of "ai".
- Each "ai" step should be ONE clear screen action so a vision model can execute it quickly.
- Always prefer "local" for SCREENSHOT and PHOTOS (gallery/screenshots folder) instead of "ai".
- Keep each step concise."""
        val rawText = try {
            if (providerId == "claude") {
                com.universal.agent.grok.ClaudeProvider(key, model).completeText(command, systemPrompt)
            } else {
                val messages = JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", command))
                val baseBody = JSONObject().put("model", model).put("messages", messages)
                    .put("temperature", 0)
                    .put("max_completion_tokens", 1024)
                val finalBody = when (providerId) {
                    "zai" -> com.universal.agent.grok.ZaiCloud.request(baseBody)
                    "typhoon" -> com.universal.agent.grok.TyphoonCloud.request(baseBody)
                    "openrouter" -> com.universal.agent.grok.OpenRouterNemotron.request(baseBody)
                    else -> baseBody
                }
                val endpoint = when (providerId) {
                    "zai" -> com.universal.agent.grok.ZaiCloud.BASE_URL + "/chat/completions"
                    "typhoon" -> com.universal.agent.grok.TyphoonCloud.BASE_URL + "/chat/completions"
                    "openrouter" -> com.universal.agent.grok.OpenRouterNemotron.BASE_URL + "/chat/completions"
                    else -> GROQ_ENDPOINT
                }
                val req = Request.Builder().url(endpoint).header("Authorization", "Bearer $key")
                    .post(finalBody.toString().toRequestBody("application/json".toMediaType())).build()
                send(req, 65536L, { response ->
                    val msg = JSONObject(response).getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                    (msg.opt("content") as? String).orEmpty()
                }, directGroq = providerId == "groq", providerName = settings.providerLabel)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            AgentState.log("Hybrid planner skipped: ${e.message ?: "error"}")
            return null
        }
        return runCatching {
            val cleaned = rawText.trim()
                .removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val json = JSONObject(cleaned.substring(start, end + 1))
            val arr = json.optJSONArray("steps") ?: return null
            val out = mutableListOf<LightStep>()
            for (i in 0 until minOf(arr.length(), 16)) {
                val item = arr.optJSONObject(i) ?: continue
                when (item.optString("type").lowercase(java.util.Locale.ROOT)) {
                    "local" -> {
                        val code = item.optString("intent").trim().uppercase(java.util.Locale.ROOT)
                        val mapped = GroqIntent.entries.firstOrNull { it.name == code }?.step
                        if (mapped != null) out.add(mapped)
                    }
                    "workflow" -> {
                        val wfId = item.optString("id").trim()
                        val goal = item.optString("goal").trim().takeIf { it.isNotBlank() }
                        val app = item.optString("app").trim().takeIf { it.isNotBlank() }
                        if (wfId.isNotBlank()) out.add(LightStep.Workflow(wfId, goal, app))
                    }
                    "ai" -> {
                        val goal = item.optString("goal").trim()
                        val app = item.optString("app").trim().takeIf { it.isNotBlank() }
                        if (goal.isNotBlank()) out.add(LightStep.Ai(goal, app))
                    }
                }
            }
            out.takeIf { it.isNotEmpty() }
        }.getOrElse {
            AgentState.log("Hybrid planner parse failed")
            null
        }
    }

    suspend fun groq(key: String, command: String, localPlanAvailable: Boolean = false,
                     onQuotaWait: ((Long) -> Unit)? = null, beforeQuotaRetry: () -> Unit = {},
                     targetOnly: Boolean = false, openRouter: Boolean = false, typhoon: Boolean = false, zaiModel: String? = null, claude: Boolean = false, selectedModel: String? = null, onFormatRetry: () -> Unit = {}): GroqIntent {
        require(eligible(command))
        require(if (claude) com.universal.agent.grok.ClaudeProvider.acceptsKey(key) else if(zaiModel != null) com.universal.agent.grok.ZaiCloud.acceptsKey(key) else if (typhoon) com.universal.agent.grok.TyphoonCloud.acceptsKey(key) else
            key.startsWith(if (openRouter) "sk-or-v1-" else "gsk_") && key.none(Char::isWhitespace)) { "Check the API key for the selected provider." }
        val messages = JSONArray()
            .put(JSONObject().put("role","system").put("content",                 (if (targetOnly) "You are choosing a likely Android app category for the user's request, not executing it. Infer the category from what the user wants even if they did not name an app. Choose TRY_SETTINGS for phone preferences, TRY_CALCULATOR for math tools, TRY_CLOCK for time controls, TRY_FILES for files views, TRY_BROWSER for website menus, TRY_CALENDAR for calendar views, TRY_MAPS for map views or TRY_CAMERA for camera menus. If no category reasonably fits, choose CLARIFY. For private, consequential or blocked tasks choose BLOCKED. Do not emit package names, steps, or guesses about personal data."
                 else GroqIntent.INSTRUCTIONS + "\n" + GroqIntent.catalog) +
                "\nTrusted application signal: exact local plan available = $localPlanAvailable." +
                "\nReturn only one JSON object with one key, intent, and one allowed uppercase intent code. Do not include reasoning, prose, or Markdown."))
            .put(JSONObject().put("role","user").put("content",command))
        if (claude) {
            try {
                val result = com.universal.agent.grok.ClaudeProvider(key, selectedModel ?: com.universal.agent.grok.ClaudeProvider.MODEL).completeText(command,
                    messages.getJSONObject(0).getString("content"))
                return decodeIntentText(result)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: com.universal.agent.grok.GroqRateLimitException) {
                throw RemotePlanUnavailable("Claude quota or rate limit reached.",isQuota=true)
            } catch (e: Exception) {
                throw RemotePlanUnavailable("Couldn't verify the Claude response. No action taken.",unusableReply=e is GroqReplyFormat)
            }
        }
        val model = zaiModel ?: selectedModel ?: when { zaiModel != null -> zaiModel; typhoon -> com.universal.agent.grok.TyphoonCloud.MODEL; openRouter -> com.universal.agent.grok.OpenRouterNemotron.MODEL; else -> GROQ_MODEL }
        val chosenProvider = when { zaiModel != null -> "zai"; typhoon -> "typhoon"; openRouter -> "openrouter"; else -> "groq" }
        require(model in com.universal.agent.grok.OrbitModels.options(chosenProvider))
        val body = JSONObject().put("model",model).put("messages",messages)
            .put("temperature",0).put("reasoning_effort",if(model=="openai/gpt-oss-120b") "low" else "none")
            .put("max_completion_tokens",if(model=="openai/gpt-oss-120b") 512 else if(chosenProvider!="groq") 256 else 96)
            .put("response_format", GroqIntent.format(targetOnly))
        val intentSchema = GroqIntent.format(targetOnly).getJSONObject("json_schema").getJSONObject("schema")
        val allowed = intentSchema.getJSONObject("properties").getJSONObject("intent").getJSONArray("enum").let { codes ->
            (0 until codes.length()).map { codes.getString(it) }.toSet()
        }
        val accepted = if(!typhoon && !targetOnly) allowed + GroqIntent.SCOPED_APP.name else allowed
        if(typhoon) {
            val system = messages.getJSONObject(0)
            system.put("content",system.getString("content").substringBeforeLast("\nReturn only") +
                "\nCall select_intent exactly once using one listed code. This function only classifies a request; it does not act on the device.")
            body.put("tools",JSONArray().put(JSONObject().put("type","function").put("function",
                JSONObject().put("name","select_intent").put("description","Return one allowed classification code")
                    .put("parameters",intentSchema))))
        }
        fun request() = Request.Builder().url(when { zaiModel != null -> com.universal.agent.grok.ZaiCloud.BASE_URL+"/chat/completions"; typhoon -> com.universal.agent.grok.TyphoonCloud.BASE_URL+"/chat/completions"; openRouter -> com.universal.agent.grok.OpenRouterNemotron.BASE_URL+"/chat/completions"; else -> GROQ_ENDPOINT }).header("Authorization","Bearer $key")
            .post((when { zaiModel != null -> com.universal.agent.grok.ZaiCloud.request(body); typhoon -> com.universal.agent.grok.TyphoonCloud.request(body); openRouter -> com.universal.agent.grok.OpenRouterNemotron.request(body); else -> body }).toString().toRequestBody("application/json".toMediaType())).build()
        var formatRetried=false
        var quotaRetried=false
        while (true) {
            try {
                return send(request(), 32769L, { response -> groqReply(response, typhoon, accepted) }, canRetrySchema = !typhoon && zaiModel == null && !targetOnly && !formatRetried, directGroq = chosenProvider == "groq", providerName = when(chosenProvider) {
                        "typhoon" -> "Typhoon AI"; "zai" -> "Z.ai"; "openrouter" -> "OpenRouter"; else -> "Groq"
                    })
            } catch (error: RemotePlanUnavailable) {
                // The full Typhoon catalog can elicit a made-up device function. It
                // never runs. Retry as a narrow app-category lookup, not an action.
                if(typhoon && !targetOnly && !localPlanAvailable && error.unusableReply &&
                    error.diagnostic in setOf("tool_name","unlisted_intent","intent","length","tool_envelope")) {
                    onFormatRetry()
                    return groq(key,command,targetOnly=true,typhoon=true,selectedModel=model)
                }
                if (error.retryFormat && !formatRetried) {
                    formatRetried=true
                    onFormatRetry()
                    body.put("response_format", JSONObject().put("type", "json_object"))
                } else if (onQuotaWait!=null && error.retryAfterMillis>0 && !quotaRetried) {
                    quotaRetried=true
                    onQuotaWait(error.retryAfterMillis)
                    delay(error.retryAfterMillis)
                    beforeQuotaRetry()
                } else throw error
            }
        }
    }

    private fun groqReply(raw: String, nativeIntent: Boolean, allowed: Set<String>): GroqIntent {
        try { return decodeEnvelope(raw,nativeIntent,allowed) }
        catch (e: GroqReplyFormat) { throw e }
        catch (_: org.json.JSONException) { throw GroqReplyFormat("envelope") }
        catch (_: IllegalArgumentException) { throw GroqReplyFormat("shape") }
    }

    private fun decodeEnvelope(raw: String, nativeIntent: Boolean, allowed: Set<String>): GroqIntent {
        val choices = JSONObject(raw).getJSONArray("choices")
        if(choices.length() != 1) throw GroqReplyFormat("choice_count")
        val answer = choices.getJSONObject(0)
        val msg = answer.getJSONObject("message")
        if(msg.optString("role") != "assistant" || !msg.isNull("function_call") || !msg.isNull("refusal")) throw GroqReplyFormat("role_or_refusal")
        val calls = msg.optJSONArray("tool_calls")
        if(nativeIntent && calls != null && calls.length() > 0) {
            if(calls.length() != 1 || answer.optString("finish_reason") !in setOf("tool_calls","stop")) throw GroqReplyFormat("tool_envelope")
            val selected = calls.getJSONObject(0)
            val function = selected.getJSONObject("function")
            if(selected.optString("type") != "function" || function.optString("name") != "select_intent") throw GroqReplyFormat("tool_name")
            val intent = decodeIntentText(function.get("arguments").toString())
            if(intent.name !in allowed) throw GroqReplyFormat("unlisted_intent")
            return intent
        }
        require(msg.isNull("tool_calls") || (nativeIntent && calls?.length() == 0))
        if (answer.getString("finish_reason") == "length") throw GroqReplyFormat("length")
        if(answer.getString("finish_reason") != "stop") throw GroqReplyFormat("finish_reason")
        val text = (msg.opt("content") as? String)?.trim() ?: throw GroqReplyFormat("missing_text")
        return decodeIntentText(text).also { if(it.name !in allowed) throw GroqReplyFormat() }
    }

    private fun decodeIntentText(raw: String): GroqIntent {
        val text = raw.trim()
        if (text.length > 512) throw GroqReplyFormat()
        val body = if (text.startsWith("```json\n",ignoreCase=true) && text.endsWith("\n```")) {
            text.substringAfter('\n').substringBeforeLast("\n```").trim()
        } else text
        // Only a single allowed intent is accepted, never explanatory text or a tool request.
        return runCatching { GroqIntent.decode(body) }.getOrElse { throw GroqReplyFormat() }
    }

    private suspend fun <T : Any> send(request: Request, limit: Long, decodeReply: (String) -> T,
                                       canRetrySchema: Boolean = false, directGroq:Boolean=false, providerName:String="Planner"): T {
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                private fun fail(retryFormat: Boolean = false, unusableReply: Boolean = false, diagnostic: String = "transport") =
                    continuation.resumeWithException(RemotePlanUnavailable(
                        "Couldn't verify the $providerName response. No action taken.",retryFormat,unusableReply=unusableReply,diagnostic=diagnostic))
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(RemotePlanUnavailable(
                            "Couldn't reach $providerName. Check your internet connection and try again. No action taken.",
                            diagnostic = "transport"))
                    }
                }
                override fun onResponse(call: Call, response: Response) {
                    if (response.code == 429) {
                        val kind=if(directGroq) runCatching {
                            com.universal.agent.grok.GroqQuotaEstimate.quotaKind(response.peekBody(8192L).string())
                        }.getOrDefault("") else ""
                        val pause=shortGroqQuotaRetry(kind,response.header("retry-after")) ?: 0
                        response.close()
                        val limit=when(kind){
                            "TPD","RPD"->"$providerName reached its daily limit ($kind). Local commands are still available."
                            "RPM","TPM","ITPM","OTPM"->"$providerName reached its per-minute limit ($kind). Local commands are still available."
                            else->"$providerName reached its request limit. Local commands are still available."
                        }
                        continuation.resumeWithException(RemotePlanUnavailable(limit,quotaKind=kind,retryAfterMillis=pause,isQuota=true,diagnostic="http_429"))
                        return
                    }
                    if (response.code != 200) {
                        val retryFormat = canRetrySchema && response.code == 400 && runCatching {
                            val error = JSONObject(response.peekBody(8192L).string()).optJSONObject("error")
                            error?.optString("code") in setOf("json_validate_failed","structured_output_validation_failed") ||
                                error?.has("failed_generation") == true
                        }.getOrDefault(false)
                        response.close()
                        continuation.resumeWithException(RemotePlanUnavailable(
                            when (response.code) {
                                401 -> "$providerName rejected the API key. Check the saved key in Settings. No action taken."
                                403 -> "$providerName denied access. Check that your key can use the selected model. No action taken."
                                in 500..599 -> "$providerName is temporarily unavailable. Try again later. No action taken."
                                else -> "Couldn't get a plan from $providerName (HTTP " + response.code + "). No action taken."
                            }, retryFormat, diagnostic = "http_" + response.code))
                        return
                    }
                    val steps = runCatching {
                        response.use {
                            val body = it.body ?: throw GroqReplyFormat("empty_body")
                            if(body.contentType()?.subtype?.let { sub -> sub == "json" || sub.endsWith("+json") } != true)
                                throw GroqReplyFormat("content_type")
                            if(body.source().request(limit)) throw GroqReplyFormat("body_limit")
                            decodeReply(body.string())
                        }
                    }
                    steps.onSuccess { continuation.resume(it) }.onFailure {
                        val reason = (it as? GroqReplyFormat)?.reason ?: "read_error"
                        fail(canRetrySchema && it is GroqReplyFormat, unusableReply = it is GroqReplyFormat, diagnostic = reason)
                    }
                }
            })
        }
    }
}
