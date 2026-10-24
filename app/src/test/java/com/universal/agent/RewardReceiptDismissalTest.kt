package com.universal.agent

import com.universal.agent.core.RewardReceiptDismissal
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RewardReceiptDismissalTest {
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
}
