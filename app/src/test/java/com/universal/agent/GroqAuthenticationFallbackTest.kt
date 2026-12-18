package com.universal.agent
import com.universal.agent.grok.GroqProvider
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.MockResponse
import org.junit.Assert.*
import org.junit.Test

class GroqAuthenticationFallbackTest {
    @Test fun expiredCredentialUsesStoredBackupAndDoesNotExposeSecrets()=runBlocking {
        val server=MockWebServer();server.start()
        server.enqueue(MockResponse().setResponseCode(401).setBody("{}"))
        server.enqueue(MockResponse().setBody("{\"data\":[{\"id\":\"model-ok\"}]}"))
        val changes=mutableListOf<String>()
        try {
            val p=GroqProvider("expired","model",baseUrl=server.url("/v1").toString().trimEnd('/'),fallbackKeys=listOf("backup"),onQuotaKeyChanged={changes.add(it)})
            assertEquals(listOf("model-ok"),p.models());assertEquals(listOf("backup"),changes)
            assertEquals("Bearer expired",server.takeRequest().getHeader("Authorization"))
            assertEquals("Bearer backup",server.takeRequest().getHeader("Authorization"))
        } finally {server.shutdown()}
    }
    @Test fun allRejectedCredentialsAreTriedOnceWithoutLooping()=runBlocking {
        val server=MockWebServer();server.start();repeat(2) {server.enqueue(MockResponse().setResponseCode(401))}
        try {
            val p=GroqProvider("first-secret","model",baseUrl=server.url("/v1").toString().trimEnd('/'),fallbackKeys=listOf("second-secret","first-secret"))
            try {p.models();fail("Must fail after the stored credentials are exhausted")}
            catch(e:java.io.IOException) {assertFalse(e.message.orEmpty().contains("secret"))}
            assertEquals(2,server.requestCount)
        } finally {server.shutdown()}
    }
}
