package com.universal.agent.core

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import java.text.Normalizer
import java.util.Locale

/** Preview a literal place search; do not obtain location or initiate turn-by-turn navigation. */
internal object MapLookup {
    private val forms=listOf(
        Regex("""(?:haritada|haritalarda|harita aramasi|haritada ara): ?(.+)"""),
        Regex("""(?:haritada|haritalarda) (.+?) (?:ara|arar misin|bul|bulur musun|goster|gosterir misin)"""),
        Regex("""(.+?) (?:haritada|haritalarda) (?:ara|arar misin|bul|bulur musun|goster|gosterir misin)""")
    )
    private val shape=Regex("""[\p{L}\p{N}][\p{L}\p{M}\p{N} .,'’\-&()#]{1,119}""")
    private fun tail(s:String):Pair<String,IntRange>?{
        if(s.length>180||s.any{it.isISOControl()||Character.getType(it)==Character.FORMAT.toInt()})return null
        var raw=Normalizer.normalize(s.trim(),Normalizer.Form.NFC).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
        val tr=Locale.forLanguageTag("tr")
        if(LocalSpelling.fold(raw.lowercase(tr)).startsWith("lutfen "))raw=raw.drop(7)
        if(LocalSpelling.fold(raw.lowercase(tr)).endsWith(" lutfen"))raw=raw.dropLast(7)
        val folded=LocalSpelling.fold(raw.lowercase(tr))
        val fixed=folded
        if(fixed.length!=raw.length)return null
        val hit=forms.firstNotNullOfOrNull{it.matchEntire(fixed)}?:return null
        return raw to requireNotNull(hit.groups[1]).range
    }
    fun isRequest(s:String)=tail(s)!=null
    fun parse(s:String):String?{
        val (raw,idx)=tail(s)?:return null
        val literal=raw.substring(idx).trim()
        val name=if(raw.substring(0,idx.first).trimEnd().endsWith(':'))literal else
            literal.replace(Regex("""['’](?:yi|yı|yu|yü|ni|nı|nu|nü|i|ı|u|ü)$""",RegexOption.IGNORE_CASE),"")
        val folded=LocalSpelling.fold(name.lowercase(Locale.forLanguageTag("tr")))
        if(!shape.matches(name)||!name.any{it.isLetter()}||name.contains("..")||
            folded in setOf("burasi","konumum","evim","ev","yakinim","bulundugum yer") ||
            folded.contains(Regex("""\b(?:sonra|gonder|paylas|ara ve|satin al|navigasyonu|rotayi|yol tarifi|en yakin|yakinimdaki|konumuma)\b""")))return null
        return name
    }
    internal fun geoUri(place:String)="geo:0,0?q="+encode(place)
    internal fun webUri(place:String)="https://www.google.com/maps/search/?api=1&query="+encode(place)
    private fun encode(s:String)=java.net.URLEncoder.encode(s,"UTF-8").replace("+","%20")
    fun open(owner:ComponentActivity,place:String,web:Boolean):Boolean {
        if(owner.isFinishing||!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return false
        val value=if(web)webUri(place) else geoUri(place)
        val launch=Intent(Intent.ACTION_VIEW,Uri.parse(value)).addCategory(Intent.CATEGORY_BROWSABLE)
        return try{owner.startActivity(launch);true}
        catch(_:ActivityNotFoundException){false}
        catch(_:SecurityException){false}
    }
}