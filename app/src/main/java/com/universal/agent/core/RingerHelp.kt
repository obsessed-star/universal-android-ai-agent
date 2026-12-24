package com.universal.agent.core

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import java.util.Locale

/** Explains current ring settings, without seeing call history or altering notification policy. */
internal object RingerHelp {
    private val tr=Locale.forLanguageTag("tr")
    private val grammar=Regex("""telefon (?:calmiyor(?:,? neden)?|(?:neden|niye) calmiyor)|biri (?:arayinca|aradiginda) (?:ses gelmiyor|telefon calmiyo[r]?)|aramalar sessiz geliyor(?:,? kontrol eder misin)?|telefon aramada sadece titriyor(?:,? bir bak)?|zil sesi (?:neden|niye) duyulmuyor|zil sesiyle sessiz modu kontrol (?:et|eder misin)""")
    private val english=Regex("""(?:why (?:doesn['’]t|does not) my phone ring when (?:someone calls|i get a call)|my phone doesn['’]t ring when someone calls|(?:check|show(?: me)?) (?:my |the )?(?:phone )?ringer (?:mode|status))""")
    fun matches(s:String):Boolean=s.length<=145 && s.none{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()} &&
        (grammar.matches(LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("lutfen ").removeSuffix(" lutfen")) ||
            english.matches(s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
                .removePrefix("please ").removeSuffix(" please")))

    data class Summary(val mode:String,val ring:String,val dnd:String,val advice:String)
    fun explain(mode:Int?, volume:Int?, max:Int?, filter:Int?):Summary {
        val modeText=when(mode){
            AudioManager.RINGER_MODE_SILENT -> "Silent"
            AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
            AudioManager.RINGER_MODE_NORMAL -> "Sound"
            else -> "Unavailable"
        }
        val volumeText=if(volume!=null && max!=null && max>0 && volume in 0..max)"$volume / $max" else "Unavailable"
        val dndText=when(filter){
            NotificationManager.INTERRUPTION_FILTER_ALL -> "Off"
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "On, priority only"
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> "On, alarms only"
            NotificationManager.INTERRUPTION_FILTER_NONE -> "On, total silence"
            else -> "Unavailable"
        }
        val next=when {
            mode==AudioManager.RINGER_MODE_SILENT || mode==AudioManager.RINGER_MODE_VIBRATE ->
                "Check the ringer mode in Sound settings. Your ringer is currently muted."
            filter in setOf(NotificationManager.INTERRUPTION_FILTER_PRIORITY,NotificationManager.INTERRUPTION_FILTER_ALARMS,
                NotificationManager.INTERRUPTION_FILTER_NONE) ->
                "Do Not Disturb is on. Check your exceptions for incoming calls."
            volume==0 && max!=null && max>0 ->
                "Ring volume appears to be zero. Check the ring volume slider separately from media volume."
            mode==AudioManager.RINGER_MODE_NORMAL && filter==NotificationManager.INTERRUPTION_FILTER_ALL &&
                volume!=null && max!=null && volume in 1..max ->
                "Ringer settings look normal. Zerage cannot confirm whether a call came through or made a sound."
            else -> "Some settings were unavailable. The cause is still unknown."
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