package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class NoteSearchAppendTest {
    @Test fun noteQueriesAndAppendPayloadsStayLiteralAndLocal(){
        val cases=listOf(
            "Zerage notlarında ara: YOĞURT" to NoteCommand.Search("YOĞURT"),
            "Notlarımda bul: soğuk süt" to NoteCommand.Search("soğuk süt"),
            "Zerage notuna ekle: Alışveriş | Yoğurt" to NoteCommand.Append("Alışveriş","Yoğurt"),
            "Notuna satır ekle: İŞ | Bugün ara\nWi-Fi aç | sonucu sesli oku" to
                NoteCommand.Append("İŞ","Bugün ara\nWi-Fi aç | sonucu sesli oku")
        )
        for((input,expected) in cases){
            assertEquals(input,expected,NoteCommand.parse(input))
            assertEquals(input,TaskRouting.Route.NOTES,TaskRouting.choose(input,false,false,false,false))
            assertEquals(input,TaskRouting.Route.NOTES,TaskRouting.choose(input,true,true,true,true))
            assertFalse(input,RemotePlan.eligible(input))
        }
    }
    @Test fun missingQueryAndMalformedUpdatesDoNotFallThrough(){
        for(input in listOf("Zerage notlarında ara:", "Notlarda ara: "+"a".repeat(81),
            "Zerage notuna ekle: Başlık","Zerage notuna ekle: ../Başlık | Yoğurt","Notuna ekle: başlık |  ")){
            assertEquals(input,NoteCommand.Invalid,NoteCommand.parse(input))
            assertFalse(input,RemotePlan.eligible(input))
        }
    }
}
