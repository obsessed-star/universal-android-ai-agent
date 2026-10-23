package com.universal.agent

import com.universal.agent.core.VisualObservation
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VisualObservationTest {
    private val geometry=JSONObject().put("width",2000).put("height",1000).put("imageWidth",1000).put("imageHeight",500)
    private fun observation(blocking:Boolean=true)=JSONObject().put("description","A promotional panel blocks the dimmed shop. Close X is in the foreground.")
        .put("blockingOverlay",blocking).put("foregroundBounds",JSONObject().put("left",200).put("top",50).put("right",900).put("bottom",450)).put("controls",JSONArray())
    private fun control(label:String="Tier18 ticket reward icon",role:String="claim",state:String="available",x:Int=575,y:Int=415)=JSONObject()
        .put("label",label).put("role",role).put("state",state).put("x",x).put("y",y)
    @Test fun templateExampleCannotBecomeAnExecutableTarget() {
        val data=observation(false).put("controls",JSONArray().put(control("REPLACE with visible control label")))
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.parse(data.toString(),geometry)}
    }
    @Test fun landscapeImagePixelCoordinatesScaleUsingActualImageHeightRatherThanOneThousand() {
        val capture=JSONObject().put("width",2688).put("height",1216).put("imageWidth",960).put("imageHeight",434)
        val data=observation(false).put("foregroundBounds",JSONObject().put("left",0).put("top",0).put("right",960).put("bottom",434))
            .put("controls",JSONArray().put(control("Tasks","navigate",x=880,y=350)))
        val target=VisualObservation.parse(data.toString(),capture).targets.getJSONObject(0)
        assertEquals(2464,target.getInt("x"));assertEquals(980,target.getInt("y"))
        assertNotEquals(425,target.getInt("y"))
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.parse(data.toString(),JSONObject(capture.toString()).put("imageHeight",960))}
    }

    @Test fun rewardIconAndTierNumberMapToSeparateTargetsWithoutPlannerCoordinateScaling() {
        val data=observation(false).put("controls",JSONArray().put(control()).put(control("Tier18 number","preview",x=575,y=470)))
        val parsed=VisualObservation.parse(data.toString(),geometry)
        val icon=parsed.targets.getJSONObject(0);val number=parsed.targets.getJSONObject(1)
        assertEquals(1150,icon.getInt("x"));assertEquals(830,icon.getInt("y"))
        assertEquals(940,number.getInt("y"));assertNotEquals(icon.getString("id"),number.getString("id"))
        assertEquals("claim",VisualObservation.target(parsed.targets,icon.getString("id"),screen()).getString("role"))
        assertTrue(parsed.text.contains(icon.getString("id")))
        assertFalse(parsed.text.contains("\"x\":1150")) // Planner gets selectable IDs, not scaling work.
    }
    @Test fun outOfDateInventedOrRotatedVisualTargetCannotBeResolved() {
        val original=VisualObservation.parse(observation(false).put("controls",JSONArray().put(control())).toString(),geometry).targets
        val changed=VisualObservation.parse(observation(false).put("controls",JSONArray().put(control(x=700))).toString(),geometry).targets
        val id=original.getJSONObject(0).getString("id")
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.target(changed,id,screen())}
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.target(original,"visual.invented.0",screen())}
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.target(original,id,screen().put("width",1000).put("height",2000))}
    }
    @Test fun disabledClaimedAndInferredPurchaseTargetsCannotBecomeFreeClaims() {
        for(state in listOf("disabled","claimed")) {
            val targets=VisualObservation.parse(observation(false).put("controls",JSONArray().put(control(state=state))).toString(),geometry).targets
            assertThrows(IllegalArgumentException::class.java) {VisualObservation.target(targets,targets.getJSONObject(0).getString("id"),screen())}
        }
        val purchase=control("Unlabelled currency button","purchase")
        assertNotNull(com.universal.agent.core.FreeRewardGuard.rejectionForLabel("Ücretsiz ödülleri al",purchase.getString("label")+" "+purchase.getString("role")))
    }
    @Test fun invalidCandidateGeometryAndOversizedCandidateListAreRejected() {
        val bad=control().put("x",1001)
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.parse(observation(false).put("controls",JSONArray().put(bad)).toString(),geometry)}
        bad.put("x",575.5)
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.parse(observation(false).put("controls",JSONArray().put(bad)).toString(),geometry)}
        val many=JSONArray();repeat(7) {many.put(control())}
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.parse(observation(false).put("controls",many).toString(),geometry)}
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.parse(observation(false).put("controls",JSONArray().put(control())).toString(),null)}
    }
    @Test fun foregroundFilterDropsBackgroundCandidatesAndRightEdgeMapsInsideDisplay() {
        val controls=JSONArray().put(control(x=50,y=300)).put(control("Close","close",x=875,y=75))
        val parsed=VisualObservation.parse(observation().put("controls",controls).toString(),geometry)
        assertEquals(1,parsed.targets.length());assertEquals("Close",parsed.targets.getJSONObject(0).getString("label"))
        val edge=VisualObservation.parse(observation(false).put("controls",JSONArray().put(control(x=999,y=499))).toString(),geometry).targets.getJSONObject(0)
        assertEquals(1998,edge.getInt("x"));assertEquals(998,edge.getInt("y"))
    }
    private fun screen()=JSONObject(geometry.toString()).put("nodes",JSONArray().put(JSONObject().put("id","shop").put("text","Mağaza")
        .put("bounds",JSONArray(listOf(100,300,200,400)))).put(JSONObject().put("id","close").put("bounds",JSONArray(listOf(1700,100,1800,200)))))

    @Test fun foregroundOverlayRejectsBackgroundOcrTargetAndCoordinateButAllowsItsClose() {
        val (text,bounds)=VisualObservation.parse(observation().toString(),geometry)
        assertTrue(text.contains("Blocking foreground overlay: true"))
        assertFalse(VisualObservation.allows(bounds,"tap",JSONObject().put("id","shop"),screen()))
        assertFalse(VisualObservation.allows(bounds,"tap",JSONObject().put("x",150).put("y",350),screen()))
        assertTrue(VisualObservation.allows(bounds,"tap",JSONObject().put("id","close"),screen()))
        assertTrue(VisualObservation.allows(bounds,"press_back",JSONObject(),screen()))
        assertTrue(VisualObservation.allows(bounds,"get_screen",JSONObject(),screen()))
    }
    @Test fun noOverlayDoesNotRestrictOrdinaryNavigation() {
        val (_,bounds)=VisualObservation.parse(observation(false).toString(),geometry)
        assertNull(bounds)
        assertTrue(VisualObservation.allows(bounds,"tap",JSONObject().put("id","shop"),screen()))
    }
    @Test fun orientationChangeAndCrossBoundarySwipeCannotReuseOldOverlayGeometry() {
        val (_,bounds)=VisualObservation.parse(observation().toString(),geometry)
        assertFalse(VisualObservation.allows(bounds,"tap",JSONObject().put("id","close"),screen().put("width",1000).put("height",2000)))
        assertFalse(VisualObservation.allows(bounds,"swipe",JSONObject().put("x",500).put("y",500).put("endX",100).put("endY",500),screen()))
        assertFalse(VisualObservation.allows(bounds,"tap_sequence",JSONObject(),screen()))
    }
    @Test fun malformedOrOutsideFrameGeometryCannotAuthorizeAnAction() {
        val bad=observation();bad.getJSONObject("foregroundBounds").put("right",1001)
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.parse(bad.toString(),geometry)}
        bad.getJSONObject("foregroundBounds").put("right",100)
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.parse(bad.toString(),geometry)}
        bad.getJSONObject("foregroundBounds").put("right",900.5)
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.parse(bad.toString(),geometry)}
    }
}
