package com.universal.agent.core

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ShellOutputCheckTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun readsBackARealFileWithSpaces() {
        val check = ShellOutputCheck.capture("printf 'value' > '/sdcard/Download/example file.txt'", tmp.root)
        File(tmp.root, "example file.txt").writeText("actual content")
        val facts = check.readBack().single()
        assertTrue(facts.contains("example file.txt"))
        assertTrue(facts.contains("actual content"))
    }

    @Test fun absentEmptyAndUnchangedFilesAreNotEvidence() {
        val check = ShellOutputCheck.capture("printf 'output' > /sdcard/Download/report.html", tmp.root)
        assertThrows(IllegalStateException::class.java) { check.readBack() }
        val target = tmp.newFile("report.html")
        assertThrows(IllegalStateException::class.java) { check.readBack() }
        target.writeText("before")
        val stale = ShellOutputCheck.capture("echo saved > /storage/emulated/0/Download/report.html", tmp.root)
        assertThrows(IllegalStateException::class.java) { stale.readBack() }
    }

    @Test fun noReadingExistingContentOrUnrelatedPaths() {
        val file = tmp.newFile("report.txt").apply { writeText("private") }
        val check = ShellOutputCheck.capture("echo done >> /sdcard/Download/report.txt", tmp.root)
        file.appendText("done")
        assertFalse(check.readBack().single().contains("private"))
        assertTrue(ShellOutputCheck.capture("ls 2>/dev/null", tmp.root).readBack().isEmpty())
        assertTrue(ShellOutputCheck.capture("echo hello > /sdcard/Download/../private.txt", tmp.root).readBack().isEmpty())
    }
}
