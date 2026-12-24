package com.universal.agent
import com.universal.agent.core.InstalledAppVersion
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class InstalledAppVersionTest {
    @Test fun recognizesDifferentWordOrdersAndSuffixes(){
        val cases=mapOf("WhatsApp hangi sürümde?" to "whatsapp","Chrome’un sürümü kaç?" to "chrome",
            "Zerage uygulamasının yüklü sürümünü göster" to "zerage","Telefonumda Telegram'ın hangi sürümü yüklü?" to "telegram",
            "Settings hangi sürümü yüklü?" to "settings","Lütfen Instagram surumunu soyle" to "instagram",
            "Telefonda YouTube sürümü ne?" to "youtube","WhatsApp Business yüklü sürümü kaç?" to "whatsapp business")
        for((s,target) in cases){
            assertEquals(s,target,InstalledAppVersion.parse(s)?.app)
            assertEquals(s,TaskRouting.Route.INSTALLED_APP_VERSION,TaskRouting.choose(s,true,true,true,true))
        }
    }
    @Test fun distinguishesInstalledFromStoreAndKeepsBuildSuffix(){
        assertNull(InstalledAppVersion.parse("Chrome güncel mi?"))
        assertNull(InstalledAppVersion.parse("Chrome sürümünü göster ve güncelle"))
        assertNull(InstalledAppVersion.parse("Android sürümü kaç?"))
        assertNull(InstalledAppVersion.parse("Chrome ve Zerage sürümü kaç?"))
        assertEquals("0.2.15-dev.209",InstalledAppVersion.usable("0.2.15-dev.209"))
        assertNull(InstalledAppVersion.usable(" "))
    }
}
