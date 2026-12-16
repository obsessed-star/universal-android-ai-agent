package com.universal.agent.mcp

import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.AgentState
import com.universal.agent.tools.AndroidToolExecutor
import com.universal.agent.tools.ToolCatalog
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean

/** Android-native, stateless Streamable HTTP JSON-RPC adapter, no desktop JVM MCP SDK. */
class LocalMcpServer {
    companion object { @Volatile var active: LocalMcpServer? = null; const val PORT = 8766 }
    private var server: ServerSocket? = null
    private var scope: CoroutineScope? = null
    private val busy = AtomicBoolean(false)
    var token: String = ""; private set
    fun start() {
        check(active == null) { "MCP is already running" }
        check(AgentAccessibilityService.instance != null) { "Enable the Orbit accessibility service first." }
        token = ByteArray(32).apply { SecureRandom().nextBytes(this) }.joinToString("") { "%02x".format(it) }
        server = ServerSocket(PORT, 4, InetAddress.getByName("127.0.0.1"))
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        active = this; AgentState.mcp.value = "On • 127.0.0.1:$PORT/mcp"
        AgentAccessibilityService.instance?.let { service -> service.mainExecutor.execute { service.showStop() } }
        scope!!.launch {
            while(isActive) {
                val socket = try { server?.accept() ?: break } catch (_: Exception) { break }
                launch { socket.use { runCatching { serve(it) } } }
            }
        }
    }
    fun stop() {
        server?.close(); scope?.cancel(); server = null; token = ""
        if (active === this) active = null
        AgentAccessibilityService.instance?.let { service -> service.mainExecutor.execute { if(!AgentState.running.value) service.hideStop(); service.approval.cancel() } }
        AgentState.mcp.value = "Off • Local connections only"
    }
    private suspend fun serve(socket: Socket) {
        socket.soTimeout = 8000
        val input = socket.getInputStream().buffered()
        fun line(): String {
            val bytes = ArrayList<Byte>()
            while(bytes.size < 8192) { val b = input.read(); if(b == -1) error("Connection closed"); if(b == 10) return bytes.toByteArray().toString(Charsets.US_ASCII).trimEnd('\r'); bytes.add(b.toByte()) }
            error("Header too long")
        }
        val first = line().split(' ')
        val headers = mutableMapOf<String,String>()
        var count = 0
        while(true) {
            val header = line(); if (header.isEmpty()) break
            require(++count <= 40) { "Too many headers" }
            val pair = header.split(':', limit=2); require(pair.size == 2); headers[pair[0].lowercase()] = pair[1].trim()
        }
        if (first.size != 3 || first[1] != "/mcp") { reply(socket, 404); return }
        val origin = headers["origin"]
        if (origin != null && origin !in setOf("http://127.0.0.1:$PORT", "http://localhost:$PORT")) { reply(socket, 403); return }
        if (headers["host"] !in setOf("127.0.0.1:$PORT", "localhost:$PORT")) { reply(socket, 403); return }
        if (!MessageDigest.isEqual(headers["authorization"].orEmpty().toByteArray(), "Bearer $token".toByteArray())) { reply(socket, 401); return }
        if (first[0] != "POST") { reply(socket, 405); return }
        if (headers.containsKey("transfer-encoding") || headers["content-type"]?.startsWith("application/json") != true) { reply(socket, 400); return }
        val length = headers["content-length"]?.toIntOrNull() ?: 0
        if (length !in 1..65536) { reply(socket, 400); return }
        val bytes = ByteArray(length); var read = 0
        while(read < length) { val n = input.read(bytes, read, length-read); if(n < 0) error("Missing request"); read += n }
        val request = try { JSONObject(bytes.toString(Charsets.UTF_8)) } catch (_: Exception) { reply(socket, 400); return }
        if (request.optString("method") == "tools/call" && request.optJSONObject("params")?.optString("name") == "stop_task") {
            withContext(Dispatchers.Main) { com.universal.agent.core.AgentController.stop(); AgentAccessibilityService.instance?.approval?.cancel() }
            reply(socket, 200, JSONObject().put("jsonrpc", "2.0").put("id", request.opt("id") ?: JSONObject.NULL)
                .put("result", JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", "{\"ok\":true,\"stopped\":true}")))).toString())
            return
        }
        if (!busy.compareAndSet(false, true)) { reply(socket, 409); return }
        try {
            val response = withTimeout(55000) { dispatch(request) }
            if (response == null) reply(socket, 202) else reply(socket, 200, response.toString())
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            reply(socket, 200, JSONObject().put("jsonrpc", "2.0").put("id", request.opt("id") ?: JSONObject.NULL)
                .put("error", JSONObject().put("code", -32602).put("message", e.message ?: "Invalid request")).toString())
        } finally { busy.set(false) }
    }
    private fun reply(socket: Socket, code: Int, body: String = "") {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val reason = when(code) { 200 -> "OK"; 202 -> "Accepted"; 400 -> "Bad Request"; 401 -> "Unauthorized"; 403 -> "Forbidden"; 404 -> "Not Found"; 405 -> "Method Not Allowed"; 409 -> "Conflict"; else -> "Error" }
        socket.getOutputStream().apply {
            write("HTTP/1.1 $code $reason\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII)); write(bytes); flush()
        }
    }
    suspend fun dispatch(request: JSONObject): JSONObject? {
        require(request.optString("jsonrpc") == "2.0") { "JSON-RPC 2.0 required" }
        val method = request.getString("method")
        if (!request.has("id")) {
            require(method == "notifications/initialized" || method == "notifications/cancelled") { "Unsupported notification" }
            return null
        }
        val response = JSONObject().put("jsonrpc", "2.0").put("id", request.get("id"))
        val result = when(method) {
            "initialize" -> JSONObject().put("protocolVersion", "2025-11-25").put("capabilities", JSONObject().put("tools", JSONObject().put("listChanged", false)))
                .put("serverInfo", JSONObject().put("name", "Universal Android Agent").put("version", "0.1.0"))
            "ping" -> JSONObject()
            "tools/list" -> JSONObject().put("tools", JSONArray(ToolCatalog.deviceTools.map { it.mcp() }))
            "tools/call" -> {
                val params = request.getJSONObject("params")
                val name = params.getString("name"); val args = params.optJSONObject("arguments") ?: JSONObject()
                val service = AgentAccessibilityService.instance ?: error("Accessibility service is off")
                check(!AgentState.running.value) { "MCP controls are unavailable during a Grok task" }
                val executed = AndroidToolExecutor(service).execute(name, args)
                val content = JSONArray()
                val image = executed.optString("image"); executed.remove("image")
                content.put(JSONObject().put("type", "text").put("text", executed.toString()))
                if (image.isNotEmpty()) content.put(JSONObject().put("type", "image").put("mimeType", "image/jpeg").put("data", image.substringAfter(',')))
                JSONObject().put("content", content).put("isError", !executed.optBoolean("ok"))
            }
            else -> return response.put("error", JSONObject().put("code", -32601).put("message", "Method not found"))
        }
        return response.put("result", result)
    }
}
