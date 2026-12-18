package com.universal.agent

import com.universal.agent.core.AttachmentLimit
import com.universal.agent.core.RemotePlan
import com.universal.agent.core.TextRedaction
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class SharingChecksPilotTest {
    @Test fun aFileSmallerThanALimitMustActuallyBeSmaller() {
        for (text in listOf("PDF 2 MB'den küçük mü?", "PDF 2 MB den kucuk mu?", "Bu fotoğraf 1,5 MiB’den daha az mı?")) {
            val result = checkNotNull(AttachmentLimit.parse(text))
            assertTrue(result.strict)
            assertEquals(true, result.actual(result.bytes - 1))
            assertEquals(false, result.actual(result.bytes))
            assertEquals(TaskRouting.Route.ATTACHMENT_LIMIT, TaskRouting.choose(text, true, true, true, true))
            assertFalse(RemotePlan.eligible(text))
        }
        assertNull(AttachmentLimit.parse("PDF 2 MB'den küçük mü ve gönder"))
    }

    @Test fun pastedNonBreakingSpacesDoNotLetPhoneNumbersSlipThrough() {
        val sample = "Maskele: +90\u00a0(555)\u202f010\u202f12\u202f34; +1\u202f(202)\u202f555-0123"
        val output = checkNotNull(TextRedaction.mask(sample))
        assertEquals("[PHONE]; [PHONE]", output.text)
        assertEquals(2, output.phones)
        assertFalse(RemotePlan.eligible(sample))
    }
}
