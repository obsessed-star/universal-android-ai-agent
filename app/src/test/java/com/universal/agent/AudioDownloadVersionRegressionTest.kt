package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class AudioDownloadVersionRegressionTest {
    @Test fun rangeInRecording() {
        val p="Trim this voice recording from 00:02 to 00:05"
        assertEquals(TaskRouting.Route.AUDIO_CLIP,TaskRouting.choose(p,false,false,false,false))
        assertEquals(AudioClip.Range(2,5),AudioClip.parse(p))
        assertTrue(AudioClip.isRequest("Trim this voice recording from 00:05 to 00:02"))
        assertNull(AudioClip.parse("Trim this voice recording from 00:05 to 00:02"))
        assertFalse(AudioClip.isRequest("Trim this voice recording from 00:02 to 00:05 and send it"))
    }
    @Test fun lostDownloadOpensLocalPicker() {
        val p="Where did the file I just downloaded go?"
        assertEquals(TaskRouting.Route.DOWNLOAD_FINDER,TaskRouting.choose(p,false,false,false,false))
        assertEquals(DownloadFinder.Kind.ALL,DownloadFinder.parse(p))
        assertEquals(DownloadFinder.Kind.PDF,DownloadFinder.parse("Where did the PDF I just downloaded go?"))
        assertNull(DownloadFinder.parse("Where did the file I just downloaded go? Delete it."))
    }
    @Test fun installedVersionIsNotAnUpdate() {
        val p="What version of Clock is installed?"
        assertEquals(TaskRouting.Route.INSTALLED_APP_VERSION,TaskRouting.choose(p,false,false,false,false))
        assertEquals(InstalledAppVersion.Request("clock"),InstalledAppVersion.parse(p))
        assertNull(InstalledAppVersion.parse("What version of Clock is installed? Update it."))
        assertNull(InstalledAppVersion.parse("What version of Android is installed?"))
    }
}
