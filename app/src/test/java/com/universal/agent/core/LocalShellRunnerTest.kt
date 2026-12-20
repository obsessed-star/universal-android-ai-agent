package com.universal.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalShellRunnerTest {
    @Test
    fun isBlocked_blocksUnsafeCommands() {
        assertTrue(LocalShellRunner.isBlocked(""))
        assertTrue(LocalShellRunner.isBlocked("   "))
        assertTrue(LocalShellRunner.isBlocked("rm -rf /sdcard/Download"))
        assertTrue(LocalShellRunner.isBlocked("rm -r /tmp/test"))
        assertTrue(LocalShellRunner.isBlocked("rm -f /etc/hosts"))
        assertTrue(LocalShellRunner.isBlocked("mkfs.ext4 /dev/sda1"))
        assertTrue(LocalShellRunner.isBlocked("dd if=/dev/zero of=/dev/null"))
        assertTrue(LocalShellRunner.isBlocked("reboot"))
        assertTrue(LocalShellRunner.isBlocked("shutdown -h now"))
        assertTrue(LocalShellRunner.isBlocked("poweroff"))
        assertTrue(LocalShellRunner.isBlocked("su -c id"))
        assertTrue(LocalShellRunner.isBlocked("echo hi; su"))
        assertTrue(LocalShellRunner.isBlocked(":(){ :|:& };:"))
        assertTrue(LocalShellRunner.isBlocked("chmod 777 /system"))
        assertTrue(LocalShellRunner.isBlocked("echo x > /dev/block/sda"))
    }

    @Test
    fun isBlocked_allowsSafeCommands() {
        assertFalse(LocalShellRunner.isBlocked("uname -a"))
        assertFalse(LocalShellRunner.isBlocked("getprop ro.product.model"))
        assertFalse(LocalShellRunner.isBlocked("df -h /data"))
        assertFalse(LocalShellRunner.isBlocked("ls -la /sdcard/Download"))
        assertFalse(LocalShellRunner.isBlocked("echo ORBIT_OK"))
        assertFalse(LocalShellRunner.isBlocked("cat /proc/version"))
        assertFalse(LocalShellRunner.isBlocked("uptime"))
        assertFalse(LocalShellRunner.isBlocked("date"))
        assertFalse(LocalShellRunner.isBlocked("echo ok 2>/dev/null"))
    }

    @Test
    fun formatSummary_formatsOutputExitCodeAndTimeout() {
        assertEquals(
            "$ echo hello\nhello",
            LocalShellRunner.formatSummary(
                "echo hello",
                LocalShellRunner.ShellResult(exitCode = 0, output = "hello\n", timedOut = false)
            )
        )
        assertEquals(
            "$ true (exit 0)",
            LocalShellRunner.formatSummary(
                "true",
                LocalShellRunner.ShellResult(exitCode = 0, output = "  \n", timedOut = false)
            )
        )
        assertEquals(
            "$ sleep 30 (timed out)\npartial",
            LocalShellRunner.formatSummary(
                "sleep 30",
                LocalShellRunner.ShellResult(exitCode = -1, output = "partial\n", timedOut = true)
            )
        )
        assertEquals(
            "$ sleep 30 (timed out)",
            LocalShellRunner.formatSummary(
                "sleep 30",
                LocalShellRunner.ShellResult(exitCode = -1, output = "", timedOut = true)
            )
        )
    }

    @Test
    fun isPlausibleHybridPlan_acceptsSingleShellStep() {
        assertTrue(
            RemotePlan.isPlausibleHybridPlan(
                "Run uname -a and getprop ro.product.model in terminal",
                listOf(LightStep.Shell("uname -a && getprop ro.product.model"))
            )
        )
        assertTrue(
            RemotePlan.isPlausibleHybridPlan(
                "Check files using Files app or terminal",
                listOf(LightStep.Shell("ls /sdcard"))
            )
        )
    }
}
