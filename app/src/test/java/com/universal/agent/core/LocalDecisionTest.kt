package com.universal.agent.core

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LocalDecisionTest {
    private fun screen(label: String, state: Boolean? = null, window: Int = 1,
                       pkg: String = "example", id: String = "a", privateField: Boolean = false) =
        JSONObject().put("package",pkg).put("windowId",window).put("nodes",JSONArray().put(
            JSONObject().put("id",id).put("text",label).put("viewId","example:id/item")
                .put("checkable",state != null).put("checked",state)
                .put("editable",privateField).put("password",privateField)))

    private val target = JSONObject().put("id","a")
    private val ok = JSONObject().put("ok",true)
    private fun trace(before: JSONObject, after: JSONObject, result: JSONObject = ok) =
        ScreenReviewTrace().apply { record("tap",target,result,before,after) }
    private fun task() = Mission.parse("Example","", "")

    @Test fun exactSwitchChangeIsProtectedBeforeAnotherTap() {
        for (value in listOf(true,false)) {
            val before = screen("A",!value)
            val after = screen("A",value)
            val t = trace(before,after)
            assertTrue(t.hasLiveEffect(after))
            assertTrue(t.wouldUndo("item",after))
            assertTrue(t.wouldUndo("a",after))
            assertFalse(t.wouldUndo("a",before))
            assertFalse(t.hasLiveEffect(before))
            assertFalse(t.wouldUndo("a",screen("B",value)))
            assertFalse(t.wouldUndo("a",screen("A",value,window=2)))
            assertFalse(t.wouldUndo("a",screen("A",value,pkg="other")))
            assertFalse(t.wouldUndo("b",screen("A",value,id="b")))
        }
    }

    @Test fun repeatedNonSwitchActionsRemainAvailable() {
        val before = screen("4")
        val after = screen("5")
        val t = trace(before,after)
        assertTrue(t.hasLiveEffect(after))
        assertFalse(t.wouldUndo("a",after))
        assertFalse(t.hasLiveEffect(before))
        assertFalse(t.hasLiveEffect(screen("different")))
        t.record("tap",target,ok,after,after)
        assertFalse(t.hasLiveEffect(after))
    }

    @Test fun failedPrivateOrCrossWindowChangesDoNotTriggerReview() {
        val before = screen("a",false)
        val after = screen("a",true)
        assertFalse(trace(before,after,JSONObject().put("ok",false)).hasLiveEffect(after))
        for (s in listOf(screen("a",true,window=3),screen("a",true,pkg="b"))) {
            assertFalse(trace(before,s).hasLiveEffect(s))
        }
        val secret = screen("hidden",privateField=true)
        val t = trace(screen("old",privateField=true),secret)
        assertFalse(t.hasLiveEffect(secret))
        assertFalse(t.snapshot(true).joinToString().contains("hidden"))
    }

    @Test fun observationCanSurviveReadButNotNavigation() {
        val current = screen("A",true)
        val t = trace(screen("A",false),current)
        t.record("wait",JSONObject(),ok,current,current)
        assertTrue(t.hasLiveEffect(current))
        t.record("press_back",JSONObject(),ok,current,current)
        assertFalse(t.hasLiveEffect(current))
    }

    @Test fun negativeClaimWithFreshEffectMustStillPassReview() = runBlocking {
        val m = task()
        assertFalse(m.inspectBeforeReplan(false,true,false))
        m.writePending = true
        assertFalse(m.inspectBeforeReplan(false,false,false))
        assertFalse(m.inspectBeforeReplan(true,true,false))
        assertTrue(m.inspectBeforeReplan(false,false,true))
        var calls = 0
        val stale = runCatching {
            assessScreenCompletion(m.inspectBeforeReplan(false,true,false),true,{}) {
                calls++
                ReviewDecision(false,"Outcome not proven")
            }
        }.exceptionOrNull()
        assertTrue(stale is TaskFailure)
        val approved = assessScreenCompletion(m.inspectBeforeReplan(false,true,false),true,{}) {
            calls++
            ReviewDecision(true,"Independent result","A")
        }
        assertEquals(TaskResult.MODEL_ASSESSED,approved)
        assertEquals(2,calls)
        assertFalse(m.finalProof)
    }

    @Test fun interruptedChangeDoesNotRepeatAcrossExecutors() {
        val m = task()
        m.observedMutation()
        m.executionInterrupted()
        assertTrue(m.needsReadOnlyCheck)
        m.completePhase()
        assertFalse(m.needsReadOnlyCheck)
        m.executionInterrupted()
        assertFalse(m.needsReadOnlyCheck)
    }

    @Test fun providerExhaustionIsDifferentFromARepairableAnswer() {
        val planner = RemotePlan()
        planner.notePlannerFailure(RemotePlanUnavailable("retry",isQuota=true))
        assertTrue(planner.planUnavailable.isNotBlank())
        planner.parseCandidate("test","""{"steps":[]}""")
        planner.notePlannerFailure(RemotePlanUnavailable("down",diagnostic="http_503"))
        assertTrue(planner.planUnavailable.isEmpty())
        val malformed = RemotePlan()
        malformed.notePlannerFailure(RemotePlanUnavailable("bad JSON",unusableReply=true))
        assertTrue(malformed.planUnavailable.isEmpty())
    }

    @Test fun missingReviewerCannotBeFixedByRewritingThePlan() {
        val m = task()
        m.writePending = true
        m.missingReview()
        assertTrue(m.reviewUnavailable)
        assertTrue(m.needsReadOnlyCheck)
        assertFalse(m.appeal(0,true))
        assertFalse(m.inspectBeforeReplan(false,true,false))
        assertFalse(m.finalProof)
    }
}
