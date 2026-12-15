package com.universal.agent
import com.universal.agent.core.ZipPreview
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class ZipPreviewTest{
    @Test fun routesEightArchiveRequests(){
        for(s in listOf("ZIP’in içinde ne var?","ZIP dosyasının içeriğini göster","ZIP dosyasını incele",
            "Bu ZIP arşivini önizle","ZIP’teki dosyaları listele","ZIP içindeki dosyaları göster",
            "Zipin içergini göster","ZIP arşivindeki dosyaları listele")){
            assertTrue(s,ZipPreview.matches(s))
            assertEquals(s,TaskRouting.Route.ZIP_PREVIEW,TaskRouting.choose(s,true,true,true,true))
        }
        assertFalse(ZipPreview.matches("ZIP'in içindekileri gönder ve sil"))
    }
    @Test fun validatesBasenameAndEnforcesEntryLimit(){
        assertEquals("ders notu.txt",ZipPreview.safeName("Ders/Aralık/ders notu.txt"))
        assertNull(ZipPreview.safeName("/file.txt"))
        assertNull(ZipPreview.safeName("A/../file.txt"))
        assertNull(ZipPreview.safeName("A/NUL.txt"))
        assertNull(ZipPreview.safeName("A/name\u202e.txt"))
        assertFalse(ZipPreview.Item("x","x",6L*1024*1024+1,0).canExtract)
    }
}