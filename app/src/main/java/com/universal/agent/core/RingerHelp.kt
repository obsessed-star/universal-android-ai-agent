package com.universal.agent.core

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import java.util.Locale

/** Explains current ring settings, without seeing call history or altering notification policy. */
internal object RingerHelp {
    private val tr=Locale.forLanguageTag("tr")
    private val grammar=Regex("""telefon (?:calmiyor(?:,? neden)?|(?:neden|niye) calmiyor)|biri (?:arayinca|aradiginda) (?:ses gelmiyor|telefon calmiyo[r]?)|aramalar sessiz geliyor(?:,? kontrol eder misin)?|telefon aramada sadece titriyor(?:,? bir bak)?|zil sesi (?:neden|niye) duyulmuyor|zil sesiyle sessiz modu kontrol (?:et|eder misin)""")
    fun matches(s:String):Boolean=s.length<=145 && s.none{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()} &&
        grammar.matches(LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("lutfen ").removeSuffix(" lutfen"))

    data class Summary(val mode:String,val ring:String,val dnd:String,val advice:String)
    fun explain(mode:Int?, volume:Int?, max:Int?, filter:Int?):Summary {
        val modeText=when(mode){
            AudioManager.RINGER_MODE_SILENT -> "Sessiz"
            AudioManager.RINGER_MODE_VIBRATE -> "Titreşim"
            AudioManager.RINGER_MODE_NORMAL -> "Sesli"
            else -> "Okunamadı"
        }
        val volumeText=if(volume!=null && max!=null && max>0 && volume in 0..max)"$volume / $max" else "Okunamadı"
        val dndText=when(filter){
            NotificationManager.INTERRUPTION_FILTER_ALL -> "Kapalı"
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "Açık, yalnızca öncelikliler"
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> "Açık, yalnızca alarmlar"
            NotificationManager.INTERRUPTION_FILTER_NONE -> "Açık, sessiz filtre"
            else -> "Okunamadı"
        }
        val next=when {
            mode==AudioManager.RINGER_MODE_SILENT || mode==AudioManager.RINGER_MODE_VIBRATE ->
                "Zil modu sesli değil. Telefonun çalmasını istiyorsan ses ayarındaki zil modunu kontrol et."
            filter in setOf(NotificationManager.INTERRUPTION_FILTER_PRIORITY,NotificationManager.INTERRUPTION_FILTER_ALARMS,
                NotificationManager.INTERRUPTION_FILTER_NONE) ->
                "Rahatsız Etmeyin açık. Aramaların hangilerinin çalacağı istisnalarına bağlı olabilir."
            volume==0 && max!=null && max>0 ->
                "Zil sesi sıfır görünüyor. Müzik veya video sesi bunu değiştirmez; zil sesi kaydırıcısına bak."
            mode==AudioManager.RINGER_MODE_NORMAL && filter==NotificationManager.INTERRUPTION_FILTER_ALL &&
                volume!=null && max!=null && volume in 1..max ->
                "Zil ayarlarında belirgin bir engel görünmüyor. Orbit bir aramanın ulaştığını veya ses çıktığını doğrulamadı."
            else -> "Bazı ayarlar okunamadı. Bu bilgiler telefonun neden çalmadığını kesinleştirmez."
        }
        return Summary(modeText,volumeText,dndText,next)
    }
    fun read(c:Context):Summary{
        val a=c.getSystemService(AudioManager::class.java)
        val n=c.getSystemService(NotificationManager::class.java)
        return explain(runCatching{a?.ringerMode}.getOrNull(),runCatching{a?.getStreamVolume(AudioManager.STREAM_RING)}.getOrNull(),
            runCatching{a?.getStreamMaxVolume(AudioManager.STREAM_RING)}.getOrNull(),
            runCatching{n?.currentInterruptionFilter}.getOrNull())
    }
}