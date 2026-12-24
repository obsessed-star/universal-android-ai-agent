package com.universal.agent
import android.app.UiAutomation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.*
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.TaskRunStore
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject

@RunWith(AndroidJUnit4::class)
class PhysicalGroqNoSendPreflightTest {
    @Test fun syntheticRotationQuestion() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val ctx = instrument.targetContext
        assumeTrue(android.os.Build.MODEL == "NX799J" && InstrumentationRegistry.getArguments().getString("study") == "orbit-own-redmagic-preflight")
        val cfg = SecureSettings(ctx)
        assertTrue("Groq text-only mode and key must already be configured",cfg.groqTextReady)
        assertFalse("Cloud screen mode remains disabled",cfg.cloudConsent)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val device=UiDevice.getInstance(instrument)
        Configurator.getInstance().waitForIdleTimeout=450L
        fun awaitState(label:String,test:()->Boolean) {
            val until=SystemClock.elapsedRealtime()+9500
            while(!test()) { check(SystemClock.elapsedRealtime()<until) { label }; SystemClock.sleep(130) }
        }
        check(AgentAccessibilityService.instance != null) { "Zerage accessibility service is not already bound; no permissions were changed." }
        awaitState("Binding") { AgentAccessibilityService.instance != null }
        ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        val goal="Telefonu çevirdiğimde ekran kendi kendine döner mi?"
        val field=device.wait(Until.findObject(By.pkg(ctx.packageName).clazz("android.widget.EditText")),5000)
        assertNotNull("Zerage task field",field)
        val old=field!!.text.orEmpty()
        check(old.isBlank() || old in setOf("Hafiza ayarini ac hele","Hafıza ayarını aç hele.",goal,"Telefon saati kendiliginden mi ayarlaniyor?")) { "Existing user draft was left alone" }
        assertEquals(TaskRouting.Route.GROQ_FIRST,TaskRouting.choose(goal,true,false,true,true))
        val store=TaskRunStore(ctx); val before=store.recent().firstOrNull()?.optString("runId")
        val calls=cfg.requests
        field.text=goal
        awaitState("Fresh typed command") { device.findObject(By.pkg(ctx.packageName).clazz("android.widget.EditText"))?.text == goal }
        val send=device.wait(Until.findObject(By.desc("Görevi başlat").enabled(true)),5000)
        assertNotNull("Task start button",send)
        try {
            send!!.click()
            val body=device.wait(Until.findObject(By.pkg(ctx.packageName).text(java.util.regex.Pattern.compile("(?s).*" + java.util.regex.Pattern.quote(RemotePlan.GROQ_MODEL) + ".*Ekran paylaşılmaz.*" + java.util.regex.Pattern.quote(goal) + ".*"))),9000)
            val sameText = body?.text?.contains(goal)==true
            val saysNoScreens = body?.text?.contains("Ekran paylaşılmaz")==true
            instrument.sendStatus(2,Bundle().apply { putString("groqPreflight",JSONObject().put("panelFound",body!=null)
                .put("matchesTest",sameText).put("noScreens",saysNoScreens).put("running",AgentState.running.value)
                .put("safeTestStatus",AgentState.status.value.take(210)).toString()) })
            check(sameText && saysNoScreens) { "No verified text-only consent screen" }
            val cancel = checkNotNull(device.wait(Until.findObject(By.pkg(ctx.packageName).text("Vazge"+0xE7.toChar())),4500))
            cancel.click()
            assertEquals(calls,cfg.requests)
            instrument.sendStatus(2,Bundle().apply { putString("physicalPreflight","verified text-only approval and canceled; requests delta=0") })
        } finally {
            if(AgentState.running.value) instrument.runOnMainSync { AgentController.stop() }
        }
    }
}