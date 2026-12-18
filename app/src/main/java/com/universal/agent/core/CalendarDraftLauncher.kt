package com.universal.agent.core

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle

/** Opens the approved system event form without reading or writing Calendar Provider. */
internal object CalendarDraftLauncher {
    private val packages=listOf("com.google.android.calendar","com.android.calendar")
    fun createIntent(draft:CalendarDraftCommand.Draft):Intent =
        Intent(Intent.ACTION_INSERT,CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE,draft.title)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,draft.start.toInstant().toEpochMilli())
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME,draft.end.toInstant().toEpochMilli())

    fun launch(owner:ComponentActivity,draft:CalendarDraftCommand.Draft):Boolean{
        if(owner.isFinishing || owner.isDestroyed || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return false
        return try{
            val target=packages.firstNotNullOfOrNull{ pkg ->
                val intent=createIntent(draft).setPackage(pkg)
                val activity=owner.packageManager.resolveActivity(intent,
                    PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
                if(activity?.packageName==pkg && activity.exported && activity.permission.isNullOrEmpty())
                    intent.setComponent(ComponentName(pkg,activity.name)) else null
            } ?: return false
            owner.startActivity(target)
            true
        }catch(_:ActivityNotFoundException){false}catch(_:SecurityException){false}
    }
}
