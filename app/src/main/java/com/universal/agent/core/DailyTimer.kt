package com.universal.agent.core

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.AlarmClock
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import java.util.Locale

/** Confirmation-gated countdown through the installed system Clock, not an alarm or calendar reminder. */
internal object DailyTimer {
    data class Draft(val seconds:Int,val label:String?){
        fun duration():String=listOfNotNull(
            (seconds/60).takeIf{it>0}?.let{"$it min"},
            (seconds%60).takeIf{it>0}?.let{"$it sec"}
        ).joinToString(" ")
        fun clockLabel():String=if(label!=null)"Zerage: $label" else "Zerage timer"
    }
    private val tr=Locale.forLanguageTag("tr")
    private const val number="""(?:[0-9]{1,4}|bir|iki|uc|dort|bes|alti|yedi|sekiz|dokuz|on|on bes|yirmi|otuz|kirk bes|altmis)"""
    private val grammar=Regex("""(?:(?<task>cay(?:i)?|firin|yumurta|makarna|mola(?:m)?) (?:icin )?)?(?<first>$number)(?<half> bucuk)? (?<unit>dakika|dk|saniye|sn)(?: (?<tail>$number) (?:saniye|sn))?(?:lik|luk)? (?<verb>tut|say|say sonra haber ver|sonra (?:bana )?hatirlat|(?:geri sayim|zamanlayici) (?:kur(?:ar misin)?|baslat(?:ir misin)?|ayarla))""")
    private val small=mapOf("bir" to 1,"iki" to 2,"uc" to 3,"dort" to 4,"bes" to 5,"alti" to 6,"yedi" to 7,"sekiz" to 8,"dokuz" to 9,"on" to 10,
        "on bes" to 15,"yirmi" to 20,"otuz" to 30,"kirk bes" to 45,"altmis" to 60)
    private val clocks=setOf("com.android.deskclock","com.google.android.deskclock","com.sec.android.app.clockpackage","cn.nubia.deskclock","com.zte.alarmclock",AlarmDestination.zte)
    internal fun supportsClockPackage(packageName: String): Boolean = packageName in clocks
    private fun normalized(s:String):String? = s.takeIf{it.length<=150 && it.none{c->c.isISOControl() || Character.getType(c)==Character.FORMAT.toInt()}}
        ?.let{LocalSpelling.fold(it.trim().lowercase(tr)).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("lutfen ").removeSuffix(" lutfen")}
    private fun match(s:String):MatchResult? {
        val m=grammar.matchEntire(normalized(s) ?: return null) ?: return null
        val verb=m.groups["verb"]!!.value
        // Keep the existing verified standard timer path unchanged.
        if(m.groups["task"]==null && m.groups["tail"]==null && m.groups["half"]==null &&
            (verb.startsWith("geri sayim") || verb.startsWith("zamanlayici")))return null
        return m
    }
    fun isRequest(s:String):Boolean=match(s)!=null
    fun parse(s:String):Draft?{
        val match=match(s) ?: return null
        fun n(s:String)=s.toIntOrNull() ?: small[s]
        val first=n(match.groups["first"]!!.value) ?: return null
        val minutes=match.groups["unit"]!!.value in setOf("dakika","dk")
        val tail=match.groups["tail"]?.value
        val half=match.groups["half"]!=null
        if((!minutes && (tail!=null || half)) || (half && tail!=null))return null
        val seconds=if(tail==null)0 else n(tail)?.takeIf{it in 0..59} ?: return null
        val total=first*(if(minutes)60 else 1)+seconds+(if(half)30 else 0)
        if(total !in 1..3600)return null
        val label=when(match.groups["task"]?.value){
            "cay","cayi"->"Tea";"firin"->"Oven";"yumurta"->"Eggs";"makarna"->"Pasta";"mola","molam"->"Break";else->null
        }
        if(match.groups["verb"]!!.value.contains("hatirlat") && label==null)return null
        return Draft(total,label)
    }
    internal fun intent(d:Draft):Intent{
        require(d.seconds in 1..3600)
        return Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH,d.seconds)
            .putExtra(AlarmClock.EXTRA_MESSAGE,d.clockLabel())
            .putExtra(AlarmClock.EXTRA_SKIP_UI,false)
    }
    fun open(owner:ComponentActivity,d:Draft):Boolean{
        if(owner.isDestroyed || owner.isFinishing || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return false
        val intent=intent(d)
        return try{
            val a=owner.packageManager.resolveActivity(intent,PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.takeIf{it.exported && supportsClockPackage(it.packageName) &&
                    (it.permission.isNullOrBlank() || (it.permission=="com.android.alarm.permission.SET_ALARM" &&
                        owner.checkSelfPermission(it.permission)==PackageManager.PERMISSION_GRANTED))} ?: return false
            owner.startActivity(intent.setComponent(ComponentName(a.packageName,a.name)))
            true
        }catch(_:ActivityNotFoundException){false}catch(_:SecurityException){false}
    }
}