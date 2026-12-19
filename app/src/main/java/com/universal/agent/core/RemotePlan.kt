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
        private val CLAUSE_SPLIT = Regex("""(?i)\b(?:then|sonra|ardindan|ardından)\b""")
        private val NON_SETTINGS_APPS = Regex(
            """(?i)\b(?:chrome|calculator|maps|youtube|play store|clock|notepad|photos|files|reddit|booking|tiktok|instagram|whatsapp)\b"""
        )

        internal fun coalesceConsecutiveAiSteps(
            steps: List<LightStep>,
            hasStoredMatch: (app: String?, goal: String) -> Boolean,
            maxGroupSize: Int = 4
        ): List<LightStep> {
            val out = mutableListOf<LightStep>()
            val buffer = mutableListOf<LightStep.Ai>()
            fun flush() {
                if (buffer.isEmpty()) return
                if (buffer.size == 1) {
                    out.add(buffer[0])
                } else {
                    out.add(LightStep.Ai(buffer.joinToString("; then ") { it.goal }, buffer[0].app))
                }
                buffer.clear()
            }
            for (step in steps) {
                val mergeable = step is LightStep.Ai &&
                    !step.app.isNullOrBlank() &&
                    !hasStoredMatch(step.app, step.goal)
                if (mergeable) {
                    val ai = step as LightStep.Ai
                    val sameApp = buffer.isNotEmpty() && buffer[0].app.equals(ai.app, ignoreCase = true)
                    if (!sameApp || buffer.size >= maxGroupSize) {
                        flush()
                    }
                    buffer.add(ai)
                } else {
                    flush()
                    out.add(step)
                }
            }
            flush()
            return out
        }

        internal fun isPlausibleHybridPlan(command: String, steps: List<LightStep>): Boolean {
            if (steps.isEmpty()) return false
            if (steps.size == 1) {
                val only = steps[0] as? LightStep.Ai
                if (only != null &&
                    Regex("""(?i)^(open|launch|start|aç|ac)\s+\S+(?:\s+\S+)?$""").matches(only.goal.trim()) &&
                    command.trim().length > only.goal.trim().length + 18
                ) {
                    return false
                }
            }
            val clauses = CLAUSE_SPLIT.findAll(command).count() + 1
            val mentionedApps = NON_SETTINGS_APPS.findAll(command)
                .map { it.value.lowercase(java.util.Locale.ROOT) }
                .toSet()
            if (mentionedApps.isNotEmpty()) {
                if (steps.none { it is LightStep.Ai || it is LightStep.Workflow || it is LightStep.Shell || it is LightStep.Web }) return false
                if (mentionedApps.size >= 2 && steps.size < mentionedApps.size) return false
            }
            if (clauses >= 6 && mentionedApps.size <= 1 && steps.size < 2) return false
            return true
        }

        internal fun supportsNativeWebSearch(providerId: String): Boolean =
            providerId in setOf("gemini", "claude", "openrouter", "xai", "zai")

        internal fun parseGeminiNativeText(rawJson: String): String? = runCatching {
            val parts = JSONObject(rawJson)
                .optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?: return null
            val out = mutableListOf<String>()
            for (i in 0 until parts.length()) {
                val t = parts.optJSONObject(i)?.optString("text").orEmpty().trim()
                if (t.isNotBlank()) out.add(t)
            }
            out.joinToString("\n").trim().takeIf { it.isNotBlank() }
        }.getOrNull()

        internal fun parseWorkflowVerificationDecisions(rawText: String): Map<Int, Pair<Boolean, String>> {
            return runCatching {
                val cleaned = rawText.trim()
                    .removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
                val start = cleaned.indexOf('{')
                val end = cleaned.lastIndexOf('}')
                if (start < 0 || end <= start) return emptyMap()
                val json = JSONObject(cleaned.substring(start, end + 1))
                val arr = json.optJSONArray("decisions") ?: return emptyMap()
                val out = mutableMapOf<Int, Pair<Boolean, String>>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    if (!item.has("index") || !item.has("approve")) continue
                    val idx = item.getInt("index")
                    val approve = item.optBoolean("approve", false)
                    val reason = item.optString("reason", "").trim()
                    out[idx] = approve to reason
                }
                out
            }.getOrDefault(emptyMap())
        }

        internal fun shortGroqQuotaRetry(kind:String, retryAfter:String?):Long? {
            if(kind !in setOf("RPM","TPM","ITPM","OTPM"))return null
            val seconds=retryAfter?.toDoubleOrNull()?.takeIf{it.isFinite() && it in 0.01..45.0} ?: return null
            return kotlin.math.ceil(seconds*1000).toLong()+250
        }
        const val GROQ_MODEL = com.universal.agent.grok.GroqModels.QWEN
        private const val GROQ_ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"
        private val transport by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .callTimeout(55, TimeUnit.SECONDS)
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

    suspend fun planHybrid(
        settings: com.universal.agent.storage.SecureSettings,
        command: String,
        learnedWorkflows: String = "",
        deviceContext: String = "",
        replanContext: String = ""
    ): List<LightStep>? {
        val primary = planHybridOnce(settings, command, learnedWorkflows, deviceContext, replanContext)
        if (primary != null && isPlausibleHybridPlan(command, primary)) return primary
        if (primary != null) {
            runCatching { android.util.Log.w("Orbit", "planHybrid rejected implausible plan from ${settings.providerId} (steps=${primary.size})") }
            AgentState.log("Planner (${settings.providerLabel}) returned incomplete plan (${primary.size} steps); trying backup planner...")
        }
        val backupCandidates = runCatching { settings.visionExecutionCandidates() }.getOrDefault(emptyList())
            .filter { it.providerId != settings.providerId }
        for (candidate in backupCandidates.take(2)) {
            runCatching { android.util.Log.i("Orbit", "planHybrid falling back to ${candidate.providerId} (${candidate.model})") }
            val fallback = planHybridOnce(candidate, command, learnedWorkflows, deviceContext, replanContext)
            if (fallback != null && isPlausibleHybridPlan(command, fallback)) return fallback
            if (fallback != null) {
                runCatching { android.util.Log.w("Orbit", "planHybrid backup ${candidate.providerId} also implausible (steps=${fallback.size})") }
            }
        }
        return null
    }

    suspend fun researchWithNativeSearch(
        settings: com.universal.agent.storage.SecureSettings,
        prompt: String,
        maxTokens: Int = 700
    ): String? {
        val providerId = settings.providerId
        if (!supportsNativeWebSearch(providerId)) return null
        val key = settings.readKey()
        if (key.isBlank()) return null
        val model = settings.model
        return try {
            when (providerId) {
                "gemini" -> {
                    val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
                    val body = JSONObject()
                        .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                        .put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
                        .put("generationConfig", JSONObject().put("temperature", 0).put("maxOutputTokens", maxTokens))
                    val req = Request.Builder().url(url)
                        .header("x-goog-api-key", key)
                        .post(body.toString().toRequestBody("application/json".toMediaType()))
                        .build()
                    try {
                        send(req, 131072L, { parseGeminiNativeText(it).orEmpty() }, directGroq = false, providerName = "Gemini Search")
                    } catch (e: RemotePlanUnavailable) {
                        if (e.diagnostic == "http_503") {
                            delay(1_200L)
                            send(req, 131072L, { parseGeminiNativeText(it).orEmpty() }, directGroq = false, providerName = "Gemini Search")
                        } else ""
                    }.takeIf { it.isNotBlank() }
                }
                "claude" -> {
                    val body = JSONObject()
                        .put("model", model)
                        .put("max_tokens", maxTokens)
                        .put("tools", JSONArray().put(
                            JSONObject()
                                .put("type", "web_search_20250305")
                                .put("name", "web_search")
                                .put("max_uses", 3)
                        ))
                        .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
                    val req = Request.Builder().url("https://api.anthropic.com/v1/messages")
                        .header("x-api-key", key)
                        .header("anthropic-version", "2023-06-01")
                        .post(body.toString().toRequestBody("application/json".toMediaType()))
                        .build()
                    send(req, 131072L, { response ->
                        val arr = JSONObject(response).optJSONArray("content") ?: return@send ""
                        val texts = mutableListOf<String>()
                        for (i in 0 until arr.length()) {
                            val block = arr.optJSONObject(i) ?: continue
                            if (block.optString("type") == "text") {
                                val t = block.optString("text").trim()
                                if (t.isNotBlank()) texts.add(t)
                            }
                        }
                        texts.joinToString("\n").trim()
                    }, directGroq = false, providerName = "Claude Search").takeIf { it.isNotBlank() }
                }
                "openrouter", "xai", "zai" -> {
                    val messages = JSONArray().put(JSONObject().put("role", "user").put("content", prompt))
                    val body = JSONObject()
                        .put("model", model)
                        .put("messages", messages)
                        .put("temperature", 0)
                        .put("max_completion_tokens", maxTokens)
                    when (providerId) {
                        "openrouter" -> body.put("plugins", JSONArray().put(JSONObject().put("id", "web")))
                        "xai" -> body.put("search_parameters", JSONObject().put("mode", "auto"))
                        "zai" -> body.put("tools", JSONArray().put(
                            JSONObject().put("type", "web_search").put("web_search", JSONObject().put("enable", true))
                        ))
                    }
                    val endpoint = when (providerId) {
                        "openrouter" -> com.universal.agent.grok.OpenRouterNemotron.BASE_URL + "/chat/completions"
                        "xai" -> "https://api.x.ai/v1/chat/completions"
                        else -> com.universal.agent.grok.ZaiCloud.BASE_URL + "/chat/completions"
                    }
                    val req = Request.Builder().url(endpoint)
                        .header("Authorization", "Bearer $key")
                        .post(body.toString().toRequestBody("application/json".toMediaType()))
                        .build()
                    send(req, 131072L, { response ->
                        val msg = JSONObject(response).getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                        (msg.opt("content") as? String)?.trim().orEmpty()
                    }, directGroq = false, providerName = "${settings.providerLabel} Search").takeIf { it.isNotBlank() }
                }
                else -> null
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            runCatching { android.util.Log.w("Orbit", "researchWithNativeSearch ($providerId) failed: ${e.message}") }
            null
        }
    }

    private suspend fun completeTextJson(
        settings: com.universal.agent.storage.SecureSettings,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 2048
    ): String {
        val key = settings.readKey()
        val model = settings.model
        val providerId = settings.providerId
        return if (providerId == "claude") {
            com.universal.agent.grok.ClaudeProvider(key, model).completeText(userPrompt, systemPrompt)
        } else {
            val messages = JSONArray()
                .put(JSONObject().put("role", "system").put("content", systemPrompt))
                .put(JSONObject().put("role", "user").put("content", userPrompt))
            val baseBody = JSONObject().put("model", model).put("messages", messages)
                .put("temperature", 0)
                .put("max_completion_tokens", maxTokens)
            val finalBody = when (providerId) {
                "gemini" -> com.universal.agent.grok.GeminiCloud.request(baseBody)
                "zai" -> com.universal.agent.grok.ZaiCloud.request(baseBody)
                "typhoon" -> com.universal.agent.grok.TyphoonCloud.request(baseBody)
                "openrouter" -> com.universal.agent.grok.OpenRouterNemotron.request(baseBody)
                else -> baseBody
            }
            val endpoint = when (providerId) {
                "gemini" -> com.universal.agent.grok.GeminiCloud.BASE_URL + "/chat/completions"
                "zai" -> com.universal.agent.grok.ZaiCloud.BASE_URL + "/chat/completions"
                "typhoon" -> com.universal.agent.grok.TyphoonCloud.BASE_URL + "/chat/completions"
                "openrouter" -> com.universal.agent.grok.OpenRouterNemotron.BASE_URL + "/chat/completions"
                "xai" -> "https://api.x.ai/v1/chat/completions"
                else -> GROQ_ENDPOINT
            }
            val req = Request.Builder().url(endpoint).header("Authorization", "Bearer $key")
                .post(finalBody.toString().toRequestBody("application/json".toMediaType())).build()
            var gemini503Retries = 0
            var reply = ""
            while (true) {
                try {
                    reply = send(req, 65536L, { response ->
                        val msg = JSONObject(response).getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                        (msg.opt("content") as? String).orEmpty()
                    }, directGroq = providerId == "groq", providerName = settings.providerLabel)
                    break
                } catch (e: RemotePlanUnavailable) {
                    if (providerId == "gemini" && e.diagnostic == "http_503" && gemini503Retries < 2) {
                        val waitMs = if (gemini503Retries == 0) 1_500L else 3_000L
                        gemini503Retries++
                        AgentState.log("Gemini planner temporarily unavailable (503). Retrying $gemini503Retries/2...")
                        delay(waitMs)
                        continue
                    }
                    throw e
                }
            }
            reply
        }
    }

    suspend fun verifyWorkflowSelections(
        settings: com.universal.agent.storage.SecureSettings,
        command: String,
        steps: List<LightStep>,
        store: com.universal.agent.storage.LearnedWorkflowStore,
        onApiRequest: () -> Unit = {}
    ): List<LightStep> {
        val result = steps.toMutableList()
        val toVerify = mutableListOf<Triple<Int, LightStep.Workflow, com.universal.agent.storage.LearnedWorkflow>>()
        for ((index, step) in steps.withIndex()) {
            if (step !is LightStep.Workflow) continue
            val wf = store.get(step.workflowId)
            if (wf == null || wf.status != com.universal.agent.storage.LearnedWorkflow.STATUS_VERIFIED) {
                AgentState.log("Workflow check rejected '${step.workflowId}' (missing or not verified); using AI")
                result[index] = LightStep.Ai(step.fallbackGoal ?: step.workflowId, step.app, skipWorkflowReplay = true)
            } else {
                toVerify.add(Triple(index, step, wf))
            }
        }
        if (toVerify.isEmpty()) return result
        val systemPrompt = """You are Orbit's workflow safety verifier. Check whether each proposed saved workflow STRICTLY accomplishes the step's goal and the user's request.
Respond ONLY with valid JSON (no markdown, no explanation):
{"decisions":[{"index":0,"approve":true,"reason":"short reason"}]}

Rules:
- Approve (true) ONLY if the workflow's recorded actions strictly accomplish the exact target/folder/tab/feature requested (for example, a parametric calculator skill @skill:calc_expr matches any math calculation in Calculator).
- Reject (false) if the folder/tab/target differs (e.g. Images vs Downloads, Timer vs Alarm), or if critical requested actions (such as download, install, delete, send, verify, save) are missing from the recorded actions.
- When in doubt, reject (false)."""
        val candidatesText = toVerify.joinToString("\n") { (idx, step, wf) ->
            val app = wf.appLabel.ifBlank { wf.appPackage.ifBlank { "Device" } }
            val tmpl = if (wf.templateGoal.isNotBlank()) " | template=${wf.templateGoal}" else ""
            "- index=$idx | stepGoal=${step.fallbackGoal ?: wf.name} | wfName=${wf.name} | app=$app$tmpl | actions=${com.universal.agent.storage.LearnedWorkflowStore.describeActions(wf.actions)}"
        }
        val userPrompt = "User request: $command\n\nProposed workflows:\n$candidatesText"
        val decisions = try {
            onApiRequest()
            val raw = completeTextJson(settings, systemPrompt, userPrompt, maxTokens = 512)
            parseWorkflowVerificationDecisions(raw)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            runCatching { android.util.Log.w("Orbit", "verifyWorkflowSelections failed: ${e.message}") }
            emptyMap()
        }
        for ((idx, step, wf) in toVerify) {
            val decision = decisions[idx]
            if (decision != null && decision.first) {
                runCatching { android.util.Log.i("Orbit", "Workflow check approved '${wf.name}' (${decision.second})") }
                AgentState.log("Workflow check approved '${wf.name}'")
            } else {
                val reason = decision?.second?.takeIf { it.isNotBlank() } ?: "verification unavailable or rejected"
                runCatching { android.util.Log.i("Orbit", "Workflow check rejected '${wf.name}' ($reason); using AI") }
                AgentState.log("Workflow check rejected '${wf.name}' ($reason); using AI")
                result[idx] = LightStep.Ai(step.fallbackGoal ?: wf.name, step.app, skipWorkflowReplay = true)
            }
        }
        return result
    }

    private suspend fun planHybridOnce(
        settings: com.universal.agent.storage.SecureSettings,
        command: String,
        learnedWorkflows: String = "",
        deviceContext: String = "",
        replanContext: String = ""
    ): List<LightStep>? {
        val key = settings.readKey()
        if (key.isBlank()) return null
        val model = settings.model
        val providerId = settings.providerId
        val workflowSection = if (learnedWorkflows.isNotBlank()) learnedWorkflows else "(none yet)"
        val deviceSection = if (deviceContext.isNotBlank()) {
            "\nDevice environment (ground truth):\n$deviceContext\n"
        } else ""
        val replanSection = if (replanContext.isNotBlank()) {
            "\nREPLANNING CONTEXT (previous attempt failed/blocked — carefully use the device OS, UI language, launcher, live visible screen, Downloads folder, and web research findings below to devise a genuinely better alternative plan):\n$replanContext\n"
        } else ""
        val systemPrompt = """You are Orbit's multi-step task planner for Android. Decompose the user's request into an ordered JSON plan where built-in phone actions use "local" steps, previously learned workflows use "workflow" steps, and new in-app UI interactions use "ai" steps.
Respond ONLY with valid JSON (no markdown, no explanation):
{"steps":[{"type":"local","intent":"<CODE>"},{"type":"web","query":"<search query or https://url>"},{"type":"shell","command":"<safe /system/bin/sh command>"},{"type":"workflow","id":"<ID>","app":"<AppName>","goal":"<goal>"},{"type":"ai","app":"<AppName>","goal":"<single clear step on screen>"}]}
$deviceSection$replanSection
Saved reusable workflows on this device (ONLY emit {"type":"workflow","id":"<id>","app":"<app>","goal":"<goal>"} if BOTH the app AND action strictly match the user's requested app — NEVER reuse a workflow from a different app):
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
- Use 1 to 32 steps in exact execution order.
- When the user asks to repeat an action N times (e.g. "2 times" / "2 kez") and take a screenshot each time, emit N separate alternating action + SCREENSHOT steps instead of merging them.
- Always use the EXACT app name the user asked for in every "ai" step's "app" field when that app is installed. NEVER substitute another installed app unless the requested app is missing.
- ONLY target apps listed in "Installed apps" above (when provided). NEVER emit Play Store, Chrome, or any app that is not installed on this device; instead use an installed alternative (for example, use "Browser" to download APKs from f-droid.org or github.com matching the device ABI when no app store is installed).
- When the user asks to run a shell/terminal command (e.g. uname -a, df -h, ls, getprop, date, uptime, echo, cat /proc/..., ping -c 1 ...) WITHOUT specifically requiring Termux (or when Termux is not installed), emit {"type":"shell","command":"..."} to run directly in Android's built-in /system/bin/sh.
- When the user explicitly asks to use Termux AND Termux is listed in "Installed apps", emit {"type":"ai","app":"Termux","goal":"..."}.
- When the user asks to download/install an app (such as Termux) that is not in "Installed apps", use "Browser" (f-droid.org or github.com matching the device ABI) to download the APK and install it.
- Decide autonomously between {"type":"web","query":"..."} and {"type":"ai","app":"Browser","goal":"..."}: use "web" for background research, fact-finding, or reading web pages without opening the phone's Browser UI; use app="Browser" when visual interaction, downloading an APK/file, filling forms, or logging in is needed.
- When saving fetched web research to a file on the device, prefer {"type":"shell","command":"printf '%s\\n' {{WEB_RESULT}} > /sdcard/Download/<filename>.txt"} because Android's Files app can only create folders, not text files.
- When asked to add a widget or shortcut to the home screen, emit {"type":"local","intent":"HOME"} followed by {"type":"ai","app":"Launcher","goal":"Long press empty area on the home screen, tap Widgets, find the requested widget, and add or drag it to the home screen"} — NEVER search Google for how to add a widget.
- Generic example format (use the user's requested app and steps, not these placeholders):
  {"steps":[
    {"type":"ai","app":"<App>","goal":"Open <App>"},
    {"type":"local","intent":"SCREENSHOT"},
    {"type":"ai","app":"<App>","goal":"Scroll down once"},
    {"type":"local","intent":"SCREENSHOT"},
    {"type":"local","intent":"WIFI_SETTINGS"},
    {"type":"local","intent":"SCREENSHOT"},
    {"type":"local","intent":"PHOTOS"}
  ]}
- If a saved workflow above matches BOTH the requested app AND the exact action, emit {"type":"workflow","id":"...","app":"...","goal":"..."} instead of "ai".
- Each "ai" step should be a coherent app/goal phase (group consecutive UI interactions inside the same app into 1 to 3 phase chunks, up to ~5 UI actions per chunk). Split ONLY when switching apps, when a "local" step (SCREENSHOT, PHOTOS, WIFI_SETTINGS, etc.) is explicitly requested between actions, or when a saved workflow matches an exact sub-action.
- Always prefer "local" for SCREENSHOT, PHOTOS (gallery/screenshots folder), and supported Settings pages instead of "ai".
- Only use CHROME_OPEN or CHROME_NEW_TAB when the user explicitly says "Chrome". If the user says "Browser", use an "ai" step with app="Browser".
- Only use BRIGHTNESS_UP, MEDIA_UP, or MEDIA_DOWN when the user explicitly requests brightness or volume changes.
- NEVER invent SCREENSHOT, OPEN_SETTINGS, HOME, or MEDIA_DOWN steps unless the user explicitly asked for them.
- Cover EVERY app and major action requested by the user. Never drop in-app phases.
- Match the exact feature requested (e.g., Timer vs Alarm, Incognito vs normal tab).
- Keep a single calculation (e.g. "Compute 47*23"), a single URL navigation (e.g. "Go to example.com"), or a single search (e.g. "Search for cats") as ONE atomic "ai" step; NEVER split a single calculation into separate digit/operator steps.
- Keep each step concise."""
        val rawText = try {
            completeTextJson(settings, systemPrompt, command, maxTokens = 2048)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            runCatching { android.util.Log.w("Orbit", "planHybrid failed for ${settings.providerId}: ${e.message}") }
            AgentState.log("Hybrid planner skipped (${settings.providerLabel}): ${e.message ?: "error"}")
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
            for (i in 0 until minOf(arr.length(), 32)) {
                val item = arr.optJSONObject(i) ?: continue
                when (item.optString("type").lowercase(java.util.Locale.ROOT)) {
                    "local" -> {
                        val code = item.optString("intent").trim().uppercase(java.util.Locale.ROOT)
                        val allowVolume = Regex("""(?i)\b(volume|ses|mute|loud|quiet)\b""").containsMatchIn(command)
                        val allowBrightness = Regex("""(?i)\b(brightness|parlakl)\b""").containsMatchIn(command)
                        val allowScreenshot = Regex("""(?i)(screenshot|screen shot|ekran g[öo]r[üu]nt[üu]|\bss\b|ss'?ler|capture screen)""").containsMatchIn(command)
                        val allowPhotos = Regex("""(?i)(gallery|galeri|photos|foto[ğg]raf|screenshots? folder|ss'?lerin oldu)""").containsMatchIn(command)
                        if (code in setOf("MEDIA_DOWN", "MEDIA_UP") && !allowVolume) continue
                        if (code == "BRIGHTNESS_UP" && !allowBrightness) continue
                        if (code == "SCREENSHOT" && !allowScreenshot) continue
                        if (code == "PHOTOS" && !allowPhotos) continue
                        val mapped = GroqIntent.entries.firstOrNull { it.name == code }?.step
                        if (mapped != null) out.add(mapped)
                    }
                    "web" -> {
                        val query = item.optString("query").trim()
                        if (query.isNotBlank()) out.add(LightStep.Web(query))
                    }
                    "shell" -> {
                        val cmd = item.optString("command").trim()
                        if (cmd.isNotBlank()) out.add(LightStep.Shell(cmd))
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
            runCatching { android.util.Log.w("Orbit", "planHybrid parse failed for ${settings.providerId}: ${rawText.take(250)}") }
            AgentState.log("Hybrid planner parse failed (${settings.providerLabel})")
            null
        }
    }

    suspend fun groq(key: String, command: String, localPlanAvailable: Boolean = false,
                     onQuotaWait: ((Long) -> Unit)? = null, beforeQuotaRetry: () -> Unit = {},
                     targetOnly: Boolean = false, openRouter: Boolean = false, typhoon: Boolean = false, zaiModel: String? = null, claude: Boolean = false, gemini: Boolean = false, selectedModel: String? = null, onFormatRetry: () -> Unit = {}): GroqIntent {
        require(eligible(command))
        require(if (claude) com.universal.agent.grok.ClaudeProvider.acceptsKey(key) else if (gemini) com.universal.agent.grok.GeminiCloud.acceptsKey(key) else if(zaiModel != null) com.universal.agent.grok.ZaiCloud.acceptsKey(key) else if (typhoon) com.universal.agent.grok.TyphoonCloud.acceptsKey(key) else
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
        val model = zaiModel ?: selectedModel ?: when { gemini -> com.universal.agent.grok.GeminiCloud.MODEL; zaiModel != null -> zaiModel; typhoon -> com.universal.agent.grok.TyphoonCloud.MODEL; openRouter -> com.universal.agent.grok.OpenRouterNemotron.MODEL; else -> GROQ_MODEL }
        val chosenProvider = when { gemini -> "gemini"; zaiModel != null -> "zai"; typhoon -> "typhoon"; openRouter -> "openrouter"; else -> "groq" }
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
        fun request() = Request.Builder().url(when { gemini -> com.universal.agent.grok.GeminiCloud.BASE_URL+"/chat/completions"; zaiModel != null -> com.universal.agent.grok.ZaiCloud.BASE_URL+"/chat/completions"; typhoon -> com.universal.agent.grok.TyphoonCloud.BASE_URL+"/chat/completions"; openRouter -> com.universal.agent.grok.OpenRouterNemotron.BASE_URL+"/chat/completions"; else -> GROQ_ENDPOINT }).header("Authorization","Bearer $key")
            .post((when { gemini -> com.universal.agent.grok.GeminiCloud.request(body); zaiModel != null -> com.universal.agent.grok.ZaiCloud.request(body); typhoon -> com.universal.agent.grok.TyphoonCloud.request(body); openRouter -> com.universal.agent.grok.OpenRouterNemotron.request(body); else -> body }).toString().toRequestBody("application/json".toMediaType())).build()
        var formatRetried=false
        var quotaRetried=false
        var gemini503Retries=0
        while (true) {
            try {
                return send(request(), 32769L, { response -> groqReply(response, typhoon, accepted) }, canRetrySchema = !typhoon && !gemini && zaiModel == null && !targetOnly && !formatRetried, directGroq = chosenProvider == "groq", providerName = when(chosenProvider) {
                        "gemini" -> "Gemini"; "typhoon" -> "Typhoon AI"; "zai" -> "Z.ai"; "openrouter" -> "OpenRouter"; else -> "Groq"
                    })
            } catch (error: RemotePlanUnavailable) {
                if (gemini && error.diagnostic == "http_503" && gemini503Retries < 2) {
                    val waitMs = if (gemini503Retries == 0) 1_500L else 3_000L
                    gemini503Retries++
                    delay(waitMs)
                    continue
                }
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
