package com.universal.agent.core

import org.junit.Assert.*
import org.junit.Test

class PlannerAppInventoryTest {
    @Test fun requestedAppSurvivesBoundedInventory() {
        val apps = (1..128).map { PlannerAppInventory.App("App %03d".format(it), "example.app$it") } +
            PlannerAppInventory.App("TikTok", "com.zhiliaoapp.musically")
        assertFalse(PlannerAppInventory.forCommand(apps, "open settings").contains("TikTok"))
        val actual = PlannerAppInventory.forCommand(apps, "TikTok'ta videoları göster")
        assertEquals(45, actual.size)
        assertEquals("TikTok", actual.first())
    }

    @Test fun explicitPackageAndLocalizedNameArePrioritized() {
        val apps = (1..128).map { PlannerAppInventory.App("App %03d".format(it), "example.app$it") } +
            listOf(PlannerAppInventory.App("TikTok", "com.zhiliaoapp.musically"),
                PlannerAppInventory.App("İş Bankası", "example.bank"))
        val actual = PlannerAppInventory.forCommand(apps, "com.zhiliaoapp.musically ve iş bankası")
        assertEquals(setOf("TikTok", "İş Bankası"), actual.take(2).toSet())
    }

    @Test fun excludesOrbitAndDeduplicatesLabels() {
        val apps = listOf(PlannerAppInventory.App("Zerage", "com.universal.agent"),
            PlannerAppInventory.App("TikTok", "com.zhiliaoapp.musically"),
            PlannerAppInventory.App("TikTok", "example.duplicate"))
        assertEquals(listOf("TikTok"), PlannerAppInventory.forCommand(apps, "TikTok"))
    }
}