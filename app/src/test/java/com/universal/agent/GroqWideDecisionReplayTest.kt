package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

/** Offline replay of a separate synthetic text benchmark; no network or device access. */
class GroqWideDecisionReplayTest {
    private val map = mapOf(
        "device_zone" to GroqIntent.CLOCK_ZONE, "wifi_internet_valid" to GroqIntent.INTERNET_STATUS,
        "headphone" to GroqIntent.HEADPHONE_HELP, "internet_diag" to GroqIntent.INTERNET_HELP,
        "timer_tab" to GroqIntent.TIMER_TAB, "download_pdf" to GroqIntent.DOWNLOAD_PDF,
        "nightlight" to GroqIntent.NIGHT_LIGHT_MENU, "photo_pair_side" to GroqIntent.PHOTO_PAIR_SIDE,
        "photo_pair_stack" to GroqIntent.PHOTO_PAIR_STACK,
        "settings" to GroqIntent.OPEN_SETTINGS, "display_set" to GroqIntent.DISPLAY_SETTINGS,
        "wifi_set" to GroqIntent.WIFI_SETTINGS, "bluetooth_set" to GroqIntent.BLUETOOTH_SETTINGS,
        "storage_set" to GroqIntent.STORAGE_SETTINGS, "apps_set" to GroqIntent.APP_SETTINGS,
        "font_up" to GroqIntent.FONT_UP, "font_set" to GroqIntent.FONT_OPEN,
        "access" to GroqIntent.ACCESSIBILITY_SETTINGS, "brightness_up" to GroqIntent.BRIGHTNESS_UP,
        "wifi_status" to GroqIntent.WIFI_STATUS, "wifi_connected" to GroqIntent.WIFI_LINK,
        "storage_free" to GroqIntent.STORAGE_FREE, "screenshot" to GroqIntent.SCREENSHOT,
        "home" to GroqIntent.HOME, "alarm_list" to GroqIntent.ALARMS,
        "chrome_tab" to GroqIntent.CHROME_NEW_TAB, "battery_status" to GroqIntent.BATTERY_LEVEL,
        "media_max" to GroqIntent.MEDIA_MAX, "ringer_mode" to GroqIntent.RINGER_MODE_STATUS,
        "charge_status" to GroqIntent.CHARGE_STATUS, "auto_brightness" to GroqIntent.AUTO_BRIGHTNESS_STATUS,
        "timeout" to GroqIntent.SCREEN_TIMEOUT_STATUS, "patch" to GroqIntent.ANDROID_PATCH_LEVEL,
    )
    @Test fun replaySyntheticLabelsThroughOrbit() {
        val cases = checkNotNull(javaClass.getResourceAsStream("/groq-wide-decision-replay.tsv"))
            .bufferedReader(Charsets.UTF_8).use { it.readLines() }.filter(String::isNotBlank)
        assertEquals(144, cases.size)
        val references = checkNotNull(javaClass.getResourceAsStream("/orbit-full-phrasing-audit.tsv"))
            .bufferedReader(Charsets.UTF_8).use { it.readLines() }.filter(String::isNotBlank)
            .associate { val cells = it.split('\t', limit = 5); cells[0] to cells[2] }
        val counts = mutableMapOf<String, Int>()
        val styles = mutableMapOf<String, Int>()
        cases.forEach { line ->
            val (id, style, prompt, guess, score) = line.split('\t', limit = 5)
            val route = TaskRouting.choose(prompt, true, true, true, true)
            val command = EverydayWording.rewrite(prompt)
            val local = LightPlan.parse(command)
            val result = if (route != TaskRouting.Route.GROQ_FIRST) "ROUTE_${route.name}" else {
                val intent = map[guess] ?: when {
                    guess == id && !local.isNullOrEmpty() -> GroqIntent.EXACT_LOCAL
                    else -> null
                }
                if (intent == null) "NO_INTENT" else when(val decision = intent.resolve(local, true, command)) {
                    is GroqDecision.Device -> {
                        val expected = LightPlan.parse(EverydayWording.rewrite(references.getValue(id)))
                        if (expected == decision.steps && score == "DOGRU") {
                            if (local == expected) "PLAN_MATCH_ALREADY_LOCAL" else "PLAN_MATCH_NEW"
                        } else "OTHER_PLAN"
                    }
                    is GroqDecision.Preview -> if (guess == id && score == "DOGRU" &&
                        TaskRouting.previewRoute(decision.example) != null) "PREVIEW_MATCH" else "OTHER_PREVIEW"
                    is GroqDecision.Scope, is GroqDecision.ScopeHint -> "SCOPE"
                    is GroqDecision.Stop -> "STOP"
                }
            }
            counts[result] = counts.getOrDefault(result, 0) + 1
            styles["$style $result"] = styles.getOrDefault("$style $result", 0) + 1
            println("REPLAY_ROW|$id|$style|$result")
        }
        assertEquals(144, counts.values.sum())
        println("REPLAY_COUNTS ${counts.toSortedMap()}")
        println("REPLAY_STYLES ${styles.toSortedMap()}")
    }
}