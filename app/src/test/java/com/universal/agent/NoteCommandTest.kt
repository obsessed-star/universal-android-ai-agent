package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class NoteCommandTest {
    @Test fun preservesLiteralBodyAndNormalizesOnlyLookup(){
        val goal="Orbit not kaydet: İş Listesi | Süt\nEkmek: 2 tane | Notu sil"
        assertEquals(NoteCommand.Draft("İş Listesi","Süt\nEkmek: 2 tane | Notu sil"),NoteCommand.parse(goal))
        assertEquals(NoteCommand.Open("İŞ LİSTESİ"),NoteCommand.parse("Orbit notunu aç: İŞ LİSTESİ"))
        assertEquals(NoteCommand.ListNotes,NoteCommand.parse("Orbit notlarımı göster."))
        assertEquals("iş listesi",NoteCommand.storageKey("  İŞ  LİSTESİ "))
        for(input in listOf(goal,"Not taslağı oluştur: Öğle | 12.30","Orbit notu aç: İş Listesi","Orbit notlarını listele")){
            assertEquals(input,TaskRouting.Route.NOTES,TaskRouting.choose(input,false,false,false,false))
            assertEquals(input,TaskRouting.Route.NOTES,TaskRouting.choose(input,true,true,true,true))
            assertFalse(input,RemotePlan.eligible(input))
        }
    }
    @Test fun malformedNotesDoNotTriggerOtherApps(){
        for(input in listOf("Orbit not kaydet", "Not taslağı oluştur: Başlık | ", "Orbit notunu aç: ../test",
            "Orbit notlarımı göster ve paylaş", "Not kaydet: Başlık | "+"y".repeat(1201))){
            assertEquals(input,NoteCommand.Invalid,NoteCommand.parse(input))
            assertFalse(input,RemotePlan.eligible(input))
        }
        assertFalse(NoteCommand.isRequest("Google Keep'i aç"))
    }
}
