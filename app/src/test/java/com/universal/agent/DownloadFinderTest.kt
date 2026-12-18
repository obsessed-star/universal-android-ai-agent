package com.universal.agent
import com.universal.agent.core.DownloadFinder
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class DownloadFinderTest {
    @Test fun everydayWordingSeparatesPdfFromAllFiles(){
        val examples=mapOf(
            "İndirdiğim PDF nerede?" to DownloadFinder.Kind.PDF,
            "Telefona indirdiğim PDF'yi nereden bulurum?" to DownloadFinder.Kind.PDF,
            "İndirilenlerdeki PDF’leri göster" to DownloadFinder.Kind.PDF,
            "Lütfen indirdigim pdfi bul" to DownloadFinder.Kind.PDF,
            "İndirilenler klasörünü aç" to DownloadFinder.Kind.ALL,
            "İndirdiğim dosya nereye gitti?" to DownloadFinder.Kind.ALL,
            "İndirilen dosyaları göster" to DownloadFinder.Kind.ALL,
            "Telefona indirdiğim dosya nerede?" to DownloadFinder.Kind.ALL)
        for((s,kind) in examples){
            assertEquals(s,kind,DownloadFinder.parse(s))
            assertEquals(s,TaskRouting.Route.DOWNLOAD_FINDER,TaskRouting.choose(s,true,true,true,true))
        }
    }
    @Test fun rejectsOtherActionsAndCleansUntrustedDisplayName(){
        assertNull(DownloadFinder.parse("İndirilenleri aç ve PDF’yi gönder"))
        assertNull(DownloadFinder.parse("İndirdiğim PDF’yi sil"))
        assertNull(DownloadFinder.parse("İndirilenler\nnerede"))
        assertEquals("ornek.pdf",DownloadFinder.cleanName("ornek\u202e.pdf\n"))
        assertNull(DownloadFinder.cleanName("\u202e\n "))
    }
}
