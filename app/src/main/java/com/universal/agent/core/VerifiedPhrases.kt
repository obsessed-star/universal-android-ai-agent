package com.universal.agent.core

import android.content.Context
import java.security.MessageDigest
import java.util.Locale

internal object VerifiedPhrases {
    // Restrict learning to single device facts. Never learn arguments, app data or mutations.
    private val facts = setOf(GroqIntent.WIFI_STATUS, GroqIntent.WIFI_LINK, GroqIntent.BATTERY_LEVEL,
        GroqIntent.CHARGE_STATUS, GroqIntent.ACTIVE_CONNECTION, GroqIntent.INTERNET_STATUS,
        GroqIntent.AUTO_BRIGHTNESS_STATUS, GroqIntent.AUTO_ROTATE_STATUS, GroqIntent.RINGER_MODE_STATUS,
        GroqIntent.SCREEN_TIMEOUT_STATUS, GroqIntent.BLUETOOTH_STATUS, GroqIntent.AIRPLANE_STATUS,
        GroqIntent.POWER_SAVER_STATUS, GroqIntent.STORAGE_FREE, GroqIntent.STORAGE_FREE_PERCENT)
    fun fact(command: String, plan: List<LightStep>): GroqIntent? {
        val step = plan.singleOrNull() as? LightStep.Phone ?: return null
        if (!RemotePlan.eligible(command) || LightPlan.expectsCompleteLocalPlan(command)) return null
        return facts.singleOrNull { it.step == step }
    }
    fun restore(command: String, id: String?): LightStep? {
        val step = facts.singleOrNull { it.name == id }?.step ?: return null
        return step.takeIf { fact(command, listOf(step)) != null }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences("verified_phrases", Context.MODE_PRIVATE)

    internal fun key(command: String): String? {
        val phrase = command.trim().trimEnd('.', '?', '!').trimEnd()
            .lowercase(Locale.forLanguageTag("tr")).replace(Regex("\\s+"), " ")
        if (phrase.isBlank()) return null
        return MessageDigest.getInstance("SHA-256").digest(phrase.toByteArray())
            .joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    private fun rows(context: Context) =
        prefs(context).getString("entries", null).orEmpty().lines().filter(String::isNotEmpty)

    fun lookup(context: Context, command: String): String? {
        val hash = key(command) ?: return null
        return rows(context).firstOrNull { it.startsWith("$hash=") }?.substringAfter('=')
    }

    @Synchronized fun remember(context: Context, command: String, intent: String) {
        val hash = key(command) ?: return
        if (!intent.matches(Regex("[A-Z][A-Z0-9_]{0,79}"))) return
        val updated = rows(context).filterNot { it.startsWith("$hash=") }.takeLast(63) + "$hash=$intent"
        prefs(context).edit().putString("entries", updated.joinToString("\n")).apply()
    }

    @Synchronized fun clear(context: Context) = prefs(context).edit().clear().apply()
}
