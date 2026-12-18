package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class DocumentPhotoTrashWordingTest {
    private fun route(input: String) = TaskRouting.choose(input, false, false)

    @Test fun englishLargeTextUsesTheLocalPicker() {
        val prompt = "Open this text file in large print"
        assertEquals(TaskRouting.Route.TEXT_READER, route(prompt))
        assertTrue(TextFileReader.accepts(prompt))
        assertFalse(TextFileReader.accepts("$prompt and send it"))
    }

    @Test fun naturalLocationRemovalCreatesACopyWithoutSharing() {
        val prompt = "Fotoğrafın konum bilgisini silip kopyasını kaydet"
        assertEquals(TaskRouting.Route.PHOTO_PRIVACY, route(prompt))
        assertEquals(PhotoPrivacy.Action.CLEAN, PhotoPrivacy.parse(prompt))
        assertEquals(PhotoPrivacy.Action.INSPECT, PhotoPrivacy.parse("Does this photo contain location data?"))
        assertNull(PhotoPrivacy.parse("Remove location data from this photo and send it"))
    }

    @Test fun englishTrashQuestionSelectsOnlyTheNamedApp() {
        val prompt = "Where is the trash in Google Photos?"
        assertEquals(TaskRouting.Route.TRASH_GUIDE, route(prompt))
        assertEquals(TrashGuide.Source.PHOTOS, TrashGuide.parse(prompt)?.source)
        assertNull(TrashGuide.parse("Empty the trash in Google Photos"))
    }
}