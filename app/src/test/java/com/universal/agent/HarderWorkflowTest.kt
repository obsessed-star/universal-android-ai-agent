package com.universal.agent
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test

class HarderWorkflowTest {
    private val probes=listOf(
        "1. Bu cihaz tam olarak hangi model?\n2. Android kaç yüklü bu telefonda?\n3. Telefon hakkında menüsünü aç." to listOf("DEVICE_MODEL", "ANDROID_RELEASE", "ABOUT_DEVICE"),
        "Bu telefon internete kablosuzdan mı mobil veriden mi çıkıyor?; Kablosuz modeme bağlıyım mı?; Konum ayarlarını açar mısın?" to listOf("ACTIVE_CONNECTION", "WIFI_LINK", "LOCATION"),
        "Şarjda ama pil doluyor mu? Sonra Pil tasarrufu ayarını aç." to listOf("CHARGE_STATUS", "BATTERY_SAVER"),
        "Ekran ışığını telefon kendi mi ayarlıyor? Ekran boşta kalınca ne kadar sürede kapanıyor? Ekran menüsünü açar mısın?" to listOf("AUTO_BRIGHTNESS_STATUS", "SCREEN_TIMEOUT_STATUS", "DISPLAY")
    )
    @Test fun readsThenOpensExactlyOneVerifiedMenu() {
        for ((text,expected) in probes) {
            val plan=LightPlan.parse(text)
            val seen=plan?.map { step -> when(step) {
                is LightStep.Phone -> step.action.name
                is LightStep.Utility -> (step.task as? EverydayTask.Page)?.name
                else -> null
            } }
            println("HARDER_PLAN ${seen ?: "no complete plan"} | $text")
            assertEquals(text,expected,seen)
            assertEquals(text, com.universal.agent.ui.TaskRouting.Route.DEVICE,
                com.universal.agent.ui.TaskRouting.choose(text,true,true,true,true))
        }
    }
    @Test fun stopsWholeListIfAnActionIsNotAllowed() {
        val disallowed=listOf(
            "Android kaç yüklü bu telefonda?; Telefon hakkında menüsünü aç.; Dosyaları sil",
            "Telefon hakkında menüsünü aç.; Android kaç yüklü bu telefonda?",
            "Ana ekrana dön; Telefon hakkında menüsünü aç.",
            "Android kaç yüklü bu telefonda?; Telefon hakkında menüsünü aç.; Konum ayarlarını açar mısın?",
            "Android kaç yüklü bu telefonda? Sonra iki dakikalık zamanlayıcı kur",
            "Android kaç yüklü bu telefonda? Sonra Telefon hakkında menüsünü açma.",
            "Android kaç yüklü bu telefonda?; Telefon hakkında menüsünü aç ve IMEI numarasını gönder",
            "Android kaç yüklü bu telefonda?; Telefonum hangi marka?; Model adı ne?; Telefon hakkında menüsünü aç."
        )
        disallowed.forEach { assertNull(it,LightPlan.parse(it)) }
    }
}