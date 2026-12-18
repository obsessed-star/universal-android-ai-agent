package com.universal.agent.core

import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.tools.AndroidToolExecutor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import java.util.Locale

/** No WRITE_SETTINGS permission. Only a confirmed, discrete system font control can be advanced. */
internal object FontSizeTask {
    private val font = setOf("font size", "text size", "yazı boyutu", "yazı tipi boyutu", "metin boyutu")
    private val pages = font + setOf("font", "yazı tipi", "font size and style", "yazı tipi boyutu ve stili",
        "display size and text", "display size & text", "görüntü boyutu ve metin", "ekran boyutu ve metin")
    private val titles = setOf("action_bar_title", "collapsing_toolbar", "toolbar", "base_sink_page_primary_title")
    private fun label(node: JSONObject) = node.optString("text").ifBlank { node.optString("description") }
        .trim().lowercase(Locale.forLanguageTag("tr"))

    private fun nodes(screen: JSONObject) = screen.getJSONArray("nodes").let { items ->
        (0 until items.length()).map { items.getJSONObject(it) }.filter { !it.has("source") && it.optBoolean("enabled") }
    }

    internal fun row(screen: JSONObject, pkg: String): String? {
        if (!LocalTaskPlanner.verify("display", pkg, screen)) return null
        val all = nodes(screen)
        return all.singleOrNull { node ->
            val id = node.optString("id")
            val target = node.optString("actionId")
            label(node) in pages && target.isNotBlank() && (target == id || id.startsWith("$target.")) &&
                all.any { it.optString("id") == target && it.optBoolean("clickable") &&
                    !it.optBoolean("checkable") && !it.optBoolean("editable") }
        }?.getString("id")
    }

    internal fun heading(screen: JSONObject, pkg: String): String? {
        if (screen.optString("package") != pkg) return null
        return nodes(screen).firstOrNull {
            !it.optBoolean("clickable") && label(it) in pages &&
                it.optString("viewId").removePrefix("$pkg:id/") in titles && it.optString("viewId").startsWith("$pkg:id/")
        }?.let(::label)
    }

    internal data class Choice(val id: String, val from: String, val to: String, val window: Int)

    // NX799J uses separate size and weight radio groups. Only accept the complete size scale.
    internal fun choice(screen: JSONObject, pkg: String): Choice? {
        if (heading(screen, pkg) == null) return null
        val all = nodes(screen)
        if (all.none { label(it) in font }) return null
        val status = all.singleOrNull { it.optString("viewId") == "$pkg:id/font_status" }?.let(::label) ?: return null
        val scale = listOf(listOf("küçük", "varsayılan", "büyük", "en büyük"),
            listOf("small", "default", "large", "largest")).singleOrNull { status in it } ?: return null
        val buttons = all.filter { label(it) in scale && it.optBoolean("clickable") }
            .groupBy { it.getString("id").substringBeforeLast('.') }.values.singleOrNull { it.map(::label) == scale }
            ?: return null
        if (buttons.any { it.optBoolean("checked") && label(it) != status }) return null
        val next = buttons.getOrNull(scale.indexOf(status) + 1) ?: return null
        return Choice(next.getString("id"), status, label(next), screen.getInt("windowId"))
    }

    private fun radio(service: AgentAccessibilityService, pkg: String, option: Choice): Boolean {
        val button = runCatching { service.resolve(option.id) }.getOrNull() ?: return false
        val group = button.parent ?: return false
        return button.packageName?.toString() == pkg && button.windowId == option.window &&
            button.className?.toString() == "android.widget.RadioButton" && button.isEnabled && button.isVisibleToUser &&
            button.isClickable && !button.isChecked && button.contentDescription?.toString()?.lowercase(Locale.forLanguageTag("tr")) == option.to &&
            group.className?.toString() == "android.widget.RadioGroup" && group.viewIdResourceName == "$pkg:id/font_seek_bar"
    }

    // Resolve an actual Android SeekBar. On combined pages display zoom must never be mistaken for font size.
    private fun control(service: AgentAccessibilityService, pkg: String, screen: JSONObject): AccessibilityNodeInfo? {
        val title = heading(screen, pkg) ?: return null
        val sliders = mutableListOf<AccessibilityNodeInfo>()
        var remaining = 180
        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 24 || remaining-- <= 0 || !node.isVisibleToUser || node.packageName?.toString() != pkg) return
            if (node.className?.toString() == "android.widget.SeekBar") sliders.add(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let { walk(it, depth + 1) }
        }
        walk(runCatching { service.resolve("0") }.getOrNull() ?: return null, 0)
        if (remaining <= 0) return null
        return sliders.singleOrNull {
            val id = it.viewIdResourceName.orEmpty().substringAfterLast('/')
            val name = it.contentDescription?.toString().orEmpty().trim().lowercase(Locale.forLanguageTag("tr"))
            (id in setOf("font_size_seekbar", "font_size_seek_bar") || name in font ||
                (sliders.size == 1 && title in font && id in setOf("", "seekbar", "seek_bar")))
        }
    }

    internal fun next(current: Float, min: Float, max: Float): Float? {
        if (min < 0 || max - min !in 1f..20f || current !in min..max || current >= max) return null
        if (listOf(current, min, max).any { it % 1f != 0f }) return null
        return current + 1f
    }

    private fun handoff(reason: String): Nothing = throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, reason)

    suspend fun run(service: AgentAccessibilityService, executor: AndroidToolExecutor, increase: Boolean,
        ensureActive: () -> Unit, located: Boolean = false): String {
        ensureActive()
        val pkg = if (located) executor.settingsPackage("general") ?: handoff("Could not verify Settings.") else {
            val opened = executor.execute("open_settings", JSONObject().put("section", "display"))
            if (!opened.optBoolean("ok")) throw MenuUnavailable("font","Could not open display settings.")
            if (opened.optString("requestedSection") != "display") handoff("The selected setting changed.")
            opened.getString("expectedPackage")
        }
        fun current(): JSONObject? {
            ensureActive()
            if (!service.unlocked() || service.foregroundPackage() != pkg) return null
            return runCatching { service.snapshot() }.getOrNull()?.takeIf { it.optString("package") == pkg }
        }
        suspend fun await(test: (JSONObject) -> Boolean): JSONObject {
            repeat(24) {
                delay(200)
                current()?.takeIf(test)?.let { return it }
            }
            if (!located) throw MenuUnavailable("font","Could not find the font size control.")
            handoff("Could not verify the font size control.")
        }
        if (!located) {
            DisplayRows.seek(service,pkg,ensureActive) { row(it,pkg) != null }
            val display = await { row(it, pkg) != null }
            val id = row(display, pkg)
            if (id == null || current()?.let { row(it, pkg) } != id ||
                !executor.execute("tap", JSONObject().put("id", id)).optBoolean("ok")) {
                handoff("Could not open the font size setting.")
            }
        }
        val page = await {
            val title = heading(it, pkg)
            title != null && (title !in setOf("font", "yazı tipi") ||
                nodes(it).any { n -> n.optString("viewId") == "$pkg:id/font_status" })
        }
        if (!increase) return "Font size settings opened"
        fun scale() = Settings.System.getFloat(service.contentResolver, Settings.System.FONT_SCALE,
            service.resources.configuration.fontScale)
        val before = scale()
        suspend fun verified(): String {
            repeat(24) {
                delay(200)
                ensureActive()
                if (scale() > before) return "Increased the phone font size"
            }
            handoff("Could not verify the font size increase. Check the setting on screen.")
        }
        val option = choice(page, pkg)
        if (option != null && radio(service, pkg, option)) {
            if (!service.approval.confirm("Increase your phone's font size by one step? (${option.from} → ${option.to})")) {
                throw ActionDeclined()
            }
            currentCoroutineContext().ensureActive()
            if (current()?.let { choice(it, pkg) } != option || !radio(service, pkg, option) || scale() != before) {
                handoff("The font size screen changed during approval.")
            }
            if (!executor.execute("tap", JSONObject().put("id", option.id)).optBoolean("ok")) {
                handoff("Could not select a larger font size.")
            }
            return verified()
        }
        val slider = control(service, pkg, page) ?: handoff("Font size settings are open. Choose a size to continue.")
        val range = slider.rangeInfo
        val set = AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS
        val target = range?.takeIf { it.type == AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT }
            ?.let { next(it.current, it.min, it.max) }
        if (!slider.isEnabled || set !in slider.actionList || target == null) {
            handoff("Cannot increase the font size by one step. Check your settings.")
        }
        if (!service.approval.confirm("Increase the phone font size by one step?")) throw ActionDeclined()
        currentCoroutineContext().ensureActive()
        val live = current()?.let { control(service, pkg, it) }
        if (live == null || live != slider || !live.isEnabled || set !in live.actionList ||
            live.rangeInfo?.current != range?.current || scale() != before) {
            handoff("The font size screen changed during approval.")
        }
        ensureActive()
        if (!live.performAction(set.id, Bundle().apply {
                putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, target)
            })) handoff("Could not select a larger font size.")
        return verified()
    }
}
