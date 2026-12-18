package com.universal.agent

import android.Manifest
import android.content.ContentValues
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.ExifInterface
import android.os.BatteryManager
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.*
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorPermissionChargingCaptureTest {
    private val ctx get()=InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun readsMicrophonePermissionOnlyForClock() {
        val req=checkNotNull(AppPermissionHelp.parse("Does Clock have microphone permission?"))
        val app=AppPermissionHelp.resolve(ctx,req).single()
        assertTrue(app.packageName in setOf("com.android.deskclock","com.google.android.deskclock"))
        val pm=ctx.packageManager
        val permission=Manifest.permission.RECORD_AUDIO
        val before=pm.checkPermission(permission,app.packageName)
        val requested=pm.getPackageInfo(app.packageName,PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().contains(permission)
        val expected=if(!requested)"The app doesn't request this permission" else
            if(before==PackageManager.PERMISSION_GRANTED)"Allowed" else "Not granted"
        assertEquals(expected,AppPermissionHelp.read(ctx,req,app).state)
        assertEquals(before,pm.checkPermission(permission,app.packageName))
    }

    @Test fun reportsAndroidChargingWithoutChangingOrGuessingBatteryHealth() {
        assertTrue(ChargeHelp.matches("My phone is plugged in but the battery percentage isn't going up"))
        val snapshot=checkNotNull(ctx.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
        val read=ChargeHelp.read(ctx)
        val l=snapshot.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)
        val scale=snapshot.getIntExtra(BatteryManager.EXTRA_SCALE,-1)
        assertTrue(scale>0 && l in 0..scale)
        assertEquals(l*100/scale,read.percent)
        when(snapshot.getIntExtra(BatteryManager.EXTRA_STATUS,-1)){
            BatteryManager.BATTERY_STATUS_FULL -> assertEquals(ChargeHelp.State.FULL,read.state)
            BatteryManager.BATTERY_STATUS_CHARGING -> assertEquals(ChargeHelp.State.CHARGING,read.state)
        }
        assertEquals(ChargeHelp.State.CONNECTED_NOT_CHARGING,ChargeHelp.diagnose(80,100,2,BatteryManager.BATTERY_STATUS_NOT_CHARGING).state)
    }

    @Test fun importedOrEditedDateIsNotReportedAsOriginalCapture() {
        assertTrue(PhotoTakenTime.matches("When was this photo taken?"))
        val file=File.createTempFile("orbit-photo-date-", ".jpg",ctx.cacheDir)
        val bmp=Bitmap.createBitmap(32,24,Bitmap.Config.ARGB_8888)
        try {
            file.outputStream().use{assertTrue(bmp.compress(Bitmap.CompressFormat.JPEG,90,it))}
            val r=ctx.contentResolver
            val uri=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
                put(MediaStore.Downloads.DISPLAY_NAME,"orbit-capture-"+UUID.randomUUID()+".jpg")
                put(MediaStore.Downloads.MIME_TYPE,"image/jpeg")
                put(MediaStore.Downloads.RELATIVE_PATH,"Download/")
                put(MediaStore.Downloads.IS_PENDING,1)
            }))
            try {
                fun copy(){checkNotNull(r.openOutputStream(uri,"wt")).use { it.write(file.readBytes()) }}
                ExifInterface(file.absolutePath).apply{
                    setAttribute(ExifInterface.TAG_DATETIME,"2027:03:01 17:00:00")
                    saveAttributes()
                }
                copy()
                assertEquals(PhotoTakenTime.Result.Missing,PhotoTakenTime.read(r,uri))
                ExifInterface(file.absolutePath).apply{
                    setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL,"2027:02:27 10:25:30")
                    setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL,"+03:00")
                    saveAttributes()
                }
                copy()
                val taken=(PhotoTakenTime.read(r,uri) as PhotoTakenTime.Result.Known).stamp
                assertEquals("27.02.2027 10:25:30",taken.text)
                assertEquals("UTC offset: UTC+03:00",taken.zone)
                assertArrayEquals(file.readBytes(),checkNotNull(r.openInputStream(uri)).use{it.readBytes()})
            } finally {assertEquals(1,r.delete(uri,null,null))}
        } finally {bmp.recycle();assertTrue(file.delete())}
    }
}
