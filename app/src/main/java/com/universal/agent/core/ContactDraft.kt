package com.universal.agent.core

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import java.util.Locale

/** Opens a system contact editor. It does not request Contacts access or save records. */
internal object ContactDraft {
    data class Draft(val name:String,val phone:String)
    private val tr=Locale.forLanguageTag("tr")
    private val header=Regex("""(?:rehber|kisi|yeni kisi|kisi kaydi) taslagi(?: (?:hazirla|olustur))?|(?:rehbere )?yeni kisi (?:hazirla|taslagi)|rehbere yeni kisi|kisi taslagini hazirla""")
    private val english=Regex("""(?:prepare|create|make) (?:a )?(?:new )?contact draft""")
    private fun matchesHeader(s:String):Boolean=header.matches(head(s)) ||
        english.matches(s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ").removePrefix("please "))
    private val nameShape=Regex("""[\p{L}\p{M}]+(?:[ .’'\-][\p{L}\p{M}]+)*\.?""")
    private val numberShape=Regex("""\+?(?:[0-9]++(?:[ -]?\([0-9]{2,4}\)[ -]?[0-9]++)?|\([0-9]{2,4}\)[ -]?[0-9]++)(?:[ -][0-9]++)*""")
    private fun head(s:String)=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ").removePrefix("lutfen ")
    fun isRequest(s:String):Boolean {
        val colon=s.indexOf(':')
        return if(colon in 2..75)matchesHeader(s.substring(0,colon)) else matchesHeader(s.take(78))
    }
    fun parse(s:String):Draft? {
        if(!isRequest(s) || s.length>215 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return null
        val colon=s.indexOf(':').takeIf{it>=0} ?: return null
        val data=s.substring(colon+1).split('|',';')
        if(data.size!=2)return null
        val name=data[0].trim().replace(Regex(" +")," ")
        val number=data[1].trim().replace(Regex(" +")," ")
        if(name.length !in 2..70 || !nameShape.matches(name) || number.length>45 || !numberShape.matches(number))return null
        val phone=number.filter{it in "+0123456789"}
        if(phone.removePrefix("+").length !in 8..15 || phone.startsWith("+0") || phone.none{it in '1'..'9'})return null
        return Draft(name,phone)
    }
    fun open(owner:ComponentActivity,draft:Draft):Boolean {
        if(owner.isFinishing || owner.isDestroyed || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return false
        return runCatching{
            val i=Intent(Intent.ACTION_INSERT).setType(ContactsContract.Contacts.CONTENT_TYPE)
                .putExtra(ContactsContract.Intents.Insert.NAME,draft.name)
                .putExtra(ContactsContract.Intents.Insert.PHONE,draft.phone)
            val target=owner.packageManager.resolveActivity(i,PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.takeIf{it.exported && it.permission.isNullOrEmpty()} ?: return false
            owner.startActivity(i.setComponent(ComponentName(target.packageName,target.name)))
            true
        }.getOrDefault(false)
    }
}
