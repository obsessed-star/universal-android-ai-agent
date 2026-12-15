package com.universal.agent.core

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/** Read the last Android battery state. No monitor, network call, permission prompt or settings change. */
internal object BatteryStatus {
    fun percent(level: Int, scale: Int): Int? =
        if (scale > 0 && level in 0..scale) ((level.toLong() * 100 + scale / 2L) / scale).toInt() else null

    fun temperatureText(tenthsCelsius: Int?): String? {
        // Reject plainly invalid data, not diagnose overheating or infer another component's temperature.
        if (tenthsCelsius == null || tenthsCelsius !in -1000..1500) return null
        val degrees = java.math.BigDecimal.valueOf(tenthsCelsius.toLong(), 1)
            .stripTrailingZeros().toPlainString().replace('.', ',')
        return "Pil sıcaklığı: $degrees °C"
    }

    fun temperatureSnapshot(present: Boolean, tenthsCelsius: Int?): String? =
        if (present) temperatureText(tenthsCelsius) else null

    fun chargingText(status: Int, plugged: Int): String = when (status) {
        BatteryManager.BATTERY_STATUS_FULL -> "Pil dolu"
        BatteryManager.BATTERY_STATUS_CHARGING -> if (plugged > 0) "Telefon şarj oluyor"
            else "Android şarj durumunu doğrulayamadı"
        BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING -> when {
            plugged > 0 -> "Güç kaynağı bağlı ama telefon şarj olmuyor"
            plugged == 0 -> "Telefon şarjda değil"
            else -> "Telefon şarj olmuyor; güç kaynağı durumu doğrulanamadı"
        }
        else -> "Android şarj durumunu doğrulayamadı"
    }

    fun powerSourceText(plugged: Int): String? = when (plugged) {
        0 -> "Güç kaynağı bağlı değil; telefon pille çalışıyor."
        BatteryManager.BATTERY_PLUGGED_AC -> "Güç kaynağı bağlı: priz adaptörü."
        BatteryManager.BATTERY_PLUGGED_USB -> "Güç kaynağı bağlı: USB."
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Güç kaynağı bağlı: kablosuz şarj."
        BatteryManager.BATTERY_PLUGGED_DOCK -> "Güç kaynağı bağlı: şarj istasyonu."
        else -> if (plugged > 0) "Güç kaynağı bağlı; türü bilinmiyor." else null
    }

    fun read(context: Context, action: PhoneTask.Action): String {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android pil bilgisi vermedi.")
        if (!battery.getBooleanExtra(BatteryManager.EXTRA_PRESENT, false)) {
            throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android bu cihazda pil durumunu doğrulayamadı.")
        }
        if (action == PhoneTask.Action.BATTERY_TEMPERATURE) {
            return temperatureSnapshot(
                true,
                battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            )
                ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android pil sıcaklığını doğrulayamadı.")
        }
        val status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val plugged = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)
        if (action == PhoneTask.Action.POWER_SOURCE_STATUS) {
            return powerSourceText(plugged)
                ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android güç kaynağını doğrulayamadı.")
        }
        if (action == PhoneTask.Action.CHARGE_STATUS) {
            val message = chargingText(status, plugged)
            if (message.startsWith("Android şarj durumunu doğrulayamadı")) {
                throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, message)
            }
            return message
        }
        check(action == PhoneTask.Action.BATTERY_LEVEL)
        val percent = percent(battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
            battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1))
            ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android pil yüzdesini doğrulayamadı.")
        return "Pil yüzde $percent"
    }
}