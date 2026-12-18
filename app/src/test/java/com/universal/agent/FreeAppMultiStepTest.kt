package com.universal.agent

import com.universal.agent.core.GroqAppHint
import com.universal.agent.core.GroqDecision
import com.universal.agent.core.GroqIntent
import com.universal.agent.core.ReviewedAppControl as Control
import com.universal.agent.core.ReviewedAppEvidence
import com.universal.agent.core.ScopedAppNavigation
import com.universal.agent.core.ScopedNavigationRun
import com.universal.agent.core.TaskRun
import com.universal.agent.tools.ToolCatalog
import com.universal.agent.ui.TaskRouting
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class FreeAppMultiStepTest {
    private val pkg="sample.workspace"
    private fun row(id:String,text:String)=JSONObject().put("id",id).put("text",text).put("enabled",true)
        .put("clickable",true).put("bounds",JSONArray(listOf(10,20,220,100)))
    private fun screen(vararg nodes:JSONObject)=JSONObject().put("package",pkg).put("windowId",5)
        .put("width",500).put("height",700).put("nodes",JSONArray(nodes.toList()))
    private fun run(goal:String)=ScopedNavigationRun(pkg,goal,TaskRun(UUID.randomUUID(),null,"synthetic",0,0),reviewedGeneral=true)

    @Test fun reviewedToolsStayOutOfSavedAndMcpRuns() {
        val added=setOf("hold_control","drag_control","switch_reviewed_app")
        assertTrue(ToolCatalog.agentTools(false,reviewedUi=true).map { it.name }.containsAll(added))
        assertTrue(ToolCatalog.agentTools(false).none {it.name in added})
        assertTrue(ToolCatalog.deviceTools.none {it.name in added})
    }

    @Test fun unseenMultiStepTaskCanReachTheAppFromEitherRoute() {
        val goal="In File Manager inspect the toolbar and then open the sorting menu"
        assertEquals(TaskRouting.Route.SCOPED_APP,TaskRouting.choose(goal,false,true,false,false))
        assertEquals(TaskRouting.Route.GROQ_FIRST,TaskRouting.choose(goal,true,true,true,true))
        assertTrue(ScopedAppNavigation.canOfferReviewedAppTask(goal))
        assertEquals(GroqDecision.ScopeHint(GroqAppHint.FILES),GroqIntent.TRY_FILES.resolve(null,true,goal))
        assertEquals(GroqDecision.Scope,GroqIntent.NO_BUILT_IN_MATCH.resolve(null,true,goal))
        assertTrue(GroqIntent.BLOCKED.resolve(null,true,goal) is GroqDecision.Stop)
        assertFalse(ScopedAppNavigation.canOfferReviewedAppTask("Open the list in Chrome and then delete the history"))
    }

    @Test fun unseenAppCanReviewAContextMenuThenWriteAndVerifyWithoutARecipe() {
        val goal="Update Widget Blue and then edit its title"
        val task=run(goal)
        val initial=screen(row("0.1","Widget Blue").put("longClickable",true))
        val hold=JSONObject().put("id","0.1")
        assertTrue(task.permits("hold_control"))
        assertTrue(task.allowOrReplan("hold_control",hold,initial,initial,JSONObject(),JSONArray()))
        assertTrue(Control.reviewText("hold_control",hold,initial,pkg,goal).contains("Widget Blue"))
        val menu=screen(row("0.4","Edit title"))
        val tap=JSONObject().put("id","0.4")
        assertTrue(task.allowOrReplan("tap",tap,menu,menu,JSONObject(),JSONArray()))
        val editor=screen(row("0.6","").put("editable",true))
        val write=JSONObject().put("id","0.6").put("text","Blue widget")
        assertTrue(task.allowOrReplan("type_text",write,editor,editor,JSONObject(),JSONArray()))
        val verified=ReviewedAppEvidence(goal)
        verified.observe("type_text",editor,editor,pkg,true)
        assertTrue(verified.verifies("Exact text verified",editor))
        assertFalse(verified.verifies("Edit title",menu))
    }

    @Test fun dragRequiresCurrentNativeSourceAndDestinationAndNeverUsesPaidTarget() {
        val source=row("0.1","Card").put("dragSource",true)
        val dest=row("0.2","Board")
        val view=screen(source,dest)
        val args=JSONObject().put("id","0.1").put("destinationId","0.2")
        val task=run("Move the Card to the Board")
        assertTrue(task.allowOrReplan("drag_control",args,view,view,JSONObject(),JSONArray()))
        assertTrue(Control.reviewText("drag_control",args,view,pkg,"Move the Card to the Board").contains("Drop onto: Board"))
        assertNotNull(Control.rejection("drag_control",args,view,screen(source,row("0.2","Other board")),pkg))
        val paid=screen(source,row("0.2","Buy now"))
        assertNotNull(Control.rejection("drag_control",args,paid,paid,pkg))
    }

    @Test fun knownTaskCatalogIsNotNeededForEitherFreeEntryAndOldScopeDoesNotReturn() {
        val goal="In File Manager inspect the toolbar and then open the sorting menu"
        val direct=TaskRouting.choose(goal,false,true,false,false)
        val planned=TaskRouting.choose(goal,true,true,true,true)
        assertEquals(TaskRouting.Route.SCOPED_APP,direct)
        assertEquals(TaskRouting.Route.GROQ_FIRST,planned)
        assertEquals(GroqDecision.ScopeHint(GroqAppHint.FILES),GroqIntent.TRY_FILES.resolve(null,true,goal))
        for(entry in listOf(direct,planned)) {
            assertTrue(Control.admitsApprovedApp(goal,pkg,hasProviderBinding=true))
            val scope=run(goal)
            for(tool in listOf("tap","hold_control","drag_control","type_text","switch_reviewed_app"))
                assertTrue("$entry lost $tool",scope.permits(tool))
        }
        assertFalse(Control.admitsApprovedApp(goal,pkg,hasProviderBinding=false))
    }

    @Test fun appContinuationsSpendOneSharedDeadlineAndRequestBudget() {
        val budget=com.universal.agent.core.ReviewedContinuationBudget
        val second=checkNotNull(budget.remaining(9,2,5000,1000))
        assertEquals(7,second.requests)
        val third=checkNotNull(budget.remaining(second.requests,3,5000,3500))
        assertEquals(4,third.requests)
        assertEquals(1500L,third.millis)
        assertNull(budget.remaining(third.requests,4,5000,3600))
        assertNull(budget.remaining(third.requests,1,5000,5000))
    }

    @Test fun onlyAnAppNamedInTheOriginalGoalMayBeProposed() {
        assertTrue(Control.requestedAppNamed("Open Notes, then continue in Chrome","Chrome"))
        assertFalse(Control.requestedAppNamed("Open Notes, then continue in Chrome","Other browser"))
        assertFalse(Control.requestedAppNamed("Open Notes, then continue in Chrome","Chro"))
    }
}
