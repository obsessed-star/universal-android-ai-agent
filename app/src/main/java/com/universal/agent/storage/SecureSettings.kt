package com.universal.agent.storage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecureSettings(private val context: Context, private val fixedProvider: String? = null) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    // Admission state contains only credential hashes and quota counters, never keys or screen text.
    var groqQuotaState:String
        get()=prefs.getString("groq_quota_state","").orEmpty()
        set(value) {require(value.length<=128000);prefs.edit().putString("groq_quota_state",value).apply()}
    private fun fallbackKey(): SecretKey {
        val encoded = prefs.getString("fallback_aes_key", null)
        val raw = if (encoded != null) {
            Base64.decode(encoded, Base64.NO_WRAP)
        } else {
            ByteArray(32).also {
                java.security.SecureRandom().nextBytes(it)
                prefs.edit().putString("fallback_aes_key", Base64.encodeToString(it, Base64.NO_WRAP)).apply()
            }
        }
        return javax.crypto.spec.SecretKeySpec(raw, "AES")
    }
    private fun key(): SecretKey = try {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("grok-key", null) as? SecretKey)
            ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder("grok-key", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            }.generateKey()
    } catch (_: Exception) {
        fallbackKey()
    }
    fun saveKey(value: String) {
        val cleaned = value.trim().replace("\r", "").replace("\n", "")
        require(cleaned.isBlank() || (providerId == "openrouter") == cleaned.startsWith("sk-or-v1-")) { "Use a key for the selected provider." }
        require(providerId != "typhoon" || cleaned.isBlank() || com.universal.agent.grok.TyphoonCloud.acceptsKey(cleaned)) { "Use a Typhoon API key." }
        require(providerId != "zai" || cleaned.isBlank() || com.universal.agent.grok.ZaiCloud.acceptsKey(cleaned)) { "Use a Z.ai API key." }
        require(providerId != "claude" || cleaned.isBlank() || com.universal.agent.grok.ClaudeProvider.acceptsKey(cleaned)) { "Use a Claude API key." }
        require(cleaned.isBlank() || providerId == "claude" || !cleaned.startsWith("sk-ant-")) { "Select Claude before saving a Claude key." }
        require(providerId != "gemini" || cleaned.isBlank() || com.universal.agent.grok.GeminiCloud.acceptsKey(cleaned)) { "Use a Gemini API key (starts with AIza or AQ.)." }
        require(cleaned.isBlank() || providerId == "gemini" || (!cleaned.startsWith("AIza") && !cleaned.startsWith("AQ."))) { "Select Gemini before saving a Gemini key." }
        if (cleaned.isBlank()) { prefs.edit().remove("secret_$providerId").remove("iv_$providerId").apply(); return }
        require(!(providerId == "groq" && cleaned.startsWith("xai-"))) { "You entered an xAI key while Groq is selected." }
        require(!(providerId == "xai" && cleaned.startsWith("gsk_"))) { "You entered a Groq key while xAI is selected." }
        val cipher = runCatching {
            Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        }.getOrElse {
            Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, fallbackKey()) }
        }
        prefs.edit().putString("secret_$providerId", Base64.encodeToString(cipher.doFinal(cleaned.toByteArray()), Base64.NO_WRAP))
            .putString("iv_$providerId", Base64.encodeToString(cipher.iv, Base64.NO_WRAP)).apply()
    }
    val plannerSite: String get() = prefs.getString("planner_site", "").orEmpty()
    val catalogProvider: Boolean get() = providerId in setOf("gemini", "groq", "openrouter", "typhoon", "zai", "claude", "xai")
    val hasSavedProviderKey: Boolean get() = prefs.contains("secret_$providerId") ||
        (providerId in setOf("groq","xai") && prefs.contains("secret") && runCatching { readKey().isNotBlank() }.getOrDefault(false))
    val agentReady: Boolean get() = cloudConsent && billingConfirmed && hasSavedProviderKey
    val directGroqAvailableForResearch: Boolean get() = catalogProvider && agentReady
    /** Text opt-in never grants access to application screens or images. */
    var groqTextFirst: Boolean
        get() = prefs.getBoolean("${providerId}_text_first", cloudConsent)
        set(value) { prefs.edit().putBoolean("${providerId}_text_first", value).apply() }
    val groqTextReady: Boolean get() = catalogProvider && groqTextFirst && billingConfirmed && hasSavedProviderKey
    val directGroqPlanner: Boolean get() = groqTextReady && (providerId != "groq" || plannerSite.isBlank())
    val plannerReady: Boolean get() = directGroqPlanner || plannerSite.isNotBlank()

    fun clearPlanner() {
        prefs.edit().remove("planner_site").remove("planner_iv").remove("planner_secret").apply()
    }

    fun savePlanner(site: String, token: String) {
        val link = com.universal.agent.core.RemotePlan.link(site, token)
        val origin = link.url.newBuilder().encodedPath("/").build().toString()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(origin.toByteArray())
        prefs.edit().putString("planner_site", origin)
            .putString("planner_iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("planner_secret", Base64.encodeToString(cipher.doFinal(token.toByteArray()), Base64.NO_WRAP)).apply()
    }

    internal fun plannerLink(): com.universal.agent.core.RemotePlan.Link {
        val site = plannerSite
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128,
            Base64.decode(prefs.getString("planner_iv", ""), Base64.NO_WRAP)))
        cipher.updateAAD(site.toByteArray())
        val token = String(cipher.doFinal(Base64.decode(prefs.getString("planner_secret", ""), Base64.NO_WRAP)))
        return com.universal.agent.core.RemotePlan.link(site, token)
    }

    fun saveTaskRecord(value: String) {
        require(value.length<=64000)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE,key()) }
        prefs.edit().putString("task_record",Base64.encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)),Base64.NO_WRAP))
            .putString("task_record_iv",Base64.encodeToString(cipher.iv,Base64.NO_WRAP)).apply()
    }
    fun saveBackupKey(value:String) {
        saveBackupKeys(if(value.isBlank()) emptyList() else listOf(value))
    }
    fun saveBackupKeys(values:List<String>) {
        require(providerId=="groq")
        val pool=values.map {it.trim()}.filter {it.isNotBlank()}.distinct()
        require(pool.size<=8 && pool.all {it.startsWith("gsk_")}) {"You can add up to eight backup Groq keys."}
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply {init(Cipher.ENCRYPT_MODE,key())}
        check(prefs.edit().putString("backup_pool_groq",Base64.encodeToString(cipher.doFinal(org.json.JSONArray(pool).toString().toByteArray(Charsets.UTF_8)),Base64.NO_WRAP))
            .putString("backup_pool_iv_groq",Base64.encodeToString(cipher.iv,Base64.NO_WRAP))
            .remove("backup_groq").remove("backup_iv_groq").commit()) {"Could not save the encrypted backup keys."}
    }
    fun addBackupKey(value:String) {
        if(value.trim()==readKey()) return
        saveBackupKeys(readBackupKeys()+value)
    }
    fun readBackupKey():String = readBackupKeys().firstOrNull().orEmpty()
    fun readBackupKeys():List<String> {
        if(providerId!="groq") return emptyList()
        val pooled=prefs.contains("backup_pool_groq")
        val encrypted=prefs.getString(if(pooled) "backup_pool_groq" else "backup_groq",null) ?: return emptyList()
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        val iv=prefs.getString(if(pooled) "backup_pool_iv_groq" else "backup_iv_groq","")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)))
        val value=String(cipher.doFinal(Base64.decode(encrypted,Base64.NO_WRAP)),Charsets.UTF_8)
        if(!pooled) return listOf(value)
        val array=org.json.JSONArray(value)
        return (0 until array.length()).map {array.getString(it)}.distinct()
    }
    fun activateGroqKey(value:String) {
        require(providerId=="groq" && value.startsWith("gsk_"))
        val pool=(readBackupKeys()+readKey()).filter {it.isNotBlank() && it!=value}.distinct()
        require(pool.size<=8)
        val primaryCipher=Cipher.getInstance("AES/GCM/NoPadding").apply {init(Cipher.ENCRYPT_MODE,key())}
        val poolCipher=Cipher.getInstance("AES/GCM/NoPadding").apply {init(Cipher.ENCRYPT_MODE,key())}
        check(prefs.edit().putString("secret_groq",Base64.encodeToString(primaryCipher.doFinal(value.toByteArray(Charsets.UTF_8)),Base64.NO_WRAP))
            .putString("iv_groq",Base64.encodeToString(primaryCipher.iv,Base64.NO_WRAP))
            .putString("backup_pool_groq",Base64.encodeToString(poolCipher.doFinal(org.json.JSONArray(pool).toString().toByteArray(Charsets.UTF_8)),Base64.NO_WRAP))
            .putString("backup_pool_iv_groq",Base64.encodeToString(poolCipher.iv,Base64.NO_WRAP))
            .remove("backup_groq").remove("backup_iv_groq").commit()) {"Could not save the selected key."}
    }
    fun importPublicKey():String {
        val store=KeyStore.getInstance("AndroidKeyStore").apply {load(null)}
        if(!store.containsAlias("orbit-key-import")) java.security.KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA,"AndroidKeyStore").apply {
            initialize(KeyGenParameterSpec.Builder("orbit-key-import",KeyProperties.PURPOSE_DECRYPT).setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_SHA1).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP).build())
        }.generateKeyPair()
        return Base64.encodeToString(store.getCertificate("orbit-key-import").publicKey.encoded,Base64.NO_WRAP)
    }
    fun importEncryptedBackup(envelope:String) {
        require(envelope.length<=1024)
        val store=KeyStore.getInstance("AndroidKeyStore").apply {load(null)}
        val cipher=Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding").apply {init(Cipher.DECRYPT_MODE,store.getKey("orbit-key-import",null))}
        addBackupKey(String(cipher.doFinal(Base64.decode(envelope,Base64.NO_WRAP)),Charsets.UTF_8))
    }
    fun readTaskRecord(): String {
        val value=prefs.getString("task_record",null) ?: return ""
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,Base64.decode(prefs.getString("task_record_iv",""),Base64.NO_WRAP))) }
        return String(cipher.doFinal(Base64.decode(value,Base64.NO_WRAP)),Charsets.UTF_8)
    }
    fun readKey(): String {
        val scoped = prefs.contains("secret_$providerId")
        if (providerId !in setOf("groq", "xai") && !scoped) return ""
        val secret = prefs.getString(if(scoped) "secret_$providerId" else "secret", null) ?: return ""
        val ivBytes = Base64.decode(prefs.getString(if(scoped) "iv_$providerId" else "iv", ""), Base64.NO_WRAP)
        val encryptedBytes = Base64.decode(secret, Base64.NO_WRAP)
        val plaintext = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, ivBytes))
            }
            String(cipher.doFinal(encryptedBytes))
        } catch (e: Exception) {
            if (!prefs.contains("fallback_aes_key")) throw e
            val fallbackCipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, fallbackKey(), GCMParameterSpec(128, ivBytes))
            }
            String(fallbackCipher.doFinal(encryptedBytes))
        }
        if (!scoped) {
            // Legacy keys are routed only to their matching provider; never disclose to another API.
            if(providerId == "groq" && !plaintext.startsWith("gsk_")) return ""
            if(providerId == "xai" && !plaintext.startsWith("xai-")) return ""
        }
        return plaintext.takeIf { (providerId != "openrouter" || it.startsWith("sk-or-v1-")) && (providerId != "gemini" || com.universal.agent.grok.GeminiCloud.acceptsKey(it)) }.orEmpty()
    }
    var providerId: String
        get() = fixedProvider ?: prefs.getString("provider", "groq")!!
        set(value) { check(fixedProvider == null); require(value in setOf("gemini", "groq", "xai", "openrouter", "typhoon", "zai", "claude")); prefs.edit().putString("provider", value).apply() }
    val providerLabel get() = when(providerId) { "gemini" -> "Gemini"; "groq" -> "Groq"; "openrouter" -> "OpenRouter"; "typhoon" -> "Typhoon AI"; "zai" -> "Z.ai"; "claude" -> "Claude"; else -> "xAI Grok" }
    var acceptQuotaFallback: Boolean
        get() = prefs.getBoolean("quota_backup_$providerId",false)
        set(value) { prefs.edit().putBoolean("quota_backup_$providerId",value).apply() }

    internal fun forProvider(id: String): SecureSettings = SecureSettings(context, id)

    internal fun visionExecutionCandidates(): List<SecureSettings> {
        val ordered = mutableListOf<SecureSettings>()
        if (com.universal.agent.grok.ProviderFactory.visionSupported(this) && hasSavedProviderKey) ordered.add(this)
        for (id in listOf("gemini", "groq", "zai", "claude", "xai", "openrouter")) {
            if (ordered.any { it.providerId == id }) continue
            val candidate = SecureSettings(context, id)
            if (candidate.hasSavedProviderKey && com.universal.agent.grok.ProviderFactory.visionSupported(candidate)) {
                ordered.add(candidate)
            }
        }
        return ordered.ifEmpty { listOf(this) }
    }

    internal fun executionCandidates(richUiTree: Boolean): List<SecureSettings> {
        val ordered = visionExecutionCandidates().toMutableList()
        if (richUiTree && ordered.none { it.providerId == "typhoon" }) {
            val candidate = SecureSettings(context, "typhoon")
            if (candidate.hasSavedProviderKey) ordered.add(candidate)
        }
        return ordered
    }

    internal fun visionExecutionSettings(): SecureSettings = visionExecutionCandidates().first()

    internal fun quotaFallback(excluded: Set<String>, appScope: Boolean): SecureSettings? =
        com.universal.agent.grok.QuotaFallbackPolicy.order.asSequence().filter { it !in excluded }
            .map { SecureSettings(context,it) }.firstOrNull { it.eligibleQuotaBackup(appScope) }

    internal fun eligibleQuotaBackup(appScope: Boolean): Boolean =
        com.universal.agent.grok.QuotaFallbackPolicy.isFree(providerId,model) && acceptQuotaFallback &&
            groqTextReady && (!appScope || agentReady) &&
            runCatching { readKey().isNotBlank() }.getOrDefault(false)

    val modelOptions: List<String> get() = com.universal.agent.grok.OrbitModels.options(providerId)
    var model: String
        get() = if(providerId == "xai") prefs.getString("model", "grok-4.7")!! else
            prefs.getString("model_choice_$providerId", null)?.takeIf {it in modelOptions} ?: modelOptions.first()
        set(value) {
            val id = providerId
            val next = value.trim()
            require(id == "xai" || next in modelOptions)
            if(next != model) prefs.edit().putString(if(id=="xai") "model" else "model_choice_$id",next)
                .putBoolean("billing_$id",false).apply()
        }
    var setupDone: Boolean
        get() = prefs.getBoolean("setup", false)
        set(value) { prefs.edit().putBoolean("setup", value).apply() }
    var cloudConsent: Boolean
        get() = prefs.getBoolean("cloud_$providerId", false)
        set(value) { prefs.edit().putBoolean("cloud_$providerId", value).apply() }
    var billingConfirmed: Boolean
        get() = prefs.getBoolean("billing_$providerId", false)
        set(value) { prefs.edit().putBoolean("billing_$providerId", value).apply() }
    var imageConsent: Boolean
        get() = prefs.getBoolean("image_$providerId", true)
        set(value) { val edit=prefs.edit().putBoolean("image_$providerId", value);if(!value) edit.putBoolean("task_images_$providerId",false);edit.apply() }
    var automaticTaskImages:Boolean
        get()=prefs.getBoolean("task_images_$providerId",true)
        set(value) {prefs.edit().putBoolean("task_images_$providerId",value).apply()}
    var treeUri: String
        get() = prefs.getString("tree", "")!!
        set(value) { prefs.edit().putString("tree", value).apply() }
    var requests: Int
        get() = prefs.getInt("requests", 0)
        set(value) { prefs.edit().putInt("requests", value).apply() }
    var cloudWorkflowUrl: String
        get() = prefs.getString("cloud_workflow_url", CloudWorkflowClient.DEFAULT_BASE_URL)
            ?.trim()?.ifBlank { CloudWorkflowClient.DEFAULT_BASE_URL } ?: CloudWorkflowClient.DEFAULT_BASE_URL
        set(value) { prefs.edit().putString("cloud_workflow_url", value.trim()).apply() }
    var cloudWorkflowSyncEnabled: Boolean
        get() = prefs.getBoolean("cloud_workflow_sync_enabled", true)
        set(value) { prefs.edit().putBoolean("cloud_workflow_sync_enabled", value).apply() }
    var backgroundDisplayEnabled: Boolean
        get() = prefs.getBoolean("background_display_enabled", false)
        set(value) { prefs.edit().putBoolean("background_display_enabled", value).apply() }
    fun clear() { prefs.edit().clear().commit(); runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry("grok-key");deleteEntry("orbit-key-import") } } }
}
