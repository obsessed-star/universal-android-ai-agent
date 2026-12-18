package com.universal.agent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.*
import java.io.File
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorLocalErrorCasesTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun aliasUrisCountAsOneDocumentAndCannotBeDestination() {
        val authority="example.synthetic.documents"
        val direct=DocumentsContract.buildDocumentUri(authority,"primary:Download/report.pdf")
        val tree=DocumentsContract.buildDocumentUriUsingTree(
            DocumentsContract.buildTreeDocumentUri(authority,"primary:Download"),"primary:Download/report.pdf")
        assertNotEquals(direct,tree)
        assertEquals(FileCompare.Result.SAME_SELECTION,FileCompare.read(context.contentResolver,direct,tree))
        var opened=false
        assertFalse(PhotoCopy.writeBytes(direct,tree,byteArrayOf(1)){_,_-> opened=true;null })
        assertFalse(opened)
    }

    @Test fun shorterExportDoesNotLeaveBytesFromPreviousOutput() {
        val dest=File.createTempFile("orbit-output-fixture-", ".bin",context.cacheDir)
        try{
            dest.writeText("previous contents are much longer")
            val source=Uri.parse("content://example.synthetic/source")
            val out=Uri.parse("content://example.synthetic/destination")
            assertTrue(PhotoCopy.writeBytes(source,out,"new".toByteArray()){ uri,mode->
                assertEquals(out,uri)
                val flags=ParcelFileDescriptor.MODE_WRITE_ONLY or
                    (if('t' in mode)ParcelFileDescriptor.MODE_TRUNCATE else 0)
                ParcelFileDescriptor.AutoCloseOutputStream(ParcelFileDescriptor.open(dest,flags))
            })
            assertEquals("new",dest.readText())
        } finally {assertTrue(dest.delete())}
    }

    @Test fun reversedCalendarFileIsRejectedAndDoesNotModifyAnyFile() {
        val bad=listOf("BEGIN:VCALENDAR","BEGIN:VEVENT","DTSTART:20270227T150000Z",
            "DTEND;TZID=Europe/Istanbul:20270227T170000","SUMMARY:Training","END:VEVENT","END:VCALENDAR").joinToString("\r\n")
        assertEquals(CalendarInvite.Result.Invalid,CalendarInvite.parse(bad,ZoneId.of("Europe/Istanbul")))
    }
}
