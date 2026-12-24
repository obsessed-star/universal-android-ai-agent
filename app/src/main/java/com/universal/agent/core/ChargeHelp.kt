package com.universal.agent.core

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import java.util.Locale

/** Reports Android's charging state, not cable condition, charging speed, or battery health. */
internal object ChargeHelp {
    private val tr=Locale.forLanguageTag("tr")
    private val phrases=Regex("""(?:sarja|sarj aletine) taktim,? ama yuzde artmiyor|(?:sarj aleti|kablo) takili,? ama sarj olmuyor|kablo takili,? (?:telefon )?sarj aliyor mu|(?:telefon )?sar[jz] (?:olmuyor|almiyo|almiyor)(?:,? bir kontrol eder misin)?|sarj (?:neden|niye) dolmuyor|pili sarja bagladim,? doluyor mu|sarj baglantisini kontrol (?:et|eder misin)""")
    private val english=Regex("""(?:is my phone charging|(?:my |the )?phone is plugged in but (?:the )?battery percentage (?:is not|isn['’]t) going up|(?:my |the )?phone is plugged in but (?:it is not|it isn['’]t|it['’]s not) charging)""")
    fun matches(s:String):Boolean = s.length<=150 && s.none{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()} &&
        (phrases.matches(LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("lutfen ").removeSuffix(" lutfen")) ||
            english.matches(s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
                .removePrefix("please ").removeSuffix(" please")))

    enum class State { CHARGING, FULL, CONNECTED_NOT_CHARGING, NO_POWER, UNKNOWN }
    data class Summary(val state:State,val percent:Int?,val finding:String,val next:String)

    fun diagnose(level:Int,scale:Int,plugged:Int,status:Int):Summary {
        val pct=if(scale>0 && level in 0..scale)(level.toLong()*100/scale).toInt() else null
        return when {
            status==BatteryManager.BATTERY_STATUS_FULL ->
                Summary(State.FULL,pct,"Android reports a full battery.","The percentage should stay steady when the battery is full.")
            status==BatteryManager.BATTERY_STATUS_CHARGING ->
                Summary(State.CHARGING,pct,"Android reports that your phone is charging.","Ask again later to see if the battery level has changed.")
            plugged>0 && status in setOf(BatteryManager.BATTERY_STATUS_NOT_CHARGING,BatteryManager.BATTERY_STATUS_DISCHARGING) ->
                Summary(State.CONNECTED_NOT_CHARGING,pct,"Power is connected, but your phone isn't charging.","Android didn't report a reason. Check your charging limit or try another compatible charger.")
            plugged==0 ->
                Summary(State.NO_POWER,pct,"Your phone isn't detecting a power source.","Check the charging cable and outlet. Zerage cannot diagnose hardware faults.")
            else ->
                Summary(State.UNKNOWN,pct,"Couldn't verify the charging status.","Check the charging indicator in Battery settings.")
        }
    }

    fun read(c:Context):Summary {
        val data=runCatching{c.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))}.getOrNull()
        return diagnose(data?.getIntExtra(BatteryManager.EXTRA_LEVEL,-1) ?: -1,
            data?.getIntExtra(BatteryManager.EXTRA_SCALE,-1) ?: -1,
            data?.getIntExtra(BatteryManager.EXTRA_PLUGGED,-1) ?: -1,
            data?.getIntExtra(BatteryManager.EXTRA_STATUS,-1) ?: -1)
    }
}