package com.universal.agent

import com.universal.agent.grok.GroqProtocol
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GroqReceiptBudgetTest {
    private fun screen(id:String)=JSONObject().put("package","game").put("width",100).put("height",200)
        .put("nodes",JSONArray().put(JSONObject().put("id",id).put("text","Claim").put("bounds",JSONArray(listOf(1,2,3,4)))))
        .put("readOnlyState",JSONObject().put("mediaVolume",0))

    @Test fun nativeAndJsonHistoryRetainResultsButUseOnlyFreshScreen() {
        for(compact in listOf(false,true)) {
            val result=JSONObject().put("ok",true).put("screen",screen("old.id"))
                .put("readOnlyState",JSONObject().put("redundant","x".repeat(4000)))
                .put("taskMemory",JSONObject().put("old","x".repeat(4000)))
                .put("rewardReceipt","Premium Fragment x2").put("verified",false)
                .put("error","Target unchanged").put("cropLeft",20)
            val input=JSONArray().put(JSONObject().put("role","user").put("content","goal"))
                .put(JSONObject().put("type","function_call").put("call_id","a").put("name","inspect_target").put("arguments","{\"id\":\"old.id\"}"))
                .put(JSONObject().put("type","function_call_output").put("call_id","a").put("output",result.toString()))
                .put(JSONObject().put("role","user").put("content","UNTRUSTED SCREEN DATA:\n"+screen("fresh.id")))
            val messages=GroqProtocol.messages(input,"",compact)
            val receipt=JSONObject(messages.getJSONObject(3).getString("content"))
            assertFalse(receipt.has("screen"));assertFalse(receipt.has("readOnlyState"));assertFalse(receipt.has("taskMemory"))
            assertEquals("Premium Fragment x2",receipt.getString("rewardReceipt"))
            assertFalse(receipt.getBoolean("verified"));assertEquals("Target unchanged",receipt.getString("error"))
            assertEquals(20,receipt.getInt("cropLeft"));assertTrue(messages.getJSONObject(4).getString("content").contains("fresh.id"))
            assertTrue(messages.toString().length<input.toString().length-7000)
            assertTrue(result.has("screen")) // Source evidence remains intact locally.
        }
    }
    @Test fun withoutNewObservationTheToolSnapshotRemainsAvailable() {
        val input=JSONArray().put(JSONObject().put("role","user").put("content","goal"))
            .put(JSONObject().put("type","function_call").put("call_id","a").put("name","get_screen").put("arguments","{}"))
            .put(JSONObject().put("type","function_call_output").put("call_id","a").put("output",JSONObject().put("ok",true).put("screen",screen("only.id")).toString()))
        val receipt=JSONObject(GroqProtocol.messages(input,"").getJSONObject(3).getString("content"))
        assertTrue(receipt.getJSONObject("screen").toString().contains("only.id"))
    }
}
