package com.universal.agent

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorPickerRecreationTest {
    private val i get()=InstrumentationRegistry.getInstrumentation()
    private val c get()=i.targetContext
    private val cfg get()=SecureSettings(c)
    private val d get()=UiDevice.getInstance(i)
    private fun node(selector:BySelector)=checkNotNull(d.wait(Until.findObject(selector),12000)){"Missing "+selector+" in "+d.currentPackageName}
    private fun orbit(text:String)=By.pkg(c.packageName).text(text)

    @Test fun textPickerCancelSurvivesRecreation() = verify(
        "Open this TXT file in large print","Choose text file","File selection canceled.","OK")
    @Test fun qrPickerCancelSurvivesRecreation() = verify(
        "Bu ekran goruntusundeki QR kodunu oku","Choose image","QR scan canceled","Close")

    private fun verify(command:String,open:String,canceled:String,close:String) {
        cfg.setupDone=true
        val requests=cfg.requests
        Configurator.getInstance().waitForIdleTimeout=500
        ActivityScenario.launch(MainActivity::class.java).use{ scenario ->
            var activity:MainActivity?=null
            scenario.onActivity{activity=it}
            fun select(){
                node(By.pkg(c.packageName).clazz("android.widget.EditText").enabled(true)).text=command
                node(By.desc("Start task").enabled(true)).click()
                node(orbit(open)).click()
                node(By.pkg("com.android.documentsui").depth(0))
            }
            select()
            val original=checkNotNull(activity)
            i.runOnMainSync { original.recreate() }
            var gone=false
            repeat(60){
                if(!gone){
                    i.runOnMainSync{gone=original.isDestroyed}
                    if(!gone) android.os.SystemClock.sleep(100)
                }
            }
            assertTrue("Zerage activity was recreated behind the picker",gone)
            d.pressBack()
            node(orbit(canceled))
            node(orbit(close)).click()
            select()
            d.pressBack()
            node(orbit(canceled))
            node(orbit(close)).click()
            assertEquals(requests,cfg.requests)
        }
    }
}
