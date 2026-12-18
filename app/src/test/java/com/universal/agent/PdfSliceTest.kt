package com.universal.agent
import com.universal.agent.ui.TaskRouting
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test
class PdfSliceTest {
    @Test fun naturalPageRangeIsBoundedAndDoesNotOpenAnythingElse() {
        assertTrue(PdfSlice.isRequest("PDF'den 2 ile 3 arasındaki sayfaları çıkar"))
        assertEquals(listOf(2, 3), PdfSlice.parse("PDF'den 2 ile 3 arasındaki sayfaları çıkar"))
        assertEquals(listOf(2, 3, 4), PdfSlice.parse("PDF'nin 2. ve 4. arasındaki sayfaları ayır"))
        assertNull(PdfSlice.parse("PDF'den 2 ile 9 arasındaki sayfaları çıkar"))
        assertNull(PdfSlice.parse("PDF'den 3 ile 2 arasındaki sayfaları çıkar"))
        assertNull(PdfSlice.parse("PDF'den 2 ile 3 arasındaki sayfaları çıkar ve gönder"))
    }

    @Test fun routesSelectedPagePhrasingsLocally(){
        val inputs=listOf("PDF’den sayfa ayır: 3, 1","PDF’nin 2. sayfasını ayır","PDF’nin 2-4 sayfalarını çıkar","Bu PDF’den sadece 5. sayfayı al","PDF’den 2 ve 4 sayfalarını ayır","PDF’nin ilk sayfasını ayrı kaydet","PDF’den 1–3 sayfalarını çıkar","PDF sayfalarını ayır: 4, 2-3")
        val wrong=inputs.filter{
            TaskRouting.choose(it,true,true,true,true).name!="PDF_SLICE" ||
                TaskRouting.choose(it,false,false,false,false).name!="PDF_SLICE"
        }
        assertTrue(wrong.joinToString(" | "),wrong.isEmpty())
    }

    @Test fun keepsOrderAndRejectsInvalidOrExcessiveRanges(){
        assertEquals(listOf(3,1),PdfSlice.parse("PDF’den sayfa ayır: 3, 1"))
        assertEquals(listOf(4,2,3),PdfSlice.parse("PDF sayfalarını ayır: 4, 2-3"))
        assertEquals(listOf(1),PdfSlice.parse("PDF’nin ilk sayfasını ayrı kaydet"))
        assertEquals(listOf(2,3,4),PdfSlice.parse("PDF’nin 2–4 sayfalarını çıkar"))
        assertEquals(listOf(2,4),PdfSlice.parse("PDF’den 2 ve 4 sayfalarını ayır"))
        assertNull(PdfSlice.parse("PDF’den sayfa ayır: 4-2"))
        assertNull(PdfSlice.parse("PDF’den sayfa ayır: 1-6"))
        assertNull(PdfSlice.parse("PDF’den sayfa ayır: 0,2"))
        assertNull(PdfSlice.parse("PDF’den sayfa ayır: 1,1"))
        assertFalse(PdfSlice.isRequest("PDF’nin 2. sayfasını ayır ve yükle"))
        assertFalse(RemotePlan.eligible("PDF’nin ilk sayfasını ayrı kaydet"))
    }
}
