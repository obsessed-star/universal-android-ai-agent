package com.universal.agent.core

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** A provider supplies data, never executable shell syntax. Create a fresh pending row,
 * verify its bytes locally, then publish. Only a row created here can be rolled back. */
internal object GeneratedDocument {
    val formats = mapOf("txt" to "text/plain", "md" to "text/markdown", "html" to "text/html",
        "csv" to "text/csv", "json" to "application/json")
    fun accepts(name: String) = '.' in name && name == name.trim() && name.length in 3..110 && !name.startsWith('.') &&
        name.none { it.isISOControl() || it in "/\\:*?\"<>|" } && name.substringAfterLast('.').lowercase() in formats

    fun previewBody(body: String, maxChars: Int = 12_000): String {
        if (body.length <= maxChars) return body
        val head = (maxChars * 2) / 3
        val tail = maxChars - head
        val omitted = body.length - head - tail
        return body.take(head) + "\n... [omitted $omitted chars of ${body.length} total] ...\n" + body.takeLast(tail)
    }

    data class Saved(val name: String, val body: String, val url: String?, val uri: android.net.Uri) {
        suspend fun checkCurrent(context: Context): Saved = withContext(Dispatchers.IO) {
            val actual = checkNotNull(context.contentResolver.openInputStream(uri)).use { it.readBytes() }
            check(actual.contentEquals(body.toByteArray())) { "Document changed after creation. Inspect before retrying." }
            this@Saved
        }
        fun receipt() = buildString {
            appendLine("Downloads/$name saved and read back (${body.toByteArray().size} bytes). Exact byte comparison passed.")
            if (url != null) appendLine("Preview URL: $url")
            appendLine(previewBody(body))
        }
    }
    suspend fun publish(context: Context, filename: String, content: String): Saved = withContext(Dispatchers.IO) {
        require(accepts(filename) && content.isNotBlank() && content.length <= 64_000)
        val resolver = context.contentResolver
        val mime = formats.getValue(filename.substringAfterLast('.').lowercase())
        val row = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, row))
        var published = false
        try {
            val bytes = content.toByteArray()
            checkNotNull(resolver.openOutputStream(uri)).use { it.write(bytes) }
            val read = checkNotNull(resolver.openInputStream(uri)).use { it.readBytes() }
            check(read.contentEquals(bytes)) { "File readback mismatch." }
            check(resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING,0) },null,null) == 1)
            // MediaStore can rename a pending file on publication to avoid a collision.
            val name = checkNotNull(resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),null,null,null))
                .use { check(it.moveToFirst()); it.getString(0) }
            val finalBytes = checkNotNull(resolver.openInputStream(uri)).use { it.readBytes() }
            check(finalBytes.contentEquals(bytes)) { "Published content changed." }
            val root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val url = if (mime == "text/html") {
                val target = File(root,name)
                check(target.readBytes().contentEquals(finalBytes)) { "Preview does not match published file." }
                checkNotNull(LocalStaticServer.urlFor(target,root,verified = finalBytes))
            } else null
            published = true
            Saved(name, read.toString(Charsets.UTF_8), url, uri)
        } finally {
            if (!published) runCatching { resolver.delete(uri, null, null) }
        }
    }
}
