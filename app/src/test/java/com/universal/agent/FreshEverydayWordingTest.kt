package com.universal.agent

import com.universal.agent.ui.TaskRouting
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test

class FreshEverydayWordingTest {
    private fun routes(target:TaskRouting.Route,vararg commands:String){
        val wrong=commands.filter{TaskRouting.choose(it,false,false,false,false)!=target}
        assertTrue("Not understood: "+wrong.joinToString(" | "),wrong.isEmpty())
        for(goal in commands){
            val normalized=EverydayWording.rewrite(goal)
            assertEquals(goal,target,TaskRouting.choose(goal,true,true,true,true))
            assertFalse(goal,RemotePlan.eligible(goal))
            assertEquals(goal,normalized,EverydayWording.rewrite(normalized))
            val works=when(target){
                TaskRouting.Route.DEVICE_STATUS -> DeviceStatusSummary.matches(normalized)
                TaskRouting.Route.IMAGE_FACTS -> ImageFacts.accepts(normalized)
                TaskRouting.Route.LARGE_PRINT -> LargePrintCommand.parse(normalized)==goal.substringAfter(':').trim()
                TaskRouting.Route.NOTES -> NoteCommand.parse(normalized).let{it==NoteCommand.ListNotes || it is NoteCommand.Search}
                TaskRouting.Route.TEXT_EXPORT -> TextFileExport.parse(normalized)?.text==goal.substringAfter('|').removePrefix(" ")
                TaskRouting.Route.TEXT_READER -> TextFileReader.accepts(normalized)
                else -> false
            }
            assertTrue(goal,works)
        }
    }
    @Test fun deviceOverview(){
        routes(TaskRouting.Route.DEVICE_STATUS,"Şu telefonun durumunu bir gösterir misin?",
            "Pilim kaç, boş yerim ne kadar, internet var mı?")
    }
    @Test fun photoFacts(){
        routes(TaskRouting.Route.IMAGE_FACTS,"Şu fotoğraf kaç piksele kaç piksel?",
            "Seçtiğim resmin kaç MB olduğunu söyle.")
    }
    @Test fun largePrint(){
        routes(TaskRouting.Route.LARGE_PRINT,"Küçük yazıyı okuyamıyorum, şunu büyük göster: Randevu 14.30.",
            "Gözüm zor görüyor, bu yazıyı büyük göster: İĞDE")
    }
    @Test fun noteLookup(){
        routes(TaskRouting.Route.NOTES,"Not defterimde şunu ara: süt",
            "Sakladığım notları gösterir misin?")
    }
    @Test fun fileExport(){
        routes(TaskRouting.Route.TEXT_EXPORT,"Yazdıklarımı bir dosyaya kaydet: ders notu | Salı günü.",
            "Bir txt dosyası hazırlayabilir misin: alışveriş | Süt ve ekmek")
    }
    @Test fun fileReading(){
        routes(TaskRouting.Route.TEXT_READER,"Dosyanın yazısını büyüterek aç.",
            "Seçeceğim metin dosyasını büyük harflerle değil büyük yazıyla göster.")
    }
    @Test fun doesNotRewriteLiteralTextOrAssumeExtraActions(){
        for(goal in listOf(
            "Sesli oku: Şu fotoğraf kaç piksele kaç piksel?",
            "Küçük yazıyı okuyamıyorum ve gönder: gizli",
            "Şu fotoğraf kaç piksele kaç piksel ve WhatsApp aç",
            "Yazdıklarımı bir dosyaya kaydet ve paylaş: not | Lütfen",
            "Fotoğrafı sil")){
            assertEquals(goal,goal,EverydayWording.rewrite(goal))
        }
        val raw="Yazdıklarımı bir dosyaya kaydet: başlık |  İĞDE\nWi-Fi aç."
        assertEquals(" İĞDE\nWi-Fi aç.",TextFileExport.parse(EverydayWording.rewrite(raw))?.text)
    }
}