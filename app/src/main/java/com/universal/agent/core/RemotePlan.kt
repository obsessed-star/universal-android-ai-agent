package com.universal.agent.core

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A remote suggestion can contain at most three action names. No Android tools are exposed. */
internal class RemotePlan(private val client: OkHttpClient = transport) {
    data class Link(val url: HttpUrl, val token: String) {
        override fun toString() = "Planner(${url.host})"
    }

    companion object {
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

        private val sensitive = Regex("""\b(?:(?:şifre|parola|password|otp|banka|kart|mhrs|tahlil|sağlık|kimlik|e-?nabız|telefon numara|doğrulama kodu|ödeme|satın|gönder|sil|açma|yapma|istemiyorum)\p{L}*)\b""")
        fun eligible(command: String): Boolean = command.isNotBlank() && command.length <= 240 &&
            command.all { it.isLetter() || it in " .,!?'’-" } &&
            !sensitive.containsMatchIn(command.lowercase(java.util.Locale.forLanguageTag("tr"))) &&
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
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                private fun fail() = continuation.resumeWithException(IllegalStateException(
                    "Sunucu yanıtı doğrulanamadı. Telefonunda işlem yapılmadı."))
                override fun onFailure(call: Call, e: IOException) = fail()
                override fun onResponse(call: Call, response: Response) {
                    val steps = runCatching {
                        response.use {
                            val body = checkNotNull(it.body)
                            check(it.code == 200 && body.contentType()?.subtype == "json")
                            check(!body.source().request(2049))
                            decode(body.string())
                        }
                    }.getOrNull()
                    if (steps == null) fail() else continuation.resume(steps)
                }
            })
        }
    }
}
