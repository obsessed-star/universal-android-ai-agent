package com.universal.agent
import com.universal.agent.core.FileCompare
import com.universal.agent.ui.TaskRouting
import java.io.ByteArrayInputStream
import org.junit.Assert.*
import org.junit.Test
class FileCompareTest {
    @Test fun routesOnlyStandaloneComparisonWithWritingVariants(){
        for(s in listOf("İki dosyayı karşılaştır","Bu iki dosya aynı mı?","Seçtiğim iki dosya birebir aynı mı?",
            "İki dosyanın içerikleri aynı mı?","Biri diğerinin kopyası mı?","Kopya dosya kontrolü",
            "İki dosayayı karsilastir","Lütfen iki dosyayı karşılaştırır mısın?")){
            assertTrue(s,FileCompare.matches(s))
            assertEquals(s,TaskRouting.Route.FILE_COMPARE,TaskRouting.choose(s,true,true,true,true))
        }
        assertFalse(FileCompare.matches("Aynı dosyaları sil"))
        assertFalse(FileCompare.matches("İki dosyayı karşılaştır sonra birini gönder"))
    }
    @Test fun comparesBytesRatherThanNamesOrSizesAndHandlesShortReads(){
        fun input(s:String)=ByteArrayInputStream(s.toByteArray())
        val base="ABCDE".repeat(3600)
        val short=object:ByteArrayInputStream(base.toByteArray()){
            override fun read(b:ByteArray,off:Int,len:Int):Int=super.read(b,off,minOf(len,17))
        }
        assertEquals(FileCompare.Result.IDENTICAL,FileCompare.compare(short,input(base)))
        assertEquals(FileCompare.Result.DIFFERENT,FileCompare.compare(input("abc"),input("abd")))
        assertEquals(FileCompare.Result.DIFFERENT,FileCompare.compare(input("abc"),input("abc ")))
        assertEquals(FileCompare.Result.IDENTICAL,FileCompare.compare(input(""),input("")))
    }
    @Test fun respectsReadLimitWithoutCallingOversizeIdentical(){
        fun input(n:Int)=ByteArrayInputStream(ByteArray(n))
        assertEquals(FileCompare.Result.IDENTICAL,FileCompare.compare(input(8192),input(8192),8192))
        assertEquals(FileCompare.Result.TOO_LARGE,FileCompare.compare(input(8193),input(8193),8192))
    }
}