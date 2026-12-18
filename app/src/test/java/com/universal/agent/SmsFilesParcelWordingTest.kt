package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class SmsFilesParcelWordingTest {
    @Test fun smsDraftPreservesBodyAndRejectsSendOrders() {
        val p="Draft a text message: +1 (202) 555-0147 | Merhaba  arkadaşım!\nSaat 3'te."
        assertEquals(TaskRouting.Route.SMS_DRAFT,TaskRouting.choose(p,false,false))
        assertEquals(SmsDraftCommand.Draft("+12025550147","Merhaba  arkadaşım!\nSaat 3'te."),SmsDraftCommand.parse(p))
        assertNull(SmsDraftCommand.parse("Send a text message: +12025550147 | Hello"))
    }
    @Test fun binaryLimitIsInclusiveButUnderIsStrict() {
        val p="Will this file fit within a 2 MiB limit?"
        assertEquals(TaskRouting.Route.ATTACHMENT_LIMIT,TaskRouting.choose(p,false,false))
        assertEquals(true,AttachmentLimit.parse(p)?.actual(2097152))
        assertEquals(false,AttachmentLimit.parse("Is this file under 2 MiB?")?.actual(2097152))
        assertNull(AttachmentLimit.parse("Is this file under 2 MiB? Send it"))
    }
    @Test fun parcelPreviewKeepsLeadingZeroesAndRejectsASecondInstruction() {
        val p="Aras Kargo paketim nerede? Takip no: 001234567890"
        assertEquals(TaskRouting.Route.PARCEL_TRACKING,TaskRouting.choose(p,false,false))
        assertEquals(ParcelTracking.Request(ParcelTracking.Carrier.ARAS,"001234567890"),ParcelTracking.parse(p))
        assertNull(ParcelTracking.parse("Aras Kargo takip: 001234567890 sonra ac"))
    }
}
