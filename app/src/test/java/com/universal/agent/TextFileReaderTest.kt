package com.universal.agent

import com.universal.agent.core.TextFileReader
import com.universal.agent.core.RemotePlan
import com.universal.agent.ui.TaskRouting
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class TextFileReaderTest {
    @Test fun opensOnlyLocalReadCommandWithoutDispatchingContents(){
        for(goal in listOf("Metin dosyasını büyük yazıyla aç","TXT dosyasını göster?",
            "Dosyadan büyük yazıyla oku","Dosyayi buyuk yaziyla goster")){
            assertTrue(goal,TextFileReader.accepts(goal))
            assertEquals(goal,TaskRouting.Route.TEXT_READER,TaskRouting.choose(goal,false,false,false,false))
            assertEquals(goal,TaskRouting.Route.TEXT_READER,TaskRouting.choose(goal,true,true,true,true))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
        for(goal in listOf("Metin dosyasını aç: ../test","Metin dosyasını aç ve paylaş")){
            assertTrue(goal,TextFileReader.isRequest(goal))
            assertFalse(goal,TextFileReader.accepts(goal))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
    }

    @Test fun preservesTextAndBomEncodedTurkishFiles(){
        val text="Çay, ılık süt 👋\r\nWi-Fi aç"
        for(bytes in listOf(text.toByteArray(),byteArrayOf(0xef.toByte(),0xbb.toByte(),0xbf.toByte())+text.toByteArray(),
            byteArrayOf(0xff.toByte(),0xfe.toByte())+text.toByteArray(Charsets.UTF_16LE),
            byteArrayOf(0xfe.toByte(),0xff.toByte())+text.toByteArray(Charsets.UTF_16BE))){
            assertEquals(TextFileReader.Result.Text(text),TextFileReader.read{bytes.inputStream()})
        }
    }

    @Test fun rejectsInvalidEncodingBinaryAndOversizeWithoutPartialText(){
        assertEquals(TextFileReader.Result.Empty,TextFileReader.read{" \n\t".byteInputStream()})
        assertEquals(TextFileReader.Result.Unsupported,TextFileReader.read{byteArrayOf(0xc3.toByte(),0x28).inputStream()})
        assertEquals(TextFileReader.Result.Unsupported,TextFileReader.read{byteArrayOf(65,0,66).inputStream()})
        assertEquals(TextFileReader.Result.Unsupported,TextFileReader.read{byteArrayOf(0xff.toByte(),0xfe.toByte(),0,0).inputStream()})
        val limit="x".repeat(TextFileReader.MaxBytes)
        assertEquals(TextFileReader.Result.Text(limit),TextFileReader.read{limit.byteInputStream()})
        assertEquals(TextFileReader.Result.TooLarge,TextFileReader.read{(limit+"x").byteInputStream()})
        assertEquals(TextFileReader.Result.Unreadable,TextFileReader.read{null})
        assertEquals(TextFileReader.Result.Unreadable,TextFileReader.read{throw SecurityException()})
        assertEquals(TextFileReader.Result.Unreadable,TextFileReader.read{throw IOException()})
    }
}
