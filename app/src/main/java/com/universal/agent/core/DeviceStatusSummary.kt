package com.universal.agent.core

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.StatFs
import java.text.NumberFormat
import java.util.Locale

/** Read-only snapshot; never probes an external host and never collects network identifiers. */
internal object DeviceStatusSummary {
    private val tr=Locale.forLanguageTag("tr")
    private val command=Regex("""(?:lutfen )?(?:(?:telefon(?:un|umun)? |cihaz(?:in)? )?(?:genel )?(?:durum|sistem) ozetini (?:goster|ver|cikar)|(?:telefon(?:un|umun)? |cihaz(?:in)? )?(?:genel )?durumunu ozetle|(?:pil|sarj),? (?:depolama|bos alan) ve (?:internet|baglanti) durumunu (?:goster|ozetle)|telefon ne durumda|cihaz ne durumda)(?: lutfen)?""")
    fun matches(input:String):Boolean = input.length<=150 && input.none{it.isISOControl()} &&
        command.matches(LocalSpelling.fold(input.trim().lowercase(tr)).trimEnd('!','?','.').trimEnd()
            .replace(Regex(" +")," "))

    fun battery(level:Int, scale:Int, plugged:Int, status:Int):String {
        val percent=if(scale>0 && level in 0..scale) "%" + (level.toLong()*100/scale) else "Seviye bilinmiyor"
        val charging=when(status){
            BatteryManager.BATTERY_STATUS_CHARGING -> " • Şarj oluyor"
            BatteryManager.BATTERY_STATUS_FULL -> " • Dolu"
            BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING ->
                if(plugged>0)" • Güç bağlı, şarj olmuyor" else " • Şarj olmuyor"
            else -> ""
        }
        return percent+charging
    }

    fun storage(available:Long,total:Long):String {
        if(total<=0 || available !in 0..total)return "Boş alan bilinmiyor"
        val fmt=NumberFormat.getNumberInstance(tr).apply{minimumFractionDigits=1;maximumFractionDigits=1}
        return fmt.format(available/1_000_000_000.0)+" GB boş / "+fmt.format(total/1_000_000_000.0)+" GB"
    }

    fun connection(known:Boolean, active:Boolean, transport:String?, validated:Boolean):String {
        if(!known)return "Durum okunamadı"
        if(!active)return "Etkin ağ yok"
        return (transport ?: "Bağlantı türü bilinmiyor")+
            if(validated)" • İnternet doğrulandı" else " • İnternet doğrulanmadı"
    }

    fun read(context:Context):List<Pair<String,String>> {
        val battery=runCatching {
            val i=context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if(i==null)"Seviye bilinmiyor" else battery(
                i.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),i.getIntExtra(BatteryManager.EXTRA_SCALE,-1),
                i.getIntExtra(BatteryManager.EXTRA_PLUGGED,-1),i.getIntExtra(BatteryManager.EXTRA_STATUS,-1)
            )
        }.getOrDefault("Durum okunamadı")
        val storage=runCatching { val fs=StatFs(context.filesDir.absolutePath);storage(fs.availableBytes,fs.totalBytes) }
            .getOrDefault("Boş alan okunamadı")
        val connection=runCatching {
            val cm=context.getSystemService(ConnectivityManager::class.java)
            val active=cm.activeNetwork
            val c=active?.let{cm.getNetworkCapabilities(it)}
            val transport=when {
                c==null -> null
                c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi‑Fi"
                c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobil ağ"
                c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> null
            }
            connection(true,active!=null,transport,c?.let{
                it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    it.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }==true)
        }.getOrDefault("Durum okunamadı")
        return listOf("Pil" to battery,"Dahili depolama" to storage,"Bağlantı" to connection)
    }
}
