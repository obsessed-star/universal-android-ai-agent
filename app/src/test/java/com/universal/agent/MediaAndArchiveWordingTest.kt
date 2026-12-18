package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class MediaAndArchiveWordingTest {
    @Test fun screenshotTextIsLocalAndDoesNotSend() {
        val s="What does this screenshot say?"
        assertEquals(TaskRouting.Route.PHOTO_TEXT,TaskRouting.choose(s,false,false))
        assertFalse(PhotoText.matches("What does this screenshot say? Send it"))
    }
    @Test fun imageDimensionsAreNotAResize() {
        val s="What are the dimensions of this image?"
        assertEquals(TaskRouting.Route.IMAGE_FACTS,TaskRouting.choose(s,false,false))
        assertTrue(ImageFacts.accepts(s))
        assertFalse(ImageFacts.accepts("What are the dimensions of this image? Resize it"))
    }
    @Test fun archivePreviewIsNotExtractionOfAllFiles() {
        val s="What's inside this ZIP file?"
        assertEquals(TaskRouting.Route.ZIP_PREVIEW,TaskRouting.choose(s,false,false))
        assertFalse(ZipPreview.matches("What's inside this ZIP file? Extract everything"))
    }
}
