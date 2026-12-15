package com.universal.agent.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import java.util.Locale

/** Uses only Android's current network flags. No probes, identifiers or setting changes. */
internal object InternetHelp {
    private val tr=Locale.forLanguageTag("tr")
    private val requests=Regex("""(?:wi-?fi'?ye|kablosuza) bagliyim ama (?:internet yok(?:,? neden)?|sayfalar acilmiyor)|(?:telefon )?internete girmiyor(?:,? bir bakar misin)?|internet (?:neden|niye) calismiyor|(?:mobil|cep) internet(?:i)? (?:neden|niye) cekmiyor|wifi cekiyo ama net yok|baglantida neyin ters gittigini kontrol et|telefonun internet baglantisini kontrol (?:et|eder misin)""")
    fun matches(input:String):Boolean = input.length<=155 && input.none{
        it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()
    } && requests.matches(LocalSpelling.fold(input.trim().lowercase(tr)).replace(Regex(" +")," ")
        .trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen"))

    enum class State { UNKNOWN, OFFLINE, AIRPLANE_OFFLINE, PORTAL, WIFI_UNVERIFIED, MOBILE_UNVERIFIED, OTHER_UNVERIFIED, VALIDATED }
    data class Summary(val state:State,val finding:String,val next:String)
    fun diagnose(airplane:Boolean,active:Boolean?,transport:String?,internet:Boolean=false,
                 validated:Boolean=false,portal:Boolean=false):Summary = when {
        active==null -> Summary(State.UNKNOWN,"Bağlantının durumu okunamadı.","Bağlantı ayarlarını açıp Wi-Fi veya mobil veri durumuna bak.")
        !active && airplane -> Summary(State.AIRPLANE_OFFLINE,"Etkin bağlantı yok; uçak modu açık.","Uçak modu açık kalsın istiyorsan Wi-Fi’a bağlanmayı dene; gerekmiyorsa uçak modunu kapatmayı değerlendirebilirsin.")
        !active -> Summary(State.OFFLINE,"Telefon şu anda etkin bir ağa bağlı görünmüyor.","Wi-Fi’a bağlanmayı dene. Mobil veri kullanacaksan paketin olduğunu kontrol et.")
        portal && !validated -> Summary(State.PORTAL,"Android, bu ağda bir giriş sayfası olduğunu bildiriyor.","Tanıdığın bir ağsa Android’in ağ giriş bildirimini aç. Tanımadığın sayfaya şifre girme.")
        internet && validated -> Summary(State.VALIDATED,"Android internet erişimini doğruladı.","Yalnızca bir uygulama açılmıyorsa tarayıcıda başka bir sayfa dene. Orbit o uygulamanın çalıştığını doğrulamadı.")
        transport=="wifi" -> Summary(State.WIFI_UNVERIFIED,"Wi-Fi bağlı, ancak Android internet erişimini doğrulamadı.","Aynı Wi-Fi’a bağlı başka bir cihazda interneti dene. O da açmıyorsa sorun telefona özgü olmayabilir.")
        transport=="cell" -> Summary(State.MOBILE_UNVERIFIED,"Mobil ağ bağlı, ancak Android internet erişimini doğrulamadı.","Çekim gücüne ve mobil veri paketine bak. Orbit paketin bitip bitmediğini göremez.")
        else -> Summary(State.OTHER_UNVERIFIED,"Bir ağ bağlı, ancak Android internet erişimini doğrulamadı.","Bağlantı ayarlarına bak ve güvendiğin başka bir bağlantı dene.")
    }

    fun read(context:Context):Summary {
        val airplane=runCatching {
            Settings.Global.getInt(context.contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)==1
        }.getOrDefault(false)
        val unknown=diagnose(airplane,null,null)
        return runCatching {
            val manager=context.getSystemService(ConnectivityManager::class.java) ?: return unknown
            val network=manager.activeNetwork ?: return diagnose(airplane,false,null)
            val c=manager.getNetworkCapabilities(network) ?: return unknown
            val transport=when {
                c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
                c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cell"
                else -> null
            }
            diagnose(airplane,true,transport,c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                c.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL))
        }.getOrDefault(unknown)
    }
}