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
        i.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        fun emit(key: String, value: String) = i.sendStatus(2, Bundle().apply { putString(key,value) })
        fun waitFor(ms: Long, condition: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime()+ms
            while (!condition()) {
                check(SystemClock.elapsedRealtime() < deadline) { "Timeout" }
                Thread.sleep(150)
            }
        }
        waitFor(18000) { AgentAccessibilityService.instance != null }
        val service = checkNotNull(AgentAccessibilityService.instance)
        val settings = SecureSettings(ctx)
        val previous = RoutineFiles.recording(ctx)
        val calls = settings.requests
        val store = TaskRunStore(ctx)
        val prior = store.recent().firstOrNull()?.optString("runId")
        val existing = RoutineFiles.directory(ctx).listFiles().orEmpty().toSet()
        val seconds = args.getString("seconds")?.toLongOrNull()?.coerceIn(15,360) ?: 90
        check(settings.setupDone && !AgentState.running.value)
        var started = false
        try {
            i.runOnMainSync {
                check(service.unlocked() && service.foregroundPackage() == RewardPipeline.PACKAGE)
                RoutineFiles.setRecording(ctx,true)
                AgentController.start(ctx,DailyGoal.text,cloud=false,targetPackage=RewardPipeline.PACKAGE,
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
                assertTrue("No independently verified reward receipt", result.receipts > 0)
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
