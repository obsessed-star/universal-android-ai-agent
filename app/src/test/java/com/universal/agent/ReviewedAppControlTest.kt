package com.universal.agent

import com.universal.agent.core.ReviewedAppControl as Review
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReviewedAppControlTest {
    private val pkg="example.app"
    private fun bounds(a:Int,b:Int,c:Int,d:Int)=JSONArray(listOf(a,b,c,d))
    private fun row(id:String,label:String)=JSONObject().put("id",id).put("text",label)
        .put("enabled",true).put("clickable",true).put("bounds",bounds(10,10,200,60))
    private fun frame(vararg rows:JSONObject)=JSONObject().put("package",pkg).put("windowId",8)
        .put("width",400).put("height",800).put("nodes",JSONArray(rows.toList()))
    private val tap=JSONObject().put("id","0.1")

    @Test fun exposesGeneralReviewedPrimitivesNotExternalTools() {
        assertTrue(Review.eligible("Adjust the layout in Example",pkg))
        assertTrue(Review.tools.containsAll(listOf("tap","type_text","swipe")))
        assertTrue(listOf("tap","type_text","swipe","press_back").all(Review::requiresReview))
        assertFalse(Review.tools.contains("launch_app"))
        assertFalse(Review.tools.contains("get_screen"))
        assertFalse(Review.eligible("Block Example Sender in Messages","com.google.android.apps.messaging"))
        assertFalse(Review.eligible("Example içinde \"Proje\" sohbetini sessize al",pkg))
        assertFalse(Review.eligible("Open the battery page","com.android.settings"))
    }

    @Test fun staleApprovalCannotBeReusedInAChangedWindowOrTarget() {
        val old=frame(row("0.1","Apply layout"))
        assertNull(Review.rejection("tap",tap,old,old,pkg))
        val summary=Review.reviewText("tap",tap,old,pkg,"Adjust layout")
        assertTrue(summary.contains("Apply layout")); assertTrue(summary.contains(pkg))
        val newTarget=frame(row("0.1","Reset"))
        assertNotNull(Review.rejection("tap",tap,old,newTarget,pkg))
        assertFalse(Review.sameWindow(old,frame(row("0.1","Apply layout")).put("windowId",9),pkg))
        assertFalse(Review.sameWindow(old,frame(row("0.1","Apply layout")).put("package","another.app"),pkg))
        assertNotNull(Review.rejection("tap",JSONObject().put("x",100).put("y",100),old,old,pkg))
    }

    @Test fun writesShowExactTextAndCannotUsePasswordFieldsOrPayment() {
        val args=JSONObject().put("id","0.1").put("text","Exact note")
        val field=frame(row("0.1","").put("editable",true).put("viewId","example.app:id/note"))
        assertNull(Review.rejection("type_text",args,field,field,pkg))
        assertTrue(Review.reviewText("type_text",args,field,pkg,"Make a note").contains("Exact note"))
        val password=frame(row("0.1","").put("editable",true).put("password",true))
        assertNotNull(Review.rejection("type_text",args,password,password,pkg))
        val pay=frame(row("0.1","Pay now"))
        assertNotNull(Review.rejection("tap",tap,pay,pay,pkg))
    }

    @Test fun plannerHandoffCanUsePrimitivesWithoutAnActionRecipe() {
        val run = com.universal.agent.core.TaskRun(java.util.UUID.randomUUID(),null,"sample",0,0)
        val narrow = com.universal.agent.core.ScopedNavigationRun(pkg,"Adjust the layout in Example",run)
        val reviewed = com.universal.agent.core.ScopedNavigationRun(pkg,"Adjust the layout in Example",run,reviewedGeneral=true)
        assertFalse(narrow.permits("type_text"))
        assertTrue(reviewed.permits("type_text"))
        assertFalse(reviewed.permits("tap_sequence"))
        val before=frame(row("0.1","A new layout control"))
        assertTrue(reviewed.allowOrReplan("tap",tap,before,before,JSONObject(),JSONArray()))
    }

    @Test fun swipesNeedAVisibleNativeScrollingAreaAndFinishNeedsEvidence() {
        val pane=row("0.3","List").put("scrollable",true).put("bounds",bounds(0,100,399,700))
        val screen=frame(pane,row("0.1","Layout saved"))
        val swipe=JSONObject().put("x",100).put("y",500).put("endX",100).put("endY",200)
        assertNull(Review.rejection("swipe",swipe,screen,screen,pkg))
        assertNotNull(Review.rejection("swipe",swipe.put("endY",40),screen,screen,pkg))
        assertTrue(Review.hasEvidence("Layout saved",screen,false))
        assertFalse(Review.hasEvidence("Success",screen,false))
        assertFalse(Review.hasEvidence("Exact text verified",screen,false))
        assertTrue(Review.hasEvidence("Exact text verified",screen,true))
    }
}
