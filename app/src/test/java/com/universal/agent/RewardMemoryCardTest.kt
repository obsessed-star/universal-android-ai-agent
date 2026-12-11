package com.universal.agent

import com.universal.agent.core.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RewardMemoryCardTest {
    private val goal="MLBB tüm ücretsiz günlük ödüllerimi topla"
    // Captions observed after the local earned login claim on October30.
    private fun screen()=JSONObject().put("package","com.mobile.legends").put("windowId",3)
        .put("nodes",JSONArray(listOf("Kana Susamış Balta","NEW","No. 7","Rehber","Ekipman Kan Arzusu","5.8M","3.6M","5.1M","Hepsini AI")
            .mapIndexed {i,t->JSONObject().put("id","row$i").put("text",t)}))
    @Test fun memoryDetailBlocksBackgroundAndReturnsOnceWithoutClaimingSuccess() {
        val s=screen();val nav=LocalRewardNavigation();val coverage=JSONObject().put("lastSelectedArea","Event")
        assertTrue(RewardMemoryCard.foreground(s))
        assertTrue(nav.needsCatalogReturn(goal,s,coverage))
        assertNull(nav.candidate(goal,s,coverage));assertNull(LocalRewardActions().candidate(goal,s))
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","row8"),s))
        assertNull(FreeRewardGuard.rejection(goal,"press_back",JSONObject(),s))
        nav.markCatalogReturned(s,coverage);assertFalse(nav.needsCatalogReturn(goal,s,coverage))
        val memory=TaskMemory();memory.observe(s);assertFalse(memory.hasRewardReceipt())
    }
    @Test fun aGuideOrNumberAloneCannotCreateAnAutomaticBackAction() {
        val s=screen();s.getJSONArray("nodes").getJSONObject(3).put("text","Other")
        assertFalse(RewardMemoryCard.foreground(s))
        assertFalse(RewardMemoryCard.foreground(screen().put("package","other.game")))
        val private=screen();private.getJSONArray("nodes").getJSONObject(0).put("editable",true)
        assertFalse(RewardMemoryCard.foreground(private))
    }
}
