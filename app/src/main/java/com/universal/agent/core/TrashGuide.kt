package com.universal.agent.core

import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import java.util.Locale

/** Recovery guidance only. Never searches, restores or deletes media. */
internal object TrashGuide {
    enum class Source(val app:String,val packageName:String,val path:String){
        PHOTOS("Google Photos","com.google.android.apps.photos","Collections → Trash"),
        SAMSUNG("Samsung Gallery","com.sec.android.gallery3d","Menu → Trash"),
        FILES("Files by Google","com.google.android.apps.nbu.files","Menu → Trash")
    }
    data class Request(val source:Source?)
    private val tr=Locale.forLanguageTag("tr")
    private const val goal="""(?:sildigim (?:fotografi|fotograflari|videoyu|dosyayi) (?:nerede|nereden bulurum|nasil geri alirim|geri getir)|(?:silinen|yanlislikla sildigim) (?:fotograf|fotograflar|fotografi|videoyu|dosyayi) (?:nerede|nasil bulurum|nasil geri alirim|geri getir)|cop kutusu nerede|cop kutusunu (?:ac|goster)|son silinenleri (?:ac|goster)|son silinenler nerede|fotograf cop kutusunu (?:ac|goster))"""
    private val general=Regex(goal)
    private val specific=Regex("""(google fotograflar|samsung galeri|(?:files by google|google dosyalar))(?:'?(?:dan|den|de|da|daki|deki)|(?: uygulamasinda| uygulamasindan))? $goal""")
    private val english=Regex("""where (?:is|can i find) (?:the )?(?:trash|bin|recently deleted)(?: in (google photos|samsung gallery|files by google))?""")
    fun parse(s:String):Request? {
        if(s.length>150 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return null
        val v=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen")
        val en=s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
        english.matchEntire(en)?.let { hit ->
            return Request(when(hit.groupValues[1]){
                "google photos" -> Source.PHOTOS
                "samsung gallery" -> Source.SAMSUNG
                "files by google" -> Source.FILES
                else -> null
            })
        }
        if(general.matches(v))return Request(null)
        val m=specific.matchEntire(v) ?: return null
        return Request(when(m.groupValues[1]){
            "google fotograflar"->Source.PHOTOS
            "samsung galeri"->Source.SAMSUNG
            else->Source.FILES
        })
    }
    fun choices(request:Request):List<Source> = request.source?.let{listOf(it)} ?: Source.entries
    fun launchIntent(pm:PackageManager,source:Source):Intent? = runCatching {
        val intent=pm.getLaunchIntentForPackage(source.packageName) ?: return null
        val target=intent.component ?: return null
        if(target.packageName!=source.packageName)return null
        val resolved=pm.resolveActivity(intent,0)?.activityInfo
            ?.takeIf{it.exported && it.enabled && it.applicationInfo.enabled && it.packageName==source.packageName}
            ?: return null
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(resolved.packageName,resolved.name)
    }.getOrNull()
    fun open(owner:ComponentActivity,source:Source):Boolean{
        if(owner.isFinishing || owner.isDestroyed || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return false
        val intent=launchIntent(owner.packageManager,source) ?: return false
        return runCatching {owner.startActivity(intent);true}.getOrDefault(false)
    }
}
