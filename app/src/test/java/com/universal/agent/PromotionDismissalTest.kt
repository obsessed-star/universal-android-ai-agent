package com.universal.agent

import com.universal.agent.control.PromotionClosePixels
import com.universal.agent.core.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import javax.imageio.ImageIO

class PromotionDismissalTest {
    @Test fun membershipOfferAllowsOnlyTheObservedCloseControl() {
        val nodes=JSONArray().put(row("store","MAĞAZA 2",143,10,250,32))
            .put(row("notice","Yildız Üyeliği etkinleştir ve anında kristal kazan",280,40,735,75))
            .put(row("purchase","Satın Almaya Git",445,399,557,419))
            .put(row("background","Zodyak Çağrısı",55,165,165,190))
            .put(row("shape.promotion-close","X",832,49,854,72)
                .put("source","local-shape").put("shapeScore",.96))
        val offer=screen(nodes)
        val close=PromotionDismissal.candidate(offer)!!
        assertEquals("shape.promotion-close",close.getString("id"))
        assertNull(FreeRewardGuard.rejection(goal,"tap",close,offer))
        for(id in listOf("purchase","background"))
            assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id",id),offer))
    }
    @Test fun aNewCinematicAnnouncementIsRecognizedWithoutItsEventName() {
        val nodes=rows()
        nodes.getJSONObject(2).put("text","YENİ KAHRAMANIN SİNEMATİK TANITIMI")
        nodes.put(row("headline","Yeni bir etkinlik",300,320,730,395))
        PromotionClosePixels.annotate(1000,500,actualPixels(),nodes)
        val page=screen(nodes)
        assertEquals("Yeni bir etkinlik",PromotionDismissal.headline(page))
        assertEquals("shape.promotion-close",LocalRewardActions().candidate(goal,page)?.getString("id"))
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","store"),page))
    }
    @Test fun anAnnouncementScheduleCanAppearAboveItsArtwork() {
        val nodes=rows()
        nodes.getJSONObject(2).put("text","CANLI YAYIN ZAMANI").put("bounds",JSONArray(listOf(380,58,630,80)))
        PromotionClosePixels.annotate(1000,500,actualPixels(),nodes)
        assertNotNull(PromotionDismissal.candidate(screen(nodes)))
    }
    @Test fun differentlySizedAnnouncementCaptionStillBlocksBackgroundAndFindsCurrentX() {
        val nodes=rows()
        nodes.getJSONObject(2).put("text","ŞİMDİ OYUNDA").put("bounds",JSONArray(listOf(440,410,555,427)))
        PromotionClosePixels.annotate(1000,500,actualPixels(),nodes)
        val page=screen(nodes)
        assertNotNull(PromotionDismissal.candidate(page))
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","store"),page))
        assertNull(LocalRewardNavigation().candidate(goal,page,JSONObject()))
    }
    @Test fun eventArtWithoutNowInGameCaptionUsesTheObservedLobbyAndCloseLayout() {
        val nodes = rows()
        nodes.remove(2)
        nodes.getJSONObject(1).put("text", "Etkinliker")
        nodes.put(row("headline", "Büyük etkinlik başlığı", 253, 373, 650, 420))
        nodes.put(row("go", "GO", 745, 370, 809, 403))
        nodes.put(row("OCR-close", "X", 812, 28, 829, 45))
        assertTrue(PromotionDismissal.announcement(nodes, 1000, 500))
        assertNotNull(FreeRewardGuard.rejection(goal, "tap", JSONObject().put("id", "go"), screen(nodes)))
        nodes.put(row("shape.promotion-close", "X", 811, 27, 830, 46)
            .put("source", "local-shape").put("shapeScore", .95))
        assertEquals("shape.promotion-close", PromotionDismissal.candidate(screen(nodes))?.optString("id"))
        nodes.remove(4)
        assertEquals("shape.promotion-close", PromotionDismissal.candidate(screen(nodes))?.optString("id"))
        nodes.remove(nodes.length() - 1)
        assertTrue(PromotionDismissal.announcement(nodes, 1000, 500))
        assertNull(PromotionDismissal.candidate(screen(nodes)))
        nodes.remove(nodes.length() - 1)
        assertFalse(PromotionDismissal.announcement(nodes, 1000, 500))
        assertNull(PromotionDismissal.candidate(screen(nodes)))
    }
    @Test fun successiveAnnouncementsEachGetOneLocalCloseWithoutRearmingTheSameHeadline() {
        val nodes=rows().put(row("headline","A completely new collection",250,280,720,330))
        PromotionClosePixels.annotate(1000,500,actualPixels(),nodes)
        val local=LocalRewardActions();val page=screen(nodes)
        val first=local.candidate(goal,page)!!
        local.recordResult("tap",first,page,JSONObject().put("ok",true).put("accepted",true))
        assertNull(local.candidate(goal,page))
        nodes.getJSONObject(3).put("text","A completely new collectlon")
        assertNull(local.candidate(goal,page))
        nodes.getJSONObject(3).put("text","Different season membership")
        assertNotNull(local.candidate(goal,page))
        local.recordResult("tap",first,page,JSONObject().put("ok",true).put("accepted",true))
        assertNull(local.candidate(goal,page))
    }
    @Test fun centeredHeadingAndFollowCaptionIdentifyAnAnnouncementWhenOneLobbyLabelIsUnreadable() {
        val nodes = rows()
        nodes.getJSONObject(1).put("text", "Unreadable")
        nodes.getJSONObject(2).put("text", "Large artwork title").put("bounds", JSONArray(listOf(300, 320, 710, 380)))
        nodes.put(row("cta", "TAKİP", 768, 411, 830, 430))
        assertFalse(PromotionDismissal.announcement(nodes, 1000, 500))
        nodes.put(row("heading", "Watch the latest tournament!", 350, 25, 650, 45))
        PromotionClosePixels.annotate(1000, 500, actualPixels(), nodes)
        assertNotNull(LocalRewardActions().candidate(goal, screen(nodes)))
        assertNotNull(FreeRewardGuard.rejection(goal, "tap", JSONObject().put("id", "cta"), screen(nodes)))
    }
    private val goal="MLBB günlük ödüllerini topla"
    private fun rows()=JSONArray().put(row("store","Mağaza",30,200,100,230))
        .put(row("events","Etkinlikler",30,300,110,330)).put(row("ad","SIMDI GYUNDA",300,350,700,450))
    private fun row(id:String,text:String,l:Int,t:Int,r:Int,b:Int)=JSONObject().put("id",id).put("text",text)
        .put("bounds",JSONArray(listOf(l,t,r,b)))
    private fun screen(rows:JSONArray)=JSONObject().put("package","com.mobile.legends").put("windowId",1)
        .put("width",1000).put("height",500).put("observationMode","on-device OCR").put("nodes",rows)
    private fun actualPixels():IntArray {
        val pixels=IntArray(1000*500) {0xff102040.toInt()}
        val im=ImageIO.read(javaClass.getResource("/promotion/actual-x.png"))
        for(y in 0 until im.height) for(x in 0 until im.width) pixels[y*1000+800+x]=im.getRGB(x,y)
        return pixels
    }
    @Test fun actualAnnouncementXIsClosedLocallyOnceWithoutTouchingItsGoOrBackgroundMenus() {
        val nodes=rows();PromotionClosePixels.annotate(1000,500,actualPixels(),nodes)
        val page=screen(nodes);val local=LocalRewardActions();val target=local.candidate(goal,page)!!
        assertEquals("shape.promotion-close",target.getString("id"))
        assertFalse(nodes.getJSONObject(nodes.length()-1).has("enabled"))
        assertNull(FreeRewardGuard.rejection(goal,"tap",target,page))
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","store"),page))
        assertNotNull(FreeRewardGuard.rejection(goal,"swipe",JSONObject().put("x",100).put("y",350).put("endX",100).put("endY",100),page))
        assertNull(LocalRewardNavigation().candidate(goal,page,JSONObject()))
        local.recordResult("tap",target,page,JSONObject().put("ok",true).put("accepted",true))
        assertNull(local.candidate(goal,page))
    }
    @Test fun noAnnouncementOtherAppPrivateFormAndInvitationCannotBecomeLocalPromotionDismissal() {
        val nodes=rows();PromotionClosePixels.annotate(1000,500,actualPixels(),nodes)
        assertNull(PromotionDismissal.candidate(screen(nodes).put("package","another.app")))
        val privateRows=JSONArray(nodes.toString());privateRows.getJSONObject(0).put("editable",true)
        assertNull(PromotionDismissal.candidate(screen(privateRows)))
        val invite=JSONArray(nodes.toString()).put(row("decline","Reddet",300,250,450,300))
            .put(row("accept","Kabul Et",550,250,700,300)).put(row("invite","Seni SIRALI oynamaya davet ediyor.",300,200,700,240))
        assertNull(PromotionDismissal.candidate(screen(invite)))
        val absent=rows();absent.remove(2);PromotionClosePixels.annotate(1000,500,actualPixels(),absent)
        assertNull(PromotionDismissal.candidate(screen(absent)))
    }
    @Test fun noXOrTwoCandidateShapesNeverCreatesALocalControl() {
        val absent=rows();PromotionClosePixels.annotate(1000,500,IntArray(500000),absent);assertEquals(3,absent.length())
        val two=actualPixels()
        for(y in 30..50) for(x in 700..720) if(kotlin.math.abs((x-710)-(y-40))<=1 || kotlin.math.abs((x-710)+(y-40))<=1)
            two[y*1000+x]=0xffffffff.toInt()
        val nodes=rows();PromotionClosePixels.annotate(1000,500,two,nodes);assertEquals(3,nodes.length())
    }
}
