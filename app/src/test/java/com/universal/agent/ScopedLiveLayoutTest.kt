package com.universal.agent

import com.universal.agent.core.ScopedImageGrant
import com.universal.agent.core.ScopedLiveLayout
import com.universal.agent.grok.GrokProvider
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.Base64
import javax.imageio.ImageIO

class ScopedLiveLayoutTest {
    private val scope=ScopedImageGrant.Scope("synthetic.layout",7,"fake-vision","synthetic-model")
    private fun screen(top:Int=20,label:String="Synthetic content",pkg:String=scope.pkg,window:Int=scope.window):JSONObject =
        JSONObject().put("package",pkg).put("windowId",window).put("width",200).put("height",320)
            .put("nodes",JSONArray().put(JSONObject().put("id","0.1").put("text",label).put("clickable",true)
                .put("bounds",JSONArray(listOf(10,top,160,top+30)))))

    @Test fun twoDifferentLiveLayoutsReachTheSelectedFakeModelWithOneTaskGrant() = runBlocking {
        MockWebServer().use { fake ->
            fake.start()
            repeat(2) { fake.enqueue(MockResponse().setBody("""{"status":"completed","output":[]}""")) }
            val provider=GrokProvider("synthetic-only",scope.model,baseUrl=fake.url("/v1").toString().trimEnd('/'))
            val granted=ScopedLiveLayout.Grant(scope)
            val sent=mutableListOf<String>()
            for(top in listOf(20,150)) {
                val frame=checkNotNull(granted.frame(scope,true,screen(top)))
                val data=frame.getString("image")
                frame.remove("image")
                val input=JSONArray()
                ScopedImageGrant.appendExact(input,data,frame,"Synthetic layout test only")
                provider.respond(input,JSONArray(),"Synthetic test","auto")
                val wire=JSONObject(fake.takeRequest().body.readUtf8())
                assertEquals(scope.model,wire.getString("model"))
                val media=wire.getJSONArray("input").getJSONObject(0).getJSONArray("content").getJSONObject(1)
                val encoded=media.getString("image_url")
                assertEquals(data,encoded)
                val pixels=ImageIO.read(ByteArrayInputStream(Base64.getDecoder().decode(encoded.substringAfter(','))))
                assertEquals(200,pixels.width)
                assertEquals(320,pixels.height)
                assertFalse(wire.toString().contains("Synthetic content"))
                sent+=encoded
            }
            assertNotEquals(sent[0],sent[1])
            granted.stop()
            assertNull(granted.frame(scope,true,screen(180)))
            assertEquals(2,fake.requestCount)
        }
    }

    @Test fun changedAppWindowProviderOrModelStopsTheOldGrant() {
        val changed=listOf(scope.copy(pkg="other.app"),scope.copy(window=12),
            scope.copy(provider="different"),scope.copy(model="other"))
        for(other in changed) {
            val granted=ScopedLiveLayout.Grant(scope)
            assertNotNull(granted.frame(scope,true,screen()))
            assertNull(granted.frame(other,true,screen(pkg=other.pkg,window=other.window)))
            assertFalse(granted.active)
            assertNull(granted.frame(scope,true,screen()))
        }
    }

    @Test fun blockedWindowsHaveNoFrameAndTextCannotChangeTheRenderedImage() {
        val a=ScopedLiveLayout.Grant(scope)
        assertNull(a.frame(scope,false,screen()))
        assertFalse(a.active)
        val b=ScopedLiveLayout.Grant(scope)
        val secret=screen()
        secret.getJSONArray("nodes").getJSONObject(0).put("password",true)
        assertNotNull(b.frame(scope,true,secret))
        val c=ScopedLiveLayout.Grant(scope)
        assertEquals(c.frame(scope,true,screen(label="First text"))?.getString("image"),
            c.frame(scope,true,screen(label="Different text"))?.getString("image"))
    }
}
