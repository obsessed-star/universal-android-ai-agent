package com.universal.agent
import com.universal.agent.core.NoteCommand
import com.universal.agent.core.RemotePlan
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class NotePresentationTest {
    @Test fun distinguishesNoteLookupFromLiteralSpeech(){
        val big=NoteCommand.Presentation.LARGE
        val speak=NoteCommand.Presentation.SPEECH
        for((input,expected) in listOf(
            "Zerage notunu büyük yazıyla göster: İŞ listesi" to NoteCommand.Present("İŞ listesi",big),
            "Notunu büyük puntoda aç: Toplantı" to NoteCommand.Present("Toplantı",big),
            "Zerage notunu büyük göster: Ders 2" to NoteCommand.Present("Ders 2",big),
            "Zerage notunu sesli oku: Alışveriş" to NoteCommand.Present("Alışveriş",speak),
            "Notunu sesli okur musun: Dünkü not" to NoteCommand.Present("Dünkü not",speak)
        )){
            assertEquals(input,expected,NoteCommand.parse(input))
            assertEquals(input,TaskRouting.Route.NOTES,TaskRouting.choose(input,false,false,false,false))
            assertEquals(input,TaskRouting.Route.NOTES,TaskRouting.choose(input,true,true,true,true))
            assertFalse(input,RemotePlan.eligible(input))
        }
        assertEquals(NoteCommand.Open("Ders 2"),NoteCommand.parse("Zerage notunu aç: Ders 2"))
        assertEquals(TaskRouting.Route.LOCAL_SPEECH,
            TaskRouting.choose("Sesli oku: Zerage notunu aç: Ders 2",true,true,true,true))
    }
    @Test fun rejectsMissingTitleOrMixedActionsWithoutRemote(){
        for(input in listOf("Zerage notunu sesli oku","Zerage notunu büyük yazıyla göster: ",
            "Zerage notunu sesli oku ve paylaş: Liste","Zerage notunu sesli oku: ../../test",
            "Zerage notunu sesli oku: Liste | başka not")){
            assertEquals(input,NoteCommand.Invalid,NoteCommand.parse(input))
            assertFalse(input,RemotePlan.eligible(input))
        }
    }
}
