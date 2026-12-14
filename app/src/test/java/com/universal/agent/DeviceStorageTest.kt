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

    @Test fun storageShareUsesRawBytesAndDoesNotRoundToAFakeEndpoint() {
        fun display(free: Long?, total: Long?) = DeviceStorage.display(Action.STORAGE_FREE_PERCENT, free, total) {
            error("Percentage must not format a byte count first")
        }
        assertEquals("Dahili depolama boş alan oranı: yaklaşık %61", display(9_800_000_000L, 16_000_000_000L))
        assertEquals("Dahili depolama boş alan oranı: %1'den az", display(1, Long.MAX_VALUE))
        assertEquals("Dahili depolama boş alan oranı: %99'dan fazla", display(Long.MAX_VALUE - 1, Long.MAX_VALUE))
        assertEquals("Dahili depolama boş alan oranı: %100", display(10, 10))
        assertEquals("Dahili depolama boş alan oranı: %0", display(0, 10))
        assertNull(display(null, 10))
        assertNull(display(1, 0))
        assertNull(display(11, 10))
    }

    @Test fun storageQuestionsDoNotAllowCleaningOrGuessingAnExternalVolume() {
        val total = LightStep.Phone(Action.STORAGE_TOTAL)
        val free = LightStep.Phone(Action.STORAGE_FREE)
        assertEquals(listOf(total), LightPlan.parse("Telefonun hafızası toplam kaç GB?"))
        assertEquals(listOf(LightStep.Phone(Action.STORAGE_SUMMARY)), LightPlan.parse("Dahili depolama durumunu göster"))
        assertEquals(listOf(total, free), LightPlan.parse("1. Toplam depolama alanı ne kadar?\n2. Boş alanı göster"))
        val percent = LightStep.Phone(Action.STORAGE_FREE_PERCENT)
        assertEquals(listOf(percent), LightPlan.parse("Telefonda yüzde kaç boş alan var?"))
        assertEquals(listOf(percent, total), LightPlan.parse("1. Depolamanin yuzde kaci bos?\n2. Toplam depolama alani ne kadar?"))
        assertNull(LightPlan.parse("SD kartın yüzde kaçı boş?"))
        assertNull(LightPlan.parse("RAM kapasitesinin yüzde kaçı boş?"))
        assertNull(LightPlan.parse("Depolamanın yüzde kaçı boş; dosyaları sil"))
        assertNull(LightPlan.parse("SD kart kaç GB?"))
        assertNull(LightPlan.parse("Depolamayı temizle"))
        assertNull(LightPlan.parse("Toplam depolama alanı ne kadar?; Eski dosyaları sil"))
    }
}