package com.universal.agent

import com.universal.agent.core.AppTaskPayload
import com.universal.agent.core.ReviewedAppControl as Control
import com.universal.agent.core.ReviewedAppEvidence
import com.universal.agent.security.ActionAuthorization
import com.universal.agent.security.AgentAccessMode
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class ReviewedAppRegressionTest {
    private val pkg="sample.app"
    private fun box(l:Int,t:Int,r:Int,b:Int)=JSONArray(listOf(l,t,r,b))
    private fun row(id:String,text:String,clickable:Boolean=true)=JSONObject().put("id",id)
        .put("text",text).put("enabled",true).put("clickable",clickable).put("bounds",box(10,10,200,60))
    private fun screen(vararg rows:JSONObject)=JSONObject().put("package",pkg).put("windowId",5)
        .put("width",400).put("height",800).put("nodes",JSONArray(rows.toList()))

    @Test fun labelledChildIdentifiesAnUnlabelledClickableParentButNotADifferentAction() {
        val child=row("0.1.0","Open details",false).put("actionId","0.1").put("bounds",box(15,15,150,45))
        val root=row("0.1","").put("viewId","sample.app:id/row")
        val view=screen(root,child)
        val args=JSONObject().put("id","0.1.0")
        assertNull(Control.rejection("tap",args,view,view,pkg))
        assertEquals("0.1",Control.tapAction(view,"0.1.0")?.optString("id"))
        val review=Control.reviewText("tap",args,view,pkg,"Open details")
        assertTrue(review.contains("Open details"))
        assertTrue(review.contains("sample.app:id/row"))
        val other=screen(row("0.2",""),child)
        assertNull(Control.tapAction(other,"0.1.0"))
        val paid=screen(root,child,row("0.1.1","Buy now",false).put("actionId","0.1"))
        assertNotNull(Control.rejection("tap",args,paid,paid,pkg))
        assertNotNull(Control.rejection("tap",args,view,screen(root,JSONObject(child.toString()).put("bounds",box(20,20,155,55))),pkg))
    }

    @Test fun readOnlyCanUseExistingResultButWriteRequiresFreshRelevantEvidence() {
        val old=screen(row("0.1","12 items"),row("0.2","Library"))
        val read=ReviewedAppEvidence("How many items are in the library?")
        assertTrue(read.verifies("12 items",old))
        val write=ReviewedAppEvidence("Rename this item")
        assertFalse(write.verifies("Library",old))
        val changed=screen(row("0.1","Item renamed"),row("0.2","Library"))
        write.observe("tap",old,changed,pkg,false)
        assertFalse(write.verifies("Library",changed))
        assertTrue(write.verifies("Item renamed",changed))
        assertFalse(write.verifies("Item renamed",old))
        assertFalse(Control.readOnly("What is the name and then change it?"))
    }

    @Test fun scrollingAloneIsNotMutationEvidenceAndExactTextIsSeparate() {
        val old=screen(row("0.1","Old"))
        val changed=screen(row("0.1","Done"))
        val write=ReviewedAppEvidence("Enter a new note")
        write.observe("swipe",old,changed,pkg,false)
        assertFalse(write.verifies("Done",changed))
        assertFalse(write.verifies("Exact text verified",changed))
        write.observe("type_text",changed,changed,pkg,true)
        assertTrue(write.verifies("Exact text verified",changed))
        write.observe("press_back",changed,old,pkg,false)
        assertFalse(write.verifies("Exact text verified",old))
    }

    @Test fun switchedAwayAndBackModeCannotReviveAnOldReview() {
        val initial=ActionAuthorization(UUID.randomUUID(),0,AgentAccessMode.FULL)
        assertTrue(Control.sameAuthorization(initial,initial.copy()))
        assertFalse(Control.sameAuthorization(initial,initial.copy(revision=2)))
        assertFalse(Control.sameAuthorization(initial,initial.copy(sessionId=UUID.randomUUID())))
    }

    @Test fun turkishAndEnglishBrowserGoalsReachAppSelectionWithoutAnActionRecipe() {
        val chrome=com.universal.agent.ui.AppScope.Target("com.android.chrome","Chrome")
        val firefox=com.universal.agent.ui.AppScope.Target("org.mozilla.firefox","Firefox")
        val commands=listOf("Chrome’da temayı değiştir","Chrome'da temayı değiştir","Change the theme in Chrome")
        for(command in commands) {
            assertTrue(com.universal.agent.core.RemotePlan.eligible(command))
            assertEquals(com.universal.agent.ui.TaskRouting.Route.GROQ_FIRST,
                com.universal.agent.ui.TaskRouting.choose(command,true,true,true,true))
            assertEquals(com.universal.agent.core.GroqDecision.Scope,
                com.universal.agent.core.GroqIntent.NO_BUILT_IN_MATCH.resolve(null,true,command))
            val hinted=com.universal.agent.core.GroqDecision.ScopeHint(com.universal.agent.core.GroqAppHint.BROWSER)
            assertEquals(hinted,com.universal.agent.core.GroqIntent.TRY_BROWSER.resolve(null,true,command))
            assertTrue(com.universal.agent.core.GroqIntent.CLARIFY.resolve(null,true,command) is com.universal.agent.core.GroqDecision.Stop)
            assertEquals(com.universal.agent.ui.AppScope.Resolution.Clear(chrome),
                com.universal.agent.ui.AppScope.resolve(command,listOf(chrome,firefox),
                    com.universal.agent.core.GroqAppHint.BROWSER))
            assertTrue(Control.eligible(command,chrome.pkg))
        }
        assertTrue(com.universal.agent.core.GroqIntent.BLOCKED.resolve(null,true,commands.first()) is
            com.universal.agent.core.GroqDecision.Stop)
        assertFalse(com.universal.agent.core.ScopedAppNavigation.canOfferUnmappedAppTask("Chrome’da şifreyi değiştir"))
        assertFalse(com.universal.agent.core.ScopedAppNavigation.canOfferUnmappedAppTask("Chrome’da temayı değiştirme"))
    }

    @Test fun appProviderNeverGetsDeviceStateFromInitialOrNestedEvidence() {
        val local=JSONObject().put("nextAlarmAt",1234).put("ringTone","content://test/ring").put("brightness",90)
        val history=JSONArray().put(JSONObject().put("readOnlyState",local).put("ui","Ready"))
        val input=JSONObject().put("actions",history)
            .put("taskMemory",JSONObject().put("observedStateTransitions",history))
            .put("changedSinceStart",local)
        val clean=AppTaskPayload.forProvider(input,true).toString()
        assertTrue(clean.contains("Ready"))
        assertFalse(clean.contains("1234"))
        assertFalse(clean.contains("content://"))
        assertFalse(clean.contains("brightness"))
        assertEquals("USER GOAL: Inspect",AppTaskPayload.goal("Inspect",local,true))
        assertTrue(input.getJSONArray("actions").getJSONObject(0).has("readOnlyState"))
        assertTrue(AppTaskPayload.forProvider(input,false).has("changedSinceStart"))
    }
}
