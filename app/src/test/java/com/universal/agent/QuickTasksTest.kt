package com.universal.agent

import com.universal.agent.core.ChromeTask
import com.universal.agent.core.LightPlan
import com.universal.agent.core.LightStep
import com.universal.agent.core.LocalAction
import com.universal.agent.core.PhoneTask
import com.universal.agent.ui.QuickGroup
import com.universal.agent.ui.QuickTask
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class QuickTasksTest {
    @Test fun englishChoicesRoundTripWithoutExposingInternalCommands() {
        val examples = QuickTask.entries.map { it.label } + listOf(
            QuickTask.CONNECTION_AND_STORAGE, "Read aloud: Gate: 03, İzmir."
        )
        for (label in examples) {
            val internalCommand = QuickTask.canonical(label)
            assertNotEquals(label, internalCommand)
            assertEquals(label, QuickTask.display(internalCommand))
        }
    }

    @Test fun allStudyCommandsAreAvailableExactlyOnce() {
        val path = "docs/phone-tasks-2026-12-13.csv"
        val study = listOf(File(path), File("../$path")).first { it.isFile }
        val commands = study.readLines().drop(1).map { it.substringAfter(",\"").substringBefore("\",") }
        assertEquals(34, commands.distinct().size)
        val actionText = mapOf(
            "Telefonun zil sesini nasıl yükseltirim?" to "Zil sesini yükselt",
            "WhatsApp'ta görüntülü arama nasıl yapılır?" to "WhatsApp'ta görüntülü arama ekranını aç",
            "MHRS'de randevu almayı adım adım anlat" to "MHRS'de randevu sayfasını aç",
            "Tahlil sonuçlarıma nereden bakabilirim?" to "Tahlil sonuçlarımı aç"
        )
        assertEquals(commands.map { actionText[it] ?: it }.sorted(), QuickTask.entries.map { it.command }.sorted())
        assertEquals(QuickGroup.entries.toSet(), QuickTask.entries.map { it.group }.toSet())
    }

    @Test fun originalShortcutsStillParseAsTheSameOperations() {
        val aliases = mapOf(
            QuickTask.SPACE to "Ne kadar boş yer kaldı?",
            QuickTask.ALARMS to "Alarmları aç",
            QuickTask.RING to "Zil sesini yükselt",
            QuickTask.ZOOM to "Chrome’da bu sayfadaki yazıyı büyüt",
            QuickTask.APPOINTMENT to "MHRS randevu sayfasını aç"
        )
        for ((task, alias) in aliases) {
            assertEquals(alias, LightPlan.parse(task.command), LightPlan.parse(alias))
        }
    }

    @Test fun privateAppShortcutsExplainExposureBeforeLaunching() {
        val exposed = setOf(QuickTask.CAMERA, QuickTask.CONTACTS, QuickTask.PHOTOS, QuickTask.VIDEO)
        assertEquals(exposed, QuickTask.entries.filter { !it.exposure.isNullOrBlank() }.toSet())
    }

    @Test fun everyButtonParsesAsTheIntendedSingleLocalOperation() {
        for (task in QuickTask.entries) {
            assertEquals(task.command, QuickTask.canonical(task.label))
            assertEquals(task.label, QuickTask.display(task.command))
            val expected = when (task) {
                QuickTask.GENERAL -> LightStep.Settings("general")
                QuickTask.DISPLAY -> LightStep.Settings("display")
                QuickTask.WIFI_SETTINGS, QuickTask.INTERNET -> LightStep.Settings("wifi")
                QuickTask.BLUETOOTH -> LightStep.Settings("bluetooth")
                QuickTask.STORAGE -> LightStep.Settings("storage")
                QuickTask.APPS -> LightStep.Settings("apps")
                QuickTask.ACCESSIBILITY -> LightStep.Settings("accessibility")
                QuickTask.SOUND -> LightStep.Settings("sound")
                QuickTask.WIFI -> LightStep.Phone(PhoneTask.Action.WIFI_STATUS)
                QuickTask.SPACE -> LightStep.Phone(PhoneTask.Action.STORAGE_FREE)
                QuickTask.ALARMS -> LightStep.Phone(PhoneTask.Action.ALARMS)
                QuickTask.HOME -> LightStep.Phone(PhoneTask.Action.HOME)
                QuickTask.CAMERA -> LightStep.Phone(PhoneTask.Action.CAMERA)
                QuickTask.PHOTOS -> LightStep.Phone(PhoneTask.Action.PHOTOS)
                QuickTask.CONTACTS -> LightStep.Phone(PhoneTask.Action.CONTACTS)
                QuickTask.BROWSER -> LightStep.Chrome(ChromeTask.Request(ChromeTask.Action.OPEN))
                QuickTask.TAB -> LightStep.Chrome(ChromeTask.Request(ChromeTask.Action.NEW_TAB))
                QuickTask.SEARCH -> LightStep.Chrome(ChromeTask.Request(ChromeTask.Action.SEARCH, "Samsun belediyesi çalışma saatlerini"))
                QuickTask.PORTAL -> LightStep.Chrome(ChromeTask.Request(ChromeTask.Action.URL, "https://www.mhrs.gov.tr/"))
                QuickTask.SCROLL -> LightStep.Chrome(ChromeTask.Request(ChromeTask.Action.SCROLL_DOWN))
                QuickTask.FIND -> LightStep.Chrome(ChromeTask.Request(ChromeTask.Action.FIND, "randevu"))
                QuickTask.BACK -> LightStep.Chrome(ChromeTask.Request(ChromeTask.Action.BACK))
                QuickTask.SCREENSHOT -> LightStep.Local(LocalAction.SCREENSHOT)
                QuickTask.FONT -> LightStep.Local(LocalAction.FONT_OPEN)
                QuickTask.RECENT -> LightStep.Local(LocalAction.RECENT_PHOTO)
                QuickTask.VIDEO -> LightStep.Local(LocalAction.WHATSAPP_VIDEO)
                QuickTask.TEXT -> LightStep.Local(LocalAction.FONT_UP)
                QuickTask.KEYBOARD -> LightStep.Local(LocalAction.KEYBOARD_UP)
                QuickTask.BRIGHTNESS -> LightStep.Local(LocalAction.BRIGHTNESS_UP)
                QuickTask.RING -> LightStep.Local(LocalAction.RING_UP)
                QuickTask.ZOOM -> LightStep.Local(LocalAction.PAGE_ZOOM)
                QuickTask.APPOINTMENT -> LightStep.Local(LocalAction.MHRS)
                QuickTask.HEALTH -> LightStep.Local(LocalAction.LAB_RESULTS)
            }
            assertEquals(task.label, listOf(expected), LightPlan.parse(task.command))
            for (planner in listOf(false, true)) for (agent in listOf(false, true)) {
                assertEquals(task.label, TaskRouting.Route.DEVICE, TaskRouting.choose(task.command, planner, agent))
            }
        }
    }

    @Test fun readOnlyChoicesCannotChangeSettingsOrOpenOtherApps() {
        val choices = QuickTask.entries.filter { it.group == QuickGroup.CHECK }
        assertEquals(setOf(QuickTask.WIFI, QuickTask.SPACE), choices.toSet())
        assertEquals(QuickTask.entries.size, QuickTask.entries.map { it.label }.distinct().size)
        for (task in QuickTask.entries.filter { it.group == QuickGroup.ADJUST }) {
            assertNull(LightPlan.parse(task.command + " sonra ana ekrana dön"))
        }
    }
}
