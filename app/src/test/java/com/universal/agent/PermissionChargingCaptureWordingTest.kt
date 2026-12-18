package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class PermissionChargingCaptureWordingTest {
    @Test fun namedPermissionIsReadOnlyAndSingleApp() {
        val p="Does Clock have microphone permission?"
        assertEquals(TaskRouting.Route.APP_PERMISSION_HELP,TaskRouting.choose(p,false,false))
        assertEquals(AppPermissionHelp.Request("clock",AppPermissionHelp.Kind.MICROPHONE),AppPermissionHelp.parse(p))
        assertNull(AppPermissionHelp.parse("Does Clock and Camera have microphone permission?"))
        assertNull(AppPermissionHelp.parse("Grant microphone permission to Clock"))
    }
    @Test fun detectsChargingQuestionWithoutChangingPowerSettings() {
        val p="My phone is plugged in but the battery percentage isn't going up"
        assertEquals(TaskRouting.Route.CHARGE_HELP,TaskRouting.choose(p,false,false))
        assertFalse(ChargeHelp.matches("$p; turn off battery protection"))
    }
    @Test fun captureDateDoesNotBecomeLocationOrModificationDate() {
        val p="When was this photo taken?"
        assertEquals(TaskRouting.Route.PHOTO_TAKEN_TIME,TaskRouting.choose(p,false,false))
        assertFalse(PhotoTakenTime.matches("Where was this photo taken?"))
        assertFalse(PhotoTakenTime.matches("$p Upload it"))
    }
}
