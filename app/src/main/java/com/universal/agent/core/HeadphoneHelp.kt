package com.universal.agent.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import java.util.Locale

/** Reads Android audio state without playing sound or changing the output. */
internal object HeadphoneHelp {
    private val tr=Locale.forLanguageTag("tr")
    private val grammar=Regex("""(?:bluetooth |kablosuz |kablolu )?kulaklik (?:takili|bagli|gorunuyor) ama (?:ses gelmiyor|ses telefondan geliyor|muzik telefondan geliyor)|kulakligi (?:taktim|bagladim) ama (?:ses gelmiyor|ses telefondan geliyor)|(?:ses|medya sesi|muzik sesi) (?:hangi cihazdan cikar|nereye gidiyor|nereden geliyor)|(?:medya|ses) cikisini (?:kontrol et|goster)|kulakligim bagli mi,? ses nereden geliyor""")
    private val english=Regex("""(?:my )?(?:(?:bluetooth |wireless |wired )?headphones are (?:connected|plugged in) but (?:there(?: is|['’]s) no sound|(?:the )?sound is coming from (?:my|the) phone)|(?:show|check) (?:the |my )?(?:media |audio )?output|where is (?:my |the )?(?:media )?sound coming from)""")
    fun matches(s:String):Boolean {
        if(s.length>135 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return false
        val v=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen")
        val en=s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("please ").removeSuffix(" please")
        return grammar.matches(v) || english.matches(en)
    }
    enum class Output(val label:String){
        SPEAKER("Phone speaker"), EARPIECE("Earpiece"), WIRED("Wired headphones"),
        USB("USB audio device"), BT_MEDIA("Bluetooth media device"), BT_CALL("Bluetooth call audio"),
        HDMI("HDMI"), OTHER("Other audio output")
    }
    data class Summary(val outputs:String,val route:String,val volume:String,val advice:String)
    internal fun classify(type:Int):Output=when(type){
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE->Output.SPEAKER
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE->Output.EARPIECE
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,AudioDeviceInfo.TYPE_WIRED_HEADSET->Output.WIRED
        AudioDeviceInfo.TYPE_USB_DEVICE,AudioDeviceInfo.TYPE_USB_ACCESSORY,AudioDeviceInfo.TYPE_USB_HEADSET->Output.USB
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,AudioDeviceInfo.TYPE_BLE_HEADSET,AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_HEARING_AID->Output.BT_MEDIA
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO->Output.BT_CALL
        AudioDeviceInfo.TYPE_HDMI,AudioDeviceInfo.TYPE_HDMI_ARC,AudioDeviceInfo.TYPE_HDMI_EARC->Output.HDMI
        else->Output.OTHER
    }
    internal fun explain(outputs:Set<Output>?,route:Set<Output>?,volume:Int?,max:Int?,muted:Boolean?):Summary{
        fun show(x:Set<Output>?)=x?.takeIf{it.isNotEmpty()}?.sortedBy{it.ordinal}?.joinToString(", "){it.label} ?: "Unavailable"
        val knownVolume=volume!=null && max!=null && max>0 && volume in 0..max
        val vol=(if(knownVolume)"$volume / $max" else "Unavailable")+(if(muted==true)" (muted)" else "")
        val external=setOf(Output.WIRED,Output.USB,Output.BT_MEDIA,Output.BT_CALL)
        val advice=when{
            muted==true || (knownVolume && volume==0)->"Media volume is muted or at zero. Check music and video volume separately from ring volume."
            outputs!=null && outputs.isNotEmpty() && outputs.none{it in external}->
                "Android didn't detect headphones. Check the plug or Bluetooth connection."
            outputs!=null && outputs.contains(Output.BT_CALL) && !outputs.contains(Output.BT_MEDIA)->
                "Bluetooth calls are connected, but no media device was found. Check Media audio in the headphones' Bluetooth settings."
            route!=null && route.isNotEmpty() && route.all{it==Output.SPEAKER || it==Output.EARPIECE} &&
                outputs?.any{it in external}==true->
                "Headphones detected. New audio might play through the phone. Check your player's output selector."
            else->"Zerage can't confirm which output a playing app uses or whether you can hear it."
        }
        return Summary(show(outputs),show(route),vol,advice)
    }
    fun read(c:Context):Summary{
        val am=c.getSystemService(AudioManager::class.java)
        val outputs=runCatching{am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.map{classify(it.type)}?.toSet()}.getOrNull()
        val route=if(Build.VERSION.SDK_INT>=33)runCatching{
            val attrs=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            am?.getAudioDevicesForAttributes(attrs)?.map{classify(it.type)}?.toSet()
        }.getOrNull() else null
        return explain(outputs,route,runCatching{am?.getStreamVolume(AudioManager.STREAM_MUSIC)}.getOrNull(),
            runCatching{am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}.getOrNull(),
            runCatching{am?.isStreamMute(AudioManager.STREAM_MUSIC)}.getOrNull())
    }
}
