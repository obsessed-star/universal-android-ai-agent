package com.universal.agent.security

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Screens that cannot be safely shared are blocked before provider admission or image capture. */
internal object CloudPrivacy {
    private val privateRoots = setOf(
        "com.google.android.gm", "com.android.email", "com.microsoft.office.outlook",
        "com.google.android.apps.messaging", "com.android.messaging", "com.samsung.android.messaging",
        "com.whatsapp", "org.telegram.messenger", "org.thoughtcrime.securesms",
        "com.android.contacts", "com.google.android.contacts", "com.android.vending.billing"
    )
    private val sensitiveLabel = Regex("(?i)\\b(card number|security code|verification code|recovery phrase|passport number|kart numarası|güvenlik kodu|doğrulama kodu|t\\.?c\\.? kimlik|pasaport numarası)\\b")
    private val email = Regex("(?i)[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}")
    private val longDigits = Regex("(?<![0-9])[0-9](?:[ -]?[0-9]){10,18}(?![0-9])")
    private val textFields = setOf("text", "description", "stateDescription", "targetLabel", "label", "summary", "evidence")

    fun blockedPackage(packageName: String): Boolean {
        val pkg = packageName.lowercase(Locale.ROOT)
        return privateRoots.any { pkg == it || pkg.startsWith("$it.") }
    }

    fun blockedScreen(screen: JSONObject): Boolean {
        if (blockedPackage(screen.optString("package"))) return true
        val nodes = screen.optJSONArray("nodes") ?: return false
        return (0 until nodes.length()).any { index ->
            val node = nodes.optJSONObject(index) ?: return@any false
            node.optBoolean("password") || sensitiveLabel.containsMatchIn(node.optString("text") + " " + node.optString("description"))
        }
    }

    fun forProvider(value: JSONObject): JSONObject = JSONObject().also { clean ->
        value.keys().forEach { key ->
            val field = value.opt(key)
            clean.put(key, if (key in textFields && field is String) redact(field) else when (field) {
                is JSONObject -> forProvider(field)
                is JSONArray -> array(field)
                else -> field
            })
        }
    }

    private fun array(input: JSONArray): JSONArray = JSONArray().also { clean ->
        for (i in 0 until input.length()) {
            clean.put(when (val field = input.opt(i)) {
                is JSONObject -> forProvider(field)
                is JSONArray -> array(field)
                else -> field
            })
        }
    }

    private fun redact(text: String): String = longDigits.replace(email.replace(text, "[gizli e-posta]"), "[gizli sayı]")
}
