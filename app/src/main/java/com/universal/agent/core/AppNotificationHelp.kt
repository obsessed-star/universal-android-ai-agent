package com.universal.agent.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import java.util.Locale

/** Finds the requested app by its launcher label and opens only its OS notification settings. */
internal object AppNotificationHelp {
    data class Target(val label:String,val packageName:String)
    data class Request(val label:String,val diagnosis:Boolean)
    private val tr=Locale.forLanguageTag("tr")
    private val variants=listOf(
        Regex("""(.+?) (?:mesaj|mesajlari) gelince (?:bildirim|uyari) (?:gelmiyor|gelmiyo|dusmuyor)""") to true,
        Regex("""(.+?) (?:uygulamasindan |uygulamasinda )?(?:bildirim|bildirmler|bildirimler|uyari(?:lar)?) (?:gelmiyor|gelmiyo|dusmuyor|gelmiyor bir bak)""") to true,
        Regex("""(.+?) (?:uygulamasinin )?(?:bildirim|bildirm) ayar(?:lar)?ini (?:ac|goster|bul)""") to false
    )
    private val english=listOf(
        Regex("""(?:open|show(?: me)?) (?:the )?notification settings for (.+?)""") to false,
        Regex("""(?:i am|i['’]m) not getting notifications from (.+?)""") to true
    )
    private fun fold(s:String)=LocalSpelling.fold(s.lowercase(tr)).replace(Regex(" +")," ").trim()
    fun parse(s:String):Request? {
        if(s.length>140 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return null
        val line=fold(s).replace('’','\'').trimEnd('?','!','.').trimEnd()
            .removePrefix("lutfen ").removeSuffix(" lutfen")
        val enInput=s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("please ").removeSuffix(" please")
        for((regex,diagnosis) in english){
            val name=regex.matchEntire(enInput)?.groupValues?.get(1) ?: continue
            val label=fold(name)
            if(label.length !in 2..55 || !Regex("""[\p{L}\p{N}][\p{L}\p{N} .&+!-]*""").matches(label) ||
                label.split(' ').any{it in setOf("and","then","also","or")})return null
            return Request(label,diagnosis)
        }
        for((regex,diagnosis) in variants){
            val raw=regex.matchEntire(line)?.groupValues?.get(1) ?: continue
            val label=raw.replace(Regex("'(?:ten|tan|den|dan|ta|te|da|de|nin|nun|un|in|n)$"),"")
            if(label.length !in 2..55 || !Regex("""[\p{L}\p{N}][\p{L}\p{N} .&+!-]*""").matches(label) ||
                label.split(' ').any{it in setOf("ve","sonra","ayrica","ile")})return null
            return Request(label,diagnosis)
        }
        return null
    }
    fun resolve(request:Request,visible:List<Target>):List<Target> =
        visible.filter{fold(it.label)==request.label}.distinctBy{it.packageName}
    fun visibleApps(c:Context):List<Target> = runCatching {
        val pm=c.packageManager
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
            .filter{it.activityInfo.enabled && it.activityInfo.applicationInfo.enabled}
            .flatMap { item->
                val info=item.activityInfo.applicationInfo
                listOf(Target(item.loadLabel(pm).toString(),info.packageName),Target(info.loadLabel(pm).toString(),info.packageName))
            }
    }.getOrDefault(emptyList())
    fun open(c:Context,request:Request,target:Target):Boolean {
        if(Build.VERSION.SDK_INT<26 || resolve(request,visibleApps(c)).singleOrNull()?.packageName!=target.packageName)return false
        return runCatching {
            val intent=Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,target.packageName)
            @Suppress("DEPRECATION")
            val handler=c.packageManager.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY)
                ?.activityInfo ?: return false
            intent.component=ComponentName(handler.packageName,handler.name)
            c.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
