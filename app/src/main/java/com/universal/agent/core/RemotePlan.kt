package com.universal.agent.core

import kotlinx.coroutines.suspendCancellableCoroutine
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

internal class RemotePlanUnavailable(message: String) : IllegalStateException(message)

/** Paired planners return a short legacy plan. Groq returns one bounded intent. */
internal class RemotePlan(private val client: OkHttpClient = transport) {
    data class Link(val url: HttpUrl, val token: String) {
        override fun toString() = "Planner(${url.host})"
    }

    companion object {
        const val GROQ_MODEL = "qwen/qwen3.8-27b"
        private const val GROQ_ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"
        private val transport by lazy {
            OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS)
                .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
        }
        fun link(site: String, token: String): Link {
            val base = site.trim().toHttpUrlOrNull()
            require(base != null && base.isHttps && base.username.isEmpty() && base.password.isEmpty() &&
                base.query == null && base.fragment == null && base.encodedPath == "/") { "Yalnızca HTTPS site adresini gir." }
            require(token.matches(Regex("[0-9a-fA-F]{64}"))) { "64 haneli eşleştirme kodunu kontrol et." }
            return Link(base.newBuilder().addPathSegments(".netlify/functions/orbit-plan").build(),token)
        }

        private val sensitive = Regex("""\b(?:(?:şifre|sifre|parola|password|otp|banka|kart|p[iı]n|[iı]ban|kred[iı]|hesabım|adresim|kimliğim|gizli|mesaj|sms|e-?posta|notlarım|rehberim|pasaport|hasta|saglik|konumum|mhrs|tahlil|sağlık|kimlik|e-?nabız|telefon numara|[iı]me[iı]|seri numara|serial number|doğrulama kodu|ödeme|satın|gönder|sil|açma|yapma|istemiyorum)\p{L}*)\b""")
        fun eligible(command: String): Boolean = eligibleNormalized(EverydayWording.rewrite(command))

        private fun eligibleNormalized(command: String): Boolean =!TextQr.isRequest(command) && (PhotoPair.parse(command)==null) && !ShiftLedger.isRequest(command) && !ParcelTracking.isRequest(command) && !LocalReminder.isRequest(command) && PhotoPrivacy.parse(command)==null && !GroceryList.isRequest(command) && !ZipPreview.matches(command) && !CalendarInvite.matches(command) && !MapLookup.isRequest(command) && !PhotoText.matches(command) && !AudioClip.isRequest(command) && !ScreenDimming.matches(command) && !BatteryTemperatureRequest.matches(command) && !CurrentKeyboard.matches(command) && !ScreenshotQr.matches(command) && !FileCompare.matches(command) && InstalledAppVersion.parse(command)==null && !ContactDraft.isRequest(command) && !LinkQr.isRequest(command) && LockNoticePrivacy.parse(command)==null && !PhotoTakenTime.matches(command) && BackupCheck.parse(command)==null && AppPermissionHelp.parse(command)==null && !HeadphoneHelp.matches(command) && PhotoRotation.parse(command)==null && DownloadFinder.parse(command)==null && TrashGuide.parse(command)==null && !DialDraft.isRequest(command) && !DailyAlarm.isRequest(command) && AppNotificationHelp.parse(command)==null && !DailyTimer.isRequest(command) && !PdfSlice.isRequest(command) && !PhotoPdf.matchesMultiple(command) && !PhotoPdf.matches(command) && !PhotoCopy.isRequest(command) && !AttachmentLimit.isRequest(command) && !ImageFacts.isRequest(command) && !TextFileReader.isRequest(command) && !TextFileExport.isRequest(command) && !RandomChoice.isRequest(command) && !TextRedaction.isRequest(command) && !SmsDraftCommand.isRequest(command) && !CalendarDraftCommand.isRequest(command) && !CommandCatalog.isRequest(command) && !NoteCommand.isRequest(command) && !LargePrintCommand.isRequest(command) && !RingerHelp.matches(command) && !ChargeHelp.matches(command) && !InternetHelp.matches(command) && !DeviceStatusSummary.matches(command) && !SpeechCommand.isRequest(command) && !LocalTextTools.isRequest(command) && DirectSettingsPages.parse(command) == null && command.isNotBlank() && command.length <= 240 &&
            command.all { it.isLetter() || it in " .,!?'’-" } &&
            !sensitive.containsMatchIn(command.lowercase(java.util.Locale.forLanguageTag("tr"))) &&
            !sensitive.containsMatchIn(command.lowercase(java.util.Locale.ROOT)) &&
            !command.contains(Regex("""[a-zA-Z]\.[a-zA-Z]"""))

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

    suspend fun groq(key: String, command: String, localPlanAvailable: Boolean = false): GroqIntent {
        require(eligible(command))
        require(key.startsWith("gsk_") && key.none(Char::isWhitespace)) { "Groq API anahtarını kontrol et." }
        val messages = JSONArray()
            .put(JSONObject().put("role","system").put("content", GroqIntent.INSTRUCTIONS + "\n" + GroqIntent.catalog +
                "\nTrusted application signal: exact local plan available = $localPlanAvailable."))
            .put(JSONObject().put("role","user").put("content",command))
        val body = JSONObject().put("model",GROQ_MODEL).put("messages",messages)
            .put("temperature",0).put("reasoning_effort","none").put("max_completion_tokens",96)
            .put("response_format", GroqIntent.format())
        val request = Request.Builder().url(GROQ_ENDPOINT).header("Authorization","Bearer $key")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        return send(request, 32769L, ::groqReply)
    }

    private fun groqReply(raw: String): GroqIntent {
        val choices = JSONObject(raw).getJSONArray("choices")
        require(choices.length() == 1)
        val answer = choices.getJSONObject(0)
        val msg = answer.getJSONObject("message")
        require(answer.getString("finish_reason") == "stop" && msg.getString("role") == "assistant")
        require(msg.isNull("tool_calls") && msg.isNull("function_call") && msg.isNull("refusal"))
        val text = (msg.get("content") as String).trim()
        require(text.length <= 512)
        return GroqIntent.decode(text)
    }

    private suspend fun <T : Any> send(request: Request, limit: Long, decodeReply: (String) -> T): T {
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                private fun fail() = continuation.resumeWithException(RemotePlanUnavailable(
                    "Sunucu yanıtı doğrulanamadı. Telefonunda işlem yapılmadı."))
                override fun onFailure(call: Call, e: IOException) = fail()
                override fun onResponse(call: Call, response: Response) {
                    if (response.code == 429) {
                        response.close()
                        continuation.resumeWithException(RemotePlanUnavailable(
                            "Groq veya sunucu istek sınırına ulaştı. Desteklenen telefon görevleri çalışmaya devam eder."))
                        return
                    }
                    if (response.code != 200) {
                        response.close()
                        continuation.resumeWithException(RemotePlanUnavailable(
                            "Plan alınamadı (HTTP ${response.code}). Telefonda işlem yapılmadı."))
                        return
                    }
                    val steps = runCatching {
                        response.use {
                            val body = checkNotNull(it.body)
                            check(it.code == 200 && body.contentType()?.subtype == "json")
                            check(!body.source().request(limit))
                            decodeReply(body.string())
                        }
                    }.getOrNull()
                    if (steps == null) fail() else continuation.resume(steps)
                }
            })
        }
    }
}
