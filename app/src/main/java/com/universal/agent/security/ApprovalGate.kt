package com.universal.agent.security

import android.graphics.Color
import android.graphics.PixelFormat
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ScrollView
import com.universal.agent.R
import kotlin.math.roundToInt
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.AgentState
import com.universal.agent.core.TaskFailure
import com.universal.agent.core.TaskResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The model cannot approve its own calls. Writes and per-capture image requests use physical confirmation. */
class ApprovalGate(private val service: AgentAccessibilityService) {
    internal data class Review(val approved: Boolean, val alternative: String? = null)
    internal class ForegroundReview(
        val title: String, val summary: String, private val expiresAt: Long,
        private val now: () -> Long, private val completion: (Boolean) -> Unit
    ) {
        fun answer(approved: Boolean) {
            if (now() < expiresAt) completion(approved)
        }
    }

    internal companion object {
        private val inApp = MutableStateFlow<ForegroundReview?>(null)
        val foregroundApproval = inApp.asStateFlow()
        private const val RESPONSE_WINDOW_MS = 45_000L

        // withTimeoutOrNull consumes only this review's timeout, not the caller's task timeout.
        suspend fun awaitReview(answer: CompletableDeferred<Review>, remainingMs: Long): Review =
            withTimeoutOrNull(remainingMs) { answer.await() }
                ?: throw TaskFailure(TaskResult.APPROVAL_EXPIRED,
                    "Approval timed out. Zerage skipped this step and stopped the task.")
    }

    private var pending: CompletableDeferred<Review>? = null
    private var panel: View? = null
    private var appReview: ForegroundReview? = null
    private val wm get() = service.getSystemService(WindowManager::class.java)
    fun cancel() {
        val awaiting = pending
        pending = null
        val request = appReview
        appReview = null
        if(request != null && inApp.value === request) inApp.value = null
        val shown = panel
        panel = null
        shown?.let { runCatching { wm.removeView(it) } }
        awaiting?.complete(Review(false))
    }

    suspend fun confirm(summary: String): Boolean = review(summary, emptyMap()).approved

    internal suspend fun confirmInOrbit(title: String, summary: String): Boolean {
        check(pending == null && inApp.value == null) { "Another action is awaiting approval." }
        check(service.unlocked() && service.agentInForeground()) { "Open Zerage to review the command." }
        val answer = CompletableDeferred<Review>()
        val expiresAt = SystemClock.elapsedRealtime() + RESPONSE_WINDOW_MS
        val request = ForegroundReview(title,summary,expiresAt,SystemClock::elapsedRealtime) { approved ->
            if(pending === answer && service.unlocked() && service.agentInForeground()) {
                answer.complete(Review(approved))
            }
        }
        pending = answer
        appReview = request
        try {
            AgentState.log("Waiting for approval in Zerage.")
            inApp.value = request
            return awaitReview(answer,expiresAt-SystemClock.elapsedRealtime()).approved
        } finally { if(pending === answer) cancel() }
    }

    internal suspend fun confirmImage(summary: String, preview: android.graphics.Bitmap): Boolean =
        review(summary, emptyMap(), preview).approved

    internal suspend fun review(summary: String, alternatives: Map<String, String>,
                                preview: android.graphics.Bitmap? = null): Review {
        check(pending == null) { "Another action is awaiting approval." }
        val answer = CompletableDeferred<Review>()
        pending = answer
        try {
            val density = service.resources.displayMetrics.density
            fun dp(value: Int) = (value * density).roundToInt()
            val metrics = wm.currentWindowMetrics
            val types = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(types)
            val width = minOf(dp(340), metrics.bounds.width() - insets.left - insets.right - dp(16))
            val height = minOf(dp(330), metrics.bounds.height() - insets.top - insets.bottom - dp(16))
            if (width < dp(120) || height < dp(100)) {
                throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                    "The approval dialog did not fit on the screen. No action was taken.")
            }

            var selected: String? = null
            val expiresAt = SystemClock.elapsedRealtime() + RESPONSE_WINDOW_MS
            AgentState.log("Waiting for approval: ${summary.lineSequence().first().take(180)}")
            fun column() = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
            fun background() = column().apply {
                setPadding(dp(12), dp(8), dp(12), dp(8))
                setBackgroundColor(Color.rgb(20, 30, 45))
            }
            fun button(label: String, action: () -> Unit) = Button(service).apply {
                text = label
                isAllCaps = false
                minHeight = dp(48)
                setOnClickListener { action() }
            }

            val description = column().apply {
                addView(TextView(service).apply {
                    text = service.getString(R.string.approval_panel_prompt, summary, (RESPONSE_WINDOW_MS / 1000).toInt())
                    setTextColor(Color.WHITE)
                    textSize = 15f
                })
                if (preview != null) addView(android.widget.ImageView(service).apply {
                    adjustViewBounds = true
                    scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                    setImageBitmap(preview)
                    contentDescription = "Preview of the exact screenshot to be sent"
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                if (alternatives.isNotEmpty()) {
                    val options = listOf(null to service.getString(R.string.approval_suggested_target)) + alternatives.toList()
                    var index = 0
                    val current = TextView(service).apply {
                        text = options.first().second
                        setTextColor(Color.WHITE)
                    }
                    addView(current)
                    addView(button(service.getString(R.string.approval_next_target)) {
                        index = (index + 1) % options.size
                        selected = options[index].first
                        current.text = options[index].second
                    })
                }
            }
            val controls = column().apply {
                addView(button(service.getString(R.string.approval_accept)) {
                    if (pending === answer && SystemClock.elapsedRealtime() < expiresAt) {
                        answer.complete(Review(true, selected))
                    }
                })
                addView(button(service.getString(R.string.approval_reject)) { answer.complete(Review(false)) })
            }
            controls.measure(View.MeasureSpec.makeMeasureSpec(width - dp(24), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            val scroll = ScrollView(service).apply { isFillViewport = true }
            val layout: View = if (height >= controls.measuredHeight + dp(64)) {
                // Keep decisions in reach while the explanation scrolls independently.
                background().apply {
                    scroll.addView(description)
                    addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
                    addView(controls)
                }
            } else {
                // In an unusually short window, allow the entire panel to scroll rather than clip a decision.
                scroll.apply { addView(background().apply { addView(description); addView(controls) }) }
            }
            panel = layout
            wm.addView(layout, WindowManager.LayoutParams(width, height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = dp(8)
                setFitInsetsTypes(types)
                setFitInsetsIgnoringVisibility(true)
            })
            return awaitReview(answer, expiresAt - SystemClock.elapsedRealtime())
        } finally { if (pending === answer) cancel() }
    }
}
