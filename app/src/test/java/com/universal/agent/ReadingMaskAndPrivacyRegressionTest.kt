package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class ReadingMaskAndPrivacyRegressionTest {
    @Test fun printLiteralTextLocally() {
        val p="Show this in large print: Entrance B: Second floor"
        assertEquals(TaskRouting.Route.LARGE_PRINT,TaskRouting.choose(p,true,true,true,true))
        assertEquals("Entrance B: Second floor",LargePrintCommand.parse(p))
        assertNull(LargePrintCommand.parse("Show this in large print:"))
    }
    @Test fun maskOnlyRecognizedFields() {
        val p="Mask my contact details: Ada; test@example.com; +1 (202) 555-0147"
        assertEquals(TaskRouting.Route.REDACT,TaskRouting.choose(p,true,true,true,true))
        assertEquals(TextRedaction.Result("Ada; [EMAIL]; [PHONE]",1,1,0),TextRedaction.mask(p))
        assertNull(TextRedaction.mask("Mask my contact details and send them: test@example.com"))
    }
    @Test fun distinguishMessagePreviewFromAllNotifications() {
        val p="Hide message previews on my lock screen"
        assertEquals(TaskRouting.Route.LOCK_NOTICE_PRIVACY,TaskRouting.choose(p,true,true,true,true))
        assertEquals(LockNoticePrivacy.Goal.CONTENT,LockNoticePrivacy.parse(p))
        assertEquals(LockNoticePrivacy.Goal.ALL,LockNoticePrivacy.parse("Hide all notifications on the lock screen"))
        assertNull(LockNoticePrivacy.parse("$p and turn off Wi-Fi"))
    }
}
