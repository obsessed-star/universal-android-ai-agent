package com.universal.agent

import com.universal.agent.core.CurrentKeyboard
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class CurrentKeyboardTest {
    @Test fun recognizesSpokenAndMistypedRequests(){
        for(s in listOf("Şu an hangi klavye seçili?","Telefonumda hangi klavyeyi kullanıyorum?",
            "Aktif klavyeyi göster","Seçili klavye hangisi?","Varsayılan klavyem ne?",
            "Şimdi hangi klavye devrede","Hangi klvaye açık?","Klavye adı nedir?")){
            assertTrue(s,CurrentKeyboard.matches(s))
            assertEquals(s,TaskRouting.Route.CURRENT_KEYBOARD,TaskRouting.choose(s,true,true,true,true))
        }
    }
    @Test fun leavesOtherActionsAndHardwareAlone(){
        for(s in listOf("Klavye ayarlarını aç","Klavyeyi Gboard yap","Bluetooth klavye bağlı mı?",
            "Klavye adı ne ve değiştir","Klavye yazdıklarımı kaydet"))assertFalse(s,CurrentKeyboard.matches(s))
    }
    @Test fun showsOnlyExactLegacySelectionAndSafeNonemptyLabel(){
        val active=listOf("test.keyboard/.Primary","test.keyboard/.Secondary")
        assertEquals(active[1],CurrentKeyboard.selectedLegacy(active[1],active){it})
        assertNull(CurrentKeyboard.selectedLegacy("test.keyboard",active){it})
        assertNull(CurrentKeyboard.selectedLegacy(null,active){it})
        assertEquals("Örnek Klavye",CurrentKeyboard.cleanLabel(" Örnek Klavye \u202E"))
        assertNull(CurrentKeyboard.cleanLabel(" "))
    }
}