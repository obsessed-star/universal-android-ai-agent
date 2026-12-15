package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class NaturalDraftsTest {
    @Test fun notes() {
        val cases = listOf(
            "Bunu not defterime yaz: Pazar | İğde ve süt" to NoteCommand.Draft("Pazar","İğde ve süt"),
            "Bunu not olarak saklar mısın: İlaç | Örnek not" to NoteCommand.Draft("İlaç","Örnek not"),
            "Defterimdeki notu açar mısın: Alışveriş" to NoteCommand.Open("Alışveriş"),
            "Defterimdeki notu açarmısın: Pazar" to NoteCommand.Open("Pazar"),
            "Not defterimdeki yazıyı bana sesli oku: İğde" to NoteCommand.Present("İğde",NoteCommand.Presentation.SPEECH),
            "Not defterimdeki yazıyı büyük puntoda göster: Pazar" to NoteCommand.Present("Pazar",NoteCommand.Presentation.LARGE)
        )
        val wrong = cases.mapNotNull { (input, expected) ->
            val actual = NoteCommand.parse(EverydayWording.rewrite(input))
            if (actual == expected && local(input,TaskRouting.Route.NOTES)) null else "$input → $actual"
        }
        assertTrue(wrong.joinToString("\n"),wrong.isEmpty())
    }

    @Test fun calendar() {
        val zone = ZoneId.of("Europe/Istanbul")
        val today = LocalDate.of(2026,12,15)
        val inputs = listOf("Takvime koymak için taslak hazırla: yarın 14:30 45 dakika | Dişçi",
            "Bana bir takvim kaydı taslağı yap: yarın 14:30 45 dakika | Dişçi")
        val wrong = inputs.filter { input ->
            val draft = CalendarDraftCommand.parse(EverydayWording.rewrite(input),zone,today)
            draft == null || draft.start.toString() != "2026-12-16T14:30+03:00[Europe/Istanbul]" ||
                draft.end.minute != 15 || draft.end.hour != 15 || draft.title != "Dişçi" ||
                !local(input,TaskRouting.Route.CALENDAR_DRAFT)
        }
        assertTrue(wrong.joinToString("\n"),wrong.isEmpty())
    }

    @Test fun sms() {
        val inputs = listOf("Göndermeden SMS taslağı hazırla: 2025550148 | İyiyim, merak etme.",
            "Göndermeden kısa mesaj taslağı oluştur: 2025550148 | İyiyim, merak etme.")
        val expected = SmsDraftCommand.Draft("2025550148","İyiyim, merak etme.")
        val wrong = inputs.filter {
            SmsDraftCommand.parse(EverydayWording.rewrite(it)) != expected || !local(it,TaskRouting.Route.SMS_DRAFT)
        }
        assertTrue(wrong.joinToString("\n"),wrong.isEmpty())
    }

    @Test fun noImplicitSendingOrExtraActions() {
        val inputs=listOf("SMS taslağı hazırla ve gönder: 2025550148 | Test",
            "Bana bir takvim kaydı taslağı yap ve davet et: yarın 14:30 | Test",
            "Bunu not defterime yazma: Pazar | Gizli",
            "Defterimdeki notu açar mısın ve sil: Pazar")
        for (input in inputs) assertEquals(input,EverydayWording.rewrite(input))
        assertNull(SmsDraftCommand.parse(EverydayWording.rewrite("Göndermeden kısa mesaj taslağı oluştur: 00000000 | Test")))
        assertNull(CalendarDraftCommand.parse(EverydayWording.rewrite("Bana bir takvim kaydı taslağı yap: yarın 31:00 | Test")))
    }

    private fun local(s:String,r:TaskRouting.Route):Boolean =
        TaskRouting.choose(s,false,false,false,false)==r &&
            TaskRouting.choose(s,true,true,true,true)==r && !RemotePlan.eligible(s)
}