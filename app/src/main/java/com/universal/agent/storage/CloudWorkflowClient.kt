package com.universal.agent.storage

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Fail-open HTTP client for Zerage's Cloudflare Workers + D1 central micro-workflow library.
 * Any network, timeout, or parse failure degrades silently so offline-first execution never breaks.
 */
object CloudWorkflowClient {
    const val DEFAULT_BASE_URL = "https://zerage-workflows-api.zerage-wf.workers.dev"

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val SENSITIVE_PATTERN = Regex(
        """(?i)(?:password|passwd|parola|sifre|pin_code|otp|cvv|cvc|iban|credit[_ -]?card|card[_ -]?number|kart[_ -]?no|bearer\s+[a-z0-9._-]+|sk-[a-z0-9_-]{12,}|gsk_[a-z0-9_-]{12,}|aiza[a-z0-9_-]{20,}|[a-z0-9._%+-]+@[a-z0-9.-]+\.[a-z]{2,}|\+?\d[\d\s()-]{8,}\d)"""
    )

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(3500, TimeUnit.MILLISECONDS)
            .readTimeout(3500, TimeUnit.MILLISECONDS)
            .writeTimeout(3500, TimeUnit.MILLISECONDS)
            .build()
    }

    fun isSafeToShare(wf: LearnedWorkflow): Boolean {
        if (wf.status != LearnedWorkflow.STATUS_VERIFIED) return false
        if (wf.actions.isEmpty() || wf.actions.size > 20) return false
        val key = wf.goalKey.trim().lowercase()
        if (key.isBlank() || key in LearnedWorkflowStore.TOO_GENERIC_KEYS) return false
        if (wf.name.isBlank()) return false
        for (action in wf.actions) {
            val blob = "${action.argsJson} ${action.targetText} ${action.targetViewId}"
            if (SENSITIVE_PATTERN.containsMatchIn(blob)) return false
            if (action.tool == "type_text") {
                val typed = runCatching { JSONObject(action.argsJson).optString("text", "") }.getOrDefault("")
                if (typed.length > 40 && !typed.contains("{{") && !typed.startsWith("http")) return false
            }
        }
        return true
    }

    fun buildUpsertPayload(workflows: List<LearnedWorkflow>): String {
        val arr = JSONArray()
        for (wf in workflows.filter(::isSafeToShare).take(20)) {
            arr.put(wf.toJson())
        }
        return JSONObject().put("workflows", arr).toString()
    }

    fun parseSearchResponse(body: String): List<LearnedWorkflow> = runCatching {
        val root = JSONObject(body)
        if (!root.optBoolean("ok", false)) return emptyList()
        val arr = root.optJSONArray("workflows") ?: return emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            runCatching { LearnedWorkflow.fromJson(obj.toString()) }
                .getOrNull()
                ?.takeIf { it.id.isNotBlank() && it.actions.isNotEmpty() }
        }
    }.getOrDefault(emptyList())

    private fun cleanBaseUrl(raw: String): String = raw.trim().trimEnd('/')

    fun search(
        baseUrl: String,
        packages: List<String>,
        query: String,
        limit: Int = 30
    ): List<LearnedWorkflow> {
        val clean = cleanBaseUrl(baseUrl)
        if (!clean.startsWith("https://") && !clean.startsWith("http://127.0.0.1")) return emptyList()
        return runCatching {
            val payload = JSONObject()
                .put("packages", JSONArray().apply { packages.distinct().take(120).forEach { put(it) } })
                .put("query", query.take(500))
                .put("limit", limit.coerceIn(1, 60))
                .toString()
            val req = Request.Builder()
                .url("$clean/v1/workflows/search")
                .post(payload.toRequestBody(JSON_MEDIA))
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                parseSearchResponse(resp.body?.string().orEmpty())
            }
        }.getOrDefault(emptyList())
    }

    fun upsert(baseUrl: String, workflows: List<LearnedWorkflow>): Int {
        val clean = cleanBaseUrl(baseUrl)
        if (!clean.startsWith("https://") && !clean.startsWith("http://127.0.0.1")) return 0
        val shareable = workflows.filter(::isSafeToShare)
        if (shareable.isEmpty()) return 0
        return runCatching {
            val req = Request.Builder()
                .url("$clean/v1/workflows/upsert")
                .post(buildUpsertPayload(shareable).toRequestBody(JSON_MEDIA))
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return 0
                JSONObject(resp.body?.string().orEmpty()).optInt("upserted", 0)
            }
        }.getOrDefault(0)
    }

    fun report(baseUrl: String, workflowId: String, success: Boolean): Boolean {
        val clean = cleanBaseUrl(baseUrl)
        if (workflowId.isBlank()) return false
        if (!clean.startsWith("https://") && !clean.startsWith("http://127.0.0.1")) return false
        return runCatching {
            val payload = JSONObject()
                .put("id", workflowId.trim())
                .put("success", success)
                .toString()
            val req = Request.Builder()
                .url("$clean/v1/workflows/report")
                .post(payload.toRequestBody(JSON_MEDIA))
                .build()
            http.newCall(req).execute().use { resp -> resp.isSuccessful }
        }.getOrDefault(false)
    }

    fun isSafeGuideToShare(guide: AppGuide): Boolean {
        val pkg = guide.appPackage.trim()
        val tip = guide.tip.trim()
        if (pkg.isBlank() || pkg.length > 180) return false
        if (tip.length !in AppGuideStore.MIN_TIP_LEN..280) return false
        if (SENSITIVE_PATTERN.containsMatchIn(tip)) return false
        return true
    }

    fun buildGuideUpsertPayload(guides: List<AppGuide>): String {
        val arr = JSONArray()
        for (g in guides.filter(::isSafeGuideToShare).take(15)) {
            arr.put(
                JSONObject()
                    .put("appPackage", g.appPackage.trim().lowercase())
                    .put("appLabel", g.appLabel.trim().take(100))
                    .put("category", g.category.trim().lowercase())
                    .put("tip", g.tip.trim().take(280))
            )
        }
        return JSONObject().put("guides", arr).toString()
    }

    fun parseGuideSearchResponse(body: String): List<AppGuide> = runCatching {
        val root = JSONObject(body)
        if (!root.optBoolean("ok", false)) return emptyList()
        val arr = root.optJSONArray("guides") ?: return emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            AppGuide.fromJson(obj)
        }
    }.getOrDefault(emptyList())

    fun searchGuides(
        baseUrl: String,
        packages: List<String>,
        query: String = "",
        limit: Int = 24
    ): List<AppGuide> {
        val clean = cleanBaseUrl(baseUrl)
        if (!clean.startsWith("https://") && !clean.startsWith("http://127.0.0.1")) return emptyList()
        return runCatching {
            val payload = JSONObject()
                .put("packages", JSONArray().apply { packages.distinct().take(120).forEach { put(it) } })
                .put("query", query.take(500))
                .put("limit", limit.coerceIn(1, 40))
                .toString()
            val req = Request.Builder()
                .url("$clean/v1/guides/search")
                .post(payload.toRequestBody(JSON_MEDIA))
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                parseGuideSearchResponse(resp.body?.string().orEmpty())
            }
        }.getOrDefault(emptyList())
    }

    fun upsertGuides(baseUrl: String, guides: List<AppGuide>): Int {
        val clean = cleanBaseUrl(baseUrl)
        if (!clean.startsWith("https://") && !clean.startsWith("http://127.0.0.1")) return 0
        val shareable = guides.filter(::isSafeGuideToShare)
        if (shareable.isEmpty()) return 0
        return runCatching {
            val req = Request.Builder()
                .url("$clean/v1/guides/upsert")
                .post(buildGuideUpsertPayload(shareable).toRequestBody(JSON_MEDIA))
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return 0
                JSONObject(resp.body?.string().orEmpty()).optInt("upserted", 0)
            }
        }.getOrDefault(0)
    }

    fun reportGuide(baseUrl: String, guideId: String, success: Boolean): Boolean {
        val clean = cleanBaseUrl(baseUrl)
        if (guideId.isBlank()) return false
        if (!clean.startsWith("https://") && !clean.startsWith("http://127.0.0.1")) return false
        return runCatching {
            val payload = JSONObject()
                .put("id", guideId.trim())
                .put("success", success)
                .toString()
            val req = Request.Builder()
                .url("$clean/v1/guides/report")
                .post(payload.toRequestBody(JSON_MEDIA))
                .build()
            http.newCall(req).execute().use { resp -> resp.isSuccessful }
        }.getOrDefault(false)
    }
}
