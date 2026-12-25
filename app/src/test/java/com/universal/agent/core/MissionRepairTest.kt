package com.universal.agent.core

import org.junit.Assert.*
import org.junit.Test

class MissionRepairTest {
    private fun mission(goal: String, mode: String = "ON_DEMAND", live: Boolean = false) =
        Mission.parse(goal, """{"researchMode":"$mode","requiresLiveSources":$live}""", "")

    @Test fun localRestrictionSurvivesConflictingAnalysisAndRecovery() {
        for (goal in listOf("İnternetten bakma", "WEBDEN arama", "web’den arama", "internete girmeden", "Do not search the web", "no online lookup")) {
            val m = mission(goal,"TECHNICAL",true)
            assertFalse(goal, m.allowWeb || m.requiresLiveSources || m.researchFirst)
            assertFalse(m.researchOnFailure(Diagnosis(Obstacle.STRATEGY,"",true)))
            assertFalse(m.admissible(listOf(LightStep.Web("q"))))
            assertTrue(m.admissible(listOf(LightStep.Ai("read local item"))))
        }
    }

    @Test fun demandIsSeparateFromLiveSourceRequirement() {
        assertFalse(mission("read label").researchFirst)
        assertTrue(mission("unknown operation","TECHNICAL").researchFirst)
        val live = mission("price","TECHNICAL",true)
        assertTrue(live.requiresLiveSources)
        assertFalse(live.researchFirst)
        assertFalse(mission("site that works offline").researchFirst)
        assertTrue(mission("internetsiz çalışan uygulama yap").allowWeb)
        assertFalse(mission("local only","PROHIBITED").allowWeb)
    }

    @Test fun offlineArtifactDescriptionDoesNotProhibitResearch() {
        val tr = mission("internet olmadan calisan koyu temali pomodoro yap", "PROHIBITED")
        assertTrue(tr.allowWeb)
        assertEquals(ResearchMode.ON_DEMAND, tr.researchMode)
        assertTrue(mission("build a timer that works offline", "PROHIBITED").allowWeb)
        assertFalse(mission("internetten bakma, internet olmadan calisan pomodoro yap", "ON_DEMAND").allowWeb)
    }

    @Test fun failureResearchNeedsTechnicalEvidence() {
        val m = mission("test")
        assertFalse(m.researchOnFailure(null))
        assertFalse(m.researchOnFailure(Diagnosis(Obstacle.TEXT,"",true)))
        assertFalse(m.researchOnFailure(Diagnosis(Obstacle.LIMITATION,"")))
        assertTrue(m.researchOnFailure(Diagnosis(Obstacle.LIMITATION,"",true)))
    }

    @Test fun blockerNeedsCurrentUiEvidenceAndExplicitClassification() {
        val raw = """{"kind":"PREREQUISITE","confirmedAbsent":true,"absenceQuote":"No matches"}"""
        fun blocked(s: String, screen: String) = Diagnosis.parse(s,Obstacle.PREREQUISITE,screen).terminal
        assertFalse(blocked(raw,"Recent Downloads: No matches"))
        assertFalse(blocked(raw,"Visible UI labels: Other"))
        assertFalse(blocked(raw.replace("No matches","Other"),"Visible UI labels: Other"))
        assertTrue(blocked(raw.replace("No matches","Sonuç bulunamadı"),"Visible UI labels: Sonuç bulunamadı"))
        assertFalse(blocked(raw.replace("PREREQUISITE","wrong"),"Visible UI labels: No matches"))
        assertTrue(blocked(raw,"Visible UI labels: No matches"))
    }

    private val patch = LightStep.Ai("repair")
    private val first = LightStep.Document("one.txt","compose")
    private val second = LightStep.Ai("continue")
    private val pending = listOf(first,second)

    @Test fun repairPreservesQueueAndMergesEchoedPrefix() {
        val expected = listOf(patch,first,second)
        for (n in 0..2) assertEquals(expected, PlanDependencies.repair(listOf(patch)+pending.take(n),pending))
    }

    @Test fun ambiguousRepairsNeedFreshPlan() {
        assertNull(PlanDependencies.repair(emptyList(),pending))
        assertNull(PlanDependencies.repair(pending,pending))
        assertNull(PlanDependencies.repair(listOf(patch,second),pending))
        assertNull(PlanDependencies.repair(listOf(first,patch),pending))
    }

    @Test fun completedWriteStillBlocksCombinedPlan() {
        val task = mission("create and review")
        task.completedWrites.add(first)
        assertFalse(task.admissible(PlanDependencies.repair(listOf(patch), pending)!!))
    }

    @Test fun transitionsOnlyProvideContextForAppeal() {
        fun ui(text: String, window: Int = 1) = org.json.JSONObject(
            """{"package":"org.example","windowId":$window,"nodes":[{"text":"$text"},{"text":"draft","editable":true}]}""")
        val trace = ScreenReviewTrace()
        val result = org.json.JSONObject("""{"ok":true}""")
        trace.record("tap",org.json.JSONObject(),result,ui("before"),ui("initial"))
        trace.record("tap",org.json.JSONObject(),result,ui("initial"),ui("after"))
        assertTrue(trace.hasTransitions())
        assertFalse(trace.snapshot().joinToString().contains("initial"))
        val appeal = trace.snapshot(true)
        assertTrue(appeal[0].contains("visible [initial]"))
        assertTrue(appeal[1].contains("visible [after]"))
        assertFalse(appeal.joinToString().contains("draft"))
        val other = ScreenReviewTrace()
        other.record("tap",org.json.JSONObject(),result,ui("before"),ui("after",2))
        assertFalse(other.hasTransitions())
    }

    private fun review(values: String, approved: Boolean = true) =
        RemotePlan.parseReviewDecision("""{"verified":$approved,"reason":"check","evidence":"Done","readings":$values}""",
            "Done\nA 12 kg\nB 17 kg")

    @Test fun verifiedReadingsReplaceIncompleteReportInRequestedOrder() {
        val r = review("""["B 17 kg","A 12 kg"]""")!!
        assertTrue(r.verified)
        assertEquals("B 17 kg · A 12 kg",r.report("Done"))
        assertEquals("Done", review("[]")!!.report("Done"))
    }

    @Test fun inventedMalformedOrRejectedReadingsNeverBecomeAnswers() {
        for (values in listOf("""["A 12 kg","B 19 kg"]""","""["7 kg"]""","""[""]""","""[17]""","""{"value":"A 12 kg"}""")) {
            assertFalse(review(values)?.verified == true)
        }
        assertEquals("check", review("""["A 12 kg"]""",false)!!.report("Done"))
    }
}
