package com.universal.agent

import android.app.UiAutomation
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.core.AgentController
import com.universal.agent.core.AgentState
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.TaskRunStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Only for a disposable AOSP emulator; verify physical-style confirmation and actual setting values. */
@RunWith(AndroidJUnit4::class)
class AdjustmentBehaviorDeviceTest {
    @Test fun adjustsOnlyTheRequestedSettingAfterApproval() {
        val i = InstrumentationRegistry.getInstrumentation()
        val ctx = i.targetContext
        assumeTrue(Build.MODEL.startsWith("Android SDK") && Build.HARDWARE in setOf("ranchu","goldfish")
            && InstrumentationRegistry.getArguments().getString("orbitDisposable") == "yes")
        val cases = InstrumentationRegistry.getArguments().getString("adjustments")?.split(",")?.toSet()
            ?: setOf("media","max","ring","brightness","deny")
        val settings = SecureSettings(ctx)
        assumeTrue(!settings.plannerReady && !settings.agentReady)
        val setupBefore = settings.setupDone
        val requestCount = settings.requests
        val store = TaskRunStore(ctx)
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val ui = UiDevice.getInstance(i)
        val audio = ctx.getSystemService(AudioManager::class.java)
        val media = AudioManager.STREAM_MUSIC
        val ring = AudioManager.STREAM_RING
        val originalMedia = audio.getStreamVolume(media)
        val originalRing = audio.getStreamVolume(ring)
        fun level(stream: Int) = audio.getStreamVolume(stream)
        fun brightness() = Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1)
        val failed = mutableListOf<String>()
        fun waitUntil(ms: Long, predicate: () -> Boolean): Boolean {
            val end = SystemClock.elapsedRealtime() + ms
            do {
                if (predicate()) return true
                SystemClock.sleep(100)
            } while (SystemClock.elapsedRealtime() < end)
            return false
        }
        fun runCase(tag: String, phrase: String, reading: () -> Int, other: () -> Int, promptLabel: String,
                    expected: (Int, Int) -> Boolean, approve: Boolean = true) {
            if (tag !in cases) return
            ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            val input = checkNotNull(ui.wait(Until.findObject(By.pkg(ctx.packageName).clazz("android.widget.EditText")), 9000))
            input.text = phrase
            val field = By.pkg(ctx.packageName).clazz("android.widget.EditText").text(phrase)
            assertTrue("Typed command did not reach the field: $tag", ui.wait(Until.hasObject(field), 5_000))
            ui.waitForIdle(800)
            val old = store.recent().firstOrNull()?.optString("runId")
            val before = reading(); val otherBefore = other()
            checkNotNull(ui.wait(Until.findObject(By.desc("Start task").enabled(true)), 5000)).click()
            fun recent() = store.recent().firstOrNull()?.takeIf { it.optString("runId") != old }
            val button = By.text(if (approve) "Approve action" else "Reject and stop")
            var prompt: UiObject2? = null
            waitUntil(14_000) {
                prompt = ui.findObject(button)
                prompt != null || recent() != null
            }
            val seen = prompt != null && ui.hasObject(By.textContains(promptLabel))
            val unchanged = reading() == before && other() == otherBefore
            if (seen && unchanged) prompt?.click()
            val finished = waitUntil(14000) { !AgentState.running.value && store.recent().firstOrNull()?.optString("runId") != old }
            val record = recent()
            val after = reading()
            val result = record?.optString("result") ?: "NO_NEW_RUN"
            val pass = seen && unchanged && finished && expected(before,after) && other() == otherBefore &&
                record?.optInt("apiRequests", -1) == 0 && settings.requests == requestCount &&
                (if (approve) result == "SUCCESS" else result != "SUCCESS")
            i.sendStatus(2, Bundle().apply { putString("adjust", JSONObject().put("case",tag).put("phrase",phrase)
                .put("approval",seen).put("unchangedBeforeApproval",unchanged).put("finished",finished)
                .put("before",before).put("after",after).put("otherUnchanged",other() == otherBefore)
                .put("result",result).put("status",AgentState.status.value.take(180)).put("passed",pass).toString()) })
            if (!pass) failed += tag
            if (AgentState.running.value) i.runOnMainSync { AgentController.stop() }
        }
        try {
            settings.setupDone = true
            ui.wakeUp()
            AospAccessibilityTestSetup.connect(ctx, ui)
            audio.setStreamVolume(media, 3.coerceAtMost(audio.getStreamMaxVolume(media)-1), 0)
            runCase("media","Telefonun sesini bir tık yükselt", {level(media)}, {level(ring)}, "Media volume", { b,a -> a == b+1 })
            runCase("deny","Fulle sesi", {level(media)}, {level(ring)}, "Media volume", { b,a -> a == b }, approve = false)
            runCase("max","Ses fulle", {level(media)}, {level(ring)}, "Media volume", { b,a -> a > b && a == audio.getStreamMaxVolume(media) })
            runCase("ring","Zil sesini bir kademe artır", {level(ring)}, {level(media)}, "Ring volume", { b,a -> a == b+1 })
            runCase("brightness","Ekran parlaklığını biraz yükseltir misin?", ::brightness, {level(media)},
                "Screen brightness", { b,a -> b >= 0 && a > b })
            assertTrue("Failed settings: $failed", failed.isEmpty())
        } finally {
            if (AgentState.running.value) i.runOnMainSync { AgentController.stop() }
            audio.setStreamVolume(media, originalMedia, 0)
            if (level(ring) != originalRing) audio.setStreamVolume(ring, originalRing, 0)
            settings.setupDone = setupBefore
        }
    }
}
