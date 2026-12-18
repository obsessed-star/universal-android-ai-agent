package com.universal.agent

import com.universal.agent.core.DirectSettingsPages
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class BatteryUsageCommandsTest {
    @Test fun routesOrdinaryQuestionsToUsageNotSaver(){
        val cases=listOf(
            "Hangi uygulama pili en çok tüketiyor?",
            "Şarjımı hangi uygulama bitiriyor?",
            "Pil kullanımını göster",
            "Telefonun şarjını en çok ne harcıyor?",
            "En çok pil yiyen uygulamaları göster",
            "Pil kullanım dökümünü aç",
            "Şarjım niye bu kadar çabuk bitiyor?",
            "Hangi uygulama sarji cok harciyor"
        )
        for(input in cases){
            assertEquals(input,DirectSettingsPages.Page.BATTERY_USAGE,DirectSettingsPages.parse(input))
            assertEquals(input,TaskRouting.Route.DIRECT_SETTINGS,TaskRouting.choose(input,true,true,true,true))
        }
        assertEquals(DirectSettingsPages.Page.BATTERY_SAVER,DirectSettingsPages.parse("Şarjım çabuk bitiyor, pil tasarrufu ayarını göster"))
        assertNull(DirectSettingsPages.parse("Pil kullanımını göster ve pil tasarrufunu aç"))
        assertNull(DirectSettingsPages.parse("En çok pil yiyen uygulamaları kaldır"))
    }
    @Test fun fallbackSaysWhereToLookInsteadOfClaimingDirectUsage(){
        val main=DirectSettingsPages.Page.BATTERY_USAGE
        assertTrue(DirectSettingsPages.guidance(main,true).contains("Battery settings that open next"))
        assertTrue(DirectSettingsPages.guidance(main,false).contains("Android's Battery usage page"))
        assertTrue(DirectSettingsPages.guidance(DirectSettingsPages.Page.NIGHT_DISPLAY,true).contains("Night Light"))
    }
}
