package com.universal.agent.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.Socket

class LocalStaticServerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun acceptsOnlyNamedSupportedDocuments() {
        for (name in listOf("txt", ".html", "/report.txt", "../note.md", "thing.apk", "page.html "))
            assertEquals(false, GeneratedDocument.accepts(name))
        assertTrue(GeneratedDocument.accepts("Yeni Özet.HTML"))
    }

    @After
    fun tearDown() {
        LocalStaticServer.stop()
    }

    @Test
    fun servesHtmlFileOverLoopbackWithUtf8ContentType() {
        val downloads = tempFolder.newFolder("Download")
        val html = "<!doctype html><html><body>Saat 12:34</body></html>"
        val file = File(downloads, "clock.html").apply { writeText(html, Charsets.UTF_8) }

        val url = LocalStaticServer.urlFor(file, downloads, preferredPort = 0)
        assertNotNull(url)
        assertTrue(url!!.startsWith("http://127.0.0.1:"))
        assertTrue(url.endsWith("/clock.html"))

        val port = url.substringAfter("127.0.0.1:").substringBefore("/").toInt()
        val response = rawHttpGet(port, "/clock.html")
        assertTrue(response.startsWith("HTTP/1.1 200 OK"))
        assertTrue(response.contains("Content-Type: text/html; charset=utf-8"))
        assertTrue(response.endsWith(html))
        assertTrue(response.contains("Content-Security-Policy: default-src 'none'"))
        File(downloads, "private.txt").writeText("private")
        assertTrue(rawHttpGet(port, "/private.txt").startsWith("HTTP/1.1 404"))
    }

    @Test
    fun rejectsPathTraversalOutsideRootDir() {
        val downloads = tempFolder.newFolder("Download")
        val outside = tempFolder.newFile("outside.txt").apply { writeText("secret") }
        val inside = File(downloads, "ok.html").apply { writeText("<h1>ok</h1>") }

        val port = LocalStaticServer.ensureStarted(downloads, preferredPort = 0)
        assertEquals(null, LocalStaticServer.urlFor(outside, downloads, preferredPort = port))

        val traversal = rawHttpGet(port, "/../outside.txt")
        assertTrue(traversal.startsWith("HTTP/1.1 403") || traversal.startsWith("HTTP/1.1 404"))

        val encodedTraversal = rawHttpGet(port, "/%2e%2e/outside.txt")
        assertTrue(encodedTraversal.startsWith("HTTP/1.1 403") || encodedTraversal.startsWith("HTTP/1.1 404"))

        assertTrue(rawHttpGet(port, "/ok.html").startsWith("HTTP/1.1 200 OK"))
    }

    @Test
    fun returns404ForMissingFile() {
        val downloads = tempFolder.newFolder("Download")
        val port = LocalStaticServer.ensureStarted(downloads, preferredPort = 0)
        val response = rawHttpGet(port, "/missing.html")
        assertTrue(response.startsWith("HTTP/1.1 404 Not Found"))
    }

    private fun rawHttpGet(port: Int, path: String): String =
        Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 3_000
            socket.getOutputStream().write(
                "GET $path HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nConnection: close\r\n\r\n"
                    .toByteArray(Charsets.ISO_8859_1)
            )
            socket.getOutputStream().flush()
            socket.getInputStream().readBytes().toString(Charsets.UTF_8)
        }
}
