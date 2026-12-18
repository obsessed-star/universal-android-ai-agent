package com.universal.agent

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorTurkishNumericAmbiguityTest {
    @Test fun explainsAmbiguityThenAcceptsBothCorrectedCommands() {
        val i=InstrumentationRegistry.getInstrumentation()
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val requests=cfg.requests
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=500
        fun node(sel:BySelector)=checkNotNull(d.wait(Until.findObject(sel),10000)){"Missing "+sel+" in "+d.currentPackageName}
        fun t(label:String)=By.pkg(c.packageName).text(label)
        val field=By.pkg(c.packageName).clazz("android.widget.EditText").enabled(true)
        fun submit(value:String) {
            node(field).text=value
            node(By.desc("Start task").enabled(true)).click()
        }
        c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        val cases=listOf(
            Triple("1.000 gram kac kilo?","1000 gram kac kilo?","1 kg"),
            Triple("1.250 gram 125 TL ise kilosu kac lira?","1250 gram 125 TL ise kilosu kac lira?","100.00 TL / kg")
        )
        for((ambiguous,fixed,expected) in cases){
            submit(ambiguous)
            node(By.pkg(c.packageName).textContains("use 1000 for a thousand"))
            node(t("Edit request")).click()
            assertEquals(ambiguous,node(field).text)
            submit(fixed)
            node(t(expected))
            node(t("Close")).click()
        }
        assertEquals(requests,cfg.requests)
    }
}
