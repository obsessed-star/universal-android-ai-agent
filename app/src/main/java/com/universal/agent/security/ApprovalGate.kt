package com.universal.agent.security

import android.graphics.Color
import android.graphics.PixelFormat
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.AgentState
import com.universal.agent.core.TaskFailure
import com.universal.agent.core.TaskResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** The model cannot approve its own calls. Writes and per-capture image requests use physical confirmation. */
class ApprovalGate(private val service: AgentAccessibilityService) {
    internal data class Review(val approved: Boolean, val alternative: String? = null)
    internal companion object {
        private const val RESPONSE_WINDOW_MS = 45_000L

        // withTimeoutOrNull consumes only this review's timeout, not the caller's task timeout.
        suspend fun awaitReview(answer: CompletableDeferred<Review>, remainingMs: Long): Review =
            withTimeoutOrNull(remainingMs) { answer.await() }
                ?: throw TaskFailure(TaskResult.APPROVAL_EXPIRED,
                    "Onay gelmediği için bu adım uygulanmadı. Kalan adımlar başlatılmadı.")
    }

    private var pending: CompletableDeferred<Review>? = null
    private var panel: LinearLayout? = null
    private val wm get() = service.getSystemService(WindowManager::class.java)
    fun cancel() {
        val awaiting = pending
        pending = null
        val shown = panel
        panel = null
        shown?.let { runCatching { wm.removeView(it) } }
        awaiting?.complete(Review(false))
    }

    suspend fun confirm(summary: String): Boolean = review(summary, emptyMap()).approved

    internal suspend fun review(summary: String, alternatives: Map<String, String>): Review {
        check(pending == null) { "Başka bir işlem onay bekliyor" }
        val answer = CompletableDeferred<Review>()
        var selected: String? = null
        pending = answer
        val expiresAt = SystemClock.elapsedRealtime() + RESPONSE_WINDOW_MS
        AgentState.log("Onay bekleniyor: ${summary.lineSequence().first().take(180)}")
        val density = service.resources.displayMetrics.density
        val layout = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL; setPadding(20, 18, 20, 18); setBackgroundColor(Color.rgb(20, 30, 45))
            addView(android.widget.ScrollView(service).apply {
                addView(LinearLayout(service).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(TextView(service).apply {
                        text = "İşlem onayı\n$summary\nYalnızca bu adım için geçerli. ${RESPONSE_WINDOW_MS / 1000} saniye içinde yanıt verin."
                        setTextColor(Color.WHITE)
                        textSize = 15f
                    })

                })
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (180*density).toInt()))
            if (alternatives.isNotEmpty()) {
                val options = listOf(null to "Önerilen ekran") + alternatives.toList()
                var index = 0
                val current = TextView(service).apply {
                    text = options.first().second
                    setTextColor(Color.WHITE)
                }
                addView(current)
                addView(Button(service).apply {
                    text = "Sonraki hedef"
                    isAllCaps = false
                    setOnClickListener {
                        index = (index + 1) % options.size
                        selected = options[index].first
                        current.text = options[index].second
                    }
                })
            }
            addView(Button(service).apply {
                text = "Bu işlemi onayla"
                isAllCaps = false
                setOnClickListener {
                    if (pending === answer && SystemClock.elapsedRealtime() < expiresAt) {
                        answer.complete(Review(true, selected))
                    }
                }
            })
            addView(Button(service).apply { text = "Reddet ve durdur"; isAllCaps = false; setOnClickListener { answer.complete(Review(false)) } })
        }
        panel = layout
        try {
            wm.addView(layout, WindowManager.LayoutParams((340*density).toInt(), WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = (32*density).toInt() })
            return awaitReview(answer, expiresAt - SystemClock.elapsedRealtime())
        } finally { if (pending === answer) cancel() }
    }
}
