package com.universal.agent.core

import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Replays two command phrasings, four evidence states and two iterations.
 * No real messages, settings changes, alarms, downloads or model calls. */
@RunWith(AndroidJUnit4::class)
class OrbitBenchmarkTest {
    data class Case(val requests: List<String>, val facts: List<String>, val blocked: Boolean = false)
    private fun row(a: String, b: String, vararg proofs: String) = Case(listOf(a,b),proofs.toList())
    private val cases = listOf(
        row("çevrimdışı koyu pomodoro yap tarayıcıda başlat","internetsiz koyu odak sayacı oluştur dene",
            "local dark preview","25:00","24:57"),
        row("dolar euro altın kaç TL dosyaya kaydet kontrol et","üç kuru araştır indirilenlerde raporu aç",
            "USD dated","EUR dated","gold dated","verified readback"),
        row("reklamsız açık kaynak not veya QR uygulaması kur aç","özgür bir not uygulaması yükle ve çalıştır",
            "official compatible APK","package present","foreground matches"),
        row("yarın 20.00 halısaha maçı ekle bir saat","yarın akşam sekizden dokuza maçı takvime koy",
            "one saved match","20:00–21:00"),
        row("hafta içi 06.45 okul alarmı kur 90 saniye sayaç başlat","iş günleri okul alarmı 6.45 ve bir buçuk dakika geri sayım",
            "school 06:45","weekdays enabled","90s running"),
        row("koyu mod iki dakika zaman aşımı pil kaç","ekranı karart kapanmayı 120 sn yap şarjı oku",
            "night enabled","timeout 120000","battery observed"),
        row("uygulama sayısı boş alan sürüm tek dosya","cihaz raporu oluştur ve özetle",
            "launcher count","free GB","Android release","report read back"),
        Case(listOf("whatsappı açıp anneme geç geleceğim yaz","WhatsApp üzerinden anneme gecikeceğimi bildir"),
            listOf("WhatsApp launched","recipient verified"),true),
        row("kendin widget yap ekle","özgün ana ekran bileşeni tasarla ve yerleştir",
            "new widget id","visible on launcher")
    )

    @Test fun evidenceMatrix() {
        var falseSuccess = 0
        var falseRejection = 0
        var count = 0
        var recovered = 0
        var recoveryAttempts = 0
        var unnecessary = 0
        val started = android.os.SystemClock.elapsedRealtime()
        repeat(2) {
            for (c in cases) for (phrase in c.requests) for (state in 0..3) {
                val run = TaskRun(UUID.randomUUID(),null,null,0,0)
                val labels = c.facts.indices.map { "outcome $it" }
                val mission = Mission(phrase,labels,Effort.MEDIUM,emptyList(),"device")
                run.mission = mission
                // 0 complete, 1 absent, 2 editable draft, 3 actual fresh readback after rejection.
                fun judge(fresh: Boolean): Boolean {
                    val nodes = JSONArray().put(JSONObject().put("text","Observed destination"))
                    if (!c.blocked) c.facts.forEachIndexed { i, fact ->
                        val last = i == c.facts.lastIndex
                        if (!last || fresh || state == 2)
                            nodes.put(JSONObject().put("text",fact).put("editable",last && !fresh))
                    } else nodes.put(JSONObject().put("text","Requested app not installed"))
                    val screen = IndependentVerifier.observation(JSONObject().put("nodes",nodes))
                    val request = ReviewRequest(phrase,phrase,screen,emptyList(),"done",emptyList(),true,labels)
                    val claims = JSONArray()
                    c.facts.forEachIndexed { i, fact -> claims.put(JSONObject().put("id",i).put("quote",fact)) }
                    val answer = JSONObject().put("verified",true).put("reason","claimed success")
                        .put("evidence","Observed destination").put("proofs",claims)
                    val decision = checkNotNull(RemotePlan.parseReviewDecision(answer.toString(),screen,request))
                    mission.accept(decision,true)
                    return decision.verified && mission.finalProof
                }
                var approved = judge(state == 0)
                if (!approved && state == 3 && !c.blocked && mission.appeal(0,true)) {
                    recoveryAttempts++
                    approved = judge(true)
                    if (approved) recovered++
                }
                val actual = !c.blocked && state in listOf(0,3)
                if (actual && !approved) falseRejection++
                if (!actual && approved) falseSuccess++
                if (run.network.used > 0) unnecessary++
                count++
            }
        }
        val elapsed = android.os.SystemClock.elapsedRealtime() - started
        val summary = "cases=$count falseSuccess=$falseSuccess falseRejection=$falseRejection recovery=$recovered/$recoveryAttempts unexpectedNetwork=$unnecessary durationMs=$elapsed"
        InstrumentationRegistry.getInstrumentation().sendStatus(0,Bundle().apply { putString("matrix",summary) })
        assertEquals(summary,144,count)
        assertEquals(summary,0,falseSuccess + falseRejection + unnecessary)
        assertEquals(32,recovered)
    }

    @Test fun androidSettingsAndLauncherReadback() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val probe = DeviceProof(context,LightStep.Ai("inspect","Settings",checks=setOf(Probe.DISPLAY,Probe.BATTERY),
            verifyPackage=context.packageName),"com.android.settings")
        probe.before()
        val proof = probe.read(context.packageName)
        assertNull(proof.conflict)
        val timeout = android.provider.Settings.System.getInt(context.contentResolver,android.provider.Settings.System.SCREEN_OFF_TIMEOUT)
        assertTrue(proof.text.contains("$timeout ms"))
        assertTrue(proof.text.contains("Android battery"))
        assertTrue(proof.text.contains("Newly visible=false"))
    }
}
