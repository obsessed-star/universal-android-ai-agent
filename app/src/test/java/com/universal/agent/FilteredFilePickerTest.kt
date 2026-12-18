package com.universal.agent
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test

class FilteredFilePickerTest {
    @Test fun typedPickerUsesOnlyTheRequestedCategory() {
        val cases=listOf(
            "PDF seçme ekranını aç." to "PDF",
            "İndirilen PDF’leri seçebileceğim ekranı aç." to "PDF",
            "Fotoğraf seçme ekranını aç." to "IMAGE",
            "Yalnızca resim seçebileceğim ekranı aç." to "IMAGE",
            "Metin dosyası seçme ekranını aç." to "TEXT",
            "İndirilen TXT dosyalarını seçebileceğim ekranı aç." to "TEXT"
        )
        for ((p,k) in cases){
            val goal=(LightPlan.parse(p)?.singleOrNull() as? LightStep.Utility)?.task as? EverydayTask.FilteredPick
            assertEquals(p,k,goal?.kind?.name)
        }
        assertEquals("application/pdf",FilteredFilePicker.Kind.PDF.mime)
        assertEquals("image/*",FilteredFilePicker.Kind.IMAGE.mime)
        assertEquals("text/plain",FilteredFilePicker.Kind.TEXT.mime)
    }
    @Test fun albumsAreNavigationOnly(){
        for(s in listOf("Fotoğraf seçicide albümleri aç","Fotoğraf albümlerini göster")){
            val pick=(LightPlan.parse(s)?.singleOrNull() as? LightStep.Utility)?.task as? EverydayTask.FilteredPick
            assertEquals(EverydayTask.FilteredPick(FilteredFilePicker.Kind.IMAGE,true),pick)
        }
        assertNull(LightPlan.parse("Fotoğraf albümlerini göster ve ilkini paylaş"))
    }
    @Test fun neverSelectsOrSharesAFileAutomatically() {
        for(p in listOf("PDF seç ve gönder","Resim seçme ekranını açma","PDF seçme ekranını aç; tüm resimleri paylaş",
            "İndirilen tüm dosyaları aç","PDF seçme ekranını aç ve ilk dosyayı yükle")){
            assertFalse(p,(LightPlan.parse(p)?.singleOrNull() as? LightStep.Utility)?.task is EverydayTask.FilteredPick)
        }
    }
}
