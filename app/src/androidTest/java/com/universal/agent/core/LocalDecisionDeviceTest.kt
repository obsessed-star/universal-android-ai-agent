package com.universal.agent.core

import android.content.Intent
import android.view.ViewGroup
import android.widget.CheckBox
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.MainActivity
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalDecisionDeviceTest {
    @Test fun observedControlProtectsItsNewStateWithoutGrantingSuccess() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            lateinit var control: CheckBox
            instrumentation.runOnMainSync {
                control = CheckBox(activity).apply {
                    text = "Test " + android.os.SystemClock.elapsedRealtime()
                    isSoundEffectsEnabled = false
                }
                activity.addContentView(control, ViewGroup.LayoutParams(-2,-2))
            }
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                fun snapshot(): JSONObject {
                    val node = control.createAccessibilityNodeInfo()
                    val item = JSONObject().put("id","node").put("text",node.text.toString())
                        .put("checked",node.isChecked).put("checkable",node.isCheckable)
                        .put("editable",node.isEditable).put("password",node.isPassword)
                    return JSONObject().put("package",activity.packageName)
                        .put("windowId",control.windowToken.hashCode() and Int.MAX_VALUE)
                        .put("nodes",JSONArray().put(item))
                }
                val task = Mission.parse("Example","","")
                repeat(2) {
                    val trace = ScreenReviewTrace()
                    val before = snapshot()
                    val initial = control.isChecked
                    control.performClick()
                    assertNotEquals(initial,control.isChecked)
                    trace.record("tap",JSONObject().put("id","node"),JSONObject().put("ok",true),before,snapshot())
                    val current = snapshot()
                    assertTrue(trace.wouldUndo("node",current))
                    task.observedMutation()
                    assertTrue(task.inspectBeforeReplan(false,trace.hasLiveEffect(current),false))
                    assertFalse(task.finalProof)
                    assertFalse(trace.hasLiveEffect(before))
                    task.completePhase()
                }
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
