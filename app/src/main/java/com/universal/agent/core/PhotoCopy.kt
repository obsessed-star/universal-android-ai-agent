package com.universal.agent.core

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.roundToInt

/** Bounded, local JPEG resampling. The source is never opened for writing. */
internal object PhotoCopy {
    internal const val MAX_SOURCE=12_000_000
    private val tr=Locale.forLanguageTag("tr")
    private val simple=Regex("""(?:(?:bu|su|jpg) )?(?:fotografi|resmi|goruntuyu) kucult(?:up kopyasini hazirla)?|bu goruntuyu daha kucuk bir kopya yap|fotografi gonderilecek kadar kucult""")
    private val pixels=Regex("""(?:(?:bu|su) )?(?:fotografi|resmi|goruntuyu) ([0-9]{1,5}) piksel(?:e| olacak sekilde) (?:kucult|dusur|indir)|(?:fotografin|resmin|goruntunun) uzun (?:kenarini|tarafini) ([0-9]{1,5}) piksele (?:indir|dusur|kucult)""")
    private val edgeRequest=Regex("""(?:bu )?(?:fotografin|resmin|goruntunun) (?:en )?uzun (?:kenari|tarafi) ([0-9]{1,5}) piksel olsun""")
    private fun fold(s:String):String?=if(s.length>145 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})null
        else LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("lutfen ").removeSuffix(" lutfen")
    fun isRequest(s:String):Boolean=fold(s)?.let{simple.matches(it)||pixels.matches(it)||edgeRequest.matches(it)}==true
    fun limit(s:String):Int?{
        val x=fold(s) ?: return null
        if(simple.matches(x))return 1200
        val edge=edgeRequest.matchEntire(x)
        if(edge!=null)return edge.groupValues[1].toIntOrNull()?.takeIf{it in 320..1600}
        val hit=pixels.matchEntire(x) ?: return null
        return (hit.groups[1]?.value ?: hit.groups[2]?.value)?.toIntOrNull()?.takeIf{it in 320..1600}
    }
    internal fun dimensions(w:Int,h:Int,cap:Int):Pair<Int,Int>?{
        if(w !in 1..16_000 || h !in 1..16_000 || w.toLong()*h>60_000_000 || cap !in 320..2000)return null
        val scale=minOf(1.0,cap.toDouble()/maxOf(w,h))
        return (w*scale).roundToInt().coerceAtLeast(1) to (h*scale).roundToInt().coerceAtLeast(1)
    }
    data class Copy(val jpeg:ByteArray,val width:Int,val height:Int,val sourceSize:Int)
    sealed interface Result {
        data class Ready(val copy:Copy):Result
        data object ReadFailed:Result
        data object NotSmaller:Result
    }
    internal fun readBounded(input:InputStream):ByteArray?{
        val target=ByteArrayOutputStream(8192)
        val buf=ByteArray(8192)
        while(true){
            val n=input.read(buf)
            if(n<0)return target.toByteArray()
            if(n==0 || target.size()+n>MAX_SOURCE)return null
            target.write(buf,0,n)
        }
    }
    fun create(resolver:ContentResolver,source:Uri,cap:Int):Result{
        if(source.scheme!=ContentResolver.SCHEME_CONTENT)return Result.ReadFailed
        return try{
            val bytes=resolver.openInputStream(source)?.use(::readBounded) ?: return Result.ReadFailed
            encode(bytes,cap)
        }catch(_:Exception){Result.ReadFailed}
    }
    internal fun encode(source:ByteArray,cap:Int):Result{
        if(cap !in 320..1600 || source.size !in 4..MAX_SOURCE ||
            source[0]!=0xff.toByte() || source[1]!=0xd8.toByte())return Result.ReadFailed
        return try {
            val image=ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(source))){decoder,info,_->
                require(info.mimeType=="image/jpeg")
                val (w,h)=requireNotNull(dimensions(info.size.width,info.size.height,cap))
                decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSize(w,h)
            }
            try{
                val out=ByteArrayOutputStream()
                if(!image.compress(Bitmap.CompressFormat.JPEG,82,out))return Result.ReadFailed
                if(out.size()>=source.size)return Result.NotSmaller
                Result.Ready(Copy(out.toByteArray(),image.width,image.height,source.size))
            }finally{image.recycle()}
        }catch(_:Exception){Result.ReadFailed}
    }
    fun write(resolver:ContentResolver,source:Uri,dest:Uri,copy:Copy):Boolean=writeBytes(resolver,source,dest,copy.jpeg)
    fun writeBytes(resolver:ContentResolver,source:Uri,dest:Uri,bytes:ByteArray):Boolean=
        writeBytes(source,dest,bytes,resolver::openOutputStream)

    internal fun writeBytes(source:Uri,dest:Uri,bytes:ByteArray,open:(Uri,String)->java.io.OutputStream?):Boolean{
        if(dest.scheme!=ContentResolver.SCHEME_CONTENT || dest.authority.isNullOrBlank() || SelectedDocument.same(source,dest))return false
        return try{
            val sink=open(dest,"wt") ?: return false
            sink.use{it.write(bytes)}
            true
        }catch(_:Exception){false}
    }
}