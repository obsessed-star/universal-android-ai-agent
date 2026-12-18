package com.universal.agent

import com.universal.agent.core.ScopedAppChange as Change
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ScopedAppChangeTest {
    private val target = Change.Request("Atakum Belediyesi")
    private fun row(id: String, resource: String, text: String)=JSONObject().put("id",id)
        .put("viewId","${Change.MESSAGES}:id/$resource").put("text",text)
        .put("clickable",true).put("enabled",true)
    private fun screen(vararg nodes: JSONObject)=JSONObject().put("package",Change.MESSAGES)
        .put("windowId",7).put("nodes",JSONArray(nodes.toList()))
    private fun header(name: String = target.target) = row("0.1","toolbar_title",name)
    private fun block() = row("0.2","block","Block")

    @Test fun explicitCommandExtractsTheSenderWithoutASavedWorkflow() {
        assertEquals(target, Change.parse("Mesajlardan git Atakum Belediyesi’ni engelle mesaj atamasın bana de"))
        assertEquals(Change.Request("Example Sender"), Change.parse("Block Example Sender in Messages"))
        assertNull(Change.parse("Block Example and then delete it in Messages"))
        assertNull(Change.parse("Messages'ta tümünü engelle"))
    }

    @Test fun modelSeesRelevantControlsButNotPrivateMessageBodies() {
        val sanitized=Change.modelScreen(screen(header(),block(),row("0.3","message_text","My private message")),target)
        assertEquals(2,sanitized.getJSONArray("nodes").length())
        assertFalse(sanitized.toString().contains("My private message"))
    }

    @Test fun aNativePlainBlockRequiresUniqueExactSenderAndNoReportOption() {
        val approved=screen(header(),block())
        assertNull(Change.tapRejection("0.2",approved,approved,target))
        val unrelated=screen(header("Different sender"),block())
        assertNotNull(Change.tapRejection("0.2",approved,unrelated,target))
        val ambiguous=screen(header(),block(),row("0.5","conversation_title",target.target))
        assertNotNull(Change.tapRejection("0.2",ambiguous,ambiguous,target))
        val report=screen(header(),block(),row("0.3","spam","Report spam"))
        assertNotNull(Change.tapRejection("0.2",report,report,target))
        val mislabeled=screen(header(),row("0.4","send","Send"),block().put("actionId","0.4"))
        assertNotNull(Change.tapRejection("0.2",mislabeled,mislabeled,target))
    }

    @Test fun onlyMatchingUnblockControlVerifiesCompletion() {
        assertFalse(Change.blocked(screen(header(),block()),target))
        assertTrue(Change.blocked(screen(header(),row("0.2","unblock","Unblock")),target))
        assertFalse(Change.blocked(screen(header("Different sender"),row("0.2","unblock","Unblock")),target))
    }
}
