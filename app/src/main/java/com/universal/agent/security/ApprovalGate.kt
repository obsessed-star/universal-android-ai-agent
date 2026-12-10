package com.universal.agent.security

import android.graphics.Color
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.AgentState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout

/** The model cannot approve its own calls. Writes and per-capture image requests use physical confirmation. */
class ApprovalGate(private val service: AgentAccessibilityService) {
    private var pending: CompletableDeferred<Boolean>? = null
    private var panel: LinearLayout? = null
    private val wm get() = service.getSystemService(WindowManager::class.java)
    fun cancel() { pending?.complete(false); panel?.let { runCatching { wm.removeView(it) } }; panel = null; pending = null }
    suspend fun confirm(summary: String): Boolean {
        check(pending == null) { "Başka bir işlem onay bekliyor" }
        val answer = CompletableDeferred<Boolean>()
        pending = answer
        AgentState.log("Onay bekleniyor: ${summary.lineSequence().first().take(180)}")
        val density = service.resources.displayMetrics.density
        val layout = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL; setPadding(20, 18, 20, 18); setBackgroundColor(Color.rgb(20, 30, 45))
            addView(android.widget.ScrollView(service).apply {
                addView(TextView(service).apply { text = "İşlem onayı\n$summary\nYalnızca bu adım için geçerli. 45 saniye içinde yanıt verin."; setTextColor(Color.WHITE); textSize = 15f })
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (180*density).toInt()))
            addView(Button(service).apply { text = "Bu işlemi onayla"; isAllCaps = false; setOnClickListener { answer.complete(true) } })
            addView(Button(service).apply { text = "Reddet ve durdur"; isAllCaps = false; setOnClickListener { answer.complete(false) } })
        }
        panel = layout
        try {
            wm.addView(layout, WindowManager.LayoutParams((340*density).toInt(), WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = (32*density).toInt() })
            return withTimeout(45000) { answer.await() }
        } finally { if (pending === answer) cancel() }
    }
}
