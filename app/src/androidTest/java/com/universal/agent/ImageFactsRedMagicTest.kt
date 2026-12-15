package com.universal.agent

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.AndroidImageFacts
import com.universal.agent.core.ImageFacts
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ImageFactsRedMagicTest {
    @Test fun verifiesNativeHeaderDecoderOnSyntheticImageWithoutOpeningPicker(){
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-image-facts")
        val png=ByteArrayOutputStream()
        val source=Bitmap.createBitmap(64,32,Bitmap.Config.ARGB_8888)
        try{
            assertTrue(source.compress(Bitmap.CompressFormat.PNG,100,png))
        }finally{source.recycle()}
        val content=png.toByteArray()
        val facts=AndroidImageFacts.decode(ImageFacts.header(content.inputStream()),content.size.toLong())
        assertEquals(ImageFacts.Facts(64,32,"PNG",content.size.toLong()),facts)
        assertNull(AndroidImageFacts.decode(ImageFacts.header(byteArrayOf(1,2,3).inputStream()),3))
    }
}
