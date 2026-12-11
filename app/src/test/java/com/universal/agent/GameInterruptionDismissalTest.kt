package com.universal.agent

import com.universal.agent.core.GameInterruptionDismissal
import com.universal.agent.core.FreeRewardGuard
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GameInterruptionDismissalTest {
    @Test fun repeatedSeparateInvitationsRearmOnlyAfterTheForegroundIsClear() {
        val recovery=GameInterruptionDismissal()
        val invite=screen("Invitation to play","Decline","Accept")
        repeat(12) {
            assertTrue(recovery.candidate(goal,invite));recovery.markAttempt(invite)
            assertFalse(recovery.candidate(goal,invite))
            assertFalse(recovery.candidate(goal,screen("Daily rewards")))
        }
    }
    @Test fun clubInvitationAndReplyComposerAreRecognizedWithoutAParticularPlayerOrGameTitle() {
        assertTrue(GameInterruptionDismissal.foregroundInvitation(screen("Seni KULÜP oynamaya davet ediyor.","Reddet","Kabul Et")))
        assertTrue(GameInterruptionDismissal.foregroundInvitation(screen("Invitation to play","Decline","Accept")))
        assertTrue(GameInterruptionDismissal.foregroundInvitation(screen("Ret Nedeni","Gönder")))
        assertFalse(GameInterruptionDismissal.foregroundInvitation(screen("Arkadaş davet ödülü","Hepsini Al")))
    }
    private val goal="Git MLBB günlük görevleri topla"
    private fun screen(vararg labels:String)=JSONObject().put("package","example.game").put("windowId",1)
        .put("observationMode","on-device OCR").put("nodes",JSONArray(labels.mapIndexed {i,label->
            JSONObject().put("id","row$i").put("text",label).put("source","ocr").put("bounds",JSONArray(listOf(500,i*80,750,i*80+50)))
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
    @Test fun onlyExactFreshDeclineIsAllowedAndNoOtherInvitationActionIsAuthorized() {
        val invite=screen("Seni SIRALI oynamaya davet ediyor.","Reddet","Kabul Et","Beni Bekle","Gönder")
        val candidate=GameInterruptionDismissal().declineCandidate(goal,invite)!!
        assertEquals("row1",candidate.getString("id"))
        assertNull(FreeRewardGuard.rejection(goal,"tap",candidate,invite))
        for(id in listOf("row0","row2","row3","row4","stale"))
            assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id",id),invite))
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("x",600).put("y",100),invite))
        val changed=screen("Seni SIRALI oynamaya davet ediyor.","Kabul Et","Reddet")
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",candidate,changed))
    }
    @Test fun disabledAmbiguousDeclineOrOptionalReasonFormCannotBecomeDeclineTarget() {
        val disabled=screen("Invitation to play","Decline","Accept")
        disabled.getJSONArray("nodes").getJSONObject(1).put("enabled",false)
        assertNull(GameInterruptionDismissal.declineTarget(disabled))
        assertNull(GameInterruptionDismissal.declineTarget(screen("Invitation to play","Decline","Accept","Decline")))
        val reason=screen("Ret Nedeni","Reddet","Kabul Et","Gönder")
        assertNull(GameInterruptionDismissal.declineTarget(reason))
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","row3"),reason))
        assertNull(FreeRewardGuard.rejection(goal,"press_back",JSONObject(),reason))
    }
    @Test fun laterInvitationRearmsOnlyAfterObservedAbsenceNotArtworkChanges() {
        val recovery=GameInterruptionDismissal();val invite=screen("Seni SIRALI oynamaya davet ediyor.","Reddet","Kabul Et")
        assertNotNull(recovery.declineCandidate(goal,invite));recovery.markAttempt(invite)
        assertNull(recovery.declineCandidate(goal,invite))
        assertFalse(recovery.candidate(goal,screen("Etkinlikler","Görevler")))
        assertNotNull(recovery.declineCandidate(goal,invite))
    }
    @Test fun replyFormClosesOnlyThroughUniqueXAlignedWithItsHeading() {
        val form=screen("Ret Nedeni","X","Gönder").put("width",2688).put("height",1216)
        form.getJSONArray("nodes").getJSONObject(0).put("bounds",JSONArray(listOf(1234,289,1468,334)))
        form.getJSONArray("nodes").getJSONObject(1).put("bounds",JSONArray(listOf(1898,280,1931,325)))
        val close=GameInterruptionDismissal().declineCandidate(goal,form)!!
        assertEquals("row1",close.getString("id"));assertNull(FreeRewardGuard.rejection(goal,"tap",close,form))
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","row2"),form))
        form.getJSONArray("nodes").getJSONObject(1).put("bounds",JSONArray(listOf(1898,800,1931,845)))
        assertNull(GameInterruptionDismissal.replyCloseTarget(form))
    }
    @Test fun authorizedLeavingReasonIsSelectedOnceAndDoesNotAuthorizeSend() {
        val form=screen("Ret Nedeni","Üzgünüm, çıkmak üzereyim.","Gönder")
        assertNull(GameInterruptionDismissal.leavingReasonTarget(form))
        form.getJSONArray("nodes").getJSONObject(1).put("source","local-shape")
            .put("replyReasonCheckbox",true).put("replyReasonTone","unselected")
        val recovery=GameInterruptionDismissal();val choice=recovery.declineCandidate(goal,form)!!
        assertEquals("row1",choice.getString("id"));assertNull(FreeRewardGuard.rejection(goal,"tap",choice,form))
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id","row2"),form))
        recovery.markAttempt(form,choice);assertNull(recovery.declineCandidate(goal,form))
        assertNull(GameInterruptionDismissal.leavingReasonTarget(screen("Ret Nedeni","1 dakikaya geliyorum.","Gönder")))
    }
    @Test fun unrelatedDialogAndIncompleteInvitationLabelsCannotTriggerBack() {
        val recovery=GameInterruptionDismissal()
        assertFalse(recovery.candidate(goal,screen("Ödülü kabul et","Kabul Et","Reddet")))
        assertFalse(recovery.candidate(goal,screen("Katılmaya davet edildin")))
        val private=screen("Ret Nedeni");private.getJSONArray("nodes").getJSONObject(0).put("editable",true)
        assertFalse(recovery.candidate(goal,private))
    }
    private fun selectedReasonForm()=screen("Ret Nedeni","Üzgünüm, çıkmak üzereyim.","Gönder","Kabul Et")
        .put("package","com.mobile.legends").also {s->s.getJSONArray("nodes").put(JSONObject().put("id","shape.reply-leaving-reason")
            .put("source","local-shape").put("text","Üzgünüm, çıkmak üzereyim.").put("replyReasonCheckbox",true)
            .put("replyReasonTone","selected").put("bounds",JSONArray(listOf(400,80,440,120))))}
    @Test fun onlyExplicitlyAuthorizedSelectedLeavingReasonCanBeSentOnce() {
        val authorized="$goal. Üzgünüm, çıkmak üzereyim hazır yanıtını gönder."
        val form=selectedReasonForm();val router=GameInterruptionDismissal()
        assertFalse(GameInterruptionDismissal.leavingReplyAuthorized(goal))
        assertFalse(GameInterruptionDismissal.leavingReplyAuthorized("$goal. Üzgünüm, çıkmak üzereyim hazır yanıtını gönderme."))
        assertFalse(GameInterruptionDismissal.leavingReplyAuthorized("$authorized Gönder düğmesine basma."))
        assertTrue(GameInterruptionDismissal.leavingReplyAuthorized(authorized))
        assertNull(router.declineCandidate(goal,form))
        val action=router.declineCandidate(authorized,form)!!
        assertEquals("row2",action.getString("id"))
        assertNull(FreeRewardGuard.rejection(authorized,"tap",action,form))
        assertNotNull(FreeRewardGuard.rejection(goal,"tap",action,form))
        assertNotNull(FreeRewardGuard.rejection(authorized,"tap",JSONObject().put("id","row3"),form))
        router.markAttempt(form,action);assertNull(router.declineCandidate(authorized,form))
        assertFalse(com.universal.agent.core.AgentInstructions.forGoal(authorized).contains("never send replies"))
        assertTrue(com.universal.agent.core.AgentInstructions.forGoal(goal).contains("never send replies"))
    }
    @Test fun uncheckedDisabledAmbiguousPrivateAndOtherAppSendTargetsStayBlocked() {
        val authorized="$goal. Üzgünüm, çıkmak üzereyim hazır yanıtını gönder."
        fun blocked(form:JSONObject) {assertNull(GameInterruptionDismissal.sendReasonTarget(form));assertNotNull(FreeRewardGuard.rejection(authorized,"tap",JSONObject().put("id","row2"),form))}
        blocked(selectedReasonForm().put("package","other.game"))
        blocked(selectedReasonForm().also {it.getJSONArray("nodes").getJSONObject(4).put("replyReasonTone","unselected")})
        blocked(selectedReasonForm().also {it.getJSONArray("nodes").getJSONObject(2).put("enabled",false)})
        blocked(selectedReasonForm().also {it.getJSONArray("nodes").getJSONObject(1).put("editable",true)})
        blocked(selectedReasonForm().also {it.getJSONArray("nodes").put(JSONObject(it.getJSONArray("nodes").getJSONObject(2).toString()).put("id","duplicate"))})
    }
}
