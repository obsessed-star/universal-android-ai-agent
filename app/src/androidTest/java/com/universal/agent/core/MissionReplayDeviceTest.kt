package com.universal.agent.core

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Deterministic A/B replay of the completion gate, independent of network and model quotas.
 * The legacy gate gets the same response without a requirement list. Not an end-to-end AI benchmark. */
@RunWith(AndroidJUnit4::class)
class MissionReplayDeviceTest {
    @Test fun launcherCanInflateGeneratedViews() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val design = checkNotNull(PanelDesign.parse(JSONObject("""{"background":"#172B38","rows":[{"text":"Hello","color":"#FFFFFF"},{"format":"EEE HH:mm","color":"#DD66FF"}]}""")))
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val result = design.render(context).apply(context,android.widget.FrameLayout(context)) as android.view.ViewGroup
            assertEquals(2,result.childCount)
            assertEquals("Hello",(result.getChildAt(0) as android.widget.TextView).text)
            assertTrue(result.getChildAt(1) is android.widget.TextClock)
        }
        assertFalse(GeneratedPanel.pinned(context,UUID.randomUUID().toString()))
    }

    @Test fun generateAndReadBackAnIsolatedDocument() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val planner = RemotePlan()
        val file = "test-${UUID.randomUUID()}.html"
        val json = """{"steps":[{"type":"document","filename":"$file","goal":"display text"},{"type":"ai","app":"Browser","goal":"verify content"}]}"""
        val plan = planner.parseCandidate("create a page",json)
        assertEquals(planner.planError,2,plan?.size)
        assertNull(planner.parseCandidate("create a page",json.replace(file,"../x.html")))
        assertTrue(planner.planError.contains("document"))
        kotlinx.coroutines.runBlocking {
            val html = "<!doctype html><title>T</title><p>İçerik ✓</p>"
            val saved = GeneratedDocument.publish(context,file,html)
            try {
                assertEquals(html,saved.checkCurrent(context).body)
                val url = checkNotNull(saved.url)
                assertTrue(url.startsWith("http://127.0.0.1:"))
                assertEquals(html, java.net.URL(url).readText())
                val second = GeneratedDocument.publish(context,file,html + " second")
                try {
                    assertNotEquals(saved.name, second.name)
                    assertNotEquals(url,second.url)
                    assertEquals(html + " second",java.net.URL(checkNotNull(second.url)).readText())
                    assertEquals(html,java.net.URL(url).readText())
                } finally {
                    context.contentResolver.delete(second.uri,null,null)
                }
            } finally {
                context.contentResolver.delete(saved.uri,null,null)
                LocalStaticServer.stop()
            }
        }
    }

    @Test fun compareOneHundredWorkflowFreeOutcomes() {
        val tasks = listOf(
            "Calendar event saved" to "Dentist 15:00", "Alarm enabled" to "07:45 weekdays",
            "Countdown running" to "02:00", "Calculator result" to "920",
            "Widget on home" to "Istanbul digital clock", "Saved note" to "Lecture outline",
            "Dark mode" to "Enabled", "Open folder" to "Downloads",
            "Offline map" to "Samsun", "Display size" to "Large",
            "Calendar date" to "Friday", "Stopwatch" to "Paused",
            "Document exported" to "report.pdf", "Bookmark saved" to "Course",
            "Language selected" to "Turkish", "Caption size" to "Small",
            "Reminder added" to "Read at 20:00", "New contact draft" to "Test User",
            "App search" to "Weather", "Photo album" to "Travel"
        )
        var legacyFalse = 0
        var falseSuccess = 0
        var falseRejection = 0
        var cases = 0
        for ((goal, value) in tasks) for (variant in 0..4) {
            val run = TaskRun(UUID.randomUUID(), null, "offline-replay", 0, 0)
            run.workflowsEnabled = false
            val mission = Mission("$goal $value", listOf(goal,value), Effort.MEDIUM, emptyList(), "device")
            run.mission = mission
            val earlier = variant == 1
            val complete = variant < 2
            val nodes = JSONArray()
            if (!earlier) nodes.put(JSONObject().put("text",goal))
            if (complete) nodes.put(JSONObject().put("text",value))
            if (variant == 3) nodes.put(JSONObject().put("text",value).put("editable",true))
            if (variant == 4) nodes.put(JSONObject().put("text",value).put("password",true))
            val facts = IndependentVerifier.observation(JSONObject().put("nodes",nodes))
            val req = ReviewRequest(mission.command,"Inspect result",facts,emptyList(),"done",
                listOf("Would like $value"),true,mission.criteria,if (earlier) listOf(goal) else emptyList())
            val proofs = JSONArray().put(JSONObject().put("id",0).put("quote",goal))
            if (variant != 2) proofs.put(JSONObject().put("id",1).put("quote",value))
            val reply = JSONObject().put("verified",true).put("reason","Result exists")
                .put("evidence",if (earlier) value else goal).put("proofs",proofs).toString()
            val old = checkNotNull(RemotePlan.parseReviewDecision(reply,facts))
            val current = checkNotNull(RemotePlan.parseReviewDecision(reply,facts,req))
            mission.accept(current,true)
            if (old.verified && !complete) legacyFalse++
            if (mission.finalProof && !complete) falseSuccess++
            if (!mission.finalProof && complete) falseRejection++
            cases++
        }
        val summary = "cases=$cases legacyFalse=$legacyFalse falseSuccess=$falseSuccess falseRejection=$falseRejection"
        InstrumentationRegistry.getInstrumentation().sendStatus(0, android.os.Bundle().apply { putString("replay",summary) })
        assertEquals(summary,100,cases)
        assertEquals(summary,0,falseSuccess)
        assertEquals(summary,0,falseRejection)
    }
}
