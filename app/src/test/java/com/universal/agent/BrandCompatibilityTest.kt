package com.universal.agent
import com.universal.agent.core.CommandCatalog
import com.universal.agent.core.LocalReminder
import com.universal.agent.core.NoteCommand
import com.universal.agent.core.PlannerAppInventory
import org.junit.Assert.*
import org.junit.Test

class BrandCompatibilityTest {
    @Test fun oldAndNewBrandCommandsResolve() {
        for (brand in listOf("Orbit", "Zerage", "ZeroAgent")) {
            assertNotNull(CommandCatalog.find("$brand commands"))
            assertEquals(NoteCommand.ListNotes, NoteCommand.parse("$brand notlarimi goster"))
            assertTrue(LocalReminder.isCancel("$brand hatirlatmasini iptal et"))
            assertTrue(LocalReminder.isStatus("$brand hatirlatmam ne"))
        }
        assertEquals(CommandCatalog.canonical("Show my Zerage notes"), CommandCatalog.canonical("Show my Orbit notes"))
    }
    @Test fun ownPackageNeverAppearsInPlannerInventory() {
        for (brand in listOf("Orbit", "Zerage", "ZeroAgent")) {
            assertEquals(listOf("Clock"), PlannerAppInventory.forCommand(listOf(
                PlannerAppInventory.App(brand, "com.universal.agent"),
                PlannerAppInventory.App("Clock", "com.example.clock")
            ), "open clock"))
        }
    }
}