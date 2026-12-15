package com.universal.agent
import com.universal.agent.core.AppNotificationHelp
import org.junit.Assert.*
import org.junit.Test

class AppNotificationHelpTest{
    @Test fun everydayWordingRecognizesTarget(){
        for((phrase,label) in mapOf(
            "WhatsApp'tan bildirim gelmiyor" to "whatsapp",
            "Telegram’dan uyarı düşmüyor" to "telegram",
            "Lütfen Gmail bildirim ayarını aç" to "gmail",
            "Instagram bildirim ayarlarını göster" to "instagram",
            "Orbit bildirimler gelmiyo" to "orbit",
            "WhatsApp mesaj gelince uyarı gelmiyor" to "whatsapp",
            "Orbit uygulamasından bildirmler gelmiyor" to "orbit",
            "WhatsApp Business uygulamasının bildirm ayarını bul" to "whatsapp business"
        ))assertEquals(phrase,label,AppNotificationHelp.parse(phrase)?.label)
        assertNull(AppNotificationHelp.parse("WhatsApp bildirim ayarlarını aç ve değiştir"))
        assertNull(AppNotificationHelp.parse("WhatsApp ve Gmail bildirim gelmiyor"))
        assertNull(AppNotificationHelp.parse("Orbit\nbildirim gelmiyor"))
    }
    @Test fun neverFuzzyMatchesOrPicksADuplicate(){
        val r=AppNotificationHelp.parse("Orbit bildirim gelmiyor")!!
        val app=AppNotificationHelp.Target("Orbit","dev.orbit")
        val duplicate=AppNotificationHelp.Target("Orbit","dev.other")
        val similar=AppNotificationHelp.Target("Orbit Pro","dev.similar")
        assertEquals(listOf(app),AppNotificationHelp.resolve(r,listOf(app,app,similar)))
        assertEquals(emptyList<AppNotificationHelp.Target>(),AppNotificationHelp.resolve(r,listOf(similar)))
        assertEquals(listOf(app,duplicate),AppNotificationHelp.resolve(r,listOf(app,duplicate)))
    }
}
