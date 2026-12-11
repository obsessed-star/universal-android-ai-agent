package com.universal.agent

import com.universal.agent.core.RewardReceiptDismissal
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RewardReceiptDismissalTest {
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
