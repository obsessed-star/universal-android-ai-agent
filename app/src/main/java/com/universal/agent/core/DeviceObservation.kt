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
        }
    }
    fun changes(before: JSONObject, after: JSONObject): JSONObject = JSONObject().also { delta ->
        before.keys().forEach { key -> if(after.has(key) && before.opt(key)?.toString() != after.opt(key)?.toString())
            delta.put(key,JSONObject().put("before",before.opt(key)).put("now",after.opt(key))) }
    }
}
