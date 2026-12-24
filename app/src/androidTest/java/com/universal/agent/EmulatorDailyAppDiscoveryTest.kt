package com.universal.agent

import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.DocumentsContract
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import androidx.test.uiautomator.By
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorDailyAppDiscoveryTest {
    private val i get()=InstrumentationRegistry.getInstrumentation()

    @Test fun opensAndroidDownloadsWithPdfOnlyWithoutSelectingAFile() {
        val type=checkNotNull(DownloadFinder.parse("Where are the PDFs I downloaded?"))
        val picker=checkNotNull(DownloadFinder.picker(i.targetContext.packageManager,type))
        val pkg=checkNotNull(picker.component).packageName
        assertTrue(pkg in setOf("com.android.documentsui","com.google.android.documentsui"))
        assertEquals("application/pdf",picker.type)
        assertTrue(picker.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY,false))
        val from=picker.getParcelableExtra(DocumentsContract.EXTRA_INITIAL_URI,Uri::class.java)
        assertEquals("com.android.providers.downloads.documents",from?.authority)
        val ui=UiDevice.getInstance(i)
        ActivityScenario.launch(MainActivity::class.java).use{ scenario ->
            scenario.onActivity{ it.startActivity(picker) }
            try {
                assertTrue(ui.wait(Until.hasObject(By.pkg(pkg).depth(0)),8000) || ui.currentPackageName==pkg)
            } finally {ui.pressBack()}
        }
    }
    @Test fun mapUsesLiteralPlaceWithoutNavigation() {
        val place=checkNotNull(MapLookup.parse("Haritada Çarşamba Otogarı'nı arar mısın?"))
        val web=Uri.parse(MapLookup.webUri(place))
        assertEquals("Çarşamba Otogarı",web.getQueryParameter("query"))
        assertEquals("/maps/search/",web.path)
        assertNull(web.getQueryParameter("origin"))
        assertNull(web.getQueryParameter("destination"))
    }
    @Test fun clockReceivesExactDurationWithUiKeptOn() {
        val d=checkNotNull(DailyTimer.parse("Çay için 2 buçuk dakika tut"))
        val intent=DailyTimer.intent(d)
        assertEquals(AlarmClock.ACTION_SET_TIMER,intent.action)
        assertEquals(150,intent.getIntExtra(AlarmClock.EXTRA_LENGTH,0))
        assertEquals("Zerage: Tea",intent.getStringExtra(AlarmClock.EXTRA_MESSAGE))
        assertFalse(intent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI,true))
    }
}
