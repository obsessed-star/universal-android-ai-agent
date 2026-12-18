package com.universal.agent

import com.universal.agent.core.DirectSettingsPages
import com.universal.agent.core.DirectSettingsPages.Page
import com.universal.agent.core.PhotoRotation
import com.universal.agent.core.PhotoRotation.Turn
import org.junit.Assert.*
import org.junit.Test

class StorageDataPhotoRegressionTest {
    @Test fun storageBreakdownIsNotADeletionRequest() {
        assertEquals(Page.STORAGE_BREAKDOWN, DirectSettingsPages.parse("What's taking up so much space on my phone?"))
        assertEquals(Page.STORAGE_BREAKDOWN, DirectSettingsPages.parse("Show me my storage breakdown"))
        assertNull(DirectSettingsPages.parse("Show me my storage breakdown and delete photos"))
    }
    @Test fun mobileDataUsageIsNotDataSaverOrAToggle() {
        assertEquals(Page.MOBILE_DATA_USAGE, DirectSettingsPages.parse("Which app used the most mobile data this month?"))
        assertEquals(Page.MOBILE_DATA_USAGE, DirectSettingsPages.parse("Open cellular data usage settings"))
        assertNull(DirectSettingsPages.parse("Open cellular data usage settings and turn off mobile data"))
    }
    @Test fun directionIsNotGuessedForSidewaysScan() {
        assertEquals(Turn.RIGHT, PhotoRotation.parse("Rotate this document scan 90 degrees clockwise and save a copy")?.turn)
        assertEquals(Turn.LEFT, PhotoRotation.parse("Rotate this photo counterclockwise")?.turn)
        assertEquals(PhotoRotation.Request(null), PhotoRotation.parse("My photo is sideways, can you fix it?"))
        assertNull(PhotoRotation.parse("Rotate this photo clockwise and send it"))
    }
}
