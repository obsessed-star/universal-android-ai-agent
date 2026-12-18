package com.universal.agent
import com.universal.agent.ui.TaskRouting
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test
class AttachmentLimitTest {
    @Test fun routesRealUploadLimitQuestionsLocally(){
        val inputs=listOf("Bu dosya 10 MB sınırına sığar mı?","Şu fotoğraf 5 MB sınırını geçiyor mu?","Bu PDF 2,5 MB altında mı?","Dosya boyutu sınırını kontrol et: 3 MB","Bu belge 512 KB limitine sığar mı?","Seçeceğim dosya 1 MiB aşar mı?","Bu video 200 MB sınırını aşıyor mu?","Bu resim 1.5 MB altında mı?")
        val wrong=inputs.filter{
            TaskRouting.choose(it,true,true,true,true).name!="ATTACHMENT_LIMIT" ||
             TaskRouting.choose(it,false,false,false,false).name!="ATTACHMENT_LIMIT"
        }
        assertTrue(wrong.joinToString(" | "),wrong.isEmpty())
    }

    @Test fun doesNotGuessAtLimitsOrUnknownFileSizes(){
        assertEquals(AttachmentLimit.Check(2_500_000L,true),AttachmentLimit.parse("Bu PDF 2,5 MB altında mı?"))
        assertEquals(AttachmentLimit.Check(1_048_576L,false),AttachmentLimit.parse("Seçeceğim dosya 1 MiB aşar mı?"))
        assertEquals(AttachmentLimit.Check(3_000_000L,false),AttachmentLimit.parse("Dosya boyutu sınırını kontrol et: 3 MB"))
        assertTrue(AttachmentLimit.Check(2048,false).actual(2048)==true)
        assertTrue(AttachmentLimit.Check(2048,true).actual(2048)==false)
        assertTrue(AttachmentLimit.Check(2048,true).actual(2047)==true)
        assertTrue(AttachmentLimit.Check(2048,false).actual(2049)==false)
        assertNull(AttachmentLimit.Check(2048,false).actual(null))
        assertNull(AttachmentLimit.Check(2048,false).actual(-1))
        assertNull(AttachmentLimit.parse("Bu dosya 0 MB sınırına sığar mı?"))
        assertNull(AttachmentLimit.parse("Bu dosya 1.000 MB sınırına sığar mı?"))
        assertTrue(AttachmentLimit.isRequest("Bu dosya 1.000 MB sınırına sığar mı?"))
        assertNull(AttachmentLimit.parse("Bu dosya 20 GB sınırına sığar mı?"))
        assertNull(AttachmentLimit.parse("Bu dosya 1,000,000 MB sınırına sığar mı?"))
        assertNull(AttachmentLimit.parse("Bu dosya 3 MB sınırına sığar mı ve gönder"))
        assertFalse(RemotePlan.eligible("Şu fotoğraf 5 MB sınırını geçiyor mu?"))
    }
}
