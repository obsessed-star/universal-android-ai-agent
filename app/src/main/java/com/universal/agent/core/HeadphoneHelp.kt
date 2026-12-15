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
    fun matches(s:String):Boolean {
        if(s.length>135 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return false
        val v=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen")
        return grammar.matches(v)
    }
    enum class Output(val label:String){
        SPEAKER("Telefon hoparlörü"), EARPIECE("Telefon ahizesi"), WIRED("Kablolu kulaklık"),
        USB("USB ses aygıtı"), BT_MEDIA("Bluetooth medya aygıtı"), BT_CALL("Bluetooth arama kanalı"),
        HDMI("HDMI"), OTHER("Başka ses çıkışı")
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
        fun show(x:Set<Output>?)=x?.takeIf{it.isNotEmpty()}?.sortedBy{it.ordinal}?.joinToString(", "){it.label} ?: "Okunamadı"
        val knownVolume=volume!=null && max!=null && max>0 && volume in 0..max
        val vol=(if(knownVolume)"$volume / $max" else "Okunamadı")+(if(muted==true)" (sessizde)" else "")
        val external=setOf(Output.WIRED,Output.USB,Output.BT_MEDIA,Output.BT_CALL)
        val advice=when{
            muted==true || (knownVolume && volume==0)->"Medya sesi kapalı veya sıfır. Müzik/video sesini kontrol et; zil sesi ayrı."
            outputs!=null && outputs.isNotEmpty() && outputs.none{it in external}->
                "Android kulaklık türünde bir çıkış bildirmedi. Fişi veya Bluetooth bağlantısını kontrol et."
            outputs!=null && outputs.contains(Output.BT_CALL) && !outputs.contains(Output.BT_MEDIA)->
                "Bluetooth arama kanalı var, medya aygıtı görünmüyor. Kulaklığın Bluetooth ayarındaki Medya sesi seçeneğine bak."
            route!=null && route.isNotEmpty() && route.all{it==Output.SPEAKER || it==Output.EARPIECE} &&
                outputs?.any{it in external}==true->
                "Kulaklık görünüyor ama yeni medya sesi telefona yönlendirilebilir. Oynatıcının ses çıkışı seçicisini kontrol et."
            else->"Bu bilgilerden çalan bir uygulamanın gerçek çıkışı veya kulaklıktan ses geldiği kesinleşmez."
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
