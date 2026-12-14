package com.universal.agent.core

import android.content.Context
import android.provider.Settings

/** The system setting is not a measurement of the panel and is not an automatic brightness reading. */
internal object DisplayStatus {
    fun summary(mode: Int, level: Int?, includeLevel: Boolean): String? = when (mode) {
        Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC -> if (includeLevel)
            "Otomatik parlaklık açık. Anlık parlaklık düzeyi bu ayardan okunamıyor."
            else "Otomatik parlaklık açık"
        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL -> if (!includeLevel) "Otomatik parlaklık kapalı"
            else level?.takeIf { it in 1..255 }?.let { "Ekran parlaklığı ayarı: $it/255" }
        else -> null
    }

    fun read(context: Context, includeLevel: Boolean): String {
        fun mode() = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, -1)
        val initial = mode()
        val level = if (includeLevel && initial == Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1) else null
        val stillCurrent = initial == mode()
        return (if (stillCurrent) summary(initial, level, includeLevel) else null)
            ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Parlaklık durumu doğrulanamadı.")
    }
}