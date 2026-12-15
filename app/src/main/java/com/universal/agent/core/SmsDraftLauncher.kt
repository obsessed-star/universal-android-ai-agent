package com.universal.agent.core

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Telephony
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle

/** Only opens the current default SMS composer's UI. Never sends or reads a message. */
internal object SmsDraftLauncher {
    internal fun createIntent(draft:SmsDraftCommand.Draft):Intent {
        require(Regex("""\+?[0-9]{8,15}""").matches(draft.recipient))
        require(draft.body.isNotBlank() && draft.body.length<=480)
        return Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:"+draft.recipient))
            .putExtra("sms_body",draft.body)
    }

    fun open(owner:ComponentActivity,draft:SmsDraftCommand.Draft):Boolean{
        if(owner.isFinishing || owner.isDestroyed || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return false
        return try{
            val pkg=Telephony.Sms.getDefaultSmsPackage(owner) ?: return false
            val request=createIntent(draft).setPackage(pkg)
            val target=owner.packageManager.resolveActivity(request,PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
                ?.takeIf{it.packageName==pkg && it.exported && it.permission.isNullOrEmpty()} ?: return false
            owner.startActivity(request.setComponent(ComponentName(pkg,target.name)))
            true
        }catch(_:ActivityNotFoundException){false}catch(_:SecurityException){false}
    }
}
