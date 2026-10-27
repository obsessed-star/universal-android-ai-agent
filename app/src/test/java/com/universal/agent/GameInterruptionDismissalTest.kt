package com.universal.agent

import com.universal.agent.core.GameInterruptionDismissal
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GameInterruptionDismissalTest {
    @Test fun clubInvitationAndReplyComposerAreRecognizedWithoutAParticularPlayerOrGameTitle() {
        assertTrue(GameInterruptionDismissal.foregroundInvitation(screen("Seni KULÜP oynamaya davet ediyor.","Reddet","Kabul Et")))
        assertTrue(GameInterruptionDismissal.foregroundInvitation(screen("Invitation to play","Decline","Accept")))
        assertTrue(GameInterruptionDismissal.foregroundInvitation(screen("Ret Nedeni","Gönder")))
        assertFalse(GameInterruptionDismissal.foregroundInvitation(screen("Arkadaş davet ödülü","Hepsini Al")))
    }
    private val goal="Git MLBB günlük görevleri topla"
    private fun screen(vararg labels:String)=JSONObject().put("package","example.game").put("windowId",1)
        .put("observationMode","on-device OCR").put("nodes",JSONArray(labels.mapIndexed {i,label->
            JSONObject().put("id","row$i").put("text",label).put("source","ocr")
        }))
    @Test fun actualInvitationAndReplyComposerUseOneBackAttemptPerScene() {
        val recovery=GameInterruptionDismissal()
        val invite=screen("Sıralı Maçına katılmaya davet edildin.","Reddet","Kabul Et","Beni Bekle")
        assertTrue(recovery.candidate(goal,invite))
        recovery.markAttempt(invite)
        assertFalse(recovery.candidate(goal,invite))
        assertFalse(recovery.candidate(goal,screen("Klasik Maçına katılmaya davet edildin.","Reddet","Kabul Et","Different background","20:59")))
        assertTrue(recovery.candidate(goal,screen("Ret Nedeni","Bekle, ben davet edeyim.")))
        assertFalse(recovery.candidate("Davetleri yalnız oku",invite))
    }
    @Test fun rankedInviteWordingUsesOneAttemptAndNeverAReply() {
        val recovery=GameInterruptionDismissal();val invite=screen("Seni SIRALI oynamaya davet ediyor.","Reddet","Kabul Et")
        assertTrue(recovery.candidate(goal,invite));recovery.markAttempt(invite)
        assertFalse(recovery.candidate(goal,invite))
    }
    @Test fun unrelatedDialogAndIncompleteInvitationLabelsCannotTriggerBack() {
        val recovery=GameInterruptionDismissal()
        assertFalse(recovery.candidate(goal,screen("Ödülü kabul et","Kabul Et","Reddet")))
        assertFalse(recovery.candidate(goal,screen("Katılmaya davet edildin")))
        val private=screen("Ret Nedeni");private.getJSONArray("nodes").getJSONObject(0).put("editable",true)
        assertFalse(recovery.candidate(goal,private))
    }
}
