package com.universal.agent.core

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.AlarmClock
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal object DailyAlarm {
    data class Draft(val hour:Int,val minute:Int) {
        fun time()="%02d:%02d".format(Locale.ROOT,hour,minute)
        fun next(now:ZonedDateTime):ZonedDateTime {
            val requested=java.time.LocalTime.of(hour,minute)
            val day=now.toLocalDate()
            val today=day.atTime(requested).atZone(now.zone)
            if(today.isAfter(now))return today
            val repeated=today.withLaterOffsetAtOverlap()
            if(repeated.isAfter(now))return repeated
            // Build tomorrow from the requested wall time, not from today's possibly DST-shifted time.
            return day.plusDays(1).atTime(requested).atZone(now.zone)
        }
        fun preview(now:ZonedDateTime):String =
            next(now).format(DateTimeFormatter.ofPattern("EEEE, MMMM d, HH:mm",Locale.ENGLISH))
    }
    private val tr=Locale.forLanguageTag("tr")
    private val wordHours=mapOf("bir" to 1,"iki" to 2,"uc" to 3,"dort" to 4,"bes" to 5,"alti" to 6,"yedi" to 7,"sekiz" to 8,"dokuz" to 9,"on" to 10,"on bir" to 11,"on iki" to 12)
    private const val time="""([0-9]{1,2}(?:[:.][0-9]{2})?|bir|iki|uc|dort|bes|alti|yedi|sekiz|dokuz|on bir|on iki|on)"""
    private val grammar=Regex("""(?:(sabah|aksam|oglen|ogle|ogleyin|gece) )?(?:saat )?$time(?:'?(?:te|ta|de|da|ye|ya|e|a))? (?:icin )?(?:alarm(?:i)? (?:kur(?:ar misin)?|ayarla(?:r misin)?)|beni uyandir(?:ir misin)?|uyandir(?:ir misin)?)""")
    private fun match(s:String):MatchResult? {
        if(s.length>95 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return null
        val v=LocalSpelling.fold(s.trim().lowercase(tr)).replace('\u2019','\'').replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("lutfen ").removeSuffix(" lutfen")
        return grammar.matchEntire(v)
    }
    fun isRequest(s:String)=match(s)!=null
    fun parse(s:String):Draft? {
        val m=match(s) ?: return null
        val parts=m.groupValues[2].split(':','.')
        var hour=parts[0].toIntOrNull() ?: wordHours[parts[0]] ?: return null
        val minutes=if(parts.size==1)0 else parts[1].toIntOrNull() ?: return null
        val period=m.groupValues[1]
        when(period){
            "oglen","ogle","ogleyin" -> if(hour!=12)return null
            "gece" -> if(hour==12)hour=0 else if(hour !in 0..5)return null
            "sabah","aksam" -> {
                if(hour !in 1..11)return null
                hour=hour%12+if(period=="aksam")12 else 0
            }
            else -> if(parts.size==1 && hour in 1..12)return null
        }
        if(hour !in 0..23 || minutes !in 0..59)return null
        return Draft(hour,minutes)
    }
    private val clocks=setOf("com.android.deskclock","com.google.android.deskclock","com.sec.android.app.clockpackage","cn.nubia.deskclock","zte.com.cn.alarmclock")
    fun open(activity:ComponentActivity,draft:Draft):Boolean{
        if(activity.isFinishing || activity.isDestroyed || !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return false
        val intent=Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR,draft.hour)
            .putExtra(AlarmClock.EXTRA_MINUTES,draft.minute).putExtra(AlarmClock.EXTRA_MESSAGE,"Zerage")
            .putExtra(AlarmClock.EXTRA_SKIP_UI,false)
        return runCatching{
            val target=activity.packageManager.resolveActivity(intent,PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.takeIf{it.exported && it.packageName in clocks} ?: return false
            activity.startActivity(intent.setComponent(ComponentName(target.packageName,target.name)))
            true
        }.getOrDefault(false)
    }
}
