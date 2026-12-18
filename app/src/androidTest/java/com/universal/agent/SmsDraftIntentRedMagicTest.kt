package com.universal.agent

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.SmsDraftCommand
import com.universal.agent.core.SmsDraftLauncher
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SmsDraftIntentRedMagicTest {
    @Test fun buildsASingleComposeIntentWithoutLaunchingIt(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-sms-draft")
        val draft=checkNotNull(SmsDraftCommand.parse("SMS taslağı: +1 (202) 555-0100 | Yarım saat gecikeceğim."))
        val intent=SmsDraftLauncher.createIntent(draft)
        assertEquals(Intent.ACTION_SENDTO,intent.action)
        assertEquals("smsto",intent.data?.scheme)
        assertEquals("+12025550100",intent.data?.schemeSpecificPart)
        assertEquals("Yarım saat gecikeceğim.",intent.getStringExtra("sms_body"))
        assertEquals(1,intent.extras?.size())
        assertNull(intent.clipData)
        assertEquals(0,intent.flags)
    }
}
