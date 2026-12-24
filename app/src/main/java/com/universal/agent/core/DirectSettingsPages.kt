package com.universal.agent.core

import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import java.util.Locale

/** Opens a fixed Android settings page only. No accessibility service, no data and no writes. */
internal object DirectSettingsPages {
    enum class Page(val title:String,val action:String,val packages:Set<String>,val fallbackAction:String?=null){
        LOCK_NOTICE_PRIVACY("Lock screen notifications","android.settings.LOCK_SCREEN_NOTIFICATIONS_SETTINGS",setOf("com.android.settings"),"android.settings.NOTIFICATION_SETTINGS"),
        NOTIFICATION_HISTORY("Notification history","android.settings.NOTIFICATION_HISTORY",setOf("com.android.settings")),
        STORAGE_BREAKDOWN("Storage usage","android.settings.INTERNAL_STORAGE_SETTINGS",setOf("com.android.settings")),
        MOBILE_DATA_USAGE("Mobile data usage",android.provider.Settings.ACTION_DATA_USAGE_SETTINGS,setOf("com.android.settings")),
        DATA_SAVER("Data Saver settings","android.settings.DATA_SAVER_SETTINGS",setOf("com.android.settings"),android.provider.Settings.ACTION_DATA_USAGE_SETTINGS),
        BATTERY_USAGE("Battery usage","com.android.settings.battery.action.POWER_USAGE_ADVANCED",setOf("com.android.settings"),"android.intent.action.POWER_USAGE_SUMMARY"),
        BATTERY_SAVER("Battery Saver settings","android.settings.BATTERY_SAVER_SETTINGS",setOf("com.android.settings")),
        HOTSPOT("Hotspot and tethering settings","android.settings.TETHER_SETTINGS",setOf("com.android.settings")),
        TEXT_READING("Display size and text","android.settings.TEXT_READING_SETTINGS",setOf("com.android.settings")),
        NIGHT_DISPLAY("Night Light settings","android.settings.NIGHT_DISPLAY_SETTINGS",setOf("com.android.settings"),"android.settings.DISPLAY_SETTINGS"),
        CAPTIONS("Caption preferences","android.settings.CAPTIONING_SETTINGS",setOf("com.android.settings")),
        DEFAULTS("Default apps","android.settings.MANAGE_DEFAULT_APPS_SETTINGS",
            setOf("com.android.settings","com.google.android.permissioncontroller","com.android.permissioncontroller")),
        KEYBOARDS("On-screen keyboards","android.settings.INPUT_METHOD_SETTINGS",setOf("com.android.settings"))
    }
    private val tr=Locale.forLanguageTag("tr")
    private val nav="""(?:ac(?:ar misin)?|goster|gotur|git)"""
    private val options=mapOf(
        Page.NOTIFICATION_HISTORY to Regex("""bildirim gecmisini $nav|goremeden sildigim bildirimlere nereden bakarim|az once kaydirdigim bildirimin gecmisini $nav|kacirdigim bildirimlere baktigim ekrani $nav"""),
        Page.STORAGE_BREAKDOWN to Regex("""depolama kullanimini $nav|telefonda en cok neyin yer kapladigina baktigim ekrani $nav|hafizayi neyin doldurdugunu gordugum yeri $nav|uygulama ve fotograflarin ne kadar yer kapladigini gordugum sayfayi $nav"""),
        Page.MOBILE_DATA_USAGE to Regex("""(?:mobil veri|mobil internet) kullanimini $nav|internet paketimi hangi uygulama bitiriyor|hangi uygulama mobil veriyi en cok kullaniyor|bu ay hangi uygulama en cok internet harcamis|telefonda en cok hangi uygulama internet yiyor"""),
        Page.DATA_SAVER to Regex("""veri tasarrufu ayar(?:ini|larini) $nav|internet daha az gitsin diye veri tasarrufu nerede|veri tasarrufu ayari nerede"""),
        Page.BATTERY_USAGE to Regex("""(?:pil kullanimini|pil kullanim dokumunu|en cok pil yiyen uygulamalari) $nav|hangi uygulama (?:pili en cok tuketiyor|sarji cok harciyor)|sarjimi hangi uygulama bitiriyor|telefonun sarjini en cok ne harciyor|sarjim (?:niye|neden) bu kadar cabuk bitiyor|(?:sarji|sarjimi|pili) en cok ne (?:yiyor|harciyor|tuketiyor)"""),
        Page.BATTERY_SAVER to Regex("""pil tasarrufu ayar(?:ini|larini) $nav|pil daha uzun gitsin diye kullanilan ayar nerede|sarjim cabuk bitiyor,? pil tasarrufu ayarini $nav|telefonun az pil harcadigi modu ayarladigim yere $nav"""),
        Page.HOTSPOT to Regex("""bilgisayara telefonumdan internet vermek icin hangi ayara gideyim|telefonun internetini paylastigim ayari $nav|mobil erisim noktasi ayarlarini $nav|internet paylasimi ayarlarini $nav"""),
        Page.TEXT_READING to Regex("""yazilari okumakta zorlaniyorum,? yazi boyutu ayarini $nav|telefondaki yazilari buyuttugum sayfayi $nav|yaziyla ekran boyutunu ayarladigim yere $nav|ekran ve yazi boyutu ayarlarini $nav"""),
        Page.NIGHT_DISPLAY to Regex("""gece ekran gozumu aliyor,? gece isigi ayarini $nav|ekranin mavi isigini azalttigim ayari $nav|gece isigi ayar(?:ini|larini|larina) $nav"""),
        Page.CAPTIONS to Regex("""(?:altyazi (?:tercihlerini|ayarlarini|ayarini)|(?:videolarin |videolardaki )?altyazi yazisini ayarladigim sayfayi|altyazi boyutunu sectigim sayfayi) $nav"""),
        Page.DEFAULTS to Regex("""(?:varsayilan uygulamalari|varsayilan uygulama (?:ayarlarini|menusunu)|telefonun varsayilan uygulamalarini sectigim yeri) $nav"""),
        Page.KEYBOARDS to Regex("""(?:(?:ekran|sanal) (?:klavyelerini|klavye listesini|klavye ayarlarini)|telefondaki klavyelerin listesine|klavyelerimi yonettigim sayfayi) $nav""")
    )

    private val english=mapOf(
        Page.STORAGE_BREAKDOWN to Regex("""(?:what(?: is|['’]s) taking up (?:so much )?(?:space|storage) on my phone|which (?:apps|files) are taking up (?:my |the most )?(?:space|storage)|(?:open|show(?: me)?) (?:the |my )?(?:phone )?storage (?:usage|breakdown))"""),
        Page.MOBILE_DATA_USAGE to Regex("""(?:which apps? (?:uses?|used|is using|are using) (?:the )?most mobile data(?: this month)?|(?:open|show(?: me)?) (?:the |my )?(?:mobile|cellular) data usage(?: settings)?)"""),
        Page.HOTSPOT to Regex("""where (?:is|are|can i find) (?:the |my )?(?:mobile )?hotspot settings|(?:open|show(?: me)?) (?:the |my )?(?:mobile )?hotspot(?: and tethering)? settings"""),
        Page.CAPTIONS to Regex("""where (?:do|can) i (?:make captions bigger|change (?:the )?caption size)|(?:open|show(?: me)?) (?:the )?caption (?:preferences|settings|size settings)"""),
        Page.NOTIFICATION_HISTORY to Regex("""(?:open|show(?: me)?|find) (?:the )?(?:notification history|notifications i (?:dismissed|cleared))|where (?:can i|do i) see (?:the )?notifications i (?:dismissed|cleared)"""),
        Page.DEFAULTS to Regex("""(?:open|show(?: me)?) (?:the )?default (?:app|apps|browser) settings|where (?:do|can) i (?:change|choose) (?:my|the) default (?:app|apps|browser|phone app|sms app)"""),
        Page.BATTERY_USAGE to Regex("""(?:what(?: is|['’]s) draining my battery|which apps? (?:uses?|is using|are using) (?:the )?most battery|(?:open|show(?: me)?) (?:the )?battery usage(?: page)?)""")
    )
    fun parse(input:String):Page? {
        if(input.length>145 || input.any { it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt() })return null
        val s=LocalSpelling.fold(input.trim().lowercase(tr)).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen")
        val en=input.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("please ").removeSuffix(" please")
        return options.entries.singleOrNull{it.value.matches(s)}?.key
            ?: english.entries.singleOrNull{it.value.matches(en)}?.key
    }

    internal fun systemComponent(pm:PackageManager,page:Page, action:String):ComponentName? =
        pm.resolveActivity(Intent(action),PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.takeIf{it.packageName in page.packages && it.exported && it.permission.isNullOrEmpty()}
            ?.let{ComponentName(it.packageName,it.name)}

    fun willUseFallback(pm:PackageManager,page:Page):Boolean =
        page.fallbackAction?.let{systemComponent(pm,page,page.action)==null && systemComponent(pm,page,it)!=null}==true

    fun guidance(page:Page,fallback:Boolean):String = when {
        page==Page.NIGHT_DISPLAY && fallback -> "This device cannot open Night Light directly. Zerage will open Display settings. If Night Light is missing, your device may not support it."
        page==Page.MOBILE_DATA_USAGE -> "Zerage will open Data usage settings. Look for App data usage. Your carrier may report a different remaining allowance. No settings will change."
        page==Page.DATA_SAVER && fallback -> "Data Saver cannot open directly. Look for Data Saver in the Data usage settings that open next."
        page==Page.DATA_SAVER -> "Zerage will open the Data Saver page without changing the setting."
        page==Page.BATTERY_USAGE && fallback -> "This device cannot open the detailed view directly. Look for Battery usage in the Battery settings that open next."
        page==Page.BATTERY_USAGE -> "Zerage will open Android's Battery usage page. Check usage by app there if available. No settings will change."
        else -> "Zerage will open the Android settings page without changing any settings."
    }

    fun open(owner:ComponentActivity,page:Page):Boolean {
        if(owner.isFinishing || owner.isDestroyed || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return false
        val pm=owner.packageManager
        val action=if(willUseFallback(pm,page))requireNotNull(page.fallbackAction) else page.action
        return try {
            val component=systemComponent(pm,page,action) ?: return false
            owner.startActivity(Intent(action).setComponent(component))
            true
        }catch(_:ActivityNotFoundException){false}catch(_:SecurityException){false}
    }
}