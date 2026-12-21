package com.universal.agent.core

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.BatteryManager
import android.provider.CalendarContract.Events
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

internal enum class Probe { DISPLAY, BATTERY, NEXT_ALARM }

internal data class LocalProof(val text: String, val conflict: String? = null, val newCalendarEntry: Boolean = false)

/** No calendar enumeration. Only a count of an exact draft is read locally. */
internal class DeviceProof(private val context: Context, private val step: LightStep.Ai,
                           private val pkg: String?) {
    private var initial: Int? = null
    private var installedBefore: Boolean? = null
    private var hasBaseline = false
    private val draft get() = step.eventDraft
    private fun matches(d: CalendarDraftCommand.Draft): Int? {
        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED)
            return null
        val query = "${Events.TITLE} = ? AND ${Events.DTSTART} = ? AND ${Events.DTEND} = ? AND " +
            "${Events.DELETED} = 0 AND (${Events.STATUS} IS NULL OR ${Events.STATUS} != ${Events.STATUS_CANCELED})"
        return runCatching {
            context.contentResolver.query(Events.CONTENT_URI, arrayOf(Events._ID), query, arrayOf(
                d.title, d.start.toInstant().toEpochMilli().toString(), d.end.toInstant().toEpochMilli().toString()
            ), null)?.use { it.count }
        }.getOrNull()
    }

    private fun installed(name: String): Boolean? = runCatching {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(name)
        context.packageManager.queryIntentActivities(intent,0).any { it.activityInfo.packageName == name }
    }.getOrNull()

    suspend fun before() = withContext(Dispatchers.IO) {
        initial = draft?.let(::matches)
        installedBefore = step.verifyPackage?.let(::installed)
        hasBaseline = true
        check((initial ?: 0) == 0) { "An exact calendar entry already exists. Do not insert again. Inspect it read-only." }
    }

    suspend fun read(foreground: String): LocalProof = withContext(Dispatchers.IO) {
        check(hasBaseline)
        val rows = mutableListOf<String>()
        val current = draft?.let(::matches)
        val conflict = calendarConflict(initial,current)
        if (current != null && initial == 0 && current == 1) {
            val d = checkNotNull(draft)
            rows.add("Calendar provider: one new exact match for ${d.title} • ${d.preview()}")
        }
        step.verifyPackage?.let { name ->
            val now = installed(name)
            if (now == true) rows.add("Android launcher package $name present. Newly visible=${installedBefore == false}. Foreground=${foreground == name}.")
            if (now == false) rows.add("No visible launcher package for $name. Installation unconfirmed.")
        }
        for (probe in step.checks) runCatching {
            when (probe) {
                Probe.DISPLAY -> if (pkg == "com.android.settings") {
                    val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                    val timeout = Settings.System.getInt(context.contentResolver,Settings.System.SCREEN_OFF_TIMEOUT)
                    val theme = when (mode) {
                        Configuration.UI_MODE_NIGHT_YES -> "enabled"
                        Configuration.UI_MODE_NIGHT_NO -> "disabled"
                        else -> "unknown"
                    }
                    rows.add("Android display timeout $timeout ms, night mode $theme.")
                }
                Probe.BATTERY -> if (pkg == "com.android.settings") {
                    val value = context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
                    if (value in 0..100) rows.add("Android battery $value%")
                }
                Probe.NEXT_ALARM -> {
                    val alarm = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock
                    if (pkg != null && alarm?.showIntent?.creatorPackage == pkg) {
                        val time = Instant.ofEpochMilli(alarm.triggerTime).atZone(ZoneId.systemDefault())
                        rows.add("Next scheduled alarm for $pkg at $time. Label and repeat days require UI evidence.")
                    }
                }
            }
        }
        LocalProof(rows.joinToString("\n"),conflict,initial == 0 && current == 1)
    }

    companion object {
        fun calendarConflict(before: Int?, after: Int?): String? = when {
            before == null || after == null -> null
            before != 0 -> "An identical calendar entry already existed. Do not repeat the write."
            after == 0 -> "Calendar provider has no exact match for title, start and end. Recheck without inserting."
            after > 1 -> "Calendar provider found duplicate entries. Do not insert again."
            else -> null
        }
    }
}
