package com.universal.agent

import com.universal.agent.grok.OrbitModels
import com.universal.agent.grok.OpenRouterNemotron
import com.universal.agent.grok.ZaiCloud
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OrbitModelsTest {
    @Test fun providerChoicesKeepFreeVisionDefaultAndDoNotOverlapWithPaidOpenRouter() {
        assertEquals("glm-4.6v-flash", OrbitModels.options("zai").first())
        listOf("groq","openrouter","typhoon","zai","claude").forEach {
            assertTrue(OrbitModels.options(it).distinct().size >= 2)
        }
        assertTrue(OrbitModels.options("openrouter").all { it.endsWith(":free") })
        assertTrue(OrbitModels.vision("zai",ZaiCloud.FREE_MODEL))
        assertFalse(OrbitModels.vision("zai",ZaiCloud.FREE_TEXT_MODEL))
        assertFalse(OrbitModels.vision("groq","openai/gpt-oss-120b"))
        assertFalse(OrbitModels.vision("openrouter","openai/gpt-oss-120b:free"))
    }

    @Test fun zaiVisionPassesInlineImageWithoutChangingModelOrRequestingNetworkImage() {
        val body=JSONObject("""{"messages":[{"role":"user","content":[{"type":"image_url","image_url":{"url":"data:image/png;base64,AA=="}}]}],"max_completion_tokens":140}""")
            .put("model",ZaiCloud.FREE_MODEL)
        val wire=ZaiCloud.request(body)
        assertEquals(ZaiCloud.FREE_MODEL,wire.getString("model"))
        assertEquals("data:image/png;base64,AA==",wire.getJSONArray("messages").getJSONObject(0)
            .getJSONArray("content").getJSONObject(0).getJSONObject("image_url").getString("url"))
        assertEquals(140,wire.getInt("max_tokens"))
        assertThrows(IllegalStateException::class.java) { ZaiCloud.request(body.put("model",ZaiCloud.FREE_TEXT_MODEL)) }
        assertThrows(IllegalArgumentException::class.java) { ZaiCloud.request(body.put("model","glm-4.6v")) }
    }

    @Test fun openrouterAlternateUsesExactFreeModelWithoutFallback() {
        val wire=OpenRouterNemotron.request(JSONObject().put("model","openai/gpt-oss-120b:free"))
        assertEquals("openai/gpt-oss-120b:free",wire.getString("model"))
        assertFalse(wire.getJSONObject("provider").getBoolean("allow_fallbacks"))
        assertThrows(IllegalArgumentException::class.java) {
            OpenRouterNemotron.request(JSONObject().put("model","openai/gpt-oss-120b"))
        }
    }
}
