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

class SecureSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("grok-key", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("grok-key", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun saveKey(value: String) {
        if (value.isBlank()) { prefs.edit().remove("secret_$providerId").remove("iv_$providerId").apply(); return }
        require(!(providerId == "groq" && value.trim().startsWith("xai-"))) { "Bu bir xAI anahtarı; Groq seçili." }
        require(!(providerId == "xai" && value.trim().startsWith("gsk_"))) { "Bu bir Groq anahtarı; xAI seçili." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        prefs.edit().putString("secret_$providerId", Base64.encodeToString(cipher.doFinal(value.trim().toByteArray()), Base64.NO_WRAP))
            .putString("iv_$providerId", Base64.encodeToString(cipher.iv, Base64.NO_WRAP)).apply()
    }
    fun saveTaskRecord(value: String) {
        require(value.length<=64000)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE,key()) }
        prefs.edit().putString("task_record",Base64.encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)),Base64.NO_WRAP))
            .putString("task_record_iv",Base64.encodeToString(cipher.iv,Base64.NO_WRAP)).apply()
    }
    fun saveBackupKey(value:String) {
        require(providerId=="groq")
        if(value.isBlank()) {prefs.edit().remove("backup_groq").remove("backup_iv_groq").apply();return}
        require(value.trim().startsWith("gsk_")) {"Groq yedek anahtarı gerekli"}
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply {init(Cipher.ENCRYPT_MODE,key())}
        prefs.edit().putString("backup_groq",Base64.encodeToString(cipher.doFinal(value.trim().toByteArray()),Base64.NO_WRAP))
            .putString("backup_iv_groq",Base64.encodeToString(cipher.iv,Base64.NO_WRAP)).apply()
    }
    fun readBackupKey():String {
        if(providerId!="groq") return ""
        val encrypted=prefs.getString("backup_groq",null) ?: return ""
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply {init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,Base64.decode(prefs.getString("backup_iv_groq",""),Base64.NO_WRAP)))}
        return String(cipher.doFinal(Base64.decode(encrypted,Base64.NO_WRAP)),Charsets.UTF_8)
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
        saveBackupKey(String(cipher.doFinal(Base64.decode(envelope,Base64.NO_WRAP)),Charsets.UTF_8))
    }
    fun readTaskRecord(): String {
        val value=prefs.getString("task_record",null) ?: return ""
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,Base64.decode(prefs.getString("task_record_iv",""),Base64.NO_WRAP))) }
        return String(cipher.doFinal(Base64.decode(value,Base64.NO_WRAP)),Charsets.UTF_8)
    }
    fun readKey(): String {
        val scoped = prefs.contains("secret_$providerId")
        val secret = prefs.getString(if(scoped) "secret_$providerId" else "secret", null) ?: return ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(prefs.getString(if(scoped) "iv_$providerId" else "iv", ""), Base64.NO_WRAP)))
        }
        val plaintext = String(cipher.doFinal(Base64.decode(secret, Base64.NO_WRAP)))
        if (!scoped) {
            // Legacy keys are routed only to their matching provider; never disclose to another API.
            if(providerId == "groq" && !plaintext.startsWith("gsk_")) return ""
            if(providerId == "xai" && !plaintext.startsWith("xai-")) return ""
        }
        return plaintext
    }
    var providerId: String
        get() = prefs.getString("provider", "groq")!!
        set(value) { require(value in setOf("groq", "xai")); prefs.edit().putString("provider", value).apply() }
    val providerLabel get() = if(providerId == "groq") "Groq" else "xAI Grok"
    var model: String
        get() = if(providerId == "groq") prefs.getString("model_groq", "openai/gpt-oss-120b")!! else prefs.getString("model", "grok-4.7")!!
        set(value) { prefs.edit().putString(if(providerId == "groq") "model_groq" else "model", value.trim()).apply() }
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
        get() = prefs.getBoolean("image_$providerId", false)
        set(value) { val edit=prefs.edit().putBoolean("image_$providerId", value);if(!value) edit.putBoolean("task_images_$providerId",false);edit.apply() }
    var automaticTaskImages:Boolean
        get()=prefs.getBoolean("task_images_$providerId",false)
        set(value) {prefs.edit().putBoolean("task_images_$providerId",value).apply()}
    var treeUri: String
        get() = prefs.getString("tree", "")!!
        set(value) { prefs.edit().putString("tree", value).apply() }
    var taskUsesCloud: Boolean
        get() = prefs.getBoolean("task_cloud", cloudConsent && billingConfirmed)
        set(value) { prefs.edit().putBoolean("task_cloud", value).apply() }
    var requests: Int
        get() = prefs.getInt("requests", 0)
        set(value) { prefs.edit().putInt("requests", value).apply() }
    fun clear() { prefs.edit().clear().commit(); KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry("grok-key");deleteEntry("orbit-key-import") } }
}
