package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class DirectSettingsPagesTest {
    @Test fun routesFixedSettingsLocallyWithoutAccessibility() {
        for((input,target) in listOf(
            "Altyazı tercihlerini aç" to DirectSettingsPages.Page.CAPTIONS,
            "Videolardaki altyazı yazısını ayarladığım sayfayı göster" to DirectSettingsPages.Page.CAPTIONS,
            "Lütfen altyazi boyutunu sectigim sayfayi acar misin?" to DirectSettingsPages.Page.CAPTIONS,
            "Varsayılan uygulamaları aç" to DirectSettingsPages.Page.DEFAULTS,
            "Varsayılan uygulama menüsünü göster" to DirectSettingsPages.Page.DEFAULTS,
            "Telefonun varsayılan uygulamalarını seçtiğim yeri göster" to DirectSettingsPages.Page.DEFAULTS,
            "Ekran klavyelerini aç" to DirectSettingsPages.Page.KEYBOARDS,
            "Sanal klavye listesini göster" to DirectSettingsPages.Page.KEYBOARDS,
            "Telefondaki klavyelerin listesine götür" to DirectSettingsPages.Page.KEYBOARDS
        )){
            assertEquals(input,target,DirectSettingsPages.parse(input))
            assertEquals(input,TaskRouting.Route.DIRECT_SETTINGS,TaskRouting.choose(input,false,false,false,false))
            assertEquals(input,TaskRouting.Route.DIRECT_SETTINGS,TaskRouting.choose(input,true,true,true,true))
            assertFalse(input,RemotePlan.eligible(input))
        }
    }
    @Test fun doesNotTreatMutationsOrCombinedGoalsAsNavigation() {
        for(input in listOf("Altyazıyı etkinleştir","Canlı altyazı ayarlarını aç",
            "Varsayılan uygulamaları değiştir","Altyazı tercihlerini aç ve kapat",
            "Klavyeyi kaldır","Ekran klavyelerini aç\nWi-Fi kapat")){
            assertNull(input,DirectSettingsPages.parse(input))
        }
    }
}