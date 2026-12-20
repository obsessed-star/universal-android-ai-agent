package com.universal.agent.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

internal object LocalShellRunner {
    data class ShellResult(
        val exitCode: Int,
        val output: String,
        val timedOut: Boolean
    )

    private val BLOCKED_PATTERNS = listOf(
        Regex("""(?i)\brm\s+-r"""),
        Regex("""(?i)\brm\s+-f\s+/"""),
        Regex("""(?i)\bmkfs\b"""),
        Regex("""(?i)\bdd\s+if="""),
        Regex("""(?i)\breboot\b"""),
        Regex("""(?i)\bshutdown\b"""),
        Regex("""(?i)\bpoweroff\b"""),
        Regex("""(?i)(?:^|[;&|]\s*)su\b"""),
        Regex(""":\(\)\s*\{"""),
        Regex("""(?i)\bchmod\s+777\s+/"""),
        Regex(""">\s*/dev/(?!null\b)""")
    )

    fun isBlocked(command: String): Boolean {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return true
        return BLOCKED_PATTERNS.any { it.containsMatchIn(trimmed) }
    }

    suspend fun run(
        command: String,
        timeoutMs: Long = 15_000L,
        maxOutputChars: Int = 4_000
    ): ShellResult = withContext(Dispatchers.IO) {
        val trimmed = command.trim()
        require(trimmed.isNotBlank()) { "Shell command must not be blank." }
        require(!isBlocked(trimmed)) { "Blocked unsafe shell command." }

        val process = ProcessBuilder("/system/bin/sh", "-c", trimmed)
            .redirectErrorStream(true)
            .start()

        val buffer = StringBuilder()
        val readerThread = Thread {
            runCatching {
                InputStreamReader(process.inputStream, Charsets.UTF_8).use { reader ->
                    val chunk = CharArray(512)
                    while (buffer.length < maxOutputChars) {
                        val read = reader.read(chunk)
                        if (read <= 0) break
                        val remaining = maxOutputChars - buffer.length
                        buffer.append(chunk, 0, minOf(read, remaining))
                    }
                }
            }
        }.apply {
            isDaemon = true
            start()
        }

        val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) {
            process.destroyForcibly()
            readerThread.join(500L)
            return@withContext ShellResult(
                exitCode = -1,
                output = buffer.toString(),
                timedOut = true
            )
        }
        readerThread.join(1_000L)
        ShellResult(
            exitCode = process.exitValue(),
            output = buffer.toString(),
            timedOut = false
        )
    }

    fun formatSummary(command: String, result: ShellResult): String {
        val cleanOut = result.output.trim()
        return when {
            result.timedOut -> {
                val base = "$ $command (timed out)"
                if (cleanOut.isNotEmpty()) "$base\n$cleanOut" else base
            }
            cleanOut.isNotEmpty() -> "$ $command\n$cleanOut"
            else -> "$ $command (exit ${result.exitCode})"
        }
    }
}
