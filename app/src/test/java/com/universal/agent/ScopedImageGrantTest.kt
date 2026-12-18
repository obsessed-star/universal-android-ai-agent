package com.universal.agent

import com.universal.agent.core.ScopedImageGrant
import com.universal.agent.core.ScopedImageGrant.Decision.*
import com.universal.agent.core.ReviewedAppControl
import com.universal.agent.grok.GrokProvider
import com.universal.agent.grok.GroqProvider
import com.universal.agent.grok.OrbitModels
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ScopedImageGrantTest {
    private val synthetic="data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a5Z8AAAAASUVORK5CYII="
    private val scope=ScopedImageGrant.Scope("synthetic.app",8,"xai","test-vision-model")
    private val geometry=JSONObject().put("width",1).put("height",1).put("imageWidth",1).put("imageHeight",1)

    @Test fun exactSyntheticFrameReusedWithoutSecondApprovalAndReallyEntersRequest() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            repeat(2) { server.enqueue(MockResponse().setBody("""{"status":"completed","output":[]}""")) }
            val provider=GrokProvider("synthetic-key",scope.model,baseUrl=server.url("/v1").toString().trimEnd('/'))
            val grant=ScopedImageGrant(true)
            var prompts=0
            repeat(2) {
                if(grant.decision(scope,synthetic)==PREVIEW) { prompts++;grant.record(scope,synthetic,true) }
                val input=JSONArray()
                ScopedImageGrant.appendExact(input,synthetic,geometry,"Synthetic only")
                provider.respond(input,JSONArray(),"Look at the synthetic image","auto")
                val wire=JSONObject(server.takeRequest().body.readUtf8())
                assertEquals(scope.model,wire.getString("model"))
                val image=wire.getJSONArray("input").getJSONObject(0).getJSONArray("content").getJSONObject(1)
                assertEquals("input_image",image.getString("type"))
                assertEquals(synthetic,image.getString("image_url"))
            }
            assertEquals(1,prompts)
            assertEquals(PREVIEW,grant.decision(scope,synthetic.dropLast(5)+"AAAA="))
        }
    }

    @Test fun sameSyntheticRepresentationReachesAChatCompletionsVisionEndpoint() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val observation=JSONObject().put("description","Synthetic blank frame").put("blockingOverlay",false)
                .put("foregroundBounds",JSONObject().put("left",0).put("top",0).put("right",1).put("bottom",1))
                .put("controls",JSONArray())
            server.enqueue(MockResponse().setBody(JSONObject().put("choices",JSONArray().put(JSONObject()
                .put("finish_reason","stop").put("message",JSONObject().put("content",observation.toString())))).toString()))
            val base=server.url("/v1").toString().trimEnd('/')
            val model="qwen/qwen3.8-27b"
            val provider=GroqProvider("synthetic-key",model,baseUrl=base,visionModel=model)
            val input=JSONArray()
            ScopedImageGrant.appendExact(input,synthetic,geometry,"Synthetic only")
            provider.inspectImage(input)
            val wire=JSONObject(server.takeRequest().body.readUtf8())
            assertEquals(model,wire.getString("model"))
            val messages=wire.getJSONArray("messages")
            val images=(0 until messages.length()).mapNotNull { messages.getJSONObject(it).optJSONArray("content") }
                .flatMap { parts -> (0 until parts.length()).mapNotNull { parts.optJSONObject(it)?.optJSONObject("image_url")?.optString("url") } }
            assertEquals(listOf(synthetic),images)
        }
    }

    @Test fun approvalDoesNotFollowAppWindowModelProviderOrClosedTask() {
        for(other in listOf(scope.copy(pkg="different.app"),scope.copy(window=9),
            scope.copy(provider="different"),scope.copy(model="different"))) {
            val grant=ScopedImageGrant(true)
            assertEquals(PREVIEW,grant.decision(scope,synthetic))
            grant.record(scope,synthetic,true)
            assertEquals(SEND_APPROVED,grant.decision(scope,synthetic))
            assertEquals(PREVIEW,grant.decision(other,synthetic))
            grant.clear()
            assertEquals(SKIP,grant.decision(scope,synthetic))
        }
        assertFalse(OrbitModels.vision("typhoon","typhoon-v2.5-30b-a3b-instruct"))
    }

    @Test fun automaticStepsDoNotApproveAnUnrelatedMutation() {
        val btn=JSONObject().put("id","0.1").put("text","More options").put("viewId","synthetic.app:id/menu_button")
            .put("enabled",true).put("clickable",true)
        val frame=JSONObject().put("package",scope.pkg).put("windowId",8).put("width",100).put("height",100)
            .put("nodes",JSONArray().put(btn))
        val args=JSONObject().put("id","0.1")
        assertTrue(ReviewedAppControl.automaticStep("tap",args,frame,scope.pkg,"Open app options"))
        btn.put("text","Send")
        assertFalse(ReviewedAppControl.automaticStep("tap",args,frame,scope.pkg,"Open app options"))
        btn.put("text","Buy now")
        assertFalse(ReviewedAppControl.automaticStep("tap",args,frame,scope.pkg,"Open app options"))
    }
}
