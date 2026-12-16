package com.universal.agent

import com.universal.agent.core.DirectSettingsPages
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class MobileDataCommandsTest {
    @Test fun routesUsageAndDataSaverSeparately(){
        val usage=DirectSettingsPages.Page.MOBILE_DATA_USAGE
        val saver=DirectSettingsPages.Page.DATA_SAVER
        val cases=mapOf(
            "İnternet paketimi hangi uygulama bitiriyor?" to usage,
            "Hangi uygulama mobil veriyi en çok kullanıyor?" to usage,
            "Mobil veri kullanımını göster" to usage,
            "Bu ay hangi uygulama en çok internet harcamış?" to usage,
            "Telefonda en çok hangi uygulama internet yiyor?" to usage,
            "Veri tasarrufu ayarını aç" to saver,
            "İnternet daha az gitsin diye veri tasarrufu nerede?" to saver,
            "Lütfen veri tasarrufu ayarlarini goster" to saver
        )
        for((text,page) in cases){
            assertEquals(text,page,DirectSettingsPages.parse(text))
            assertEquals(text,TaskRouting.Route.DIRECT_SETTINGS,TaskRouting.choose(text,true,true,true,true))
        }
        assertNull(DirectSettingsPages.parse("Veri tasarrufunu aç"))
        assertNull(DirectSettingsPages.parse("Mobil veri kullanımını göster ve veriyi kapat"))
        assertNull(DirectSettingsPages.parse("Paketimde kaç GB kaldı?"))
        assertNull(DirectSettingsPages.parse("Wi-Fi kullanımını göster"))
    }
    @Test fun guidanceDistinguishesCarrierBalanceFromHistoricalUse(){
        assertTrue(DirectSettingsPages.guidance(DirectSettingsPages.Page.MOBILE_DATA_USAGE,false).contains("remaining allowance"))
        assertTrue(DirectSettingsPages.guidance(DirectSettingsPages.Page.MOBILE_DATA_USAGE,false).contains("App data usage"))
        assertTrue(DirectSettingsPages.guidance(DirectSettingsPages.Page.DATA_SAVER,false).contains("without changing the setting"))
    }
}
