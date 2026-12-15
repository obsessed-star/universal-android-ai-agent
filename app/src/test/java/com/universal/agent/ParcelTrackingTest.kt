package com.universal.agent
import com.universal.agent.core.ParcelTracking
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class ParcelTrackingTest{
    @Test fun recognizesCarriersAndPreservesLeadingZeroes(){
        for((q,expected) in mapOf(
            "PTT kargo takip: RR 000012345 TR" to ParcelTracking.Request(ParcelTracking.Carrier.PTT,"RR000012345TR"),
            "Yurtiçi Kargo takip numarası: 001234567890" to ParcelTracking.Request(ParcelTracking.Carrier.YURTICI,"001234567890"),
            "Aras Kargo takip: 01234-56789" to ParcelTracking.Request(ParcelTracking.Carrier.ARAS,"0123456789"),
            "Kargo takibi: Aras | 0123456789" to ParcelTracking.Request(ParcelTracking.Carrier.ARAS,"0123456789"),
            "Lütfen PTT gönderimi sorgula: 00123456" to ParcelTracking.Request(ParcelTracking.Carrier.PTT,"00123456"),
            "Yurtici gönderi sorgula: 01234567" to ParcelTracking.Request(ParcelTracking.Carrier.YURTICI,"01234567")
        )){
            assertEquals(q,expected,ParcelTracking.parse(q))
            assertEquals(TaskRouting.Route.PARCEL_TRACKING,TaskRouting.choose(q,true,true,true,true))
        }
    }
    @Test fun rejectsUnsupportedProviderAndNonTrackingPayloads(){
        assertNull(ParcelTracking.parse("Kargo takibi: Bilinmeyen | 0123456789"))
        assertNull(ParcelTracking.parse("PTT kargo takip: https://example.org/123456789"))
        assertNull(ParcelTracking.parse("Aras kargo takip: 123"))
        assertNull(ParcelTracking.parse("Aras kargo takip: 12345678 sonra gönder"))
        assertEquals("https://www.araskargo.com.tr/",ParcelTracking.Carrier.ARAS.site)
        assertFalse(ParcelTracking.Carrier.PTT.site.contains("?"))
    }
}