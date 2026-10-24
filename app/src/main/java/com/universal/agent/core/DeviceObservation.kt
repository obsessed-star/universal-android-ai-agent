package com.universal.agent.core

import android.app.WallpaperManager
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import org.json.JSONObject

/** Read-only outcome evidence. All changes still go through the observed Android UI. */
object DeviceObservation {
    fun capture(context: Context): JSONObject = JSONObject().also { out ->
        listOf("brightness" to Settings.System.SCREEN_BRIGHTNESS,"brightnessMode" to Settings.System.SCREEN_BRIGHTNESS_MODE,
            "screenTimeout" to Settings.System.SCREEN_OFF_TIMEOUT,"autoRotate" to Settings.System.ACCELEROMETER_ROTATION).forEach { (label,key) ->
            runCatching { Settings.System.getInt(context.contentResolver,key) }.onSuccess { out.put(label,it) }
        }
        runCatching { WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_SYSTEM) }.onSuccess { out.put("homeWallpaperId",it) }
        runCatching { WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_LOCK) }.onSuccess { out.put("lockWallpaperId",it) }
        runCatching { context.getSystemService(AudioManager::class.java) }.onSuccess { audio ->
            out.put("mediaVolume",audio.getStreamVolume(AudioManager.STREAM_MUSIC)).put("ringerMode",audio.ringerMode)
            listOf("alarm" to AudioManager.STREAM_ALARM,"ring" to AudioManager.STREAM_RING,
                "notification" to AudioManager.STREAM_NOTIFICATION,"media" to AudioManager.STREAM_MUSIC).forEach { (name,stream) ->
                out.put(name+"Volume",audio.getStreamVolume(stream)).put(name+"VolumeMax",audio.getStreamMaxVolume(stream))
                    .put(name+"Muted",audio.isStreamMute(stream))
            }
        }
        // Read-only independent outcomes for alarm/ringtone UI tasks. No alarm is created here.
        runCatching { context.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock?.triggerTime ?: 0L }
            .onSuccess {out.put("nextAlarmAt",it)}
        listOf("alarmTone" to android.media.RingtoneManager.TYPE_ALARM,
            "ringTone" to android.media.RingtoneManager.TYPE_RINGTONE,
            "notificationTone" to android.media.RingtoneManager.TYPE_NOTIFICATION).forEach { (name,type) ->
            runCatching {android.media.RingtoneManager.getActualDefaultRingtoneUri(context,type)?.toString().orEmpty()}
                .onSuccess {out.put(name,it)}
        }
    }
    fun changes(before: JSONObject, after: JSONObject): JSONObject = JSONObject().also { delta ->
        before.keys().forEach { key -> if(after.has(key) && before.opt(key)?.toString() != after.opt(key)?.toString())
            delta.put(key,JSONObject().put("before",before.opt(key)).put("now",after.opt(key))) }
    }
}
