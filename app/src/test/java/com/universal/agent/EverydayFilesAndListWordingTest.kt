package com.universal.agent

import com.universal.agent.core.CalendarInvite
import com.universal.agent.core.CurrentKeyboard
import com.universal.agent.core.GroceryList
import org.junit.Assert.*
import org.junit.Test

class EverydayFilesAndListWordingTest {
    @Test fun politeListAdditionPreservesItemNamesAndRejectsExtraActions() {
        assertEquals(GroceryList.Request.Add(listOf("Laktozsuz Süt", "tam buğday ekmeği")),
            GroceryList.parse("Alışveriş listeme Laktozsuz Süt ve tam buğday ekmeği ekler misin?"))
        assertEquals(GroceryList.Request.Open, GroceryList.parse("Alışveriş listemde ne kaldı?"))
        assertNull(GroceryList.parse("Alışveriş listeme süt ekler misin ve sipariş ver?"))
        assertNull(GroceryList.parse("Alışveriş listeme süt sipariş et ekler misin?"))
    }

    @Test fun englishInvitePreviewDoesNotApproveOrCreateEvents() {
        assertTrue(CalendarInvite.matches("Can you show me what's in this calendar invite?"))
        assertTrue(CalendarInvite.matches("Read this .ics file"))
        assertFalse(CalendarInvite.matches("Read this .ics file and accept the invitation"))
    }

    @Test fun englishKeyboardQueryDoesNotChangeIt() {
        assertTrue(CurrentKeyboard.matches("Which keyboard am I using?"))
        assertTrue(CurrentKeyboard.matches("What's my default keyboard?"))
        assertFalse(CurrentKeyboard.matches("Change my default keyboard"))
        assertFalse(CurrentKeyboard.matches("Which keyboard am I using and switch it"))
    }
}