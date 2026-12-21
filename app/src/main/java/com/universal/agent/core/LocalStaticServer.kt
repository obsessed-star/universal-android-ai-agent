package com.universal.agent.core

import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.Executors

/**
 * Lightweight loopback-only (127.0.0.1) HTTP server that lets Android browsers preview
 * local HTML/web files created in Downloads without hitting file:// ERR_ACCESS_DENIED.
 */
internal object LocalStaticServer {
    const val DEFAULT_PORT = 18472

    private val lock = Any()
    private var serverSocket: ServerSocket? = null
    private var activeRoot: File? = null
    private var snapshots = java.util.concurrent.ConcurrentHashMap<File,ByteArray>()
    private var restricted = false
    private var published = java.util.concurrent.ConcurrentHashMap.newKeySet<File>()
    private var activePort: Int = -1
    private val workerPool = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "OrbitStaticWorker").apply { isDaemon = true }
    }

    fun ensureStarted(rootDir: File, preferredPort: Int = DEFAULT_PORT, restrict: Boolean = false): Int = synchronized(lock) {
        val canonicalRoot = rootDir.canonicalFile
        val existing = serverSocket
        if (existing != null && !existing.isClosed && activeRoot == canonicalRoot && activePort > 0 && restricted == restrict) {
            return activePort
        }
        stopLocked()
        val loopback = InetAddress.getByName("127.0.0.1")
        val socket = try {
            ServerSocket(preferredPort, 16, loopback)
        } catch (_: Exception) {
            ServerSocket(0, 16, loopback)
        }
        serverSocket = socket
        activeRoot = canonicalRoot
        activePort = socket.localPort
        val boundRoot = canonicalRoot
        restricted = restrict
        published = java.util.concurrent.ConcurrentHashMap.newKeySet<File>()
        snapshots = java.util.concurrent.ConcurrentHashMap()
        val verifiedBodies = snapshots
        val visible = if (restrict) published else null
        val acceptThread = Thread({
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                workerPool.execute { handleClient(client, boundRoot, visible, verifiedBodies) }
            }
        }, "OrbitStaticServer").apply { isDaemon = true }
        acceptThread.start()
        return activePort
    }

    fun urlFor(file: File, rootDir: File, preferredPort: Int = DEFAULT_PORT, verified: ByteArray? = null): String? = runCatching {
        val canonicalRoot = rootDir.canonicalFile
        val canonicalFile = file.canonicalFile
        val rootPath = canonicalRoot.toPath()
        val filePath = canonicalFile.toPath()
        if (!filePath.startsWith(rootPath) || !canonicalFile.isFile || !canonicalFile.canRead()) {
            return null
        }
        val relative = rootPath.relativize(filePath)
        val encoded = (0 until relative.nameCount).joinToString("/") { idx ->
            URLEncoder.encode(relative.getName(idx).toString(), "UTF-8").replace("+", "%20")
        }
        if (encoded.isBlank()) return null
        val port = synchronized(lock) {
            ensureStarted(canonicalRoot, preferredPort, restrict = true).also {
                if (verified != null) {
                    if (!canonicalFile.readBytes().contentEquals(verified)) return null
                    snapshots[canonicalFile] = verified.copyOf()
                } else snapshots.remove(canonicalFile)
                published.add(canonicalFile)
            }
        }
        "http://127.0.0.1:$port/$encoded"
    }.getOrNull()

    fun stop() = synchronized(lock) {
        stopLocked()
    }

    private fun stopLocked() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeRoot = null
        activePort = -1
    }

    private fun handleClient(socket: Socket, rootDir: File, visible: Set<File>?, snapshots: Map<File,ByteArray>) {
        socket.use { conn ->
            runCatching {
                conn.soTimeout = 5_000
                val reader = BufferedReader(InputStreamReader(conn.getInputStream(), Charsets.ISO_8859_1))
                val out = conn.getOutputStream()
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) {
                    sendStatus(out, 400, "Bad Request")
                    return
                }
                val method = parts[0].uppercase()
                if (method != "GET" && method != "HEAD") {
                    sendStatus(out, 405, "Method Not Allowed")
                    return
                }
                val rawTarget = parts[1].substringBefore('?').substringBefore('#')
                val decoded = runCatching { URLDecoder.decode(rawTarget, "UTF-8") }.getOrElse {
                    sendStatus(out, 400, "Bad Request")
                    return
                }
                val normalized = decoded.trimStart('/')
                if (normalized.isEmpty() || normalized.contains('\u0000') || normalized.contains('\\')) {
                    sendStatus(out, 403, "Forbidden")
                    return
                }
                val segments = normalized.split('/')
                if (segments.any { it == ".." || it == "." || it.isEmpty() }) {
                    sendStatus(out, 403, "Forbidden")
                    return
                }
                val target = File(rootDir, normalized).canonicalFile
                if (!target.toPath().startsWith(rootDir.toPath())) {
                    sendStatus(out, 403, "Forbidden")
                    return
                }
                if ((visible != null && target !in visible) || !target.isFile || !target.canRead()) {
                    sendStatus(out, 404, "Not Found")
                    return
                }
                val expected = snapshots[target]
                val current = if (method == "GET" || expected != null) target.readBytes() else null
                if (expected != null && !expected.contentEquals(current)) {
                    sendStatus(out, 409, "Conflict")
                    return
                }
                val body = if (method == "GET") current else null
                val contentLength = current?.size?.toLong() ?: target.length()
                val header = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: ").append(contentTypeFor(target.extension)).append("\r\n")
                    append("Content-Length: ").append(contentLength).append("\r\n")
                    if (visible != null) {
                        append("X-Content-Type-Options: nosniff\r\n")
                        append("Content-Security-Policy: default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; media-src data:; font-src data:; form-action 'none'; base-uri 'none'; frame-ancestors 'none'\r\n")
                    }
                    append("Cache-Control: no-store\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(header.toByteArray(Charsets.ISO_8859_1))
                if (body != null) out.write(body)
                out.flush()
            }
        }
    }

    private fun sendStatus(out: OutputStream, code: Int, text: String) {
        val body = "$code $text\n".toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 $code $text\r\n" +
            "Content-Type: text/plain; charset=utf-8\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.ISO_8859_1))
        out.write(body)
        out.flush()
    }

    private fun contentTypeFor(extension: String): String = when (extension.lowercase()) {
        "html", "htm" -> "text/html; charset=utf-8"
        "css" -> "text/css; charset=utf-8"
        "js", "mjs" -> "application/javascript; charset=utf-8"
        "json" -> "application/json; charset=utf-8"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        else -> "text/plain; charset=utf-8"
    }
}
