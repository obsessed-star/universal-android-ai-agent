package com.universal.agent

import android.app.UiAutomation
import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.*
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorOrderedReadChainTest {
    @Test fun liveLocalSequenceThenRejectIncompleteCommandWithoutRunningItsPrefix() {
        val i=InstrumentationRegistry.getInstrumentation()
        val c=i.targetContext
        assertTrue(android.os.Build.MODEL.contains("sdk",true) || android.os.Build.FINGERPRINT.contains("generic"))
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val d=UiDevice.getInstance(i)
        val saved=d.executeShellCommand("settings get secure enabled_accessibility_services").trim()
        val enabled=d.executeShellCommand("settings get secure accessibility_enabled").trim()
        require(saved=="null" || saved.matches(Regex("[A-Za-z0-9_/.:]+")))
        require(enabled in setOf("0","1","null"))
        val current=SecureSettings(c)
        val setup=current.setupDone
        val service="com.universal.agent/.control.AgentAccessibilityService"
        current.setupDone=true
        try{
            d.wakeUp()
            c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            val entries=(saved.takeUnless{it=="null"}.orEmpty().split(':').filter{it.isNotBlank()}+service).distinct()
            d.executeShellCommand("settings put secure enabled_accessibility_services "+entries.joinToString(":"))
            d.executeShellCommand("settings put secure accessibility_enabled 1")
            val connectionDeadline=SystemClock.elapsedRealtime()+12000
            while(AgentAccessibilityService.instance==null && SystemClock.elapsedRealtime()<connectionDeadline)SystemClock.sleep(100)
            assertNotNull("Test emulator service did not bind", AgentAccessibilityService.instance)
            val line="First, what is my battery percentage? Then how much storage is free? Then what time is it?"
            i.runOnMainSync {
                AgentState.clearTaskView()
                AgentController.start(c,line,cloud=false,requestLimit=0,timeoutMillis=18000)
            }
            val taskDeadline=SystemClock.elapsedRealtime()+23000
            while(AgentState.running.value && SystemClock.elapsedRealtime()<taskDeadline)SystemClock.sleep(100)
            val complete=checkNotNull(AgentState.completion.value) {AgentState.status.value}
            assertEquals(complete.summary,TaskResult.SUCCESS,complete.result)
            val logs=AgentState.history.value.reversed().joinToString("\n")
            val a=logs.indexOf("1/3")
            val b=logs.indexOf("2/3")
            val end=logs.indexOf("3/3")
            assertTrue(logs,a>=0 && b>a && end>b)
            assertTrue(complete.summary,complete.summary.contains("API requests: 0"))
            i.runOnMainSync{
                AgentState.clearTaskView()
                AgentController.start(c,"First, what is my battery percentage? Then turn on Bluetooth",
                    cloud=false,requestLimit=0)
            }
            assertFalse(AgentState.running.value)
            assertEquals(LightPlan.rejectedListMessage,AgentState.status.value)
            assertFalse(AgentState.history.value.any{it.contains("Running step")})
        }finally{
            i.runOnMainSync{if(AgentState.running.value)AgentController.stop()}
            if(saved=="null")d.executeShellCommand("settings delete secure enabled_accessibility_services")
            else d.executeShellCommand("settings put secure enabled_accessibility_services "+saved)
            if(enabled=="null")d.executeShellCommand("settings delete secure accessibility_enabled")
            else d.executeShellCommand("settings put secure accessibility_enabled "+enabled)
            current.setupDone=setup
        }
    }
}
