package com.universal.agent

import com.universal.agent.core.DeviceStorage
import com.universal.agent.core.LightPlan
import com.universal.agent.core.LightStep
import com.universal.agent.core.PhoneTask.Action
import org.junit.Assert.*
import org.junit.Test

class DeviceStorageTest {
    @Test fun keepsTotalAndFreeInTheirOwnSlotsAndRejectsImpossiblePairs() {
        fun read(action: Action, free: Long?, total: Long?) = DeviceStorage.display(action, free, total) { "$it GB" }
        assertEquals("Dahili depolamada 9 GB boş alan var", read(Action.STORAGE_FREE, 9, null))
        assertEquals("Toplam dahili depolama: 16 GB", read(Action.STORAGE_TOTAL, null, 16))
        assertEquals("Dahili depolama: 9 GB boş alan, 16 GB toplam kapasite", read(Action.STORAGE_SUMMARY, 9, 16))
        assertNull(read(Action.STORAGE_SUMMARY, 17, 16))
        assertNull(read(Action.STORAGE_SUMMARY, -1, 16))
        assertNull(read(Action.STORAGE_TOTAL, null, 0))
    }

    @Test fun storageQuestionsDoNotAllowCleaningOrGuessingAnExternalVolume() {
        val total = LightStep.Phone(Action.STORAGE_TOTAL)
        val free = LightStep.Phone(Action.STORAGE_FREE)
        assertEquals(listOf(total), LightPlan.parse("Telefonun hafızası toplam kaç GB?"))
        assertEquals(listOf(LightStep.Phone(Action.STORAGE_SUMMARY)), LightPlan.parse("Dahili depolama durumunu göster"))
        assertEquals(listOf(total, free), LightPlan.parse("1. Toplam depolama alanı ne kadar?\n2. Boş alanı göster"))
        assertNull(LightPlan.parse("SD kart kaç GB?"))
        assertNull(LightPlan.parse("Depolamayı temizle"))
        assertNull(LightPlan.parse("Toplam depolama alanı ne kadar?; Eski dosyaları sil"))
    }
}