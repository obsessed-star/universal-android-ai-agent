package com.universal.agent.core

import android.app.NotificationManager
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.media.AudioAttributes
import android.os.Build
import com.universal.agent.control.AgentAccessibilityService
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** A local action only. A model cannot provide a target level or grant approval. */
internal object RingVolume {
    suspend fun raise(service: AgentAccessibilityService, ensureActive: () -> Unit,
                      media: Boolean = false, maximum: Boolean = false): String {
        val stream = if (media) AudioManager.STREAM_MUSIC else AudioManager.STREAM_RING
        val label = if (media) "Medya sesi" else "Zil sesi"
        val audio = service.getSystemService(AudioManager::class.java)
        val alerts = service.getSystemService(NotificationManager::class.java)
        return raise(
            read = {
                Level(
                    audio.getStreamVolume(stream), audio.getStreamMaxVolume(stream),
                    fixed = audio.isVolumeFixed,
                    muted = (!media && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) || audio.isStreamMute(stream),
                    dnd = !media && alerts.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL,
                    restricted = audio.mode != AudioManager.MODE_NORMAL,
                    externalOutput = media && maximum && !verifiedInternalSpeaker(audio)
                )
            },
            confirm = service.approval::confirm,
            checkSession = {
                ensureActive()
                check(AgentAccessibilityService.instance === service && service.unlocked() && service.agentInForeground()) {
                    "Orbit ekranı veya erişim değişti. Ses ayarına dokunulmadı."
                }
            },
            label = label, maximum = maximum, media = media,
            write = { audio.setStreamVolume(stream, it, 0) }
        )
    }

    private val speakers = setOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE)
    private val internalOutput = speakers + AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
    private fun verifiedInternalSpeaker(audio: AudioManager): Boolean = runCatching {
        val outputs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }
        if (Build.VERSION.SDK_INT >= 33) {
            val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            speakerOnly(outputs, audio.getAudioDevicesForAttributes(attributes).map { it.type })
        } else speakerOnly(outputs, null)
    }.getOrDefault(false)

    internal fun speakerOnly(outputs: List<Int>, routed: List<Int>?): Boolean {
        if (outputs.none { it in speakers }) return false
        if (routed == null) return outputs.all { it in internalOutput }
        if (routed.isEmpty() || routed.any { it !in speakers }) return false
        // Android may list a telephony transmit port even when media is routed solely to the
        // built-in speaker. Ignore only that inactive port, not headphones or other outputs.
        return outputs.all { it in internalOutput || it == AudioDeviceInfo.TYPE_TELEPHONY }
    }

    internal data class Level(
        val current: Int, val max: Int, val fixed: Boolean, val muted: Boolean, val dnd: Boolean,
        val restricted: Boolean = false, val externalOutput: Boolean = false
    )

    internal suspend fun raise(
        read: () -> Level, confirm: suspend (String) -> Boolean, checkSession: () -> Unit,
        label: String = "Zil sesi", maximum: Boolean = false, media: Boolean = false, write: (Int) -> Unit
    ): String {
        checkSession()
        val before = read()
        check(!before.fixed && before.max > 0 && before.current in 0..before.max) { "Ses seviyesi değiştirilemiyor." }
        if (before.restricted || (maximum && before.externalOutput)) {
            throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                if (before.restricted) "Arama veya iletişim modu açık. Ses değiştirilmedi."
                else "Harici ses çıkışı bağlı ya da hoparlör doğrulanamadı. Medya sesi en yükseğe alınmadı.")
        }
        val fromZeroMedia = media && before.current == 0
        if (before.dnd || (!fromZeroMedia && (before.muted || before.current == 0))) {
            throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, if (before.dnd)
                "Rahatsız Etmeyin modunun kapalı olduğu doğrulanamadı. $label değiştirilmedi."
                else "$label kapalı. Sessiz veya titreşim modu değiştirilmedi.")
        }
        if (before.current == before.max) return "$label zaten en yüksek seviyede (${before.max}/${before.max})."
        val target = if (maximum) before.max else before.current + 1
        val change = if (maximum) "en yüksek seviyeye çıkarılsın mı?" else "bir kademe yükseltilsin mi?"
        val prompt = "$label $change (${before.current}/${before.max} → $target/${before.max})"
        if (!confirm(prompt)) throw ActionDeclined()
        currentCoroutineContext().ensureActive()
        check(read() == before) { "Onay sırasında ses ayarları değişti. İşlem durduruldu." }
        checkSession()
        write(target)
        checkSession()
        check(read() == before.copy(current = target, muted = false)) { "$label hedef seviyeye ulaşmadı. İşlem tekrarlanmadı." }
        return "$label yükseltildi ($target/${before.max})."
    }
}
