package com.universal.agent.core

import android.content.Context
import android.content.res.Configuration
import android.provider.Settings

/** Android display preferences and active theme, not measured pixel sizes or timers. */
internal object DisplayPreferences {
    fun timeoutLabel(millis: Long): String? {
        if (millis !in 1L..Int.MAX_VALUE.toLong()) return null
        if (millis == Int.MAX_VALUE.toLong()) {
            return "Ekran kapanma süresi ayarı: 24 günden uzun (Android ayarı; gerçek kapanma süresi değil)"
        }
        val days = millis / 86_400_000L
        val hours = (millis / 3_600_000L) % 24L
        val minutes = (millis / 60_000L) % 60L
        val remainder = millis % 60_000L
        val seconds = java.math.BigDecimal.valueOf(remainder, 3).stripTrailingZeros().toPlainString().replace('.', ',')
        val pieces = listOfNotNull(
            "$days gün".takeIf { days > 0 },
            "$hours saat".takeIf { hours > 0 },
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

    fun orientationLabel(value: Int, expectsLandscape: Boolean? = null): String? {
        val landscape = when (value) {
            Configuration.ORIENTATION_LANDSCAPE -> true
            Configuration.ORIENTATION_PORTRAIT -> false
            else -> return null
        }
        val direction = if (landscape) "yatay" else "dikey"
        if (expectsLandscape == null) return "Ekran yönü: $direction"
        val prefix = if (expectsLandscape == landscape) "Evet" else "Hayır"
        return "$prefix, ekran $direction."
    }

    fun fontScaleLabel(scale: Float): String? {
        if (!scale.isFinite() || scale <= 0 || scale > 10f) return null
        // The system preference is informational; individual glyphs may scale non-linearly.
        val percent = scale.toString().toBigDecimal().movePointRight(2).stripTrailingZeros()
            .toPlainString().replace('.', ',')
        return "Yazı boyutu ayarı: %$percent"
    }

    fun displayScaleLabel(effectiveDensity: Int, stableDensity: Int): String? {
        if (effectiveDensity <= 0 || stableDensity <= 0) return null
        val percent = java.math.BigDecimal.valueOf(effectiveDensity.toLong() * 100L)
            .divide(java.math.BigDecimal.valueOf(stableDensity.toLong()), 1, java.math.RoundingMode.HALF_UP)
            .stripTrailingZeros().toPlainString().replace('.', ',')
        return "Ekran boyutu ayarı: %$percent (varsayılan %100)"
    }

    fun nightThemeLabel(mode: Int): String? = when (mode and Configuration.UI_MODE_NIGHT_MASK) {
        Configuration.UI_MODE_NIGHT_YES -> "Koyu tema açık"
        Configuration.UI_MODE_NIGHT_NO -> "Koyu tema kapalı"
        else -> null
    }

    fun read(context: Context, action: PhoneTask.Action): String {
        val resolver = context.contentResolver
        return when (action) {
            PhoneTask.Action.SCREEN_TIMEOUT_STATUS ->
                timeoutLabel(Settings.System.getLong(resolver, Settings.System.SCREEN_OFF_TIMEOUT, -1))
            PhoneTask.Action.AUTO_ROTATE_STATUS ->
                rotationLabel(Settings.System.getInt(resolver, Settings.System.ACCELEROMETER_ROTATION, -1))
            PhoneTask.Action.SCREEN_ORIENTATION, PhoneTask.Action.SCREEN_IS_LANDSCAPE, PhoneTask.Action.SCREEN_IS_PORTRAIT ->
                orientationLabel(context.resources.configuration.orientation, when (action) {
                    PhoneTask.Action.SCREEN_IS_LANDSCAPE -> true
                    PhoneTask.Action.SCREEN_IS_PORTRAIT -> false
                    else -> null
                })
            PhoneTask.Action.FONT_SCALE_STATUS -> fontScaleLabel(context.applicationContext.resources.configuration.fontScale)
            PhoneTask.Action.DISPLAY_SCALE_STATUS -> displayScaleLabel(context.resources.configuration.densityDpi,
                android.util.DisplayMetrics.DENSITY_DEVICE_STABLE)
            PhoneTask.Action.NIGHT_THEME_STATUS -> nightThemeLabel(context.applicationContext.resources.configuration.uiMode)
            else -> null
        } ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android ekran ayarını doğrulayamadı.")
    }
}