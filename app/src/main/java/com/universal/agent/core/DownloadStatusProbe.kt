package com.universal.agent.core

import android.os.Environment
import kotlinx.coroutines.delay
import java.io.File
import java.io.RandomAccessFile

internal object DownloadStatusProbe {
    data class ApkDownloadState(
        val fileName: String,
        val bytes: Long,
        val complete: Boolean,
        val inProgress: Boolean
    )

    private const val MIN_ZIP_EOCD_SIZE = 22L
    private const val MAX_EOCD_SCAN_BYTES = 65_557

    private fun matches(app: String, name: String): Boolean {
        val key = app.filter { it.isLetterOrDigit() }
        return key.length >= 3 && name.filter { it.isLetterOrDigit() }.contains(key, ignoreCase = true)
    }

    fun hasVisibleCandidate(app: String, observation: String) = observation.lineSequence().any { row ->
        val name = row.substringBefore(" | ").trim()
        name.endsWith(".apk", ignoreCase = true) && '/' !in name && ':' !in name && matches(app,name.dropLast(4))
    }

    fun isCompleteApkZip(file: File): Boolean {
        if (!file.isFile) return false
        val len = file.length()
        if (len < MIN_ZIP_EOCD_SIZE) return false
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val scanLen = minOf(len, MAX_EOCD_SCAN_BYTES.toLong()).toInt()
                val startOffset = len - scanLen
                val tail = ByteArray(scanLen)
                raf.seek(startOffset)
                raf.readFully(tail)
                for (i in tail.size - MIN_ZIP_EOCD_SIZE.toInt() downTo 0) {
                    if (tail[i] == 0x50.toByte() &&
                        tail[i + 1] == 0x4B.toByte() &&
                        tail[i + 2] == 0x05.toByte() &&
                        tail[i + 3] == 0x06.toByte()
                    ) {
                        return@use true
                    }
                }
                false
            }
        }.getOrDefault(false)
    }

    fun inspectApkDownload(
        requestedApp: String,
        downloadsDir: File?,
        nowMs: Long = System.currentTimeMillis()
    ): ApkDownloadState? {
        if (downloadsDir == null || !downloadsDir.isDirectory || requestedApp.isBlank()) return null
        val files = runCatching { downloadsDir.listFiles() }.getOrNull() ?: return null
        val tempInProgress = files.filter { f ->
            f.isFile &&
                (f.name.contains(requestedApp, ignoreCase = true) || matches(requestedApp, f.nameWithoutExtension)) &&
                (f.name.endsWith(".crdownload", ignoreCase = true) ||
                    f.name.endsWith(".part", ignoreCase = true) ||
                    f.name.endsWith(".tmp", ignoreCase = true))
        }.maxByOrNull { it.lastModified() }

        val apks = files.filter { f ->
            f.isFile && f.length() > 0L &&
                f.name.endsWith(".apk", ignoreCase = true) &&
                (f.name.contains(requestedApp, ignoreCase = true) || matches(requestedApp, f.nameWithoutExtension))
        }.sortedByDescending { it.lastModified() }

        val completeApk = apks.firstOrNull { isCompleteApkZip(it) }
        if (completeApk != null) {
            val fresh = (nowMs - completeApk.lastModified()) < 3_000L
            return ApkDownloadState(
                fileName = completeApk.name,
                bytes = completeApk.length(),
                complete = true,
                inProgress = fresh
            )
        }

        val partialApk = apks.firstOrNull() ?: tempInProgress ?: return null
        return ApkDownloadState(
            fileName = partialApk.name,
            bytes = partialApk.length(),
            complete = false,
            inProgress = true
        )
    }

    suspend fun inspectApkDownloadLive(
        requestedApp: String,
        downloadsDir: File? = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    ): ApkDownloadState? {
        val first = inspectApkDownload(requestedApp, downloadsDir) ?: return null
        if (first.complete) return first
        delay(600L)
        return inspectApkDownload(requestedApp, downloadsDir) ?: first
    }
}
