package com.universal.agent.core

import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.res.Configuration
import android.os.storage.StorageManager
import android.text.format.Formatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.math.RoundingMode
import java.util.Locale

/** Device-user-facing volume stats, not a directory walk or permission to read any files. */
internal object DeviceStorage {
    fun display(action: PhoneTask.Action, free: Long?, total: Long?, format: (Long) -> String): String? =
        when (action) {
            PhoneTask.Action.STORAGE_FREE -> free?.takeIf { it >= 0 }?.let { "Dahili depolamada ${format(it)} boş alan var" }
            PhoneTask.Action.STORAGE_TOTAL -> total?.takeIf { it > 0 }?.let { "Toplam dahili depolama: ${format(it)}" }
            PhoneTask.Action.STORAGE_SUMMARY -> if (free != null && total != null && total > 0 && free in 0..total)
                "Dahili depolama: ${format(free)} boş alan, ${format(total)} toplam kapasite" else null
            PhoneTask.Action.STORAGE_FREE_PERCENT -> if (free != null && total != null && total > 0 && free in 0..total)
                "Dahili depolama boş alan oranı: " + freeShare(free, total) else null
            else -> null
        }

    // Compute from raw counts, never from the rounded GB values shown beside this answer.
    private fun freeShare(free: Long, total: Long): String {
        if (free == 0L) return "%0"
        if (free == total) return "%100"
        val whole = free.toBigDecimal().movePointRight(2).divide(total.toBigDecimal(), 0, RoundingMode.HALF_UP).toInt()
        return when (whole) {
            0 -> "%1'den az"
            100 -> "%99'dan fazla"
            else -> "yaklaşık %$whole"
        }
    }

    suspend fun read(context: Context, action: PhoneTask.Action): String = withContext(Dispatchers.IO) {
        val manager = context.getSystemService(StorageStatsManager::class.java)
            ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android depolama bilgisini vermedi.")
        val uuid = StorageManager.UUID_DEFAULT
        val result = try {
            val free = if (action != PhoneTask.Action.STORAGE_TOTAL) manager.getFreeBytes(uuid) else null
            val total = if (action != PhoneTask.Action.STORAGE_FREE) manager.getTotalBytes(uuid) else null
            val turkish by lazy(LazyThreadSafetyMode.NONE) {
                context.createConfigurationContext(Configuration().apply { setLocale(Locale.forLanguageTag("tr-TR")) })
            }
            display(action, free, total) { Formatter.formatShortFileSize(turkish, it) }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
        result ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Dahili depolama bilgisi doğrulanamadı.")
    }
}