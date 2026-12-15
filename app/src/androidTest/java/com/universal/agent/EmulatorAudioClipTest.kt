package com.universal.agent
import android.content.ContentValues
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import java.io.File
import java.util.regex.Pattern
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorAudioClipTest {
    private fun fixture(file:File) {
        val rate=44100
        val total=rate*6
        val codec=MediaCodec.createEncoderByType("audio/mp4a-latm")
        val mux=MediaMuxer(file.absolutePath,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var writing=false
        var track=-1
        try {
            val f=MediaFormat.createAudioFormat("audio/mp4a-latm",rate,1)
            f.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            f.setInteger(MediaFormat.KEY_BIT_RATE,64_000)
            codec.configure(f,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            var count=0
            var inputDone=false
            var outputDone=false
            val info=MediaCodec.BufferInfo()
            val limit=android.os.SystemClock.elapsedRealtime()+12_000
            while(!outputDone && android.os.SystemClock.elapsedRealtime()<limit){
                if(!inputDone){
                    val idx=codec.dequeueInputBuffer(10_000)
                    if(idx>=0){
                        val buf=checkNotNull(codec.getInputBuffer(idx))
                        buf.clear()
                        val n=minOf(buf.remaining()/2,1024,total-count)
                        repeat(n){buf.putShort(0)}
                        codec.queueInputBuffer(idx,0,n*2,count*1_000_000L/rate,if(n==0)MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        count+=n
                        inputDone=n==0
                    }
                }
                val j=codec.dequeueOutputBuffer(info,10_000)
                if(j==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    track=mux.addTrack(codec.outputFormat)
                    mux.start();writing=true
                }else if(j>=0){
                    if(writing && info.size>0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0){
                        val out=checkNotNull(codec.getOutputBuffer(j))
                        out.position(info.offset);out.limit(info.offset+info.size)
                        mux.writeSampleData(track,out,info)
                    }
                    outputDone=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0
                    codec.releaseOutputBuffer(j,false)
                }
            }
            assertTrue("Fixture codec reached EOS",outputDone)
            mux.stop()
        } finally { codec.release();mux.release() }
    }
    @Test fun savesRequestedPieceAndPreservesSource() {
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val api=cfg.requests
        val r=c.contentResolver
        val temp=File.createTempFile("clip-fixture-",".m4a",c.cacheDir)
        val saved=File.createTempFile("clip-saved-",".m4a",c.cacheDir)
        try{
            fixture(temp)
            val original=temp.readBytes()
            val name="orbit-qa-audio-source.m4a"
            val u=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
                put(MediaStore.Downloads.DISPLAY_NAME,name);put(MediaStore.Downloads.MIME_TYPE,"audio/mp4")
                put(MediaStore.Downloads.RELATIVE_PATH,"Download/");put(MediaStore.Downloads.IS_PENDING,1)
            }))
            try{
                checkNotNull(r.openOutputStream(u)).use{it.write(original)}
                r.update(u,ContentValues().apply{put(MediaStore.Downloads.IS_PENDING,0)},null,null)
                val d=UiDevice.getInstance(i)
                Configurator.getInstance().waitForIdleTimeout=550
                val field=By.pkg(c.packageName).clazz("android.widget.EditText")
                fun find(s:BySelector,ms:Long=14000)=d.wait(Until.findObject(s),ms)
                fun n(s:BySelector)=checkNotNull(find(s)){"Missing "+s+" in "+d.currentPackageName}
                fun tap(s:BySelector,required:Boolean=true){
                    repeat(4){val x=find(s,if(required)14000 else 2200) ?: if(required)error("Missing "+s+" in "+d.currentPackageName) else return
                        try{x.click();return}catch(_:StaleObjectException){android.os.SystemClock.sleep(220)}}
                    if(required)error("Stale "+s)
                }
                fun t(s:String)=By.pkg(c.packageName).text(s)
                fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
                fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
                fun enter(s:String){n(field).text=s;tap(By.desc("Görevi başlat").enabled(true))}
                launch()
                if(!d.wait(Until.hasObject(field),6500)){
                    d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
                    d.wakeUp();d.pressHome();launch()
                }
                enter("Ses kaydını kes: 00:05-00:03")
                n(t("Geçerli ve en fazla 2 dakikalık bir aralık yaz."))
                tap(t("Kapat"))
                mark("1 PASS inverted range refused")
                enter("Ses kaydının 00:02 ile 00:05 arasını kes")
                n(t("00:02 – 00:05"))
                tap(t("Ses kaydı seç"))
                val row=By.pkg("com.android.documentsui").text(Pattern.compile("(?i)^orbit-qa-audio-source(?:\\.m4a)?$"))
                if(find(row,1800)==null){
                    tap(By.desc(Pattern.compile("(?i)^(?:switch to )?list view$")),false)
                    if(find(row,1800)==null){tap(By.descContains("Show roots"),false);tap(By.text("Downloads"),false)}
                }
                tap(row)
                n(t("Ses klibi hazır"))
                mark("2 PASS selected AAC window produced a clip")
                tap(t("Kopyayı kaydet"))
                tap(By.descContains("Show roots"))
                tap(By.text("Downloads"))
                tap(By.text(Pattern.compile("(?i)^save$")))
                n(t("Kesilen ses ayrı M4A dosyası olarak kaydedildi."))
                val copied=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand("cat /sdcard/Download/orbit-ses-klibi.m4a")).use{it.readBytes()}
                saved.writeBytes(copied)
                val ex=MediaExtractor()
                try{
                    ex.setDataSource(saved.absolutePath)
                    assertEquals(1,ex.trackCount)
                    val f=ex.getTrackFormat(0)
                    assertEquals("audio/mp4a-latm",f.getString(MediaFormat.KEY_MIME))
                    assertTrue("3 second clip near sample boundaries",f.getLong(MediaFormat.KEY_DURATION) in 2_930_000..3_070_000)
                }finally{ex.release()}
                assertArrayEquals(original,checkNotNull(r.openInputStream(u)).use{it.readBytes()})
                assertEquals(api,cfg.requests)
                mark("3 PASS separate 3-second file and byte-identical original")
            }finally{r.delete(u,null,null)}
        }finally{temp.delete();saved.delete()}
    }
}