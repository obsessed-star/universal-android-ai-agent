package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class EverydayOutputIntegrityTest {
    @Test fun asksForAnExactPhotoEdgeNotAnUpload() {
        val p="Bu fotoğrafın en uzun kenarı 800 piksel olsun"
        assertEquals(TaskRouting.Route.PHOTO_COPY,TaskRouting.choose(p,false,false))
        assertEquals(800,PhotoCopy.limit(p))
        assertNull(PhotoCopy.limit("Bu fotoğrafın en uzun kenarı 800 piksel olsun ve gönder"))
        assertNull(PhotoCopy.limit("Bu fotoğrafın en uzun kenarı 8000 piksel olsun"))
    }
    @Test fun explicitlyNamedTextExportKeepsOriginalContent() {
        val p="Save this as a .txt file: Örnek | İyi günler  arkadaşlar!\nBirinci satır."
        assertEquals(TaskRouting.Route.TEXT_EXPORT,TaskRouting.choose(p,false,false))
        assertEquals(TextFileExport.Draft("Örnek.txt","İyi günler  arkadaşlar!\nBirinci satır."),TextFileExport.parse(p))
        assertNull(TextFileExport.parse("Save this as a .txt file: ../Örnek | test"))
    }
    @Test fun englishDialPreviewDoesNotTurnCallOrdersIntoDialDrafts() {
        val p="Put +1 (202) 555-0147 in the dialer but don't call"
        assertEquals(TaskRouting.Route.DIAL_DRAFT,TaskRouting.choose(p,false,false))
        assertEquals("+12025550147",DialDraft.parse(p))
        assertNull(DialDraft.parse("Put +1 (202) 555-0147 in the dialer and call"))
        assertNull(DialDraft.parse("Put *123# in the dialer but don't call"))
    }
}
