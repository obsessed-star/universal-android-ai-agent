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
    private val english=Regex("""(?:i am|i['’]m) connected to wi-?fi but (?:there(?: is|['’]s) no internet|(?:the )?internet (?:does not|doesn['’]t) work)|why (?:is (?:the |my )?internet not working|(?:doesn['’]t|does not) (?:the |my )?internet work)|check (?:the |my )?internet connection""")
    fun matches(input:String):Boolean = input.length<=155 && input.none{
        it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()
    } && (requests.matches(LocalSpelling.fold(input.trim().lowercase(tr)).replace(Regex(" +")," ")
        .trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen")) ||
        english.matches(input.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("please ").removeSuffix(" please")))

    enum class State { UNKNOWN, OFFLINE, AIRPLANE_OFFLINE, PORTAL, WIFI_UNVERIFIED, MOBILE_UNVERIFIED, OTHER_UNVERIFIED, VALIDATED }
    data class Summary(val state:State,val finding:String,val next:String)
    fun diagnose(airplane:Boolean,active:Boolean?,transport:String?,internet:Boolean=false,
                 validated:Boolean=false,portal:Boolean=false):Summary = when {
        active==null -> Summary(State.UNKNOWN,"Couldn't read the connection status.","Check Wi-Fi or mobile data in connection settings.")
        !active && airplane -> Summary(State.AIRPLANE_OFFLINE,"No active connection. Airplane mode is on.","Try connecting to Wi-Fi to keep airplane mode on. Otherwise, you can turn airplane mode off.")
        !active -> Summary(State.OFFLINE,"Your phone appears to be offline.","Try Wi-Fi or check your mobile data plan.")
        portal && !validated -> Summary(State.PORTAL,"Android reports that this network requires sign-in.","If you trust this network, open the Android sign-in notification. Never enter a password on an unfamiliar page.")
        internet && validated -> Summary(State.VALIDATED,"Android confirmed internet access.","If one app won't open, try another page in your browser. Zerage hasn't verified that app.")
        transport=="wifi" -> Summary(State.WIFI_UNVERIFIED,"Connected to Wi-Fi. Android couldn't confirm internet access.","Try another device on the same Wi-Fi. If it also fails, the problem may be with the network.")
        transport=="cell" -> Summary(State.MOBILE_UNVERIFIED,"Connected to mobile data. Android couldn't confirm internet access.","Check signal strength and your data allowance. Zerage cannot see your remaining data.")
        else -> Summary(State.OTHER_UNVERIFIED,"Connected to a network. Android couldn't confirm internet access.","Check your connection settings and try another trusted network.")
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