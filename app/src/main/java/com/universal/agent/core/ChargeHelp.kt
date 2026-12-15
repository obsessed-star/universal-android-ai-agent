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
    fun matches(s:String):Boolean = s.length<=150 && s.none{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()} &&
        phrases.matches(LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("lutfen ").removeSuffix(" lutfen"))

    enum class State { CHARGING, FULL, CONNECTED_NOT_CHARGING, NO_POWER, UNKNOWN }
    data class Summary(val state:State,val percent:Int?,val finding:String,val next:String)

    fun diagnose(level:Int,scale:Int,plugged:Int,status:Int):Summary {
        val pct=if(scale>0 && level in 0..scale)(level.toLong()*100/scale).toInt() else null
        return when {
            status==BatteryManager.BATTERY_STATUS_FULL ->
                Summary(State.FULL,pct,"Android pili dolu olarak bildiriyor.","Yüzdenin artmaması bu durumda beklenir.")
            status==BatteryManager.BATTERY_STATUS_CHARGING ->
                Summary(State.CHARGING,pct,"Android telefonun şarj olduğunu bildiriyor.","Bu anlık bir bilgidir; yüzde değişimini kontrol etmek için bir süre sonra tekrar sorabilirsin.")
            plugged>0 && status in setOf(BatteryManager.BATTERY_STATUS_NOT_CHARGING,BatteryManager.BATTERY_STATUS_DISCHARGING) ->
                Summary(State.CONNECTED_NOT_CHARGING,pct,"Güç algılanıyor ama telefon şu anda şarj olmuyor.","Android sebebini bildirmiyor. Telefonun şarj sınırı ayarı olup olmadığına bakabilir veya uyumlu başka bir şarj aleti deneyebilirsin.")
            plugged==0 ->
                Summary(State.NO_POWER,pct,"Telefon şu anda bir güç kaynağı algılamıyor.","Şarj bağlantısını ve prizi kontrol et. Orbit kablonun ya da telefonun arızalı olduğunu belirleyemez.")
            else ->
                Summary(State.UNKNOWN,pct,"Şarj durumu doğrulanamadı.","Pil ayarındaki şarj göstergesini kontrol edebilirsin.")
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