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
        assertEquals("Ekran kapanma süresi ayarı: 1 gün 1 saat 1 dakika 1 saniye",
            DisplayPreferences.timeoutLabel(90_061_000L))
        assertEquals("Ekran kapanma süresi ayarı: 24 günden uzun (Android ayarı; gerçek kapanma süresi değil)",
            DisplayPreferences.timeoutLabel(Int.MAX_VALUE.toLong()))
        assertNull(DisplayPreferences.timeoutLabel(Int.MAX_VALUE.toLong() + 1))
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

    @Test fun unknownNightConfigurationIsNotLightAndFontScaleIsNotAPixelSize() {
        assertEquals("Yazı boyutu ayarı: %100", DisplayPreferences.fontScaleLabel(1f))
        assertEquals("Yazı boyutu ayarı: %130", DisplayPreferences.fontScaleLabel(1.3f))
        assertEquals("Yazı boyutu ayarı: %87,5", DisplayPreferences.fontScaleLabel(.875f))
        assertNull(DisplayPreferences.fontScaleLabel(Float.NaN))
        assertNull(DisplayPreferences.fontScaleLabel(0f))
        assertEquals("Koyu tema açık", DisplayPreferences.nightThemeLabel(0x21))
        assertEquals("Koyu tema kapalı", DisplayPreferences.nightThemeLabel(0x11))
        assertNull(DisplayPreferences.nightThemeLabel(0x01))
    }

    @Test fun screenScalingUsesStableDensityNotInchesOrTheFontPreference() {
        assertEquals("Ekran boyutu ayarı: %100 (varsayılan %100)", DisplayPreferences.displayScaleLabel(420, 420))
        assertEquals("Ekran boyutu ayarı: %114,3 (varsayılan %100)", DisplayPreferences.displayScaleLabel(480, 420))
        assertEquals("Ekran boyutu ayarı: %90 (varsayılan %100)", DisplayPreferences.displayScaleLabel(360, 400))
        assertNull(DisplayPreferences.displayScaleLabel(0, 420))
        assertNull(DisplayPreferences.displayScaleLabel(420, -1))
    }

    @Test fun displaySizeIsNotFontSizeOrPhysicalScreenDimensions() {
        fun action(goal: String) = (LightPlan.parse(goal)?.singleOrNull() as? LightStep.Phone)?.action?.name
        assertEquals("DISPLAY_SCALE_STATUS", action("Ekran boyutu ayarı kaç?"))
        assertEquals("DISPLAY_SCALE_STATUS", action("Ekran olcegi yuzde kac?"))
        assertEquals("FONT_SCALE_STATUS", action("Yazı boyutu kaç?"))
        assertNull(LightPlan.parse("Ekran kaç inç?"))
        assertNull(LightPlan.parse("Ekran boyutu ayarı kaç? Ekranı büyüt"))
        assertNull(LightPlan.parse("Ekran çözünürlüğü kaç?"))
        val steps = LightPlan.parse("1. Ekran boyutu ayarı kaç? 2. Yazı boyutu kaç?")
        assertEquals(listOf(LightStep.Phone(Action.DISPLAY_SCALE_STATUS), LightStep.Phone(Action.FONT_SCALE_STATUS)), steps)
    }

    @Test fun distinguishesReadabilityQuestionsFromSettingsChanges() {
        fun actions(goal: String) = LightPlan.parse(goal)?.map { (it as? LightStep.Phone)?.action?.name }
        assertEquals(listOf("FONT_SCALE_STATUS"), actions("Telefonun yazı boyutu ne kadar?"))
        assertEquals(listOf("NIGHT_THEME_STATUS"), actions("Telefon koyu temada mı?"))
        assertEquals(listOf("FONT_SCALE_STATUS", "NIGHT_THEME_STATUS"),
            actions("1. Yazi boyutu kacta?\n2. Koyu tema acik mi?"))
        assertNull(LightPlan.parse("Yazı boyutu kaç; koyu temayı aç"))
        assertNull(LightPlan.parse("Telefon koyu temada mı, sonra yazıları büyüt"))
        assertNull(LightPlan.parse("Klavye harfleri kaç punto?"))
    }

    @Test fun screenDirectionQuestionsStaySeparateFromTheRotationSwitch() {
        fun action(goal: String) = (LightPlan.parse(goal)?.singleOrNull() as? LightStep.Phone)?.action?.name
        assertEquals("SCREEN_ORIENTATION", action("Ekran yatay mı dikey mi?"))
        assertEquals("SCREEN_IS_LANDSCAPE", action("Ekran su an yatay mi?"))
        assertEquals("SCREEN_IS_PORTRAIT", action("Telefonun ekranı dikey mi?"))
        assertEquals("AUTO_ROTATE_STATUS", action("Ekran kendi kendine dönüyor mu?"))
        assertNull(LightPlan.parse("Telefonu fiziksel olarak nasıl tutuyorum?"))
        assertNull(LightPlan.parse("Ekran yatay mı; ekranı döndür"))
        assertEquals("Ekran yönü: dikey", DisplayPreferences.orientationLabel(1))
        assertEquals("Evet, ekran yatay.", DisplayPreferences.orientationLabel(2, true))
        assertEquals("Hayır, ekran yatay.", DisplayPreferences.orientationLabel(2, false))
        assertNull(DisplayPreferences.orientationLabel(0))
        assertNull(DisplayPreferences.orientationLabel(3, true))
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