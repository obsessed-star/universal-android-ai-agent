package com.universal.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiReliabilityTest {
    @Test
    fun installCheckSkipsNavigationAndSearchMicroSteps() {
        assertEquals(false to false, LocalPlanRunner.shouldEnforceInstallCheckOnStep("Open Browser", isLastStep = false))
        assertEquals(
            false to false,
            LocalPlanRunner.shouldEnforceInstallCheckOnStep(
                "Go to f-droid.org to download KWGT or a clock widget app",
                isLastStep = false
            )
        )
        assertEquals(
            false to false,
            LocalPlanRunner.shouldEnforceInstallCheckOnStep(
                "Search for KWGT or digital clock widget APK",
                isLastStep = false
            )
        )
        assertEquals(
            false to false,
            LocalPlanRunner.shouldEnforceInstallCheckOnStep(
                "Open Files app and navigate to Downloads folder",
                isLastStep = false
            )
        )
    }

    @Test
    fun installCheckEnforcesOnActualDownloadInstallAndFinalSteps() {
        assertEquals(
            true to false,
            LocalPlanRunner.shouldEnforceInstallCheckOnStep(
                "Tap the download link for the APK compatible with x86_64",
                isLastStep = false
            )
        )
        assertEquals(
            false to true,
            LocalPlanRunner.shouldEnforceInstallCheckOnStep(
                "Tap on the downloaded widget maker APK to install it",
                isLastStep = false
            )
        )
        assertEquals(
            false to true,
            LocalPlanRunner.shouldEnforceInstallCheckOnStep(
                "Confirm installation by tapping Install",
                isLastStep = false
            )
        )
        assertTrue(
            LocalPlanRunner.shouldEnforceInstallCheckOnStep("Open the app", isLastStep = true).second
        )
    }

    @Test
    fun extractRequestedInstallAppIgnoresTurkishTimerAndAlarmCommands() {
        assertNull(WorkflowVerifier.extractRequestedInstallApp("saat uygulamasinda 2 dakikalik zamanlayici kur ve baslat"))
        assertNull(WorkflowVerifier.extractRequestedInstallApp("sabah 7:30 alarm kur"))
        assertEquals("termux", WorkflowVerifier.extractRequestedInstallApp("telefona termux yukle"))
        assertEquals("spotify", WorkflowVerifier.extractRequestedInstallApp("Install Spotify"))
    }
}
