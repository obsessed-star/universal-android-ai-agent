package com.universal.agent

import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test

class DeviceDestinationsWordingTest {
    private val cases = listOf(
        "ACCESSIBILITY" to "Beni erişebilirlik menüsüne götür.",
        "ACCESSIBILITY" to "Telefonu kullanmayı kolaylaştıran erişilebilirlik bölümüne götür.",
        "ACCESSIBILITY" to "Erişilebilrilik ayarlarını göster.",
        "DISPLAY" to "Ekran menüsünü açar mısın?",
        "DISPLAY" to "Telefon ekranını ayarladığım sayfayı göster.",
        "DISPLAY" to "Ekran ayarlarnı göster.",
        "ABOUT_DEVICE" to "Telefon hakkında menüsünü aç.",
        "ABOUT_DEVICE" to "Telefonumun modelini gördüğüm ayar sayfasını göster.",
        "ABOUT_DEVICE" to "Telefon hakında sayfasını göster."
    )

    @Test fun targetNavigationIsDeterministic() {
        var verified = 0
        for ((expected, prompt) in cases) {
            val intent = LightPlan.parse(prompt)?.singleOrNull()
            val actual = ((intent as? LightStep.Utility)?.task as? EverydayTask.Page)?.name
            if (actual == expected) verified++
            println("DEVICE_DESTINATION after ${actual ?: intent} | $prompt")
            assertEquals(prompt, expected, actual)
        }
        println("DEVICE_DESTINATION total=$verified/${cases.size}")
    }

    @Test fun modelCannotOpenAboutWithoutAnExactSafePlan() {
        val cmd = "Telefon hakkında menüsünü aç."
        val exact = LightPlan.parse(cmd)
        assertEquals(GroqDecision.Device(requireNotNull(exact)), GroqIntent.ABOUT_DEVICE_MENU.resolve(exact, true, cmd))
        assertTrue(GroqIntent.ABOUT_DEVICE_MENU.resolve(null, true, "IMEI numarasını göster") is GroqDecision.Stop)
        assertFalse(RemotePlan.eligible("Telefonun IMEI numarasını bana yaz"))
        assertFalse(RemotePlan.eligible("Seri numarasını göster"))
        val accessibility = LightPlan.parse("Beni erişebilirlik menüsüne götür.")
        assertEquals(GroqDecision.Device(requireNotNull(accessibility)),
            GroqIntent.ACCESSIBILITY_SETTINGS.resolve(accessibility, true))
    }

    @Test fun menusDoNotGrantPermissionOrReadIdentifiers() {
        for (prompt in listOf("TalkBack'i etkinleştir", "Ekran ayarlarını açma",
            "Erişilebilirlik ayarlarını aç ve TalkBack'i aç", "Telefonun IMEI numarasını bana yaz",
            "Telefon hakkında sayfasını aç ve seri numarasını gönder")) {
            val action = LightPlan.parse(prompt)?.singleOrNull()
            assertFalse(prompt, action is LightStep.Utility)
        }
    }
}
