package com.universal.agent

import com.universal.agent.core.DeviceAbout
import org.junit.Assert.*
import org.junit.Test

class DeviceAboutTest {
    @Test fun labelsUseOnlyAvailableModelAndVersionText() {
        assertEquals("Telefon modeli: Google Pixel 8", DeviceAbout.modelLabel("Google", "Google Pixel 8"))
        assertEquals("Telefon modeli: nubia NX799J", DeviceAbout.modelLabel("nubia", "NX799J"))
        assertEquals("Telefon modeli: Pixel 8", DeviceAbout.modelLabel("unknown", "Pixel 8"))
        assertNull(DeviceAbout.modelLabel("nubia", "unknown"))
        assertNull(DeviceAbout.modelLabel("nubia", "NX799J\nBaşka komut"))
        assertNull(DeviceAbout.androidLabel("unknown"))
        assertEquals("Android sürümü: 16", DeviceAbout.androidLabel("16"))
        assertEquals("Android sürümü: Preview", DeviceAbout.androidLabel("Preview"))
    }

    @Test fun patchDateIsNotGuessedOrConfusedWithAndroidVersion() {
        assertEquals("Android güvenlik yaması: 5 Aralık 2026", DeviceAbout.patchLabel("2026-12-05"))
        for (value in listOf("", "unknown", "2026-02-30", "2026-2-03", "0000-01-01")) {
            assertEquals("Android güvenlik yaması tarihi bildirmiyor", DeviceAbout.patchLabel(value))
        }
    }
}