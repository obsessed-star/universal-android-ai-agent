package com.universal.agent.core

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Pages a live app-scoped plan may open. They are not offline commands or saved workflows. */
internal enum class ScopedSettingsSurface(val section:String,val action:String,val names:Set<String>,val way:Regex){
    PRINT("printing","android.settings.ACTION_PRINT_SETTINGS",setOf("printing","yazdirma"),
        Regex("""\b(?:yazdirma|yazici servis\w*|printing|print services)\b""")),
    CAST("cast_display","android.settings.CAST_SETTINGS",setOf("cast","cast screen","ekran yansitma","yansit"),
        Regex("""\b(?:ekran yansitma|ekran yansit\w*|cast screen|screen casting|wireless display)\b""")),
    VPN("vpn_list","android.settings.VPN_SETTINGS",setOf("vpn"),
        Regex("""\b(?:vpn listesi\w*|vpn baglantilar\w*|vpn settings|vpn list)\b""")),
    PIP("picture_in_picture","android.settings.PICTURE_IN_PICTURE_SETTINGS",setOf("picture-in-picture","picture in picture","resim icinde resim"),
        Regex("""\b(?:kucuk pencere izin\w*|resim icinde resim|picture-in-picture access|picture in picture)\b""")),
    ALARMS("alarms_reminders","android.settings.REQUEST_SCHEDULE_EXACT_ALARM",
        setOf("alarms & reminders","alarms and reminders","alarmlar ve hatirlaticilar"),
        Regex("""\b(?:alarm ve hatirlatici\w*|alarm izin\w*|alarms and reminders|alarm and reminder access)\b""")),
    COLOR_CONTRAST("color_contrast","android.settings.ACCESSIBILITY_COLOR_CONTRAST_SETTINGS",
        setOf("color contrast","colour contrast","renk kontrasti"),
        Regex("""\b(?:renk kontrasti\w*|color contrast|colour contrast)\b""")),
    COLOR_INVERSION("color_inversion","android.settings.COLOR_INVERSION_SETTINGS",
        setOf("color inversion","colour inversion","renkleri ters cevirme","renkleri tersine cevir"),
        Regex("""\b(?:renkleri ters(?:ine)? cevirme\w*|color inversion|colour inversion)\b""")),
    TEXT_TO_SPEECH("text_to_speech","com.android.settings.TTS_SETTINGS",
        setOf("text-to-speech output","text to speech output","metin okuma cikisi","metinden konusmaya cikis"),
        Regex("""\b(?:metin okuma ayar\w*|yaziyi seslendirme ayar\w*|metinden konusmaya|text-to-speech output|text to speech settings)\b""")),
    HEARING_DEVICES("hearing_devices","android.settings.HEARING_DEVICES_SETTINGS",
        setOf("hearing devices","isitme cihazlari"),
        Regex("""\b(?:isitme cihaz\w*|hearing devices)\b""")),
    MAGNIFICATION("magnification","android.settings.MAGNIFICATION_SETTINGS",
        setOf("magnification","buyutme","ekran buyutme"),
        Regex("""\b(?:ekran buyutme ayar\w*|ekran buyutme sayfa\w*|buyutme kisayol\w*|magnification settings)\b""")),
    APP_USAGE_ACCESS("app_usage_access","android.settings.USAGE_ACCESS_SETTINGS",
        setOf("usage access","app usage data","kullanim erisimi","uygulama kullanim verileri"),
        Regex("""\b(?:uygulama kullanim erisim\w*|kullanim erisimi\w*|usage access|app usage data)\b""")),
    APP_BATTERY_USAGE("app_battery_usage","android.settings.IGNORE_BATTERY_OPTIMIZATION_SETTINGS",
        setOf("app battery usage","battery optimization","battery optimisation","uygulama pil kullanimi","pil optimizasyonu"),
        Regex("""\b(?:uygulama pil kullanim\w*|pil optimizasyonu\w*|app battery usage|battery optimi[sz]ation)\b""")),
    INSTALLED_APPS("installed_apps","android.settings.MANAGE_ALL_APPLICATIONS_SETTINGS",
        setOf("all apps","tum uygulamalar"),
        Regex("""\b(?:yuklu uygulamalar\w*|kurulu uygulamalar\w*|all installed apps|installed apps list)\b""")),
    DISPLAY_OVER_APPS("display_over_apps","android.settings.action.MANAGE_OVERLAY_PERMISSION",
        setOf("display over other apps","appear on top","diger uygulamalarin uzerinde goster"),
        Regex("""\b(?:diger uygulamalarin ustunde gorunme|diger uygulamalarin uzerinde gorunme|display over other apps|appear on top)\b""")),
    SYSTEM_LANGUAGES("system_languages","android.settings.LOCALE_SETTINGS",
        setOf("languages","system languages","diller","sistem dilleri"),
        Regex("""\b(?:sistem dil listesi\w*|telefonun dil listesi\w*|system language list|system languages page)\b"""));

    fun intent(pm:PackageManager):Intent? {
        val intent=Intent(action).setPackage(SETTINGS_PACKAGE)
        val info=pm.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY)?.activityInfo
            ?.takeIf { it.packageName==SETTINGS_PACKAGE && it.exported && it.permission.isNullOrEmpty() } ?: return null
        return intent.setComponent(ComponentName(info.packageName,info.name))
    }

    fun matches(screen:JSONObject):Boolean {
        if(screen.optString("package")!=SETTINGS_PACKAGE)return false
        val rows=screen.optJSONArray("nodes")?:return false
        val limit=screen.optInt("height",1080)*22/100
        return (0 until rows.length()).mapNotNull(rows::optJSONObject).any { node ->
            if(node.optBoolean("editable") || node.optBoolean("clickable") || node.optString("source").isNotEmpty())return@any false
            val id=node.optString("viewId").substringAfterLast('/')
            val caption=fold(node.optString("text").ifBlank{node.optString("description")}.trim())
            val top=node.optJSONArray("bounds")?.optInt(1,Int.MAX_VALUE) ?: Int.MAX_VALUE
            caption in names && (id in setOf("action_bar_title","base_sink_page_primary_title","collapsing_toolbar_title","toolbar_title","collapsing_toolbar","toolbar")
                || (id.isBlank() && top in 0..limit))
        }
    }

    fun modelScreen(screen:JSONObject):JSONObject=JSONObject().put("package",SETTINGS_PACKAGE)
        .put("width",screen.optInt("width")).put("height",screen.optInt("height")).put("nodes",JSONArray())

    companion object {
        const val SETTINGS_PACKAGE="com.android.settings"
        private fun fold(text:String)=LocalSpelling.fold(text.lowercase(Locale.ROOT))
        fun fromSection(section:String)=entries.singleOrNull{it.section==section}
        fun fromCommand(command:String):ScopedSettingsSurface? {
            if(!RemotePlan.eligible(command))return null
            val text=fold(command)
            if(!Regex("""\b(?:ayarlarda|ayarlar|settings|android)\b""").containsMatchIn(text) ||
                !Regex("""\b(?:ac|acar|aciver|goster|gosterir|gotur|open|show|bring up|take me to)\b""").containsMatchIn(text) ||
                Regex("""\b(?:baslat|baglan|ekle|iptal|sil|degistir|kapat|izin ver|ac kapa|yukle|kaydet|eslestir|esle|oynat|cal|kapat|connect|disconnect|pair|enable|disable|delete|install|grant|change|add|start|play)\b""").containsMatchIn(text))
                return null
            return entries.singleOrNull{it.way.containsMatchIn(text)}
        }
    }
}
