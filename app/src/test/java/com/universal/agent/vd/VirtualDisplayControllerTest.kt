package com.universal.agent.vd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VirtualDisplayControllerTest {
    @Test fun validatesPackageNamesStrictly() {
        assertTrue(VirtualDisplayController.isValidPackageName("com.android.chrome"))
        assertTrue(VirtualDisplayController.isValidPackageName("com.trendyol.go"))
        assertFalse(VirtualDisplayController.isValidPackageName("com.bad;rm -rf /"))
        assertFalse(VirtualDisplayController.isValidPackageName("com..bad"))
        assertFalse(VirtualDisplayController.isValidPackageName("a"))
        assertFalse(VirtualDisplayController.isValidPackageName("pkg name"))
    }

    @Test fun escapesInputTextSafelyForShell() {
        assertEquals("'hello%sworld'", VirtualDisplayController.escapeForInputText("hello world"))
        assertEquals("'it'\"'\"'s%sok'", VirtualDisplayController.escapeForInputText("it's ok"))
        assertEquals("", VirtualDisplayController.escapeForInputText("\r\n"))
    }
}
