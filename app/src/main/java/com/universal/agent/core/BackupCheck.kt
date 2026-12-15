package com.universal.agent.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import java.util.Locale

/** Navigates to backup information. Never reads account data or triggers backup/restore. */
internal object BackupCheck {
    enum class Scope(val title:String,val guide:String){
        PHONE("Telefon yedeği","Yedeklemenin açık olup olmadığını veya son yedek zamanını Orbit doğrulayamaz. Android’in Yedekleme ekranında durum ve varsa yedek ayrıntılarına bak."),
        PHOTOS("Fotoğraf yedeği","Google Fotoğraflar → profil resmi → Fotoğraflar ayarları → Yedekleme. Telefon yedeğinin açık olması, fotoğraflarının da yedeklendiğini tek başına göstermez."),
        WHATSAPP("WhatsApp yedeği","WhatsApp → Ayarlar → Sohbetler → Sohbet yedeği. Varsa son yedek zamanına oradan bak. Bu, telefonun genel yedeğinden ayrıdır.")
    }
    private val tr=Locale.forLanguageTag("tr")
    internal const val BACKUP_SETTINGS="com.android.settings.BACKUP_SETTINGS"
    private val queries=mapOf(
        Scope.PHONE to Regex("""telefon(?:um)?un yedegi (?:acik mi|var mi|nerede)|(?:telefonun )?(?:son yedek ne zaman(?: alinmis)?|son yedekleme ne zaman(?: yapilmis)?|yedekleme ayar(?:ini|larini) (?:ac|goster))|telefon(?:um)? en son ne zaman yedeklendi|telefonum yedekleniyor mu|telefon yedekleme durumu ne"""),
        Scope.PHOTOS to Regex("""(?:fotograflarim|fotograflar) yedekleniyor mu|fotograf yedegi (?:acik mi|var mi|nerede)|google fotograflar(?:'da)? yedekleme (?:acik mi|nerede)"""),
        Scope.WHATSAPP to Regex("""whatsapp(?:'in)? (?:sohbet )?yedeg(?:im|i) (?:acik mi|var mi|nerede)|whatsapp(?:'ta)? son yedek ne zaman|whatsapp sohbetleri yedekleniyor mu""")
    )
    fun parse(s:String):Scope? {
        if(s.length>140 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return null
        val v=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen")
        return queries.entries.singleOrNull{it.value.matches(v)}?.key
    }
    private fun systemIntent(pm:PackageManager,action:String):Intent? {
        val intent=Intent(action)
        val target=pm.resolveActivity(intent,PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.takeIf{it.packageName=="com.android.settings" && it.exported && it.permission.isNullOrEmpty()} ?: return null
        return intent.setComponent(ComponentName(target.packageName,target.name))
    }
    fun hasDirect(c:Context)=runCatching {systemIntent(c.packageManager,BACKUP_SETTINGS)!=null}.getOrDefault(false)
    fun openPhone(c:Context):Boolean = runCatching {
        val intent=systemIntent(c.packageManager,BACKUP_SETTINGS) ?: systemIntent(c.packageManager,Settings.ACTION_SETTINGS) ?: return false
        c.startActivity(intent)
        true
    }.getOrDefault(false)
}
