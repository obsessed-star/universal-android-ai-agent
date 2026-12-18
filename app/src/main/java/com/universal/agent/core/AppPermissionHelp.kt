package com.universal.agent.core

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import java.util.Locale

/** Reads only the named app's requested category. Opens Settings; never changes permissions. */
internal object AppPermissionHelp {
    enum class Kind(val label:String,val permissions:List<String>){
        CAMERA("Camera",listOf(Manifest.permission.CAMERA)),
        MICROPHONE("Microphone",listOf(Manifest.permission.RECORD_AUDIO)),
        LOCATION("Location",listOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    data class Request(val app:String,val kind:Kind)
    data class Report(val target:AppNotificationHelp.Target,val request:Request,val state:String,val guidance:String)
    private val tr=Locale.forLanguageTag("tr")
    private val variants=listOf(
        Regex("""(.+?) (?:uygulamasinin )?(kamera|mikrofon|konum) iz(?:nini|inlerini)(?: kontrol et| goster| ayarini ac)?""") to null,
        Regex("""(.+?) (?:uygulamasinda )?(?:kamera(?:yi)? (?:acmiyor|acilmiyor|calismiyor|kullanamiyorum)|goruntulu aramada kamera acilmiyor)""") to Kind.CAMERA,
        Regex("""(.+?) (?:uygulamasinda )?(?:mikrofon(?:u)? (?:calismiyor|acilmiyor|kullanmiyor)|sesim karsiya gitmiyor|ses kaydedemiyorum)""") to Kind.MICROPHONE,
        Regex("""(.+?) (?:uygulamasinda )?(?:konum(?:u)? (?:bulamiyor|goremiyor|calismiyor|alamiyor)|yerimi bulamiyorum)""") to Kind.LOCATION
    )
    private val english=Regex("""does (.+?) have (?:the )?(camera|microphone|location) (?:permission|access)""")
    private val labelShape=Regex("""[\p{L}\p{N}][\p{L}\p{N} .&+!-]*""")
    fun parse(s:String):Request? {
        if(s.length>145 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return null
        val v=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen")
        val en=s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("please ").removeSuffix(" please")
        english.matchEntire(en)?.let { m ->
            val app=LocalSpelling.fold(m.groupValues[1].lowercase(tr))
            if(app.length !in 2..55 || !labelShape.matches(app) ||
                app.split(' ').any{it in setOf("and","then","also","or","ve","sonra")})return null
            val kind=when(m.groupValues[2]){
                "camera" -> Kind.CAMERA
                "microphone" -> Kind.MICROPHONE
                else -> Kind.LOCATION
            }
            return Request(app,kind)
        }
        for((matcher,kind) in variants){
            val m=matcher.matchEntire(v) ?: continue
            val app=m.groupValues[1].replace(Regex("'(?:ta|te|da|de|nin|nun|in|un|n)$"),"")
            if(app.length !in 2..55 || !Regex("""[\p{L}\p{N}][\p{L}\p{N} .&+!-]*""").matches(app) ||
                app.split(' ').any{it in setOf("ve","sonra","ile","ayrica")})return null
            // Keep the established Chrome microphone command on its previously tested route.
            if(app=="chrome" && EverydayTask.parse(s)==EverydayTask.ChromeMic)return null
            return Request(app,kind ?: when(m.groupValues[2]){"kamera"->Kind.CAMERA;"mikrofon"->Kind.MICROPHONE;else->Kind.LOCATION})
        }
        return null
    }
    fun resolve(c:Context,q:Request)=AppNotificationHelp.resolve(AppNotificationHelp.Request(q.app,false),AppNotificationHelp.visibleApps(c))
    internal fun state(kind:Kind,requested:Set<String>?,granted:Set<String>?):String = when{
        requested==null || granted==null -> "Unavailable"
        kind.permissions.none{it in requested} -> "The app doesn't request this permission"
        kind==Kind.LOCATION && Manifest.permission.ACCESS_FINE_LOCATION in granted -> "Precise location allowed"
        kind==Kind.LOCATION && Manifest.permission.ACCESS_COARSE_LOCATION in granted -> "Only approximate location allowed"
        kind.permissions.any{it in requested && it in granted} -> "Allowed"
        else -> "Not granted"
    }
    fun read(c:Context,q:Request,target:AppNotificationHelp.Target):Report {
        val status=runCatching{
            val pm=c.packageManager
            @Suppress("DEPRECATION")
            val requested=pm.getPackageInfo(target.packageName,PackageManager.GET_PERMISSIONS)
                .requestedPermissions.orEmpty().filter{it in q.kind.permissions}.toSet()
            val granted=requested.filter{pm.checkPermission(it,target.packageName)==PackageManager.PERMISSION_GRANTED}.toSet()
            state(q.kind,requested,granted)
        }.getOrDefault("Unavailable")
        val extra=when(q.kind){
            Kind.CAMERA->"If access is allowed, check the phone's Camera access switch as well."
            Kind.MICROPHONE->"If access is allowed, check the phone's Microphone access switch as well."
            Kind.LOCATION->"If access is allowed, check that Location is on."
        }
        return Report(target,q,status,"App info → Permissions → ${q.kind.label}. "+extra)
    }
    fun open(c:Context,report:Report):Boolean{
        if(resolve(c,report.request).singleOrNull()?.packageName!=report.target.packageName)return false
        return runCatching{
            val intent=Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",report.target.packageName,null))
            val target=c.packageManager.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY)
                ?.activityInfo?.takeIf{it.packageName=="com.android.settings" && it.exported && it.permission.isNullOrEmpty()} ?: return false
            c.startActivity(intent.setComponent(ComponentName(target.packageName,target.name)))
            true
        }.getOrDefault(false)
    }
}
