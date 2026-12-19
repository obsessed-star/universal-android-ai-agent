package com.universal.agent.core

import java.io.File

/** Resolve explicit shell redirects to Downloads. Only inspect new/changed regular files there. */
internal class ShellOutputCheck private constructor(
    private val directory: File, private val targets: Map<File, Stamp?>
) {
    private data class Stamp(val length: Long, val modified: Long)
    companion object {
        private val redirect = Regex("""(?<![2-9>])(?:1)?>>?\s*(?:"([^"]+)"|'([^']+)'|([^\s;&|'"<>]+))""")
        private val textTypes = setOf("html", "htm", "css", "js", "txt", "md", "json", "csv", "xml", "svg")

        private fun stamp(file: File): Stamp? =
            if (file.isFile) Stamp(file.length(), file.lastModified()) else null

        fun capture(command: String, downloads: File): ShellOutputCheck {
            val targets = mutableMapOf<File, Stamp?>()
            for (match in redirect.findAll(command)) {
                val path = match.groupValues.drop(1).first { it.isNotEmpty() }
                val prefix = listOf("/sdcard/Download/", "/storage/emulated/0/Download/", downloads.path + "/")
                    .firstOrNull { path.startsWith(it) } ?: continue
                val relative = path.removePrefix(prefix)
                if (relative.isBlank() || relative.contains('$') || relative.contains('\n') ||
                    relative.split('/').any { it == ".." || it == "." }) continue
                val file = File(downloads, relative)
                require(file.canonicalFile.toPath().startsWith(downloads.canonicalFile.toPath())) {
                    "Cannot safely verify output outside Downloads."
                }
                targets[file] = stamp(file)
            }
            return ShellOutputCheck(downloads, targets)
        }
    }

    fun writtenWebFiles(): List<File> = targets.keys.filter { file ->
        file.extension.lowercase() in setOf("html", "htm") && file.isFile && file.canRead()
    }

    fun readBack(): List<String> = targets.map { (file, before) ->
        val root = directory.canonicalFile.toPath()
        check(file.canonicalFile.toPath().startsWith(root) && file.isFile && file.canRead()) {
            "No readable output at " + file.name
        }
        val after = checkNotNull(stamp(file))
        check(after != before) { "No confirmed write to " + file.name }
        val bytes = file.inputStream().buffered().use { input ->
            val buf = ByteArray(800)
            val count = input.read(buf)
            check(count > 0) { "Empty output at " + file.name }
            buf.copyOf(count)
        }
        val includeSample = before == null && file.extension.lowercase() in textTypes && !bytes.contains(0.toByte())
        "Read back " + file.name + " (" + after.length + " bytes)" +
            if (includeSample) ": " + String(bytes, Charsets.UTF_8) else ""
    }
}
