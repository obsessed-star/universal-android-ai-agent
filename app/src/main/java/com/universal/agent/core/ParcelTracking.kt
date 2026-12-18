package com.universal.agent.core

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import java.util.Locale

/** Uses fixed official destinations. A tracking identifier never becomes a network parameter. */
internal object ParcelTracking {
    enum class Carrier(val label:String,val site:String,val domain:String){
        PTT("PTT Kargo","https://www.ptt.gov.tr/tr","www.ptt.gov.tr"),
        YURTICI("Yurtiçi Kargo","https://www.yurticikargo.com/tr/online-servisler/gonderi-sorgula","www.yurticikargo.com"),
        ARAS("Aras Kargo","https://www.araskargo.com.tr/","www.araskargo.com.tr")
    }
    data class Request(val carrier:Carrier,val code:String)
    private val tr=Locale.forLanguageTag("tr")
    private val standard=Regex("""(.{2,34}?) (?:kargo )?(?:takip numarasi|takip kodu|takibi|takip|takp|gonderi sorgula)(?: ?:)? ?(.*)""")
    private val inverse=Regex("""(?:kargo (?:takip|takibi)|gonderi (?:takip|takibi)) ?: ?(.{2,34}?) (?:\||:) ?(.*)""")
    private val listed=Regex("""(ptt(?: kargo)?|yurtici(?: kargo)?|aras(?: kargo)?) (?:(?:gonderimi|kargomu) (?:takip et|sorgula|sorgular misin)|kargom nerede) ?: ?(.*)""")
    private val byTrackingNumber=Regex("""(ptt(?: kargo)?|yurtici(?: kargo)?|aras(?: kargo)?) (?:paketim|kargom|gonderim) nerede\??[ ,]+takip (?:no\.?|numarasi|kodu) *: *(.*)""")
    private fun parts(s:String):Pair<String,String>?{
        if(s.length>140||s.any{it.isISOControl()||Character.getType(it)==Character.FORMAT.toInt()})return null
        var raw=java.text.Normalizer.normalize(s.trim(),java.text.Normalizer.Form.NFC).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd()
        if(LocalSpelling.fold(raw.lowercase(tr)).startsWith("lutfen "))raw=raw.drop(7)
        if(LocalSpelling.fold(raw.lowercase(tr)).endsWith(" lutfen"))raw=raw.dropLast(7)
        val v=LocalSpelling.fold(raw.lowercase(tr))
        if(v.length!=raw.length)return null
        val m=byTrackingNumber.matchEntire(v)?:listed.matchEntire(v)?:inverse.matchEntire(v)?:standard.matchEntire(v)?:return null
        return m.groupValues[1].trim() to raw.substring(requireNotNull(m.groups[2]).range).trim()
    }
    fun isRequest(s:String)=parts(s)!=null
    fun parse(s:String):Request? {
        val (name,raw)=parts(s)?:return null
        val carrier=when(name){
            "ptt","ptt kargo"->Carrier.PTT
            "yurtici","yurtici kargo"->Carrier.YURTICI
            "aras","aras kargo"->Carrier.ARAS
            else->return null
        }
        if(raw.any{it !in "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789 -"})return null
        val upper=raw.uppercase(Locale.ROOT)
        if(upper.split(' ','-').any{it in setOf("SONRA","GONDER","AC","PAYLAS","THEN","SEND","OPEN","SHARE")})return null
        // ASCII tracking IDs only; spaces and hyphens are treated as printed group separators.
        if(!Regex("[A-Z0-9]+(?:[ -][A-Z0-9]+)*").matches(upper))return null
        val code=upper.replace(" ","").replace("-","")
        if(code.length !in 8..26||code.count{it in '0'..'9'}<6)return null
        return Request(carrier,code)
    }
    fun copy(owner:ComponentActivity,request:Request):Boolean=runCatching{
        if(owner.isFinishing||!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return false
        val clip=ClipData.newPlainText("Tracking number",request.code)
        if(Build.VERSION.SDK_INT>=33)clip.description.extras=PersistableBundle().apply{
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE,true)
        }
        owner.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        true
    }.getOrDefault(false)
    fun open(owner:ComponentActivity,carrier:Carrier):Boolean=runCatching{
        if(owner.isFinishing||!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return false
        owner.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(carrier.site)).addCategory(Intent.CATEGORY_BROWSABLE))
        true
    }.getOrDefault(false)
}