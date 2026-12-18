package com.universal.agent.core

import android.content.Context
import android.content.pm.PackageManager
import java.util.Locale

/** Reports the installed version only. It does not query a store or start an update. */
internal object InstalledAppVersion {
    data class Request(val app:String)
    data class Report(val label:String,val version:String?)
    private val tr=Locale.forLanguageTag("tr")
    private val forms=listOf(
        Regex("""(.+?) (?:uygulamasinin )?(?:(?:yuklu )?surumu (?:kac|ne)|hangi surumde|hangi surum(?:u)? yuklu|(?:yuklu )?surumunu (?:goster|soyle|bul))"""),
        Regex("""(?:telefonda|telefonumda) (.+?) (?:hangi surum(?:u)? yuklu|surumu (?:kac|ne))""")
    )
    private val english=listOf(
        Regex("""(?:what|which) version of (.+?) (?:do i have(?: installed)?|is installed(?: on (?:my|this) phone)?)"""),
        Regex("""(?:show(?: me)?|tell me) (?:the )?installed version of (.+?)""")
    )
    fun parse(s:String):Request? {
        if(s.length>145 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return null
        val v=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen")
        for(pattern in forms.asReversed()){
            val m=pattern.matchEntire(v) ?: continue
            val name=m.groupValues[1].replace(Regex("'(?:nin|nun|in|un|n)$"),"")
            if(name.length !in 2..55 || name in setOf("android","telefon","sistem") ||
                !Regex("""[\p{L}\p{N}][\p{L}\p{N} .&+!-]*""").matches(name) ||
                name.split(' ').any{it in setOf("ve","sonra","ile","ayrica")})return null
            return Request(name)
        }
        val en=s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("please ").removeSuffix(" please")
        val name=english.firstNotNullOfOrNull{it.matchEntire(en)?.groupValues?.get(1)} ?: return null
        if(name.length !in 2..55 || name in setOf("android","phone","system") ||
            !Regex("""[\p{L}\p{N}][\p{L}\p{N} .&+-]*""").matches(name) ||
            name.split(' ').any{it in setOf("and","or","then")})return null
        return Request(name)
    }
    fun resolve(c:Context,request:Request):List<AppNotificationHelp.Target> =
        AppNotificationHelp.resolve(AppNotificationHelp.Request(request.app,false),AppNotificationHelp.visibleApps(c))
    internal fun usable(raw:String?):String?=raw?.take(100)?.filterNot{it.isISOControl() ||
        Character.getType(it)==Character.FORMAT.toInt()}?.trim()?.takeIf{it.isNotEmpty()}
    fun read(pm:PackageManager,target:AppNotificationHelp.Target):Report{
        val version=runCatching{
            @Suppress("DEPRECATION")
            pm.getPackageInfo(target.packageName,0).versionName
        }.getOrNull()
        return Report(target.label,usable(version))
    }
}
