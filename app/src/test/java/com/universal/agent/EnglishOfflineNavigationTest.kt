package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class EnglishOfflineNavigationTest {
    private fun local(command: String): EverydayTask? =
        (LightPlan.parse(command)?.singleOrNull() as? LightStep.Utility)?.task as? EverydayTask

    @Test fun englishPanelRequestsWorkWithoutAProvider() {
        val examples = mapOf(
            "Open Quick Settings" to SystemPanels.Target.QUICK,
            "Please show me the Quick Settings panel." to SystemPanels.Target.QUICK,
            "Open the notification shade." to SystemPanels.Target.NOTIFICATIONS,
            "Pull down the notification panel" to SystemPanels.Target.NOTIFICATIONS,
            "Show me the Quick Settings editor" to SystemPanels.Target.EDITOR
        )
        for ((command, target) in examples) {
            assertEquals(command, EverydayTask.Panel(target), local(command))
            assertEquals(command, TaskRouting.Route.DEVICE, TaskRouting.choose(command, false, false, false, false))
        }
    }

    @Test fun englishPickersOpenWithoutSelectingAnything() {
        val examples = mapOf(
            "Please open the PDF file picker." to FilteredFilePicker.Kind.PDF,
            "Show me the photo picker." to FilteredFilePicker.Kind.IMAGE,
            "Open the TXT file picker" to FilteredFilePicker.Kind.TEXT,
            "Open the audio picker" to FilteredFilePicker.Kind.AUDIO,
            "Open the video file picker" to FilteredFilePicker.Kind.VIDEO
        )
        for ((command, kind) in examples) {
            assertEquals(command, EverydayTask.FilteredPick(kind), local(command))
        }
        assertEquals(EverydayTask.FilteredPick(FilteredFilePicker.Kind.IMAGE, albums = true),
            local("Show me the albums in the photo picker."))
    }

    @Test fun localNavigationDoesNotDiscardExtraInstructions() {
        for (command in listOf(
            "Don't open Quick Settings", "Open Quick Settings and turn off Wi-Fi",
            "Open the notification shade and read my notifications", "Reset Quick Settings",
            "Open the PDF picker and send the newest file", "Open the photo picker for vacation.jpg",
            "Open the audio and video picker", "Open the albums in the photo picker and share one"
        )) {
            val task = local(command)
            assertFalse(command, task is EverydayTask.Panel || task is EverydayTask.FilteredPick)
        }
    }
}
