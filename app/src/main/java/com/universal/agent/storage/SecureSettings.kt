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
        if (value.isBlank()) { prefs.edit().remove("secret").remove("iv").apply(); return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        prefs.edit().putString("secret", Base64.encodeToString(cipher.doFinal(value.trim().toByteArray()), Base64.NO_WRAP))
            .putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP)).apply()
    }
    fun readKey(): String {
        val secret = prefs.getString("secret", null) ?: return ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(prefs.getString("iv", ""), Base64.NO_WRAP)))
        }
        return String(cipher.doFinal(Base64.decode(secret, Base64.NO_WRAP)))
    }
    var model: String
        get() = prefs.getString("model", "grok-4.7")!!
        set(value) { prefs.edit().putString("model", value.trim()).apply() }
    var setupDone: Boolean
        get() = prefs.getBoolean("setup", false)
        set(value) { prefs.edit().putBoolean("setup", value).apply() }
    var cloudConsent: Boolean
        get() = prefs.getBoolean("cloud", false)
        set(value) { prefs.edit().putBoolean("cloud", value).apply() }
    var billingConfirmed: Boolean
        get() = prefs.getBoolean("billing", false)
        set(value) { prefs.edit().putBoolean("billing", value).apply() }
    var imageConsent: Boolean
        get() = prefs.getBoolean("image", false)
        set(value) { prefs.edit().putBoolean("image", value).apply() }
    var treeUri: String
        get() = prefs.getString("tree", "")!!
        set(value) { prefs.edit().putString("tree", value).apply() }
    var requests: Int
        get() = prefs.getInt("requests", 0)
        set(value) { prefs.edit().putInt("requests", value).apply() }
    fun clear() { prefs.edit().clear().commit(); KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry("grok-key") } }
}
