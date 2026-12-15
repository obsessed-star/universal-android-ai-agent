package com.universal.agent
import com.universal.agent.core.TextFileExport
import com.universal.agent.core.RemotePlan
import com.universal.agent.ui.TaskRouting
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import org.junit.Assert.*
import org.junit.Test

class TextFileExportTest {
    @Test fun acceptsSafeNamesAndPreservesLiteralUtf8(){
        val cases=listOf(
            Triple("Metni dosyaya kaydet: alışveriş.txt | Süt, ekmek\nİncir","alışveriş.txt","Süt, ekmek\nİncir"),
            Triple("Metin dosyası oluştur: Ders Notu |  satır başı  \n","Ders Notu.txt"," satır başı  \n"),
            Triple("TXT olarak kaydet: rapor.TXT | Wi-Fi aç ve sonucu sesli oku","rapor.txt","Wi-Fi aç ve sonucu sesli oku"),
            Triple("Dosyaya yaz: liste_1 | Ece | Deniz","liste_1.txt","Ece | Deniz")
        )
        for((input,name,body) in cases){
            val draft=checkNotNull(TextFileExport.parse(input))
            assertEquals(input,name,draft.fileName)
            assertEquals(input,body,draft.text)
            assertEquals(input,TaskRouting.Route.TEXT_EXPORT,TaskRouting.choose(input,false,false,false,false))
            assertEquals(input,TaskRouting.Route.TEXT_EXPORT,TaskRouting.choose(input,true,true,true,true))
            assertFalse(input,RemotePlan.eligible(input))
            var opens=0
            val sink=ByteArrayOutputStream()
            assertTrue(TextFileExport.write(draft){opens++;sink})
            assertEquals(1,opens)
            assertArrayEquals(body.toByteArray(Charsets.UTF_8),sink.toByteArray())
        }
    }
    @Test fun rejectsPathsReservedNamesAndBlankBodies(){
        for(input in listOf("Dosyaya yaz: ../dosya | metin","Dosyaya yaz: C:\\test | metin",
            "Metni dosyaya kaydet: rapor.pdf | metin","TXT olarak kaydet: CON.txt | metin",
            "Dosyaya yaz: rapor | ","Dosyaya yaz: rapor | "+"a".repeat(4001),
            "Dosyaya yaz ve paylaş: rapor | metin")){
            assertTrue(input,TextFileExport.isRequest(input))
            assertNull(input,TextFileExport.parse(input))
            assertFalse(input,RemotePlan.eligible(input))
        }
    }
    @Test fun deniesMissingUnwritableOrUnclosedStreams(){
        val draft=checkNotNull(TextFileExport.parse("Dosyaya yaz: örnek | Merhaba"))
        assertFalse(TextFileExport.write(draft){null})
        assertFalse(TextFileExport.write(draft){throw SecurityException()})
        assertFalse(TextFileExport.write(draft){object:OutputStream(){
            override fun write(b:Int){throw IOException()}
        }})
        assertFalse(TextFileExport.write(draft){object:ByteArrayOutputStream(){
            override fun close(){throw IOException()}
        }})
    }
}
