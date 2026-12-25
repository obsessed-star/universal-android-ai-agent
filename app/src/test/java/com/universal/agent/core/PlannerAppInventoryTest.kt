package com.universal.agent.core

import org.junit.Assert.*
import org.junit.Test

class PlannerAppInventoryTest {
    @Test fun returnsAllInstalledAppsWithRequestedFirst() {
        val apps = (1..128).map { PlannerAppInventory.App("App %03d".format(it), "example.app$it") } +
            PlannerAppInventory.App("TikTok", "com.zhiliaoapp.musically")
        val neutral = PlannerAppInventory.forCommand(apps, "open settings")
        assertEquals(129, neutral.size)
        assertTrue(neutral.contains("TikTok"))
        val actual = PlannerAppInventory.forCommand(apps, "TikTok'ta videoları göster")
        assertEquals(129, actual.size)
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

    @Test fun siblingAppWithSharedTokenSurvivesBoundedInventory() {
        val apps = (1..128).map { PlannerAppInventory.App("App %03d".format(it), "example.app$it") } +
            listOf(
                PlannerAppInventory.App("Trendyol", "trendyol.com"),
                PlannerAppInventory.App("Trendyol Go", "com.trendyol.go"),
            )
        val spaced = PlannerAppInventory.forCommand(apps, "Trendyol Yemek ac ve sepete ekle")
        assertEquals(130, spaced.size)
        assertEquals(setOf("Trendyol", "Trendyol Go"), spaced.take(2).toSet())

        val compound = PlannerAppInventory.forCommand(apps, "trendyolyemekten soyle")
        assertEquals(130, compound.size)
        assertEquals(setOf("Trendyol", "Trendyol Go"), compound.take(2).toSet())
    }
}