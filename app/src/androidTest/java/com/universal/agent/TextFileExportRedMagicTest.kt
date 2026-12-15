package com.universal.agent
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.TextFileExport
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TextFileExportRedMagicTest {
    @Test fun verifiesCreatePickerContractAndTemporaryUtf8FileWithoutOpeningPicker(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-text-export")
        val ctx=i.targetContext
        val draft=checkNotNull(TextFileExport.parse("Metni dosyaya kaydet: örnek | Çay\nSüt"))
        val intent=ActivityResultContracts.CreateDocument("text/plain").createIntent(ctx,draft.fileName)
        assertEquals(Intent.ACTION_CREATE_DOCUMENT,intent.action)
        assertEquals("text/plain",intent.type)
        assertEquals(draft.fileName,intent.getStringExtra(Intent.EXTRA_TITLE))
        assertFalse(intent.hasExtra(Intent.EXTRA_TEXT))
        assertNull(intent.clipData)
        val file=File.createTempFile("orbit-export-test-", ".txt",ctx.cacheDir)
        try{
            assertTrue(TextFileExport.write(draft){file.outputStream()})
            assertArrayEquals("Çay\nSüt".toByteArray(Charsets.UTF_8),file.readBytes())
        }finally{file.delete()}
    }
}
