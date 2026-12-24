package com.universal.agent

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.universal.agent.control.AgentAccessibilityService

/** Disposable emulator only. Use Android's actual switch and confirmation, not a settings write. */
internal object AospAccessibilityTestSetup {
    fun connect(context: Context, device: UiDevice) {
        fun connected(timeout: Long): Boolean {
            val end = SystemClock.elapsedRealtime() + timeout
            do {
                if (AgentAccessibilityService.instance != null) return true
                SystemClock.sleep(100)
            } while (SystemClock.elapsedRealtime() < end)
            return false
        }
        if (connected(1_500)) return
        check(Build.HARDWARE in setOf("ranchu", "goldfish")) {
            "Set up Zerage accessibility manually on a physical device"
        }
        val label = "Zerage • Phone control"
        // NEW_TASK alone can reopen a deep, stale Settings page from an earlier test.
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val row = checkNotNull(device.wait(Until.findObject(By.text(label)), 8_000)) {
            "Zerage service was not listed on the main Android Accessibility page"
        }
        row.click()
        check(device.wait(Until.hasObject(By.text("Use $label")), 5_000)) { "Zerage service details did not open" }
        val switch = By.clazz("android.widget.Switch")
        val control = checkNotNull(device.wait(Until.findObject(switch), 4_000))
        if (control.isChecked) {
            control.click()
            val off = device.wait(Until.findObject(By.text("TURN OFF")), 2_500)
                ?: device.findObject(By.text("Turn off"))
            off?.click()
            check(device.wait(Until.hasObject(By.clazz("android.widget.Switch").checked(false)), 4_000))
        }
        checkNotNull(device.wait(Until.findObject(By.clazz("android.widget.Switch").checked(false)), 4_000)).click()
        val allow = device.wait(Until.findObject(By.res("android", "accessibility_permission_enable_allow_button")), 5_000)
            ?: device.findObject(By.text("Allow"))
        allow?.click()
        check(connected(12_000)) { "Zerage service stayed disconnected after Android confirmation" }
    }
}
