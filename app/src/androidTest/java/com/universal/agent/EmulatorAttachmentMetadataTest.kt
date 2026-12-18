package com.universal.agent

import android.database.MatrixCursor
import android.provider.OpenableColumns
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.agent.core.AttachmentLimit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorAttachmentMetadataTest {
    private fun check(value:Any?):Long?=MatrixCursor(arrayOf(OpenableColumns.SIZE)).use {
        it.addRow(arrayOf(value))
        AttachmentLimit.sizeFromCursor(it)
    }
    @Test fun acceptsOnlyExactNonnegativeByteCounts() {
        assertEquals(0L,check(0L))
        assertEquals(2_097_152L,check("2097152"))
        assertNull(check(null))
        assertNull(check(-1L))
        assertNull(check(0.8))
        assertNull(check("unknown"))
        assertNull(check("1e5"))
        assertNull(check("9223372036854775808"))
        assertNull(check(byteArrayOf(1)))
    }
}
