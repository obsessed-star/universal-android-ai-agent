package com.universal.agent.core

import android.content.Context
import android.media.AudioManager

/** Audio indexes are Android steps, not percentages, audible loudness or hearing-safety measurements. */
internal object AudioStatus {
    fun level(label: String, value: Int, min: Int, max: Int, muted: Boolean): String? {
        if (min < 0 || max <= 0 || max < min || value !in min..max) return null
        return "$label: $value/$max kademe" + if (muted) " (sessizde)" else ""
    }

    fun mediaMute(value: Int, min: Int, max: Int, muted: Boolean): String? {
        if (min < 0 || max <= 0 || max < min || value !in min..max) return null
        return when {
            muted -> "Medya sesi sessize alınmış"
            value == 0 -> "Medya sesi 0 kademede"
            else -> "Medya sesi açık ($value/$max kademe)"
        }
    }

    fun ringer(mode: Int): String? = when (mode) {
        AudioManager.RINGER_MODE_NORMAL -> "Telefonun zil modu: sesli"
        AudioManager.RINGER_MODE_VIBRATE -> "Telefonun zil modu: titreşimde"
        AudioManager.RINGER_MODE_SILENT -> "Telefonun zil modu: sessiz"
        else -> null
    }

    fun read(context: Context, action: PhoneTask.Action): String {
        val audio = context.getSystemService(AudioManager::class.java)
            ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android ses durumunu vermedi.")
        val result = when (action) {
            PhoneTask.Action.RINGER_MODE_STATUS -> ringer(audio.ringerMode)
            PhoneTask.Action.MEDIA_MUTE_STATUS -> {
                val stream = AudioManager.STREAM_MUSIC
                mediaMute(audio.getStreamVolume(stream), audio.getStreamMinVolume(stream),
                    audio.getStreamMaxVolume(stream), audio.isStreamMute(stream))
            }
            PhoneTask.Action.MEDIA_VOLUME_STATUS, PhoneTask.Action.RING_VOLUME_STATUS -> {
                val media = action == PhoneTask.Action.MEDIA_VOLUME_STATUS
                val stream = if (media) AudioManager.STREAM_MUSIC else AudioManager.STREAM_RING
                level(if (media) "Medya sesi" else "Zil sesi", audio.getStreamVolume(stream),
                    audio.getStreamMinVolume(stream), audio.getStreamMaxVolume(stream), audio.isStreamMute(stream))
            }
            else -> error("Ses durumu sorgusu bekleniyordu.")
        }
        return result ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android ses durumu doğrulanamadı.")
    }
}