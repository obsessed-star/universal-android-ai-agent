package com.universal.agent

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.PdfSlice
import com.universal.agent.core.PhotoPair
import com.universal.agent.core.PhotoRotation
import com.universal.agent.core.ZipPreview
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class OfflineMediaPilotTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver get() = context.contentResolver
    private fun <T> sample(bytes: ByteArray, mime: String, extension: String, block: (Uri) -> T): T {
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "orbit-synthetic-" + UUID.randomUUID() + "." + extension)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, "Download/")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { it.write(bytes) }
            return block(uri).also {
                assertArrayEquals(bytes, checkNotNull(resolver.openInputStream(uri)).use { input -> input.readBytes() })
            }
        } finally {
            assertEquals(1, resolver.delete(uri, null, null))
        }
    }
    private fun jpeg(width: Int, height: Int, color: Int): ByteArray {
        val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            image.eraseColor(color)
            return ByteArrayOutputStream().also { assertTrue(image.compress(Bitmap.CompressFormat.JPEG, 96, it)) }.toByteArray()
        } finally { image.recycle() }
    }

    @Test fun longThinPhotoRotatesWithoutZeroSizedPreview() {
        sample(jpeg(1800, 3, Color.RED), "image/jpeg", "jpg") { source ->
            val copy = checkNotNull(PhotoRotation.create(resolver, source, PhotoRotation.Turn.RIGHT)) {
                "A valid long thin JPEG could not be rotated"
            }
            try {
                assertEquals(3, copy.width)
                assertEquals(1800, copy.height)
                assertTrue(copy.preview.width >= 1)
                assertEquals(420, copy.preview.height)
            } finally { copy.preview.recycle() }
        }
    }

    @Test fun stackedPhotosKeepTheRightOrderAndOriginals() {
        sample(jpeg(80, 40, Color.RED), "image/jpeg", "jpg") { a ->
            sample(jpeg(40, 60, Color.BLUE), "image/jpeg", "jpg") { b ->
                val result = PhotoPair.create(resolver, a, b, PhotoPair.Layout.STACK) as PhotoPair.Result.Ready
                try {
                    val output = checkNotNull(BitmapFactory.decodeByteArray(result.copy.jpeg, 0, result.copy.jpeg.size))
                    try {
                        assertEquals(80, output.width)
                        assertEquals(100, output.height)
                        assertTrue(Color.red(output.getPixel(40, 20)) > 220)
                        assertTrue(Color.blue(output.getPixel(40, 70)) > 220)
                    } finally { output.recycle() }
                    assertEquals(PhotoPair.Result.Duplicate, PhotoPair.create(resolver, a, a, PhotoPair.Layout.STACK))
                } finally { result.copy.preview.recycle() }
            }
        }
    }

    @Test fun pdfCopiesOnlyTheRequestedPagesInRequestedOrder() {
        val doc = PdfDocument()
        val source = try {
            listOf(Color.RED, Color.GREEN, Color.BLUE).forEachIndexed { index, color ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(100, 150, index + 1).create())
                page.canvas.drawColor(color)
                doc.finishPage(page)
            }
            ByteArrayOutputStream().also { doc.writeTo(it) }.toByteArray()
        } finally { doc.close() }
        sample(source, "application/pdf", "pdf") { uri ->
            assertEquals(PdfSlice.Result.OutOfRange(3), PdfSlice.create(resolver, uri, listOf(9), context.cacheDir))
            val requestedRange = checkNotNull(PdfSlice.parse("PDF'den 2 ile 3 arasındaki sayfaları çıkar"))
            val range = PdfSlice.create(resolver, uri, requestedRange, context.cacheDir) as PdfSlice.Result.Ready
            assertEquals(listOf(2, 3), range.pages)
            val result = PdfSlice.create(resolver, uri, listOf(3, 1), context.cacheDir) as PdfSlice.Result.Ready
            assertEquals(listOf(3, 1), result.pages)
            val file = File.createTempFile("orbit-synthetic-pages", ".pdf", context.cacheDir)
            try {
                file.writeBytes(result.bytes)
                PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
                    assertEquals(2, pdf.pageCount)
                    for (index in 0..1) {
                        val bitmap = Bitmap.createBitmap(40, 60, Bitmap.Config.ARGB_8888)
                        try {
                            pdf.openPage(index).use { page ->
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            }
                            val color = bitmap.getPixel(20, 30)
                            assertTrue(if (index == 0) Color.blue(color) > 200 else Color.red(color) > 200)
                        } finally { bitmap.recycle() }
                    }
                }
            } finally { file.delete() }
        }
    }

    @Test fun archivePreviewListsFilesAndOnlyExtractsTheRequestedSample() {
        val payload = "Synthetic menu".toByteArray()
        val bytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { archive ->
                archive.putNextEntry(ZipEntry("docs/menu.txt")); archive.write(payload); archive.closeEntry()
                archive.putNextEntry(ZipEntry("docs/plan.txt")); archive.write("Synthetic plan".toByteArray()); archive.closeEntry()
            }
        }.toByteArray()
        sample(bytes, "application/zip", "zip") { uri ->
            val archive = checkNotNull(ZipPreview.inspect(context.cacheDir, resolver, uri))
            assertEquals(setOf("menu.txt", "plan.txt"), archive.items.map { it.name }.toSet())
            assertArrayEquals(payload, ZipPreview.extract(context.cacheDir, archive, archive.items.single { it.name == "menu.txt" }))
        }
    }
}
