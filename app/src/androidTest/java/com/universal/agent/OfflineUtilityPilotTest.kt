package com.universal.agent

import android.content.ContentValues
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaExtractor
import android.media.MediaFormat
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.YearMonth
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class OfflineUtilityPilotTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun trimsSilentAacWithoutPlayingOrOverwritingIt() {
        val cache = context.cacheDir
        val input = File.createTempFile("orbit-audio-synthetic-", ".m4a", cache)
        val output = File.createTempFile("orbit-clip-synthetic-", ".m4a", cache)
        try {
            EmulatorAudioClipTest().fixture(input)
            val bytes = input.readBytes()
            val resolver = context.contentResolver
            val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, "orbit-synthetic-" + UUID.randomUUID() + ".m4a")
                put(MediaStore.Downloads.MIME_TYPE, "audio/mp4")
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }))
            try {
                checkNotNull(resolver.openOutputStream(uri)).use { it.write(bytes) }
                val range = checkNotNull(AudioClip.parse("Ses kaydının 2. saniyesinden 5. saniyesine kadar kes"))
                val clip = AudioClip.clip(cache, resolver, uri, range) as AudioClip.Result.Ready
                output.writeBytes(clip.bytes)
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(output.absolutePath)
                    val len = extractor.getTrackFormat(0).getLong(MediaFormat.KEY_DURATION)
                    assertTrue("AAC clip duration: $len", len in 2_800_000L..3_200_000L)
                } finally { extractor.release() }
                assertArrayEquals(bytes, checkNotNull(resolver.openInputStream(uri)).use { it.readBytes() })
                assertEquals(AudioClip.Result.Outside, AudioClip.clip(cache, resolver, uri, AudioClip.Range(4,11)))
            } finally { assertEquals(1, resolver.delete(uri, null, null)) }
        } finally { input.delete(); output.delete() }
    }

    @Test fun qrRoundTripPreservesTurkishTextWithoutOpeningAnything() {
        val text = "Örnek not: içerik yalnızca yazı olarak görüntülensin"
        val literal = checkNotNull(TextQr.payload("Metin QR oluştur: $text"))
        val qr = LinkQr.matrixForLiteral(literal, 384)
        val pixels = IntArray(qr.width * qr.height) {
            if (qr[it % qr.width, it / qr.width]) Color.BLACK else Color.WHITE
        }
        assertEquals(ScreenshotQr.Result.Text(text), ScreenshotQr.decodePixels(pixels, qr.width, qr.height))
    }

    @Test fun recordsRejectOverlapAcrossMidnightInAnIsolatedLedger() {
        val folder = File(context.cacheDir, "orbit-ledger-fixture-" + UUID.randomUUID()).apply { check(mkdir()) }
        val isolated = object : ContextWrapper(context) {
            override fun getNoBackupFilesDir(): File = folder
        }
        fun entry(prompt:String) = (ShiftLedger.parse(prompt) as ShiftLedger.Command.Add).entry
        try {
            val night = entry("Vardiya kaydı: 2027-01-31 22:00-02:00, yarım saat mola")
            val overlapping = entry("Vardiya kaydı: 2027-02-01 01:30-04:00")
            assertEquals(ShiftLedger.Result.SAVED, ShiftLedger.add(isolated, night))
            assertEquals(ShiftLedger.Result.EXISTS, ShiftLedger.add(isolated, night))
            assertEquals(ShiftLedger.Result.OVERLAP, ShiftLedger.add(isolated, overlapping))
            assertEquals(listOf(night), ShiftLedger.month(isolated, YearMonth.of(2027,1)))
            assertEquals(210, night.net)
            assertEquals(ShiftLedger.Result.DELETED, ShiftLedger.delete(isolated, night))
            assertEquals(emptyList<ShiftLedger.Entry>(), ShiftLedger.month(isolated, YearMonth.of(2027,1)))
        } finally {
            folder.listFiles()?.forEach { assertTrue(it.isFile && it.canonicalFile.parentFile == folder.canonicalFile && it.delete()) }
            assertTrue(folder.delete())
        }
    }
}
