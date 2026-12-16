package com.universal.agent

import com.universal.agent.control.RewardPixels
import com.universal.agent.control.RewardMailboxPixels
import com.universal.agent.core.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import javax.imageio.ImageIO

class RewardPixelsTest {
    @Test fun onlyEnvelopeStrokesInAnObservedLobbyExposeTheMailboxRoute() {
        val w=1000;val h=500;val pixels=IntArray(w*h)
        fun row(label:String,y:Int)=JSONObject().put("text",label)
            .put("bounds",JSONArray(listOf(42,y,128,y+14)))
        val lobby=JSONArray().put(row("Mağaza",195)).put(row("Etkinlikler",254))
        for(y in 22..39) for(x in 835..857) pixels[y*w+x]=0xffa0d4ec.toInt()
        for(y in 30..31) for(x in 839..854) pixels[y*w+x]=0
        RewardMailboxPixels.annotate(w,h,pixels,lobby)
        assertEquals("shape.reward-mailbox",lobby.getJSONObject(2).optString("id"))
        assertFalse(lobby.getJSONObject(2).getBoolean("attentionBadge"))
        for(y in 15..21) for(x in 857..863) pixels[y*w+x]=0xffee345a.toInt()
        val marked=JSONArray().put(row("Mağaza",195)).put(row("Etkinlikler",254))
        RewardMailboxPixels.annotate(w,h,pixels,marked)
        assertTrue(marked.getJSONObject(2).getBoolean("attentionBadge"))
        val other=JSONArray().put(row("Mağaza",195))
        RewardMailboxPixels.annotate(w,h,pixels,other)
        assertEquals(1,other.length())
    }
    @Test fun aDarkAlignedTaskTabCanBeRecognizedDespiteAnOcrError() {
        val w=1000;val h=500;val pixels=IntArray(w*h)
        fun tab(id:String,label:String,x:Int,y:Int)=JSONObject().put("id",id).put("text",label).put("source","ocr")
            .put("bounds",JSONArray(listOf(x,y,x+120,y+20)))
        val daily=tab("daily","Günlük Görevler",545,80)
        val weekly=tab("weekly","Haftalıik Görevler",770,82)
        val unrelated=tab("unrelated","Mücadele Görevleri",760,220)
        for(y in 71..111) for(x in 520..690) pixels[y*w+x]=0xff03caef.toInt()
        RewardPixels.annotate(w,h,pixels,JSONArray().put(daily).put(weekly).put(unrelated))
        assertEquals("selected",daily.optString("rewardTabState"))
        assertEquals("other",weekly.optString("rewardTabState"))
        assertEquals("haftalik gorevler",weekly.optString("rewardTaskTab"))
        assertFalse(unrelated.has("rewardTabState"))
    }
    @Test fun mailboxHighlightMarksOnlyTheObservedFolder() {
        val w=1000;val h=500;val pixels=IntArray(w*h) {0xff364d74.toInt()}
        fun row(label:String,y:Int)=JSONObject().put("id",label).put("text",label).put("source","ocr")
            .put("bounds",JSONArray(listOf(65,y,170,y+18)))
        val system=row("Sistem",125)
        val gifts=row("Hediyeler",320)
        for(y in 115..152) for(x in 40..192) pixels[y*w+x]=0xff73c6f0.toInt()
        RewardPixels.annotate(w,h,pixels,JSONArray().put(row("POSTA",14)).put(system).put(gifts))
        assertEquals("selected", system.optString("rewardTabState"))
        assertFalse(gifts.has("rewardTabState"))
    }
    @Test fun detectsNearbyRedDotOnRightSideOfScreenWithoutFlaggingDistantTab() {
        val w=1000;val h=500
        val p=IntArray(w*h)
        for(y in 78..87) for(x in 799..808) p[y*w+x]=0xffff3333.toInt()
        val first=JSONObject().put("source","ocr").put("text","Mağaza").put("bounds",JSONArray(listOf(690,102,800,120)))
        val other=JSONObject().put("source","ocr").put("text","Günlük Görevler").put("bounds",JSONArray(listOf(740,210,828,230)))
        RewardPixels.annotate(w,h,p,JSONArray().put(first).put(other))
        assertTrue(first.optBoolean("attentionBadge"))
        assertFalse(other.optBoolean("attentionBadge"))
        assertFalse(first.has("claimed"))
    }
    private fun pixels(file:String,x:Int,y:Int):IntArray {
        val crop=ImageIO.read(javaClass.getResource("/reward-pixels/$file"))
        val out=IntArray(2688*1216)
        for(row in 0 until crop.height) crop.getRGB(0,row,crop.width,1,out,(y+row)*2688+x,2688)
        return out
    }
    private fun menu()=JSONObject(javaClass.getResource("/reward-pixels/menu.json")!!.readText().removePrefix("\uFEFF"))
    @Test fun actualDeviceGoldAndGrayClaimButtonsStaySeparateFromNativeEnabledState() {
        val b=JSONArray(listOf(2321,1094,2487,1134))
        assertEquals("gold",RewardPixels.tone(2688,1216,pixels("gold.png",2000,1000),b))
        assertEquals("gray",RewardPixels.tone(2688,1216,pixels("gray.png",2000,1000),b))
        val n=JSONObject().put("id","claim").put("source","ocr").put("text","Hepsini Al").put("bounds",b)
        RewardPixels.annotate(2688,1216,pixels("gray.png",2000,1000),JSONArray().put(n))
        assertEquals("gray",n.getString("rewardButtonTone"));assertFalse(n.has("enabled"));assertFalse(n.has("checked"))
        val page=JSONObject().put("package","game").put("nodes",JSONArray().put(n))
        assertNotNull(FreeRewardGuard.rejection("Günlük ödülleri topla","tap",JSONObject().put("id","claim"),page))
    }
    @Test fun actualDeviceRedMenuBadgesAreAttentionOnlyAndSurviveThePlannerWire() {
        val s=menu();RewardPixels.annotate(2688,1216,pixels("menu.png",0,0),s.getJSONArray("nodes"))
        val entries=RewardMenuCatalog.entries(s)
        assertTrue(entries.size>=3)
        assertTrue(entries.count {it.optBoolean("attentionBadge")}>=3)
        val wire=com.universal.agent.grok.GroqProtocol.compactScreen(s).toString()
        assertTrue(wire.contains("attentionBadge"))
        for(n in entries) {assertFalse(n.has("enabled"));assertFalse(n.has("claimed"))}
    }
    @Test fun colorfulArtworkAndAnUnknownButtonDoNotAuthorizeAClaim() {
        val p=IntArray(1000*500) {0xff3428b0.toInt()}
        assertEquals("purple",RewardPixels.tone(1000,500,p,JSONArray(listOf(500,350,650,400))))
        val s=JSONObject().put("package","game").put("nodes",JSONArray()
            .put(JSONObject().put("id","header").put("text","Giriş Görevleri"))
            .put(JSONObject().put("id","counter").put("text","1/1"))
            .put(JSONObject().put("id","claim").put("text","Hepsini Al").put("source","ocr").put("bounds",JSONArray(listOf(500,350,650,400)))))
        assertNull(LocalRewardActions().candidate("Günlük ödülleri topla",s))
    }
    @Test fun weeklyGiftNeedsSequentialProgressAndItsOwnBadgeBeforeOfferingBulk() {
        val goal="MLBB günlük ödüllerini topla"
        fun panel(tier:String="214",badge:Boolean=true,middle:String="2/3",gray:Boolean=false,offset:Int=0):JSONObject {
            val w=1000;val h=500;val pixels=IntArray(w*h)
            fun row(id:String,label:String,x:Int,y:Int,end:Int)=JSONObject().put("source","ocr").put("id",id)
                .put("text",label).put("bounds",JSONArray(listOf(x,y,end,y+14)))
            val nodes=JSONArray().put(row("week","Haftalık Görevler",820,75,930))
                .put(row("first","212",920,110,940)).put(row("second",middle,920,210,940))
                .put(row("third",tier,920,310+offset,940)).put(row("bulk","Hepsini AI",861,450,924))
            for(i in 0..2) nodes.put(row("task$i","Toplamda ${i+2} gün boyunca giriş yap.",630,110+100*i,880))
            fun paint(xs:IntRange,ys:IntRange,rgb:Int) {for(y in ys) for(x in xs) pixels[y*w+x]=rgb}
            paint(805..950,66..92,0xfff4d044.toInt())
            paint(838..950,440..474,if(gray) 0xffcdcdcd.toInt() else 0xfff4d044.toInt())
            paint(915..945,154..183,0xff8530f5.toInt())
            paint(920..940,162..181,0xfffceb1c.toInt())
            if(badge) paint(937..942,151..156,0xffec2954.toInt())
            RewardPixels.annotate(w,h,pixels,nodes)
            return JSONObject().put("package","com.mobile.legends").put("width",w).put("height",h).put("nodes",nodes)
        }
        val actions=LocalRewardActions()
        val page=panel()
        val first=page.getJSONArray("nodes").getJSONObject(1)
        assertEquals("212",first.getString("text"))
        assertEquals("2/2",first.optString("rewardProgressCounter"))
        assertEquals("bulk",actions.candidate(goal,page)?.getString("id"))
        for(other in listOf(panel("215"),panel(badge=false),panel(middle="213"),panel(gray=true),panel(offset=36))) {
            assertFalse(other.getJSONArray("nodes").getJSONObject(1).has("rewardProgressCounter"))
            assertNull(actions.candidate(goal,other))
        }
    }

    @Test fun blurredSlashRequiresMatchingFractionAlignmentAndAnAmberTaskIcon() {
        val w=1000;val h=500;val pixels=IntArray(w*h)
        fun row(id:String,label:String,left:Int,top:Int,right:Int)=JSONObject().put("id",id).put("source","ocr")
            .put("text",label).put("bounds",JSONArray(listOf(left,top,right,top+15)))
        val blurred=row("earned","212",918,100,938)
        val bulk=row("collect","Hepsini Al",850,450,945)
        val rows=JSONArray().put(blurred).put(row("second","1/5",918,200,938)).put(row("third","1/7",918,300,938)).put(bulk)
        for (y in 440..473) for (x in 829..969) pixels[y*w+x]=0xfff4d044.toInt()
        RewardPixels.annotate(w,h,pixels,rows)
        assertFalse(blurred.has("rewardProgressCounter"))
        for (y in 144..171) for (x in 913..943) pixels[y*w+x]=0xffef9921.toInt()
        RewardPixels.annotate(w,h,pixels,rows)
        assertEquals("2/2",blurred.getString("rewardProgressCounter"))
        assertEquals("212",blurred.getString("text"))
        assertFalse(blurred.has("claimed"))
    }
}
