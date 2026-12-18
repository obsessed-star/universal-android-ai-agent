package com.universal.agent.core

import android.content.ContentResolver
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale

/** Copies AAC samples without modifying the input or re-encoding the audio. */
internal object AudioClip {
    private const val MAX_BYTES=20*1024*1024
    private const val ONE=1_000_000L
    data class Range(val start:Int,val end:Int) {
        fun label()=stamp(start)+" – "+stamp(end)
        private fun stamp(s:Int)=java.lang.String.format(Locale.ROOT,"%02d:%02d",s/60,s%60)
    }
    sealed interface Result {
        data class Ready(val bytes:ByteArray):Result
        data object Outside:Result
        data object Unsupported:Result
    }
    private const val record="""(?:bu )?(?:ses kaydinin|ses kaydindan|ses dosyasinin|ses dosyasindan|kaydin)"""
    private const val action="""(?:kes|ayir|cikar|ayri kaydet|klip yap)"""
    private const val stamp="""[0-9]{1,2}:[0-9]{2}"""
    private val first=Regex("""$record ilk ([0-9]{1,3}) saniyesini $action""")
    private val firstMinutes=Regex("""$record ilk (yarim|[0-9]{1,2}) dakikasini $action""")
    private val spokenSeconds=Regex("""$record ([0-9]{1,4})\.? saniyesinden ([0-9]{1,4})\.? saniyesine kadar $action""")
    private val range=Regex("""$record ($stamp)(?: ile | ?- ?)($stamp) arasini $action""")
    private val short=Regex("""(?:ses kaydini kes|ses klibi olustur): ($stamp)(?: ile | ?- ?)($stamp)""")
    private val englishRange=Regex("""(?:trim|clip|cut) (?:(?:this|the|my) )?(?:audio|voice recording|audio recording|recording|audio file) (?:from )?($stamp)(?: to | ?- ?)($stamp)(?: and save a copy)?""")
    private fun english(s:String)=s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ")
        .trimEnd('!','?','.').trimEnd().removePrefix("please ").removeSuffix(" please")
    private fun clean(s:String):String?=s.takeIf{it.length<=145 && it.none{c->c.isISOControl()||Character.getType(c)==Character.FORMAT.toInt()}}?.let{
        LocalSpelling.fold(it.trim().lowercase(Locale.forLanguageTag("tr"))).replace(Regex(" +")," ")
            .trimEnd('!','?','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen").replace("kaydnin","kaydinin")
    }
    fun isRequest(s:String)=clean(s)?.let{first.matches(it)||firstMinutes.matches(it)||spokenSeconds.matches(it)||range.matches(it)||short.matches(it)||englishRange.matches(english(s))}==true
    private fun sec(s:String):Int? {
        val p=s.split(':')
        val m=p[0].toIntOrNull()?:return null
        val t=p.getOrNull(1)?.toIntOrNull()?.takeIf{it in 0..59}?:return null
        return m*60+t
    }
    fun parse(s:String):Range? {
        val x=clean(s)?:return null
        val head=first.matchEntire(x)
        val minutes=firstMinutes.matchEntire(x)?.groupValues?.get(1)
        val seconds=spokenSeconds.matchEntire(x)
        val values=when {
            head!=null -> 0 to (head.groupValues[1].toIntOrNull()?:return null)
            minutes!=null -> 0 to (if(minutes=="yarim") 30 else (minutes.toIntOrNull()?:return null)*60)
            seconds!=null -> seconds.groupValues[1].toInt() to seconds.groupValues[2].toInt()
            else -> {
                val m=range.matchEntire(x)?:short.matchEntire(x)?:englishRange.matchEntire(english(s))?:return null
                (sec(m.groupValues[1])?:return null) to (sec(m.groupValues[2])?:return null)
            }
        }
        val (a,b)=values
        return Range(a,b).takeIf{a in 0..1799 && b in 1..1800 && b-a in 1..120}
    }
    fun picker():Intent=FileCompare.picker().setType("audio/*")
    fun clip(cache:File,r:ContentResolver,uri:Uri,range:Range):Result {
        if(uri.scheme!="content")return Result.Unsupported
        return try {
            val source=File.createTempFile("orbit-clip-in-",".m4a",cache)
            try {
                var count=0
                val input=r.openInputStream(uri)?:return Result.Unsupported
                input.use{stream->source.outputStream().use{out->
                    val buf=ByteArray(65536)
                    while(true){
                        val size=stream.read(buf)
                        if(size<0)break
                        if(size==0 || count+size>MAX_BYTES)return Result.Unsupported
                        count+=size
                        out.write(buf,0,size)
                    }
                }}
                val out=File.createTempFile("orbit-clip-out-",".m4a",cache)
                try{extract(source,out,range)}finally{out.delete()}
            }finally{source.delete()}
        }catch(_:Exception){Result.Unsupported}
    }
    private fun extract(source:File,out:File,r:Range):Result {
        val ex=MediaExtractor()
        try {
            ex.setDataSource(source.absolutePath)
            if(ex.trackCount!=1)return Result.Unsupported
            val f=ex.getTrackFormat(0)
            if(f.getString(MediaFormat.KEY_MIME)!="audio/mp4a-latm" || !f.containsKey(MediaFormat.KEY_DURATION))return Result.Unsupported
            val length=f.getLong(MediaFormat.KEY_DURATION)
            val start=r.start*ONE
            val end=r.end*ONE
            if(length<end)return Result.Outside
            ex.selectTrack(0)
            if(start>0)ex.seekTo(start,MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            var visited=0
            while(ex.sampleTime in 0 until start){
                if(++visited>180_000)return Result.Unsupported
                ex.advance()
            }
            val first=ex.sampleTime
            if(first<0 || first>=end || first-start>250_000L)return Result.Outside
            val mux=MediaMuxer(out.absolutePath,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                val track=mux.addTrack(f)
                mux.start()
                val bytes=ByteBuffer.allocate(1_048_576)
                val info=MediaCodec.BufferInfo()
                var written=0
                var last=-1L
                while(ex.sampleTime in first until end){
                    val pts=ex.sampleTime
                    val flags=ex.sampleFlags
                    val size=ex.sampleSize
                    if(pts<=last || flags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED !=0 || size !in 1L..bytes.capacity().toLong() ||
                        written+size>MAX_BYTES || ++visited>180_000)return Result.Unsupported
                    bytes.clear()
                    val n=ex.readSampleData(bytes,0)
                    if(n.toLong()!=size)return Result.Unsupported
                    info.set(0,n,pts-first,if(flags and MediaExtractor.SAMPLE_FLAG_SYNC !=0)MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    mux.writeSampleData(track,bytes,info)
                    written+=n
                    last=pts
                    if(!ex.advance())break
                }
                if(last<first || end-last>250_000L)return Result.Unsupported
                mux.stop()
            }finally{mux.release()}
            return if(out.length() in 1L..MAX_BYTES.toLong())Result.Ready(out.readBytes()) else Result.Unsupported
        }finally{ex.release()}
    }
}