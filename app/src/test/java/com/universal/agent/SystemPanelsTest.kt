package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class SystemPanelsTest {
    @Test fun localPanelIntentHasWholeCommandProof(){
        for((p,x) in listOf(
            "Hızlı ayarları aç." to SystemPanels.Target.QUICK,
            "Ekranın üstündeki kısayol panelini göster." to SystemPanels.Target.QUICK,
            "Hizli ayar panelini ac." to SystemPanels.Target.QUICK,
            "Bildirim panelini aç." to SystemPanels.Target.NOTIFICATIONS,
            "Bildirimlerin geldiği üst ekranı göster." to SystemPanels.Target.NOTIFICATIONS,
            "Bildirim perdesini indir." to SystemPanels.Target.NOTIFICATIONS,
            "Hızlı ayarlar düzenleme ekranını aç." to SystemPanels.Target.EDITOR,
            "Hızlı ayar kutucuklarını düzenlediğim ekranı göster." to SystemPanels.Target.EDITOR,
            "Hızlı ayar kısayollarının düzenleme menüsünü aç." to SystemPanels.Target.EDITOR
        )){
            val task=(LightPlan.parse(p)?.singleOrNull() as? LightStep.Utility)?.task as? EverydayTask.Panel
            assertEquals(p,x,task?.target)
            assertEquals(p,TaskRouting.Route.DEVICE,TaskRouting.choose(p,true,true,true,true))
        }
    }
    @Test fun noToggleNoNotificationDataNoComposedAction(){
        for(p in listOf("Bildirim panelini açma","Bildirimleri oku","Bildirim panelini aç ve içerikleri gönder",
            "Hızlı ayarları aç ve Wi-Fi kapat","Hızlı ayarları aç; uçak modunu etkinleştir","Hızlı ayar kutucuklarını sıfırla")){
            assertFalse(p,(LightPlan.parse(p)?.singleOrNull() as? LightStep.Utility)?.task is EverydayTask.Panel)
        }
    }
}
