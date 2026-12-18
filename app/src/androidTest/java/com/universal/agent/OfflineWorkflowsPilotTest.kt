package com.universal.agent

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.FileCompare
import com.universal.agent.core.LocalReminder
import com.universal.agent.core.NoteCommand
import com.universal.agent.storage.OrbitNotesStore
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class OfflineWorkflowsPilotTest {
    private val runner get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = runner.targetContext
    private fun emulatorOnly() {
        assumeTrue(Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study") == "offline-workflows")
    }

    @Test fun notesSurviveReopenAndAppendsDoNotDuplicate() {
        emulatorOnly()
        val file = File(context.cacheDir, "orbit-synthetic-notes-" + UUID.randomUUID() + ".json")
        try {
            val draft = NoteCommand.parse("Not ekle: Alışveriş | Limon al") as NoteCommand.Draft
            val append = NoteCommand.parse("Notuna ekle: Alışveriş | Süt de al") as NoteCommand.Append
            val store = OrbitNotesStore(file)
            assertEquals(OrbitNotesStore.Save.SAVED, store.add(draft))
            assertEquals(OrbitNotesStore.AppendResult.APPENDED, store.append(append))
            assertEquals(OrbitNotesStore.AppendResult.REPEATED, store.append(append))
            val reopened = OrbitNotesStore(file)
            assertEquals("Limon al\nSüt de al", reopened.find("Alışveriş")?.body)
            assertEquals(listOf("Alışveriş"), reopened.search("sut limon"))
        } finally { if(file.exists()) assertTrue(file.delete()) }
    }

    @Test fun reminderSchedulesAndCancelsWithExactLiteralText() {
        emulatorOnly()
        assertNull("Leave any existing QA reminder untouched", LocalReminder.pending(context))
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            runner.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        val request = checkNotNull(LocalReminder.parse("1 saat 30 dakika sonra hatırlat: Bir örnek  hatırlatma!"))
        assertEquals(5400, request.seconds)
        try {
            assertEquals(LocalReminder.Result.SCHEDULED, LocalReminder.schedule(context, request))
            assertEquals("Bir örnek  hatırlatma!", LocalReminder.pending(context))
        } finally {
            assertTrue(LocalReminder.cancel(context))
            assertNull(LocalReminder.pending(context))
        }
    }

    @Test fun compareDetectsEqualSizeFilesThatDifferByOneByte() {
        emulatorOnly()
        val resolver = context.contentResolver
        val files = mutableListOf<android.net.Uri>()
        fun sample(bytes: ByteArray): android.net.Uri {
            val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, "orbit-test-" + UUID.randomUUID() + ".txt")
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }))
            files += uri
            checkNotNull(resolver.openOutputStream(uri)).use { it.write(bytes) }
            return uri
        }
        try {
            val bytes = ByteArray(8193) { 65 }
            val changed = bytes.copyOf().apply { this[lastIndex] = 66 }
            val first = sample(bytes)
            val equal = sample(bytes)
            val different = sample(changed)
            assertEquals(FileCompare.Result.SAME_SELECTION, FileCompare.read(resolver, first, first))
            assertEquals(FileCompare.Result.IDENTICAL, FileCompare.read(resolver, first, equal))
            assertEquals(FileCompare.Result.DIFFERENT, FileCompare.read(resolver, first, different))
            for ((uri, expected) in listOf(first to bytes, equal to bytes, different to changed)) {
                assertArrayEquals(expected, checkNotNull(resolver.openInputStream(uri)).use { it.readBytes() })
            }
        } finally { files.forEach { assertEquals(1, resolver.delete(it, null, null)) } }
    }
}
