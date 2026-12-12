package com.universal.agent.core

import android.app.NotificationManager
import android.media.AudioManager
import com.universal.agent.control.AgentAccessibilityService
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** A local action only. A model cannot provide a target level or grant approval. */
internal object RingVolume {
    private const val STREAM = AudioManager.STREAM_RING

    suspend fun raise(service: AgentAccessibilityService, ensureActive: () -> Unit): String {
        val audio = service.getSystemService(AudioManager::class.java)
        val alerts = service.getSystemService(NotificationManager::class.java)
        return raise(
            read = {
                Level(
                    audio.getStreamVolume(STREAM), audio.getStreamMaxVolume(STREAM),
                    fixed = audio.isVolumeFixed,
                    muted = audio.ringerMode != AudioManager.RINGER_MODE_NORMAL || audio.isStreamMute(STREAM),
                    dnd = alerts.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
                )
            },
            confirm = service.approval::confirm,
            checkSession = {
                ensureActive()
                check(AgentAccessibilityService.instance === service && service.unlocked() && service.agentInForeground()) {
                    "Orbit ekranı veya erişim değişti. Zil sesine dokunulmadı."
                }
            },
            write = { audio.setStreamVolume(STREAM, it, 0) }
        )
    }

    internal data class Level(
        val current: Int, val max: Int, val fixed: Boolean, val muted: Boolean, val dnd: Boolean
    )

    internal suspend fun raise(
        read: () -> Level, confirm: suspend (String) -> Boolean, checkSession: () -> Unit, write: (Int) -> Unit
    ): String {
        checkSession()
        val before = read()
        check(!before.fixed) { "Bu cihazda ses seviyesi sabit." }
        if (before.dnd || before.muted || before.current == 0) {
            throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, if (before.dnd)
                "Rahatsız Etmeyin modunun kapalı olduğu doğrulanamadı. Zil sesi değiştirilmedi."
                else "Zil sesi kapalı. Sessiz veya titreşim modu değiştirilmedi.")
        }
        check(before.current < before.max) { "Zil sesi zaten en yüksek seviyede." }
        val target = before.current + 1
        val prompt = "Zil sesi bir kademe yükseltilsin mi? (${before.current}/${before.max} → $target/${before.max})"
        if (!confirm(prompt)) throw ActionDeclined()
        currentCoroutineContext().ensureActive()
        check(read() == before) { "Onay sırasında ses ayarları değişti. İşlem durduruldu." }
        checkSession()
        write(target)
        check(read() == before.copy(current = target)) { "Zil sesinin yükseldiği doğrulanamadı." }
        return "Zil sesi bir kademe yükseltildi ($target/${before.max})."
    }
}
