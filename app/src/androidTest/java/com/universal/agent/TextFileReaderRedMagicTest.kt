package com.universal.agent
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.TextFileReader
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TextFileReaderRedMagicTest {
    @Test fun verifiesSelectedFileContractAndEncodingsWithoutOpeningPicker(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-text-reader")
        val ctx=i.targetContext
        val intent=ActivityResultContracts.OpenDocument().createIntent(ctx,arrayOf("text/plain"))
        assertEquals(Intent.ACTION_OPEN_DOCUMENT,intent.action)
        assertArrayEquals(arrayOf("text/plain"),intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES))
        val file=File.createTempFile("orbit-read-test-", ".txt",ctx.cacheDir)
        try{
            val original="İncir\nÇay"
            val bytes=byteArrayOf(0xff.toByte(),0xfe.toByte())+original.toByteArray(Charsets.UTF_16LE)
            file.writeBytes(bytes)
            assertEquals(TextFileReader.Result.Text(original),TextFileReader.read{file.inputStream()})
            assertArrayEquals(bytes,file.readBytes())
            file.writeBytes(ByteArray(TextFileReader.MaxBytes+1){65})
            assertEquals(TextFileReader.Result.TooLarge,TextFileReader.read{file.inputStream()})
        }finally{file.delete()}
    }
}
