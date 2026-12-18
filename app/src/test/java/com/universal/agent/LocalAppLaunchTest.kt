package com.universal.agent

import com.universal.agent.core.LocalAppLaunch
import com.universal.agent.core.LocalAppLaunch.Resolution
import com.universal.agent.core.LocalAppLaunch.Target
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalAppLaunchTest {
    private val gmail = Target("com.google.android.gm", "Gmail")
    private val contacts = Target("com.android.contacts", "Kişiler")
    private val other = Target("example.calendar", "Neighborhood Calendar")
    private val apps = listOf(gmail, contacts, other)

    @Test fun installedAppNamesAndPackageNamesWorkWithoutAnAllowList() {
        listOf("Open Gmail", "Gmail’i aç", "Open the Gmail app", "Launch com.google.android.gm")
            .forEach { assertEquals(it, Resolution.Open(gmail), LocalAppLaunch.resolve(it, apps)) }
        assertEquals(Resolution.Open(contacts), LocalAppLaunch.resolve("Kişiler uygulamasını aç", apps))
        assertEquals(Resolution.Open(other), LocalAppLaunch.resolve("Open Neighborhood Calendar", apps))
    }

    @Test fun ambiguousNamesAndCompoundCommandsDoNotOpenAnApp() {
        assertEquals(Resolution.Ambiguous, LocalAppLaunch.resolve("Open Gmail", apps + Target("work.mail", "Gmail")))
        listOf("Open Gmail and take a screenshot", "Gmail'i aç sonra ekran görüntüsü al",
               "Open Gmail settings", "Open Gmai", "Open Gmail; send a message", "Open Outlook")
            .forEach { assertEquals(it, Resolution.NotMatched, LocalAppLaunch.resolve(it, apps)) }
    }
}
