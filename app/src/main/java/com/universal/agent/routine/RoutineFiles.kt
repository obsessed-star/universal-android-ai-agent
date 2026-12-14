package com.universal.agent.routine

import android.content.ContentResolver
import androidx.core.content.edit
import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import java.io.File
import java.io.InputStream
import java.nio.file.Files

/** A single private override. Never fall back to a different program on a parse or read error. */
internal object RoutineFiles {
    private const val LIMIT = 64 * 1024
    private const val ASSET = "pipelines/mlbb-daily.json"
    private const val RECORD = "record_reward_replays"
    private fun overrideFile(context: Context) = AtomicFile(File(context.noBackupFilesDir, "orbit-pipeline.json"))

    fun recording(context: Context): Boolean =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean(RECORD, false)

    fun setRecording(context: Context, enabled: Boolean) {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit { putBoolean(RECORD, enabled) }
    }

    @Synchronized fun directory(context: Context): File {
        val dir = File(context.noBackupFilesDir, "orbit-replays")
        check(!Files.isSymbolicLink(dir.toPath()) && (dir.isDirectory || dir.mkdir()))
        return dir
    }

    @Synchronized fun clearRecordings(context: Context) {
        val files = checkNotNull(directory(context).listFiles())
        for (file in files) {
            check(!Files.isSymbolicLink(file.toPath()) && file.isFile && file.delete())
        }
    }

    // SAF providers can report an incorrect length. Enforce the byte limit on the actual stream.
    private fun read(input: InputStream): String = input.use {
        val bytes = ByteArray(LIMIT + 1)
        var count = 0
        while (count <= LIMIT) {
            val n = it.read(bytes, count, bytes.size - count)
            if (n < 0) break
            require(n > 0)
            count += n
        }
        require(count in 1..LIMIT)
        bytes.decodeToString(0, count, throwOnInvalidSequence = true)
    }

    fun readDocument(context: Context, uri: Uri): String {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        return read(checkNotNull(context.contentResolver.openInputStream(uri)))
    }

    @Synchronized fun imported(context: Context): Boolean {
        val file = overrideFile(context).baseFile
        return file.exists() || File(file.path + ".bak").exists()
    }

    @Synchronized fun load(context: Context): RewardPipeline {
        val input = if (imported(context)) overrideFile(context).openRead() else context.assets.open(ASSET)
        return RewardPipeline.parse(read(input))
    }

    @Synchronized fun importRaw(context: Context, raw: String) {
        require(raw.length in 1..LIMIT)
        val bytes = raw.encodeToByteArray(throwOnInvalidSequence = true)
        require(bytes.size <= LIMIT)
        RewardPipeline.parse(raw)
        val file = overrideFile(context)
        val output = file.startWrite()
        try {
            output.write(bytes)
            output.fd.sync()
            file.finishWrite(output)
        } catch (e: Exception) {
            file.failWrite(output)
            throw e
        }
        check(read(file.openRead()) == raw)
    }

    @Synchronized fun reset(context: Context) {
        overrideFile(context).delete()
        check(!imported(context))
    }
}
