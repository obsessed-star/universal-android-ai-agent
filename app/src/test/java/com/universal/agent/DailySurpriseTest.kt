package com.universal.agent

import com.universal.agent.control.DailySurprisePixels
import com.universal.agent.core.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DailySurpriseTest {
    private val goal="MLBB günlük ödüllerini topla"
    private val ok=JSONObject().put("ok",true).put("accepted",true)
    private val w=1380
    private val h=640
    private fun screen()=JSONObject().put("package","com.mobile.legends").put("windowId",6)
        .put("width",w).put("height",h).put("nodes",JSONArray()).put("observationMode","on-device OCR")
        .put("rewardTextOnly",true)
    private fun JSONObject.label(text:String,x:Int,y:Int,width:Int=84) {
        val nodes=getJSONArray("nodes")
        nodes.put(JSONObject().put("text",text).put("id","ocr.${nodes.length()}").put("source","ocr")
            .put("bounds",JSONArray(listOf(x-width/2,y-8,x+width/2,y+8))))
    }
    private fun dot(p:IntArray,x:Int,y:Int) {
        for(i in -5..5) for(j in -5..5) if(i*i+j*j<=25) p[(y+j)*w+x+i]=0xffcc2351.toInt()
    }
    private fun lobby(marked:Boolean,second:Boolean=true,lower:Boolean=false,shift:Int=0):JSONObject {
        val s=screen()
        s.label("Mağaza",90+shift,267,56)
        s.label("Etkinlikler",90+shift,335,58)
        val nodes=s.getJSONArray("nodes")
        RewardLobbyRoutes.annotate(w,h,nodes)
        val p=IntArray(w*h)
        for(y in if(second) listOf(87,153) else listOf(87)) {
            for(i in y until y+51) for(j in 65..201) p[i*w+j+shift]=0xff2e97c0.toInt()
        }
        if(marked) dot(p,201+shift,87)
        if(lower) dot(p,201+shift,153)
        DailySurprisePixels.annotate(w,h,p,nodes)
        return s
    }
    private fun collection(marked:Boolean=true,withPremium:Boolean=true):JSONObject {
        val s=screen()
        s.label("Toplam Ödüller",293,259)
        s.label("Günlük Sürpriz",293,355)
        if(withPremium) s.label("Premium Tedarik",293,451)
        s.label("25 50",610,550)
        s.label("1X",750,550)
        s.label("350 500",985,550)
        s.label("10X",1098,550)
        val pixels=IntArray(w*h)
        for(y in 311..329) for(x in 282..303) pixels[y*w+x]=0xffeed688.toInt()
        if(marked) dot(pixels,317,301)
        DailySurprisePixels.annotate(w,h,pixels,s.getJSONArray("nodes"))
        return s
    }

    @Test fun markedUpperCardAndChestAreSingleAttemptTargetsAndNeedFreshEvidence() {
        val actions=LocalRewardActions()
        val card=lobby(true,shift=12)
        val open=actions.candidate(goal,card)!!
        assertEquals(DailySurprisePixels.BANNER,open.getString("id"))
        assertTrue(actions.freshSurprise(goal,open,card,lobby(true,shift=12)))
        assertFalse(actions.freshSurprise(goal,open,card,lobby(false)))
        actions.recordResult("tap",open,card,ok,goal)
        assertNull(actions.candidate(goal,card))
        val panel=collection()
        val claim=actions.candidate(goal,panel)!!
        assertEquals(DailySurprisePixels.CHEST,claim.getString("id"))
        assertFalse(actions.canLeaveCollection(goal,panel))
        assertTrue(actions.freshSurprise(goal,claim,panel,collection()))
        assertFalse(actions.freshSurprise(goal,claim,panel,collection(false)))
        assertFalse(actions.freshSurprise(goal,claim,panel,collection().put("windowId",7)))
        actions.recordResult("tap",claim,panel,ok,goal)
        assertNull(actions.candidate(goal,panel))
        assertTrue(actions.canLeaveCollection(goal,collection(false)))
        actions.markLeftCollection()
        assertFalse(actions.canLeaveCollection(goal,collection(false)))
    }

    @Test fun noBadgeUnrelatedBadgeAmbiguousDialogAndPriceAreNeverClaimable() {
        val actions=LocalRewardActions()
        for(page in listOf(lobby(false),lobby(true,second=false),lobby(false,lower=true),
            collection(false),collection(withPremium=false),collection().put("package","other"),
            collection().apply {label("10 elmas",305,323)},collection().apply {label("Satın alma onayı",600,200)},
            collection().apply {label("Onayla",600,505)},collection().apply {label("Alınan Ödüller",600,70)})) {
            assertNull(actions.candidate(goal,page))
        }
        assertNull(actions.candidate("Ayarları aç",collection()))
        assertNull(actions.candidate("Sadece bir ödül al",collection()))
        assertTrue(RewardMenuCatalog.entries(collection(false)).isEmpty())
    }

    @Test fun attentionClearsOnlyOnNewObservationsAndNeverCountsAsAReceipt() {
        val memory=TaskMemory()
        memory.observe(lobby(true))
        memory.observe(collection())
        assertEquals(2,memory.rewardCoverage.remainingAttentionAreas().size)
        memory.observe(collection(false))
        assertEquals(listOf("Üst etkinlik afişi"),memory.rewardCoverage.remainingAttentionAreas())
        memory.observe(lobby(false))
        assertTrue(memory.rewardCoverage.remainingAttentionAreas().isEmpty())
        assertFalse(memory.hasRewardReceipt())
    }

    @Test fun collectionReceiptAllowsOnlyTheCenteredAcknowledgement() {
        val s=screen().put("width",2688).put("height",1216)
        s.label("Tebrikler! Bu Ôdülü kazandın",1342,128,800)
        s.label("30",1405,623)
        s.label("Savaş Puanı",1342,682,172)
        s.label("Onayla",1343,1044,142)
        s.getJSONArray("nodes").getJSONObject(3).put("bounds",JSONArray(listOf(1272,1022,1414,1067)))
        s.label("Şafak Kristali",1658,1135)
        s.label("Kullan",1670,1160)
        assertEquals("ocr.3",RewardReceiptDismissal.candidate(s)?.getString("id"))
        assertNull(FreeRewardGuard.rejection(goal,"tap",RewardReceiptDismissal.candidate(s)!!,s))
        val memory=TaskMemory()
        memory.observe(s)
        assertTrue(memory.hasRewardReceipt())
        assertTrue(memory.context().getJSONArray("observedRewardDetails").toString().contains("Savaş Puanı"))
        s.label("Satın alma onayı",1392,225)
        assertNull(RewardReceiptDismissal.candidate(s))
    }
}
