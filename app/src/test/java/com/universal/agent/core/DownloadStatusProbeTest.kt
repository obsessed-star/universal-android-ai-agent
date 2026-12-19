package com.universal.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DownloadStatusProbeTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun writeValidZip(file: File) {
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write("manifest-data".toByteArray())
            zos.closeEntry()
        }
    }

    @Test
    fun isCompleteApkZip_distinguishesCompleteFromTruncated() {
        val valid = tempFolder.newFile("termux_valid.apk")
        writeValidZip(valid)
        assertTrue(DownloadStatusProbe.isCompleteApkZip(valid))

        val truncated = tempFolder.newFile("termux_partial.apk")
        val bytes = valid.readBytes()
        truncated.writeBytes(bytes.copyOf(maxOf(10, bytes.size / 2)))
        assertFalse(DownloadStatusProbe.isCompleteApkZip(truncated))

        val tiny = tempFolder.newFile("tiny.apk")
        tiny.writeBytes(byteArrayOf(1, 2, 3))
        assertFalse(DownloadStatusProbe.isCompleteApkZip(tiny))
    }

    @Test
    fun inspectApkDownload_prefersCompleteApkOverNewerPartialDuplicate() {
        val dir = tempFolder.newFolder("Download")
        val complete = File(dir, "com.termux_1022.apk")
        writeValidZip(complete)
        complete.setLastModified(1_000_000L)

        val partial = File(dir, "com.termux_1022-1.apk")
        partial.writeBytes(ByteArray(128) { 0x41 })
        partial.setLastModified(2_000_000L)

        val state = DownloadStatusProbe.inspectApkDownload("termux", dir, nowMs = 2_010_000L)
        assertNotNull(state)
        assertEquals("com.termux_1022.apk", state!!.fileName)
        assertTrue(state.complete)
        assertFalse(state.inProgress)
    }

    @Test
    fun inspectApkDownload_reportsInProgressForPartialOnlyAndNullForMissing() {
        val dir = tempFolder.newFolder("Download2")
        assertNull(DownloadStatusProbe.inspectApkDownload("termux", dir))

        val partial = File(dir, "com.termux_1022.apk")
        partial.writeBytes(ByteArray(256) { 0x50 })
        val state = DownloadStatusProbe.inspectApkDownload("termux", dir, nowMs = partial.lastModified() + 5_000L)
        assertNotNull(state)
        assertEquals("com.termux_1022.apk", state!!.fileName)
        assertFalse(state.complete)
        assertTrue(state.inProgress)
    }
}
