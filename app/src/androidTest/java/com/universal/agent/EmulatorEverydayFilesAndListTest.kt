package com.universal.agent

import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.CalendarInvite
import com.universal.agent.core.CurrentKeyboard
import com.universal.agent.core.GroceryList
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class EmulatorEverydayFilesAndListTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun checklistKeepsCheckedItemAfterAddingTheSameItemAgain() {
        val id = "orbit_fixture_" + UUID.randomUUID()
        val isolated = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int) =
                context.getSharedPreferences(id, mode)
        }
        try {
            val prompt="Alışveriş listeme Süt ve Taze ekmek ekler misin?"
            val add=GroceryList.parse(prompt) as GroceryList.Request.Add
            assertEquals(listOf("Süt","Taze ekmek"),add.names)
            assertNotNull(GroceryList.add(isolated,add.names))
            assertNotNull(GroceryList.check(isolated,"Süt",true))
            assertNotNull(GroceryList.add(isolated,listOf("sut","Yoğurt")))
            assertEquals(listOf(GroceryList.Item("Süt",true),GroceryList.Item("Taze ekmek"),GroceryList.Item("Yoğurt")),
                GroceryList.load(isolated))
        } finally { context.deleteSharedPreferences(id) }
    }

    @Test fun invitationUsesSelectedLocalFileAndDisplaysBothTimeZonesWithoutWritingIt() {
        val resolver=context.contentResolver
        val uri=checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
            put(MediaStore.Downloads.DISPLAY_NAME,"orbit-invite-"+UUID.randomUUID()+".ics")
            put(MediaStore.Downloads.MIME_TYPE,"text/calendar")
            put(MediaStore.Downloads.RELATIVE_PATH,"Download/")
            put(MediaStore.Downloads.IS_PENDING,1)
        }))
        val bytes=listOf("BEGIN:VCALENDAR","VERSION:2.0","BEGIN:VEVENT",
            "DTSTART:20270115T100000Z","DTEND:20270115T110000Z",
            "SUMMARY:Practice","LOCATION:Room, 3","END:VEVENT","END:VCALENDAR").joinToString("\r\n")
            .replace("Room, 3","Room\\, 3").toByteArray()
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { it.write(bytes) }
            val info=(CalendarInvite.read(resolver,uri,ZoneId.of("Europe/Istanbul")) as CalendarInvite.Result.Ready).preview
            assertTrue(info.start.contains("10:00:00 (UTC)"))
            assertTrue(info.start.contains("13:00:00 (Europe/Istanbul)"))
            assertTrue(checkNotNull(info.end).contains("14:00:00 (Europe/Istanbul)"))
            assertEquals("Room, 3",info.place)
            assertArrayEquals(bytes,checkNotNull(resolver.openInputStream(uri)).use { it.readBytes() })
        } finally { assertEquals(1,resolver.delete(uri,null,null)) }
    }

    @Test fun keyboardReadReturnsCurrentSystemNameWithoutChangingTheInputMethod() {
        val resolver=context.contentResolver
        fun selected()=android.provider.Settings.Secure.getString(resolver,android.provider.Settings.Secure.DEFAULT_INPUT_METHOD)
        val before=selected()
        assertFalse(before.isNullOrBlank())
        assertFalse(CurrentKeyboard.read(context).isNullOrBlank())
        assertEquals(before,selected())
    }
}