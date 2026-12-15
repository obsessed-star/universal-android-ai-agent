package com.universal.agent

import android.content.Intent
import android.provider.CalendarContract
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.CalendarDraftCommand
import com.universal.agent.core.CalendarDraftLauncher
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CalendarDraftIntentRedMagicTest {
    @Test fun buildsOnlyCalendarEditorFieldsWithoutLaunchingIt(){
        assumeTrue(android.os.Build.MODEL=="NX799J" &&
            InstrumentationRegistry.getArguments().getString("study")=="owned-cal-draft")
        val draft=checkNotNull(CalendarDraftCommand.parse("Takvim taslağı: yarın 14:30 45 dakika | Proje görüşmesi",
            ZoneId.of("Europe/Istanbul"),LocalDate.of(2026,12,15)))
        val intent=CalendarDraftLauncher.createIntent(draft)
        assertEquals(Intent.ACTION_INSERT,intent.action)
        assertEquals(CalendarContract.Events.CONTENT_URI,intent.data)
        assertEquals("Proje görüşmesi",intent.getStringExtra(CalendarContract.Events.TITLE))
        assertEquals(draft.start.toInstant().toEpochMilli(),intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,-1))
        assertEquals(draft.end.toInstant().toEpochMilli(),intent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME,-1))
        assertEquals(3,intent.extras?.size())
        assertFalse(intent.hasExtra(Intent.EXTRA_EMAIL))
        assertNull(intent.clipData)
        assertEquals(0,intent.flags)
    }
}
