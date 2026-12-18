package com.universal.agent.core

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.telecom.TelecomManager
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import java.util.Locale

/** Pre-fills a single manually supplied number; does not initiate a call. */
internal object DialDraft {
    private val tr=Locale.forLanguageTag("tr")
    private val atFront=Regex("""(?:telefon numarasini (?:yaz|gir)|numarayi (?:hazirla|yaz|gir)|(?:tus takiminda|arama ekraninda) (?:yaz|hazirla))(?::\s*| |$)(.*)""",RegexOption.DOT_MATCHES_ALL)
    private val atBack=Regex("""(.+?)(?:'?(?:i|yi))? (?:numarasini )?(?:tus takimina|arama ekranina|telefona) (?:yaz|gir|koy|hazirla)(?: ama arama)?""")
    private val english=Regex("""(?:put|enter|type) (.+?) (?:in|into|on) (?:the )?(?:dialer|dial pad|keypad) (?:but )?(?:do not|don['’]t|without) call(?:ing)?""")
    private val number=Regex("""\+?(?:[0-9]++(?:[ -]?\([0-9]{2,4}\)[ -]?[0-9]++)?|\([0-9]{2,4}\)[ -]?[0-9]++)(?:[ -][0-9]++)*""")
    private fun request(s:String):String? {
        val v=LocalSpelling.fold(s.trim().lowercase(tr).take(220)).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen")
        val en=s.trim().lowercase(Locale.ROOT).take(220).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("please ").removeSuffix(" please")
        return atFront.matchEntire(v)?.groupValues?.get(1) ?: atBack.matchEntire(v)?.groupValues?.get(1)
            ?: english.matchEntire(en)?.groupValues?.get(1)
    }
    fun isRequest(s:String)=request(s)!=null
    fun parse(s:String):String? {
        if(s.length>180 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return null
        val raw=request(s)?.trim() ?: return null
        if(raw.length>45 || !number.matches(raw))return null
        val normalized=raw.filter{it in "+0123456789"}
        val digits=normalized.removePrefix("+")
        return normalized.takeIf{digits.length in 8..15 && digits.any{it!='0'} && !normalized.startsWith("+0")}
    }
    fun open(owner:ComponentActivity,number:String):Boolean {
        if(!Regex("""\+?[0-9]{8,15}""").matches(number) ||
            owner.isFinishing || owner.isDestroyed || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return false
        return runCatching {
            val dialer=owner.getSystemService(TelecomManager::class.java)?.defaultDialerPackage ?: return false
            val intent=Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",number,null)).setPackage(dialer)
            val target=owner.packageManager.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY)
                ?.activityInfo?.takeIf{it.packageName==dialer && it.exported && it.permission.isNullOrEmpty()} ?: return false
            owner.startActivity(intent.setComponent(ComponentName(dialer,target.name)))
            true
        }.getOrDefault(false)
    }
}
