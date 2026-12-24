package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class NoteCommandTest {
    @Test fun preservesLiteralBodyAndNormalizesOnlyLookup(){
        val goal="Zerage not kaydet: İş Listesi | Süt\nEkmek: 2 tane | Notu sil"
        assertEquals(NoteCommand.Draft("İş Listesi","Süt\nEkmek: 2 tane | Notu sil"),NoteCommand.parse(goal))
        assertEquals(NoteCommand.Open("İŞ LİSTESİ"),NoteCommand.parse("Zerage notunu aç: İŞ LİSTESİ"))
        assertEquals(NoteCommand.ListNotes,NoteCommand.parse("Zerage notlarımı göster."))
        assertEquals("iş listesi",NoteCommand.storageKey("  İŞ  LİSTESİ "))
        for(input in listOf(goal,"Not taslağı oluştur: Öğle | 12.30","Zerage notu aç: İş Listesi","Zerage notlarını listele")){
            assertEquals(input,TaskRouting.Route.NOTES,TaskRouting.choose(input,false,false,false,false))
            assertEquals(input,TaskRouting.Route.NOTES,TaskRouting.choose(input,true,true,true,true))
            assertFalse(input,RemotePlan.eligible(input))
        }
    }
    @Test fun malformedNotesDoNotTriggerOtherApps(){
        for(input in listOf("Zerage not kaydet", "Not taslağı oluştur: Başlık | ", "Zerage notunu aç: ../test",
            "Zerage notlarımı göster ve paylaş", "Not kaydet: Başlık | "+"y".repeat(1201))){
            assertEquals(input,NoteCommand.Invalid,NoteCommand.parse(input))
            assertFalse(input,RemotePlan.eligible(input))
        }
        assertFalse(NoteCommand.isRequest("Google Keep'i aç"))
    }
}
