package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class OrderedPdfReminderRingerTest {
    @Test fun screenshotsUseOrderedPdfNotOcrOrResizing() {
        assertEquals(TaskRouting.Route.MULTI_PHOTO_PDF,TaskRouting.choose("İki ekran görüntüsünü tek PDF yap",false,false))
        assertFalse(PhotoPdf.matchesMultiple("İki ekran görüntüsünü tek PDF yap ve paylaş"))
    }
    @Test fun pendingReminderQueryDoesNotCreateOrCancelAnything() {
        val q="Bekleyen Zerage hatırlatmam var mı?"
        assertEquals(TaskRouting.Route.LOCAL_REMINDER,TaskRouting.choose(q,false,false))
        assertNull(LocalReminder.parse(q))
        assertFalse(LocalReminder.isCancel(q))
    }
    @Test fun incomingRingerDiagnosisDoesNotChangeMediaOrDnd() {
        val q="Why doesn't my phone ring when someone calls?"
        assertEquals(TaskRouting.Route.RINGER_HELP,TaskRouting.choose(q,false,false))
        assertFalse(RingerHelp.matches("$q Turn off Do Not Disturb"))
    }
}
