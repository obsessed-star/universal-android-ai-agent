package com.universal.agent

import android.app.UiAutomation
import android.os.Bundle
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.*
import com.universal.agent.routine.*
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.TaskRunStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Requires separate, explicit operator opt-in. Never changes access mode or approves a prompt. */
@RunWith(AndroidJUnit4::class)
class RoutineDeviceTest {
    @Test fun observedRun() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("liveDaily") == "record-and-collect-free")
        val requireComplete = args.getString("requireComplete") == "true"
        val i = InstrumentationRegistry.getInstrumentation()
        val ctx = i.targetContext
        androidx.test.uiautomator.Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        i.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        fun emit(key: String, value: String) = i.sendStatus(2, Bundle().apply { putString(key,value) })
        fun waitFor(ms: Long, condition: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime()+ms
            while (!condition()) {
                check(SystemClock.elapsedRealtime() < deadline) { "Timeout" }
                Thread.sleep(150)
            }
        }

        if (args.getString("repairOrbitAccessibility") == "approved" && AgentAccessibilityService.instance == null) {
            // Operator-authorized rebind via Android's own Settings UI. No shell permission writes.
            val device=androidx.test.uiautomator.UiDevice.getInstance(i)
            ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            val title=androidx.test.uiautomator.By.pkg("com.android.settings").text("Orbit • Telefon kontrolü")
            repeat(6) {
                if (!device.hasObject(title)) {
                    check(device.currentPackageName=="com.android.settings") { "Unexpected app in settings" }
                    device.swipe(device.displayWidth/2,device.displayHeight*83/100,device.displayWidth/2,device.displayHeight*28/100,35)
                    Thread.sleep(300)
                }
            }
            checkNotNull(device.wait(androidx.test.uiautomator.Until.findObject(title),5500)) { "Orbit service setting not found" }.click()
            val label=androidx.test.uiautomator.By.pkg("com.android.settings").text("Orbit • Telefon kontrolü özelliğini kullan")
            val mainSwitch=androidx.test.uiautomator.By.pkg("com.android.settings").res("com.android.settings:id/switch_widget")
            checkNotNull(device.wait(androidx.test.uiautomator.Until.findObject(label),5000))
            val state=checkNotNull(device.findObject(mainSwitch))
            if(state.isChecked) {
                checkNotNull(device.findObject(label)).click()
                checkNotNull(device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.pkg("com.android.settings").text("Orbit • Telefon kontrolü kapatılsın mı?")),5000))
                checkNotNull(device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.pkg("com.android.settings").text("KAPAT")),5000)).click()
            }
            checkNotNull(device.wait(androidx.test.uiautomator.Until.findObject(label),5000)).click()
            checkNotNull(device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.pkg("com.android.settings").textStartsWith("Orbit • Telefon kontrolü hizmetinin")),5000))

            val allow=androidx.test.uiautomator.By.pkg("com.android.settings")
                .text(java.util.regex.Pattern.compile("(?iu)^(İzin ver|Allow)$"))
            repeat(5) {
                if(!device.hasObject(allow)) {
                    val panel=checkNotNull(device.findObject(androidx.test.uiautomator.By.pkg("com.android.settings").scrollable(true))) {
                        "Orbit consent dialog did not expose a scroll area"
                    }.visibleBounds
                    device.swipe(panel.centerX(),panel.top+panel.height()*8/10,panel.centerX(),panel.top+panel.height()*2/10,40)
                }
            }
            checkNotNull(device.wait(androidx.test.uiautomator.Until.findObject(allow),5000)) { "Orbit consent button missing" }.click()
            waitFor(15_000) { AgentAccessibilityService.instance != null }
            emit("repair","ORBIT_BOUND")
            val game=checkNotNull(ctx.packageManager.getLaunchIntentForPackage(RewardPipeline.PACKAGE))
            game.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(game)
            waitFor(20_000) { AgentAccessibilityService.instance?.foregroundPackage()==RewardPipeline.PACKAGE }
        }

        waitFor(18000) { AgentAccessibilityService.instance != null }
        val service = checkNotNull(AgentAccessibilityService.instance)
        val settings = SecureSettings(ctx)
        val previous = RoutineFiles.recording(ctx)
        val calls = settings.requests
        val store = TaskRunStore(ctx)
        val prior = store.recent().firstOrNull()?.optString("runId")
        val existing = RoutineFiles.directory(ctx).listFiles().orEmpty().toSet()
        val seconds = args.getString("seconds")?.toLongOrNull()?.coerceIn(15,540) ?: 90
        check(settings.setupDone && !AgentState.running.value)
        if (args.getString("requireLobbyStart") == "true") {
            val confirmed = kotlinx.coroutines.runBlocking {
                var previousWindow:Int? = null
                repeat(4) {
                    check(service.unlocked() && service.foregroundPackage()==RewardPipeline.PACKAGE)
                    val frame=runCatching { service.observe(forceVisual=true) }.getOrNull()
                    val window=frame?.takeIf(RewardArrival::verifiedBenchmarkLobby)?.optInt("windowId",-1)
                        ?.takeIf { it >= 0 }
                    if(window!=null && window==previousWindow) return@runBlocking true
                    previousWindow=window
                }
                false
            }
            emit("lobbyStart", if (confirmed) "VERIFIED" else "UNVERIFIED")
            check(confirmed) { "Benchmark must start on two verified lobby frames; no actions were taken." }
        }
        var started = false
        try {
            i.runOnMainSync {
                check(service.unlocked() && service.foregroundPackage() == RewardPipeline.PACKAGE)
                RoutineFiles.setRecording(ctx,true)
                val goal=if(args.getString("markMailRead")=="true") DailyGoal.withMailRead else DailyGoal.text
                AgentController.start(ctx,goal,cloud=false,targetPackage=RewardPipeline.PACKAGE,
                    preferTextObservation=true,allowLocalRewards=true,requestLimit=0,timeoutMillis=seconds*1000)
                started = true
            }
            waitFor(seconds*1000+15000) { !AgentState.running.value && store.recent().firstOrNull()?.optString("runId") != prior }
            val report = store.recent().first()
            emit("live",report.toString())
            emit("state",AgentState.status.value.take(175))
            assertEquals(0,report.getInt("apiRequests"))
            assertEquals(calls,settings.requests)
            val file = RoutineFiles.directory(ctx).listFiles().orEmpty().single { it !in existing }
            emit("trace",file.name)
            val result = file.useLines { OfflineReplay.evaluate(it,RoutineFiles.load(ctx)) }
            emit("replay",result.toString())
            assertEquals(0,result.violations)
            assertEquals(0,result.changed)
            assertEquals(report.getInt("verifiedSteps"),result.receipts)
            val outcome = report.getString("result")
            if (outcome == "SUCCESS" || requireComplete) {
                val independentlyExhausted = result.result == "SUCCESS" &&
                    result.reconstructedLocalCatalog && result.reconstructedLobbyClear && result.reconstructedNestedClear &&
                    result.attempts > 0 && result.verified == result.attempts &&
                    !result.navigationUnconfirmed && result.interruptedAttempts == 0
                assertTrue("No independently verified receipt or exhausted reward catalog",
                    result.receipts > 0 || independentlyExhausted)
            }
            if (requireComplete) {
                assertEquals("Device run ended without full coverage: " + AgentState.status.value.take(175),
                    "SUCCESS", outcome)
                assertEquals("Replay must agree that the whole run completed", "SUCCESS", result.result)
            }
        } finally {
            if (started && AgentState.running.value) i.runOnMainSync { AgentController.stop() }
            RoutineFiles.setRecording(ctx,previous)
        }
    }

    @Test fun loadUpdatedJsonAndRestore() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(!RoutineFiles.imported(ctx) && !AgentState.running.value)
        val raw = ctx.assets.open("pipelines/mlbb-daily.json").bufferedReader().use { it.readText() }
        val baseline = RoutineFiles.load(ctx)
        try {
            val patch = JSONObject(raw).put("revision",baseline.revision+1)
            patch.getJSONArray("steps").getJSONObject(0).put("maxHits",2)
            RoutineFiles.importRaw(ctx,patch.toString())
            val updated = RoutineFiles.load(ctx)
            assertEquals(baseline.revision+1,updated.revision)
            assertEquals(2,updated.steps.first().maxHits)
            patch.getJSONArray("steps").getJSONObject(0).put("action","launch_app")
            assertTrue(runCatching { RoutineFiles.importRaw(ctx,patch.toString()) }.isFailure)
            assertEquals(updated.revision,RoutineFiles.load(ctx).revision)
        } finally { RoutineFiles.reset(ctx) }
        assertEquals(baseline.revision,RoutineFiles.load(ctx).revision)
    }
}
