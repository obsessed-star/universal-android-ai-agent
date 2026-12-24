package com.universal.agent
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test

class DownloadsTaskTest {
    @Test fun findsOnlyExactFilesOrNamedSections() {
        val probes=listOf(
            "İndirilenleri aç." to "DOWNLOADS",
            "Telefonuma indirdiğim dosyaların olduğu klasörü göster." to "DOWNLOADS",
            "Indirilenler klasorunu ac." to "DOWNLOADS",
            "Son kullanılan dosyaları göster." to "RECENT",
            "Yakında açtığım dosyaların olduğu bölümü göster." to "RECENT",
            "Dosyalarda son kullanılanları aç." to "RECENT",
            "İndirilenlerde Zerage Test Notu.txt dosyasını bul." to "Zerage Test Notu.txt",
            "orbit-kontrol.csv dosyasını İndirilenlerde ara." to "orbit-kontrol.csv",
            "İndirilenlerde “orbit-ölçüm.txt” göster." to "orbit-ölçüm.txt"
        )
        for((p,expected) in probes){
            val task=(LightPlan.parse(p)?.singleOrNull() as? LightStep.Utility)?.task as? EverydayTask.Downloads
            assertEquals(p,expected,task?.let{it.name ?: if(it.recent) "RECENT" else "DOWNLOADS"})
        }
        assertTrue(DownloadsTask.sameFile("o\u0308lc\u0327u\u0308m.txt","ölçüm.txt"))
        assertFalse(DownloadsTask.sameFile("not.txt.zip","not.txt"))
        assertFalse(DownloadsTask.sameFile("NOT.txt","not.txt"))
    }
    @Test fun noPathTraversalOrFileChanges() {
        for(p in listOf("İndirilenlerde ../not.txt ara","İndirilenlerde klasör/not.txt ara",
            "İndirilenlerde rapor.txt bul ve gönder","İndirilenleri aç ve sil",
            "İndirilenleri açma","Dosyalarda son kullanılanları paylaş","İndirilenlerde rapor.txt aç",
            "İndirilenlerde rapor.txt bul; telefonu sıfırla")) {
            assertFalse(p,(LightPlan.parse(p)?.singleOrNull() as? LightStep.Utility)?.task is EverydayTask.Downloads)
        }
    }
}
