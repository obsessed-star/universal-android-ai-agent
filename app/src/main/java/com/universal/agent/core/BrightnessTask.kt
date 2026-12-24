package com.universal.agent.core

import android.graphics.Rect
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.tools.AndroidToolExecutor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlin.math.roundToInt

/** Use the system's own slider. Never write settings or switch adaptive brightness off. */
internal object BrightnessTask {
    private val names = setOf("Parlaklık düzeyi", "Parlaklık seviyesi", "Ekran parlaklığı", "Parlaklık",
        "Brightness level", "Brightness", "Screen brightness")
    private val controls = setOf("zte_seekbar", "brightness_slider", "brightness_seekbar", "seekbar", "slider")
    private fun named(text: String) = names.any { it.equals(text.trim(), ignoreCase = true) }
    private fun known(id: String, pkg: String) = id.startsWith("$pkg:id/") && id.removePrefix("$pkg:id/") in controls

    internal fun sliderId(screen: JSONObject, pkg: String): String? {
        if (!LocalTaskPlanner.verify("display", pkg, screen)) return null
        val nodes = screen.getJSONArray("nodes")
        return (0 until nodes.length()).map { nodes.getJSONObject(it) }.singleOrNull {
            !it.has("source") && it.optBoolean("enabled") && !it.optBoolean("checkable") &&
                known(it.optString("viewId"), pkg) &&
                named(it.optString("description"))
        }?.getString("id")
    }

    // Android's brightness slider may use a gamma scale. Only the slider's own live range gives a position.
    internal fun next(min: Float, max: Float, current: Float, discrete: Boolean): Float? {
        val span = max - min
        if (!span.isFinite() || span <= 0f || current !in min..max || current >= max) return null
        if (discrete && (span < 20f || current % 1f != 0f)) return null
        val step = if (discrete) (span * .02f).roundToInt().coerceAtLeast(1).toFloat() else span * .02f
        return (current + step).coerceAtMost(max).takeIf { it > current }
    }

    // A zero maximum from an OEM SeekBar makes range arithmetic unreliable. Look for a
    // unique thumb inside the track using three local scan lines. No frame is stored.
    internal fun thumb(lines: List<IntArray>, height: Int): Int? {
        if (height < 10 || lines.size != 3) return null
        val width = lines.first().size
        if (width < height * 5 || lines.any { it.size != width }) return null
        fun distance(a: Int, b: Int) = listOf(0,8,16).maxOf { shift ->
            kotlin.math.abs((a shr shift and 255) - (b shr shift and 255))
        }
        val centers = lines.map { line ->
            val fill = line[height]
            val empty = line[width-1-height]
            if (distance(fill,empty) < 45) return null
            val seen = (height until width-height).filter { x ->
                distance(line[x],fill) > 48 && distance(line[x],empty) > 48
            }
            if (seen.size !in height/4..height || seen.last()-seen.first() > seen.size+4) return null
            val center = (seen.first()+seen.last())/2
            if (center <= height || center + height >= width ||
                distance(line[center-height],fill) > 20 || distance(line[center+height],empty) > 20) return null
            center
        }
        return centers.sorted()[1].takeIf { centers.max()-centers.min() <= height/8 }
    }

    private fun handoff(message: String): Nothing =
        throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, message)

    suspend fun raise(service: AgentAccessibilityService, executor: AndroidToolExecutor, ensureActive: () -> Unit, located: Boolean = false, maximum: Boolean = false, minimum: Boolean = false): String {
        require(!maximum || !minimum)
        val limit = maximum || minimum
        val label = if (minimum) "minimum" else "maximum"
        val approval = if (limit) "Set screen brightness to $label?" else "Increase screen brightness slightly?"
        ensureActive()
        fun manualLevel(): Int {
            ensureActive()
            val resolver = service.contentResolver
            val mode = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, -1)
            if (mode != Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL) {
                handoff("Manual brightness control is unavailable. Adaptive brightness was left unchanged.")
            }
            return Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, -1)
                .takeIf { it >= 0 } ?: handoff("Could not read the current brightness.")
        }
        val before = manualLevel()
        if (!located) AgentController.local("display", executor, service, allowReuse = false)
        val pkg = executor.settingsPackage("display") ?: handoff("Could not verify the display settings.")
        if (before != manualLevel()) handoff("Brightness changed while opening display settings.")
        var dialog = false
        fun slider(): AccessibilityNodeInfo? {
            ensureActive()
            val systemUi = "com.android.systemui"
            if (dialog && service.foregroundPackage() == systemUi) {
                return service.rootInActiveWindow?.findAccessibilityNodeInfosByViewId("$systemUi:id/slider")
                    ?.singleOrNull { it.packageName==systemUi && it.className=="android.widget.SeekBar" &&
                        it.isEnabled && it.isVisibleToUser && it.rangeInfo!=null &&
                        it.text?.toString() in setOf("Display brightness","Ekran parlaklığı") }
            }
            if (service.foregroundPackage() != pkg) return null
            val screen = runCatching { service.snapshot() }.getOrNull() ?: return null
            val id = sliderId(screen, pkg) ?: return null
            return runCatching { service.resolve(id) }.getOrNull()?.takeIf {
                it.windowId == screen.optInt("windowId") && it.packageName?.toString() == pkg &&
                    it.className?.toString() == "android.widget.SeekBar" && it.isVisibleToUser && it.isEnabled &&
                    known(it.viewIdResourceName.orEmpty(), pkg) && named(it.contentDescription?.toString().orEmpty()) &&
                    it.rangeInfo != null
            }
        }
        if (!located) DisplayRows.seek(service,pkg,ensureActive) { page ->
            sliderId(page,pkg) != null || listOf("Brightness level","Parlaklık düzeyi","Parlaklık seviyesi").any {
                DeviceMenuPlan.row(page,pkg,it) != null
            }
        }
        // After opening Settings or dismissing a consent overlay, Android may briefly have no
        // readable window. Reacquire the verified native control; never repeat a write.
        suspend fun awaitSlider(): AccessibilityNodeInfo? = withTimeoutOrNull(2_000) {
            var found = slider()
            while (found == null) {
                delay(120)
                found = slider()
            }
            found
        }
        val embedded = awaitSlider()
        if (embedded == null && service.foregroundPackage()==pkg) {
            fun brightnessRow(): String? {
                val screen = service.snapshot()
                if (!LocalTaskPlanner.verify("display", pkg, screen)) return null
                return listOf("Brightness level","Parlaklık düzeyi","Parlaklık seviyesi")
                    .mapNotNull { DeviceMenuPlan.row(screen, pkg, it) }.singleOrNull()
            }
            val row = brightnessRow() ?: throw MenuUnavailable("brightness","Could not verify the brightness setting.")
            if (!service.approval.confirm(approval)) throw ActionDeclined()
            delay(220)
            if (before!=manualLevel() || service.foregroundPackage()!=pkg || brightnessRow()!=row) handoff("The brightness setting changed.")
            if (!executor.execute("tap", JSONObject().put("id",row)).optBoolean("ok")) handoff("Could not open the brightness control.")
            dialog = true
        }
        val initial = embedded ?: awaitSlider() ?: throw MenuUnavailable("brightness", "Could not verify the brightness slider.")
        val range = initial.rangeInfo ?: handoff("Could not read the brightness range.")
        val discrete = range.type == AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT
        val progress = AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS
        val target = if (limit) (if (minimum) range.min else range.max).takeIf {
            range.min.isFinite() && range.max.isFinite() && range.max > range.min && range.current in range.min..range.max
        } else next(range.min, range.max, range.current, discrete)
        val visual = range.min == 0f && range.max == 0f && range.current > 0f
        val rawLimit = if (limit) runCatching {
            val resources = android.content.res.Resources.getSystem()
            resources.getInteger(resources.getIdentifier(if (minimum) "config_screenBrightnessSettingMinimum" else "config_screenBrightnessSettingMaximum", "integer", "android"))
        }.getOrNull()?.takeIf { it >= 0 } else null
        if (limit && ((target != null && target == range.current) || (visual && before == rawLimit))) {
            return "Screen brightness is already at $label"
        }
        if (limit && visual && rawLimit == null) {
            handoff("Could not verify the $label brightness on this device.")
        }
        if (target == null && !visual) handoff("Could not verify a safe brightness target.")
        val info = if (visual) "\nOn this device Zerage reads the slider from a screen image. The image is never saved or sent." else ""
        if (!dialog || visual) {
            if (!service.approval.confirm(approval + info)) throw ActionDeclined()
            delay(120)
        }
        currentCoroutineContext().ensureActive()
        val live = awaitSlider()
        val now = live?.rangeInfo
        if (live == null || live != initial || now == null || range.min != now.min || range.max != now.max ||
            range.current != now.current || range.type != now.type || manualLevel() != before) {
            handoff("The screen or brightness changed during approval.")
        }
        val accepted = if (visual) {
            val box = Rect().also(live::getBoundsInScreen)
            if (service.resources.configuration.layoutDirection != View.LAYOUT_DIRECTION_LTR || box.height()<10 ||
                box.width()<5*box.height()) handoff("Could not verify the position of the brightness slider.")
            val frame = service.screenshot()
            val cursor = try {
                if (!Rect(0,0,frame.width,frame.height).contains(box)) handoff("The slider is off screen.")
                val rows = listOf(-1,0,1).map { dy ->
                    val y = box.centerY() + dy*box.height()/7
                    IntArray(box.width()) { x -> frame.getPixel(box.left+x,y) }
                }
                thumb(rows,box.height())
            } finally { frame.recycle() } ?: handoff("Could not find the brightness slider thumb.")
            val current = slider()
            if (current != live || manualLevel()!=before || current.rangeInfo?.current!=range.current ||
                Rect().also(current::getBoundsInScreen)!=box) handoff("The brightness slider changed.")
            val start = (box.left+cursor).toFloat()
            val end = if (minimum) box.left+1f else if (maximum) box.right-1f else minOf(start+box.width()*.028f,box.right-1f)
            service.gesture(start,box.exactCenterY(),end,box.exactCenterY(),260)
        } else if (target==null) {
            handoff("Could not read the brightness range.")
        } else if (progress in live.actionList) {
            live.performAction(progress.id, Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, target) })
        } else {
            if (range.max <= range.min) handoff("The brightness control changed.")
            val bounds = Rect().also { live.getBoundsInScreen(it) }
            val metrics = service.resources.displayMetrics
            if (service.resources.configuration.layoutDirection != View.LAYOUT_DIRECTION_LTR ||
                bounds.height() <= 0 || bounds.width() < 5 * bounds.height() ||
                !Rect(0, 0, metrics.widthPixels, metrics.heightPixels).contains(bounds)) {
                handoff("Could not verify the brightness slider position.")
            }
            val fraction = (target - range.min) / (range.max - range.min)
            val x = bounds.left + (bounds.width() - 1) * fraction
            service.gesture(x, bounds.exactCenterY())
        }
        if (accepted) repeat(20) {
            delay(200)
            val level = manualLevel()
            if (!limit && level > before) return "Screen brightness increased"
            if (limit && (if (minimum) level < before else level > before)) {
                val verified = slider()?.rangeInfo
                val atLimit = if (visual) level == rawLimit else verified != null &&
                    verified.min == range.min && verified.max == range.max && verified.current == target
                if (atLimit) return "Screen brightness set to $label"
            }
        }
        if (limit && (if (minimum) manualLevel() < before else manualLevel() > before)) throw TaskFailure(TaskResult.PARTIAL_SUCCESS,
            "Brightness changed. Android did not expose a verifiable $label. Zerage did not override the device limit.")
        handoff(if (limit) "Could not confirm $label brightness. Zerage did not try again." else
            "Could not confirm the brightness increase. Zerage did not try again.")
    }
}
