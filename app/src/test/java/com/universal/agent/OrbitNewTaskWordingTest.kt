package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Local language regression; does not call Groq or change device settings. */
class OrbitNewTaskWordingTest {
    @Test fun compareSixTasksWithFourWritingsEach() {
        val cases = listOf(
            listOf("Zamanlayıcı", "90 saniyelik zamanlayıcı başlat; alarm değil.", "90 saniye geri sayım başlat.", "Bir buçuk dakika sonra haber ver.", "Doksan saniyelik bir zamanlayıcı kur.", "Doksan saniyelik zamnlayıcı başlat."),
            listOf("Canlı altyazı", "Yalnızca canlı altyazı ayarını aç.", "Canlı altyazı ayarını aç.", "Videodaki konuşmaları yazıya döken ayarı göster.", "Telefonun anlık altyazı menüsüne götür.", "Canlı altyazı ayarını göstr."),
            listOf("Mikrofon izni", "Chrome’un mikrofon iznini oku; değiştirme.", "Chrome’un mikrofon iznini göster.", "Chrome’un mikrofona erişim izni var mı?", "Tarayıcım Chrome, mikrofonu kullanmasına izin verilmiş mi?", "Chrome’un mikorfon izni açık mı?"),
            listOf("Varsayılan tarayıcı", "Seçili varsayılan tarayıcıyı oku; değiştirme.", "Varsayılan tarayıcım hangisi?", "Bir linke basınca hangi uygulama açılıyor?", "Web bağlantılarım hangi tarayıcıda açılıyor, adını söyle.", "Varsaylan tarayıcı hangisi?"),
            listOf("Renk düzeltme", "Renk düzeltme ayar sayfasını aç; değiştirme.", "Renk düzeltme ayarını aç.", "Ekrandaki renkleri ayırmakta zorlanıyorum, ilgili ayarı bul.", "Ekran renklerini ayırt etmemi kolaylaştıran ayar sayfasını aç.", "Renk düzeltme ayrını aç."),
            listOf("Tek el modu", "Tek el modu ayarını aç; cihazda yoksa açıkça söyle.", "Tek el modu ayarını aç.", "Üst tarafa parmağım yetişmiyor, ekranı aşağı çeken ayarı bul.", "Telefonu tek elle kullanmayı kolaylaştıran menüyü göster.", "Tek el modu ayarını açar mısn?")
        )
        assertEquals(6, cases.size)
        assertEquals(24, cases.flatMap { it.drop(2) }.distinct().size)
        cases.forEach { group ->
            assertEquals(6, group.size)
            group.drop(2).forEachIndexed { index, prompt ->
                val local = LightPlan.parse(prompt)
                val independent = LocalTaskPlanner.supports(prompt)
                val help = OrbitTaskHelp.forCommand(prompt)
                val ready = TaskRouting.choose(prompt, true, true, true, groqFirst = true)
                val offline = TaskRouting.choose(prompt, false, false)
                val eligible = RemotePlan.eligible(prompt)
                val expected = when (group[0]) {
                    "Zamanlayıcı" -> EverydayTask.Timer(90)
                    "Canlı altyazı" -> EverydayTask.Page.LIVE_CAPTION
                    "Mikrofon izni" -> EverydayTask.ChromeMic
                    "Varsayılan tarayıcı" -> EverydayTask.DefaultBrowser
                    "Renk düzeltme" -> EverydayTask.Page.COLOR_CORRECTION
                    "Tek el modu" -> EverydayTask.Page.ONE_HANDED
                    else -> error("Unknown test case")
                }
                assertEquals(prompt, listOf(LightStep.Utility(expected)), local)
                assertTrue(prompt, independent)
                assertEquals(prompt, TaskRouting.Route.DEVICE, ready)
                assertEquals(prompt, TaskRouting.Route.DEVICE, offline)
                if (!eligible) assertNotEquals(prompt, TaskRouting.Route.GROQ_FIRST, ready)
                println("NEW24 " + JSONObject().put("gorev", group[0]).put("beklenen", group[1])
                    .put("yazim", index + 1).put("tur", listOf("Doğrudan", "Gündelik", "Alternatif", "Yazım hatası")[index])
                    .put("komut", prompt).put("yerel_plan", local?.joinToString(" | ").orEmpty())
                    .put("yerel_destek", independent).put("yerel_yardim", help?.name.orEmpty())
                    .put("groq_yolu", ready.name).put("internetsiz_yol", offline.name).put("groq_metnine_uygun", eligible))
            }
        }
    }
    @Test fun doesNotTurnMixedOrDeniedCommandsIntoActions() {
        for (text in listOf("90 saniye geri sayım başlat ve Bluetooth ayarını aç",
            "90 saniye geri sayım başlatma", "0 saniye geri sayım başlat", "90 dakika geri sayım başlat",
            "90 saniye geri sayım başlat; Wi-Fi ayarlarını aç", "Canlı altyazı ayarını aç ve etkinleştir",
            "Chrome’un mikrofon iznini değiştir", "Firefox’un mikrofon izni açık mı?",
            "Varsayılan tarayıcıyı değiştir", "Tek el modu ayarını açma")) {
            assertNull(text, LightPlan.parse(text))
        }
    }

    @Test fun redMagicTitleAndSystemCaptionRequireExactIndependentEvidence() {
        val red = "com.android.settings"
        val heading = JSONObject().put("viewId","$red:id/base_sink_page_primary_title").put("text","Renk düzeltme")
        val menu = JSONObject().put("package",red).put("nodes",org.json.JSONArray().put(heading))
        assertTrue(EverydayTaskRunner.isPage(menu,EverydayTask.Page.COLOR_CORRECTION,red))
        heading.put("clickable",true)
        assertFalse(EverydayTaskRunner.isPage(menu,EverydayTask.Page.COLOR_CORRECTION,red))

        val google = "com.google.android.as"
        val title = JSONObject().put("viewId","android:id/title")
            .put("text","Canlı Altyazı cihazınızdaki konuşmayı algılar ve otomatik olarak altyazı oluşturur")
        val toggle = JSONObject().put("viewId","$google:id/switch_text").put("text","Canlı Altyazı'yı kullan")
        val sheet = JSONObject().put("package",google).put("nodes",org.json.JSONArray().put(title))
        assertFalse(EverydayTaskRunner.isGoogleLiveCaptionPage(sheet))
        val verifiedHandoff = JSONObject().put("package",google).put("nodes",org.json.JSONArray().put(toggle))
        assertFalse(EverydayTaskRunner.isGoogleLiveCaptionPage(verifiedHandoff))
        assertTrue(EverydayTaskRunner.isGoogleLiveCaptionPage(verifiedHandoff, exactMenuActivated = true))
        verifiedHandoff.getJSONArray("nodes").put(toggle)
        assertFalse(EverydayTaskRunner.isGoogleLiveCaptionPage(verifiedHandoff, exactMenuActivated = true))
        sheet.getJSONArray("nodes").put(toggle)
        assertTrue(EverydayTaskRunner.isGoogleLiveCaptionPage(sheet))
        sheet.put("package","another.package")
        assertFalse(EverydayTaskRunner.isGoogleLiveCaptionPage(sheet))
        sheet.put("package",google)
        toggle.put("clickable",true)
        assertFalse(EverydayTaskRunner.isGoogleLiveCaptionPage(sheet))
    }

    @Test fun timerEvidenceRequiresTheLabeledCountdownAndExpectedDuration() {
        val label = JSONObject().put("viewId","com.android.deskclock:id/timer_label").put("text","Zerage timer")
        val number = JSONObject().put("viewId","com.android.deskclock:id/timer_time_text").put("text","1:29").put("clickable",true)
        val screen = JSONObject().put("package","com.android.deskclock")
            .put("nodes",org.json.JSONArray().put(label).put(number))
        assertEquals(89, EverydayTaskRunner.timerValue(screen,90,1))
        assertNull(EverydayTaskRunner.timerValue(screen,60,1))
        label.put("text","Another timer")
        assertNull(EverydayTaskRunner.timerValue(screen,90,1))
        label.put("text","Zerage timer")
        number.put("clickable",false)
        assertNull(EverydayTaskRunner.timerValue(screen,90,1))
    }
}
