package com.universal.agent

import com.universal.agent.core.DisplayPreferences
import com.universal.agent.core.LightPlan
import com.universal.agent.core.LightStep
import com.universal.agent.core.PhoneTask.Action
import org.junit.Assert.*
import org.junit.Test

class DisplayPreferencesTest {
    @Test fun keepsTimeUnitsAndUnknownValuesStraight() {
        assertEquals("Ekran kapanma süresi ayarı: 30 saniye", DisplayPreferences.timeoutLabel(30_000L))
        assertEquals("Ekran kapanma süresi ayarı: 1 dakika 30 saniye", DisplayPreferences.timeoutLabel(90_000L))
        assertEquals("Ekran kapanma süresi ayarı: 1,25 saniye", DisplayPreferences.timeoutLabel(1_250L))
        assertNull(DisplayPreferences.timeoutLabel(-1))
        assertNull(DisplayPreferences.timeoutLabel(0))
        assertNull(DisplayPreferences.timeoutLabel(Long.MAX_VALUE))
        assertEquals("Otomatik döndürme kapalı", DisplayPreferences.rotationLabel(0))
        assertEquals("Otomatik döndürme açık", DisplayPreferences.rotationLabel(1))
        assertNull(DisplayPreferences.rotationLabel(-1))
    }

    @Test fun handlesPoliteCommasAndSpacedPunctuationWithoutLosingListChecks() {
        val timeout = LightStep.Phone(Action.SCREEN_TIMEOUT_STATUS)
        val rotate = LightStep.Phone(Action.AUTO_ROTATE_STATUS)
        assertEquals(listOf(timeout), LightPlan.parse("Lütfen, telefonun ekranı ne kadar sonra kapanıyor ?"))
        assertEquals(listOf(rotate), LightPlan.parse("Telefonu çevirince ekran da dönüyor mu, lütfen?"))
        assertEquals(listOf(timeout, rotate), LightPlan.parse("1. Lutfen, ekran zaman asimi ne kadar ?\n2. Otomatik dondurme acik mi, lutfen ?"))
        assertEquals(listOf(LightStep.Phone(Action.BATTERY_LEVEL)), LightPlan.parse("Şarjım yüzde kaç ?"))
        assertNull(LightPlan.parse("Lütfen, ekran ne zaman kapanıyor; Otomatik döndürmeyi aç"))
        assertNull(LightPlan.parse("Lütfen, ekran ne zaman kapanıyor, fotoğrafları gönder"))
    }

    @Test fun queriesDoNotBecomeNewActionsOrPredictTheActualScreenOrientation() {
        val timeout = LightStep.Phone(Action.SCREEN_TIMEOUT_STATUS)
        val rotate = LightStep.Phone(Action.AUTO_ROTATE_STATUS)
        assertEquals(listOf(timeout), LightPlan.parse("Ekran kaç saniyede kapanıyor?"))
        assertEquals(listOf(rotate), LightPlan.parse("Otomatik döndürme açık mı?"))
        assertEquals(listOf(timeout, rotate), LightPlan.parse("1. Ekran zaman asimi ne kadar?\n2. Otomatik dondurme acik mi?"))
        assertNull(LightPlan.parse("Ekranı döndür"))
        assertNull(LightPlan.parse("Telefon şu anda yatay mı?"))
        assertNull(LightPlan.parse("Ekran kapanma süresini 30 saniye yap"))
        assertNull(LightPlan.parse("Ekran ne zaman kapanıyor?; Otomatik döndürmeyi aç"))
    }
}