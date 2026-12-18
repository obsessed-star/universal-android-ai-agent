package com.universal.agent

import com.universal.agent.core.ScopedReversibleChange as Change
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ScopedReversibleChangeTest {
    private val sample=Change.Request("Sample Chat","Project",Change.Effect.MUTE)
    private fun row(pkg:String,id:String,type:String,text:String)=JSONObject().put("id",id)
        .put("viewId","$pkg:id/$type").put("text",text).put("enabled",true).put("clickable",true)
    private fun screen(pkg:String,sender:String,action:String)=JSONObject().put("package",pkg)
        .put("windowId",9).put("nodes",JSONArray(listOf(row(pkg,"0.1","chat_title",sender),
            row(pkg,"0.2","action",action),row(pkg,"0.3","message_text","Not relevant to the request"))))

    @Test fun parsesRequestsWithoutAnAppCatalog() {
        assertEquals(sample, Change.parse("In Sample Chat, mute \"Project\""))
        assertEquals(Change.Request("Deneme","Ödev",Change.Effect.ARCHIVE),
            Change.parse("Deneme içinde \"Ödev\" sohbetini arşivle"))
        assertNull(Change.parse("In Sample Chat, delete \"Project\""))
        assertNull(Change.parse("In Sample Chat, mute \"all\""))
        assertNull(Change.parse("In Sample Chat, mute \"Project\" and send a message"))
    }

    @Test fun appIndependentChangeRequiresExactItemAndLiveNativeAction() {
        for(pkg in listOf("sample.chat","sample.mail","sample.notes")) {
            val before=screen(pkg,"Project","Mute")
            assertNull(Change.rejection("0.2",before,before,pkg,sample))
            assertTrue(Change.isMutation(before,pkg,sample,"0.2"))
            assertNotNull(Change.rejection("0.2",before,screen(pkg,"Different Project","Mute"),pkg,sample))
            assertNotNull(Change.rejection("0.2",before,screen(pkg,"Project","Send"),pkg,sample))
            assertNotNull(Change.rejection("0.2",before,screen("other.app","Project","Mute"),pkg,sample))
        }
    }

    @Test fun inverseOnTheSameItemIsEvidenceAndBodiesAreNotExposed() {
        val pkg="sample.chat"
        assertTrue(Change.verified(screen(pkg,"Project","Unmute"),pkg,sample))
        assertFalse(Change.verified(screen(pkg,"Another","Unmute"),pkg,sample))
        assertFalse(Change.verified(screen(pkg,"Project","Mute"),pkg,sample))
        val wire=Change.modelScreen(screen(pkg,"Project","Mute"),pkg,sample).toString()
        assertFalse(wire.contains("Not relevant to the request"))
    }
}
