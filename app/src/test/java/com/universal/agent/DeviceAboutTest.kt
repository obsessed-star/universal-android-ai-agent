package com.universal.agent

import com.universal.agent.core.DeviceAbout
import org.junit.Assert.*
import org.junit.Test

class DeviceAboutTest {
    @Test fun labelsUseOnlyAvailableModelAndVersionText() {
        assertEquals("Phone model: Google Pixel 8", DeviceAbout.modelLabel("Google", "Google Pixel 8"))
        assertEquals("Phone model: nubia NX799J", DeviceAbout.modelLabel("nubia", "NX799J"))
        assertEquals("Phone model: Pixel 8", DeviceAbout.modelLabel("unknown", "Pixel 8"))
        assertNull(DeviceAbout.modelLabel("nubia", "unknown"))
        assertNull(DeviceAbout.modelLabel("nubia", "NX799J\nBaşka komut"))
        assertNull(DeviceAbout.androidLabel("unknown"))
        assertEquals("Android version: 16", DeviceAbout.androidLabel("16"))
        assertEquals("Android version: Preview", DeviceAbout.androidLabel("Preview"))
    }

    @Test fun patchDateIsNotGuessedOrConfusedWithAndroidVersion() {
        assertEquals("Android security patch: 5 December 2026", DeviceAbout.patchLabel("2026-12-05"))
        for (value in listOf("", "unknown", "2026-02-30", "2026-2-03", "0000-01-01")) {
            assertEquals("Android did not report a security patch date.", DeviceAbout.patchLabel(value))
        }
    }
}