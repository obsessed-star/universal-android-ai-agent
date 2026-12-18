package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class HardToFindSettingsTest {
    private val cases=listOf(
        "Göremeden sildiğim bildirimlere nereden bakarım?" to "NOTIFICATION_HISTORY",
        "Az önce kaydırdığım bildirimin geçmişini göster" to "NOTIFICATION_HISTORY",
        "Kaçırdığım bildirimlere baktığım ekranı açar mısın?" to "NOTIFICATION_HISTORY",
        "Telefonda en çok neyin yer kapladığına baktığım ekranı aç" to "STORAGE_BREAKDOWN",
        "Hafızayı neyin doldurduğunu gördüğüm yeri göster" to "STORAGE_BREAKDOWN",
        "Uygulama ve fotoğrafların ne kadar yer kapladığını gördüğüm sayfayı aç" to "STORAGE_BREAKDOWN",
        "Pil daha uzun gitsin diye kullanılan ayar nerede?" to "BATTERY_SAVER",
        "Şarjım çabuk bitiyor, pil tasarrufu ayarını göster" to "BATTERY_SAVER",
        "Telefonun az pil harcadığı modu ayarladığım yere götür" to "BATTERY_SAVER"
    )
    @Test fun routesToNamedSystemPageLocally() {
        val skipped=cases.filterNot { (s,page) ->
            DirectSettingsPages.parse(s)?.name==page &&
                TaskRouting.choose(s,true,true,true,true)==TaskRouting.Route.DIRECT_SETTINGS &&
                TaskRouting.choose(s,false,false,false,false)==TaskRouting.Route.DIRECT_SETTINGS &&
                !RemotePlan.eligible(s)
        }
        assertTrue(skipped.joinToString(" | "),skipped.isEmpty())
    }
    @Test fun neverConvertsMutationOrDisclosureToNavigation() {
        for(s in listOf("Bildirim geçmişini açma","Bildirim geçmişini aç ve içeriğini gönder",
            "Hafızayı boşalt ve fotoğrafları sil", "Şarjım çabuk bitiyor, pil tasarrufunu aç",
            "Pil tasarrufu ayarını göster ve etkinleştir")) {
            assertNull(s,DirectSettingsPages.parse(s))
        }
    }
}