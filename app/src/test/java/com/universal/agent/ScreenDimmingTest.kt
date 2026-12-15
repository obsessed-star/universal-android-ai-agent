package com.universal.agent

import com.universal.agent.core.DisplayStatus
import com.universal.agent.core.ScreenDimming
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class ScreenDimmingTest {
    @Test fun handlesUserLanguageWithoutTurningReadRequestsIntoActions(){
        for(s in listOf("Ekran niye bir anda karardı?","Telefonumun ekranı durduk yere kararıyor",
            "Ekranım çok karanlık","Parlaklık kendi kendine düşüyor","Ekran parlaklığı niye azaldı?",
            "Ekran karradı bir bak","Ekran çok soluk","Ekran loş oldu")){
            assertTrue(s,ScreenDimming.matches(s))
            assertEquals(s,TaskRouting.Route.SCREEN_DIMMING,TaskRouting.choose(s,true,true,true,true))
        }
        for(s in listOf("Ekranı karart","Ekran karardı ve parlaklığı artır","Ekran kırıldı","Telefon hiç açılmıyor")){
            assertFalse(s,ScreenDimming.matches(s))
        }
    }
    @Test fun automaticDoesNotShowStaleManualValueAndUnknownDoesNotInventData(){
        assertFalse(ScreenDimming.details(DisplayStatus.summary(1,43,true),true).first().contains("43"))
        assertEquals("Ekran parlaklığı ayarı: 43/255",ScreenDimming.details(DisplayStatus.summary(0,43,true),false).first())
        assertEquals("Pil tasarrufu açık",ScreenDimming.details(null,true)[1])
        assertEquals("Pil tasarrufu durumu okunamadı.",ScreenDimming.details(null,null)[1])
        assertTrue(ScreenDimming.details(null,null).last().contains("kesinleştirmez"))
    }
}