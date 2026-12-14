package com.universal.agent.core

import android.content.Context
import android.provider.Settings

/** Configured settings, not the screen's current orientation or a countdown to its actual sleep time. */
internal object DisplayPreferences {
    fun timeoutLabel(millis: Long): String? {
        if (millis !in 1L..86_400_000L) return null
        val minutes = millis / 60_000L
        val remainder = millis % 60_000L
        val seconds = java.math.BigDecimal.valueOf(remainder, 3).stripTrailingZeros().toPlainString().replace('.', ',')
        val pieces = listOfNotNull(
            "$minutes dakika".takeIf { minutes > 0 },
            "$seconds saniye".takeIf { remainder != 0L }
        )
        return "Ekran kapanma süresi ayarı: " + pieces.joinToString(" ")
    }

    fun rotationLabel(value: Int): String? = when (value) {
        0 -> "Otomatik döndürme kapalı"
        1 -> "Otomatik döndürme açık"
        else -> null
    }

    fun read(context: Context, action: PhoneTask.Action): String {
        val resolver = context.contentResolver
        return when (action) {
            PhoneTask.Action.SCREEN_TIMEOUT_STATUS ->
                timeoutLabel(Settings.System.getLong(resolver, Settings.System.SCREEN_OFF_TIMEOUT, -1))
            PhoneTask.Action.AUTO_ROTATE_STATUS ->
                rotationLabel(Settings.System.getInt(resolver, Settings.System.ACCELEROMETER_ROTATION, -1))
            else -> null
        } ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android ekran ayarını doğrulayamadı.")
    }
}