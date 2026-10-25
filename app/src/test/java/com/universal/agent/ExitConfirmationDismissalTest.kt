package com.universal.agent

import com.universal.agent.core.ExitConfirmationDismissal
import com.universal.agent.core.LocalRewardActions
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ExitConfirmationDismissalTest {
    private fun screen(vararg labels:String)=JSONObject().put("package","game").put("windowId",1)
        .put("nodes",JSONArray(labels.mapIndexed {i,label->JSONObject().put("id","row$i").put("text",label)
            .put("source","ocr").put("bounds",JSONArray(listOf(100,100+i*60,300,150+i*60)))}))
    @Test fun TurkishAndEnglishExitDialogsSelectOnlyActualCancelAndOnlyOnceLocally() {
        val page=screen("Çıkış","Oyundan çıkmak istediğine emin misin?","İptal","Çıkış")
        assertEquals("row2",ExitConfirmationDismissal.candidate(page)!!.getString("id"))
        val actions=LocalRewardActions();val goal="MLBB günlük görevleri topla"
        assertEquals("row2",actions.candidate(goal,page)!!.getString("id"))
        actions.markAttempt(page);assertNull(actions.candidate(goal,page))
        assertNotNull(ExitConfirmationDismissal.candidate(screen("Quit","Are you sure you want to quit?","Cancel","Quit")))
    }
    @Test fun BackgroundCancelBehindReplyOrInvitationCannotBeSelected() {
        for(overlay in listOf("Ret Nedeni","Sıralı Maçına katılmaya davet edildin.","Gönder"))
            assertNull(ExitConfirmationDismissal.candidate(screen("Çıkış","Oyundan çıkmak istediğine emin misin?","İptal",overlay)))
    }
    @Test fun AmbiguousUnrelatedAndDisabledCancelNeverBecomeLocalActions() {
        assertNull(ExitConfirmationDismissal.candidate(screen("Satın Al","İptal")))
        assertNull(ExitConfirmationDismissal.candidate(screen("Çıkış","Oyundan çıkmak istediğine emin misin?","İptal","İptal")))
        val disabled=screen("Exit","Are you sure you want to exit?","Cancel")
        disabled.getJSONArray("nodes").getJSONObject(2).put("enabled",false)
        assertNull(ExitConfirmationDismissal.candidate(disabled))
    }
}
