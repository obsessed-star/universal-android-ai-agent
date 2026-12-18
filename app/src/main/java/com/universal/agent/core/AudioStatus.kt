package com.universal.agent.core

import android.content.Context
import android.media.AudioManager

/** Audio indexes are Android steps, not percentages, audible loudness or hearing-safety measurements. */
internal object AudioStatus {
    fun level(label: String, value: Int, min: Int, max: Int, muted: Boolean): String? {
        if (min < 0 || max <= 0 || max < min || value !in min..max) return null
        return "$label: $value/$max" + if (muted) " (muted)" else ""
    }

    fun mediaMute(value: Int, min: Int, max: Int, muted: Boolean): String? {
        if (min < 0 || max <= 0 || max < min || value !in min..max) return null
        return when {
            muted -> "Media audio is muted"
            value == 0 -> "Media volume is at zero"
            else -> "Media audio is on ($value/$max)"
        }
    }

    fun ringer(mode: Int): String? = when (mode) {
        AudioManager.RINGER_MODE_NORMAL -> "Ringer mode: sound"
        AudioManager.RINGER_MODE_VIBRATE -> "Ringer mode: vibrate"
        AudioManager.RINGER_MODE_SILENT -> "Ringer mode: silent"
        else -> null
    }

    fun read(context: Context, action: PhoneTask.Action): String {
        val audio = context.getSystemService(AudioManager::class.java)
            ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android did not report the audio status.")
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
                level(if (media) "Media volume" else "Ring volume", audio.getStreamVolume(stream),
                    audio.getStreamMinVolume(stream), audio.getStreamMaxVolume(stream), audio.isStreamMute(stream))
            }
            else -> error("Expected an audio status request.")
        }
        return result ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Couldn't verify the Android audio settings.")
    }
}