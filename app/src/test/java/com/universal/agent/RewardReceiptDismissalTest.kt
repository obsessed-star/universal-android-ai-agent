package com.universal.agent

import com.universal.agent.core.RewardReceiptDismissal
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RewardReceiptDismissalTest {
    @Test fun fullScreenDrawRecordsTheQuantityAndBlocksTheRepeatButton() {
        val page=screen("O Tebrikler! Bu Ödülü Kazandın","12/300","6","Onayla","1 Daha")
            .put("package","com.mobile.legends").put("observationMode","on-device OCR")
            .put("width",2688).put("height",1216)
        val nodes=page.getJSONArray("nodes")
        listOf(
            listOf(830,68,1734,126),listOf(2355,96,2502,122),listOf(1336,665,1354,692),
            listOf(891,1032,1032,1077),listOf(1656,1035,1799,1069)
        ).forEachIndexed {i,b->nodes.getJSONObject(i).put("bounds",JSONArray(b))}
        val dismiss=RewardReceiptDismissal.candidate(page)!!
        assertEquals("n3",dismiss.getString("id"))
        assertNotNull(com.universal.agent.security.CheckoutGuard.actionRejection("tap",JSONObject().put("id","n4"),page))
        assertNull(com.universal.agent.security.CheckoutGuard.actionRejection("tap",dismiss,page))
        val memory=com.universal.agent.core.TaskMemory()
        memory.observe(page)
        assertTrue(memory.hasRewardReceipt())
        assertEquals("6",memory.context().getJSONArray("observedRewardDetails").getJSONObject(0)
            .getJSONArray("observedText").getString(1))
        nodes.getJSONObject(0).put("text","G Tebrikler! Bu Ödülů Kazandın")
        memory.observe(page)
        assertEquals(1,memory.rewardReceiptIdentities().size)
        nodes.getJSONObject(1).put("text","18/300")
        memory.observe(page)
        assertEquals(2,memory.rewardReceiptIdentities().size)
        nodes.getJSONObject(4).put("text","Satın Al")
        assertNull(RewardReceiptDismissal.candidate(page))
    }
    @Test fun drawRewardAndRepeatDrawShareTheDialogButHaveDifferentPermissions() {
        val page=screen("Mağaza","Çekiliş","Şanslı Çark","Ödüller","Sihir Tozu","Tamam","1 Daha")
            .put("package","com.mobile.legends").put("observationMode","on-device OCR")
            .put("width",1000).put("height",500)
        val nodes=page.getJSONArray("nodes")
        listOf(
            listOf(140,10,220,32),listOf(75,160,130,185),listOf(70,320,150,342),
            listOf(465,45,535,65),listOf(462,289,540,317),listOf(360,445,425,466),listOf(565,446,640,466)
        ).forEachIndexed {index,bounds->nodes.getJSONObject(index).put("bounds",JSONArray(bounds))}
        val dismiss=RewardReceiptDismissal.candidate(page)!!
        assertEquals("n5",dismiss.getString("id"))
        assertEquals("Ödüller",RewardReceiptDismissal.drawReceiptHeading(page))
        assertNotNull(com.universal.agent.security.CheckoutGuard.actionRejection("tap",JSONObject().put("id","n6"),page))
        assertNull(com.universal.agent.security.CheckoutGuard.actionRejection("tap",dismiss,page))
        nodes.getJSONObject(6).put("text","Yardım")
        assertNull(RewardReceiptDismissal.drawReceiptHeading(page))
        assertNull(RewardReceiptDismissal.candidate(page))
    }
    @Test fun wheelReceiptCanCloseItsObservedIcon() {
        val page=screen("G Tebrikler! Bu Ödülü Kazandın","Göksel Parça","X").put("package","com.mobile.legends")
            .put("width",1000).put("height",500)
        val nodes=page.getJSONArray("nodes")
        nodes.getJSONObject(0).put("bounds",JSONArray(listOf(350,47,630,78)))
        nodes.getJSONObject(1).put("bounds",JSONArray(listOf(415,290,595,325)))
        nodes.getJSONObject(2).put("bounds",JSONArray(listOf(866,58,890,80)))
        assertEquals("n2",RewardReceiptDismissal.candidate(page)?.getString("id"))
        nodes.put(JSONObject().put("text","Satın Almaya Git"))
        assertNull(RewardReceiptDismissal.candidate(page))
    }
    @Test fun ocrSpellingOfStoreReceiptAllowsOnlyAcknowledgement() {
        val page=screen("Alinan Ödüller","Aydınlık ve Karanlık (1 Günlük)","Tamam","Şimdi Etkinleştir")
        val close=RewardReceiptDismissal.candidate(page)!!.put("task_step","Makbuzu kapat")
        assertEquals("n2",close.getString("id"))
        assertTrue(RewardReceiptDismissal.unchanged(page,JSONObject(page.toString()),close))
        val goal="Günlük ödülleri topla"
        assertNotNull(com.universal.agent.core.FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","n3"),page))
    }
    private fun screen(vararg labels:String)=JSONObject().put("package","game.example").put("windowId",2)
        .put("nodes",JSONArray(labels.mapIndexed {i,label->JSONObject().put("id","n$i").put("text",label)
            .put("bounds",JSONArray(listOf(10,100+i*50,200,140+i*50)))}))
    @Test fun receivedItemWithUniqueOkCanBeDismissedWithoutCloud() {
        val receipt=screen("Alınan Ödüller","Cam Kılıç","×1","Tamam")
        val args=RewardReceiptDismissal.candidate(receipt)!!
        assertEquals("n3",args.getString("id"))
        assertTrue(RewardReceiptDismissal.unchanged(receipt,JSONObject(receipt.toString()),args))
    }
    @Test fun previewPaymentConfirmationAndUseActionsAreNeverAcknowledged() {
        for(title in listOf("Alınacak Ödüller","Ödül Önizlemesi","Tebrikler","Emin misiniz?"))
            assertNull(RewardReceiptDismissal.candidate(screen(title,"Cam Kılıç","Tamam")))
        for(label in listOf("Satın Al","Takas","Confirm"))
            assertNull(RewardReceiptDismissal.candidate(screen("Alınan Ödüller","Cam Kılıç",label,"Tamam")))
    }
    @Test fun decoratedReceiptWithSeparateUseNowClosesOnlyTheUniqueOkDespiteHeaderJitter() {
        val before=screen("-j Tebrikler! Bu Ödülü Kazandın j","İki Kat SP Kartı: 1 Günlük","144FPS","Tamam","Şimdi Kullan")
        val args=RewardReceiptDismissal.candidate(before)!!
        assertEquals("n3",args.getString("id"))
        val after=screen("-j Tebrikler! Bu Ödülü Kazandın -","İki Kat SP Kartı: 1 Günlük","120FPS","Tamam","Şimdi Kullan")
        assertTrue(RewardReceiptDismissal.unchanged(before,after,args))
        assertNull(RewardReceiptDismissal.candidate(screen("Alınan Ödüller","Şimdi Kullan","Tamam")))
        assertNull(RewardReceiptDismissal.candidate(screen("Alınan Ödüller","Cam Kılıç","Şimdi Kullan")))
    }
    @Test fun ambiguousOrSensitiveOrEmptyReceiptsStayWithPlanner() {
        assertNull(RewardReceiptDismissal.candidate(screen("Alınan Ödüller","Cam Kılıç","Tamam","Tamam")))
        assertNull(RewardReceiptDismissal.candidate(screen("Alınan Ödüller","Tamam")))
        for(field in listOf("password","editable")) {
            val s=screen("Alınan Ödüller","Cam Kılıç","Tamam")
            s.getJSONArray("nodes").getJSONObject(1).put(field,true)
            assertNull(RewardReceiptDismissal.candidate(s))
        }
    }
    @Test fun changedWindowItemOrTargetCancelsLocalTap() {
        val before=screen("Alınan Ödüller","Cam Kılıç","Tamam")
        val args=RewardReceiptDismissal.candidate(before)!!
        assertFalse(RewardReceiptDismissal.unchanged(before,screen("Alınan Ödüller","Cam Kılıç","Tamam").put("windowId",3),args))
        assertFalse(RewardReceiptDismissal.unchanged(before,screen("Alınan Ödüller","Elmas satın al","Tamam"),args))
        assertFalse(RewardReceiptDismissal.unchanged(before,screen("Alınan Ödüller","Cam Kılıç","İptal"),args))
    }
    @Test fun mlbbOnaylaAcknowledgesAReceivedItemOnlyInItsReceiptLayout() {
        val receipt=screen("Tebrikler! Bu Ödülü Kazandın", "Elit Kostüm Seçim Sandığı", "Onayla")
            .put("package","com.mobile.legends").put("width",1000).put("height",500)
        val nodes=receipt.getJSONArray("nodes")
        nodes.getJSONObject(0).put("bounds",JSONArray(listOf(370,55,630,75)))
        nodes.getJSONObject(1).put("bounds",JSONArray(listOf(425,240,575,260)))
        nodes.getJSONObject(2).put("bounds",JSONArray(listOf(470,440,530,460)))
        val args=RewardReceiptDismissal.candidate(receipt)!!
        assertEquals("n2",args.getString("id"))
        assertTrue(RewardReceiptDismissal.unchanged(receipt,JSONObject(receipt.toString()),args))
        val purchase=JSONObject(receipt.toString())
        purchase.getJSONArray("nodes").put(JSONObject().put("text","Satın alma onayı"))
        assertNull(RewardReceiptDismissal.candidate(purchase))
        val wrongApp=JSONObject(receipt.toString()).put("package","another.game")
        assertNull(RewardReceiptDismissal.candidate(wrongApp))
        nodes.getJSONObject(2).put("bounds",JSONArray(listOf(470,340,530,360)))
        assertNull(RewardReceiptDismissal.candidate(receipt))
    }
}
