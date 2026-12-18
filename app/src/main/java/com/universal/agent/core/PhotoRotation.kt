package com.universal.agent.core

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.Locale

/** Rotates the user-selected JPEG locally. It never writes to the source. */
internal object PhotoRotation {
    enum class Turn(val degrees:Int,val label:String){
        RIGHT(90,"Rotate right 90°"), LEFT(-90,"Rotate left 90°"), HALF(180,"180°")
    }
    data class Request(val turn:Turn?)
    data class Copy(val jpeg:ByteArray,val width:Int,val height:Int,val preview:Bitmap)
    private val tr=Locale.forLanguageTag("tr")
    private const val objectText="""(?:(?:bu|su|belge) )?(?:fotografi|resmi|goruntuyu)"""
    private val explicit=Regex("""$objectText (?:(saga|sola)(?: 90 derece)?|(180) derece) (?:cevir|dondur)(?:ip kopyasini hazirla)?""")
    private val flip=Regex("""$objectText (?:tersine cevir|bas asagi cevir)|ters duran fotografi 180 derece cevir""")
    private val ask=Regex("""(?:belge )?fotograf(?:im|i)? yan duruyor(?:,? duzelt)?|yan duran (?:belge )?fotografi duzelt|$objectText duz dondur""")
    private val english=Regex("""rotate (?:(?:this|the|my) )?(?:photo|picture|image|document scan) (?:by )?(?:(90 degrees? )?(clockwise|counterclockwise|anticlockwise|right|left)(?: 90 degrees?)?|180 degrees?)(?: and (?:save|make) a copy)?""")
    private val englishSideways=Regex("""(?:my |this |the )?(?:photo|picture|image|document scan) is sideways(?:[, ]+(?:can you )?fix it)?""")
    fun parse(s:String):Request? {
        if(s.length>145 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return null
        val v=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen")
        val en=s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("please ").removeSuffix(" please")
        english.matchEntire(en)?.let {
            return Request(when(it.groupValues[2]){
                "clockwise","right" -> Turn.RIGHT
                "counterclockwise","anticlockwise","left" -> Turn.LEFT
                else -> Turn.HALF
            })
        }
        if(englishSideways.matches(en))return Request(null)
        val m=explicit.matchEntire(v)
        if(m!=null)return Request(when(m.groupValues[1]){"saga"->Turn.RIGHT;"sola"->Turn.LEFT;else->Turn.HALF})
        if(flip.matches(v))return Request(Turn.HALF)
        return if(ask.matches(v))Request(null) else null
    }
    private fun sizeAllowed(w:Int,h:Int)=w in 1..8000 && h in 1..8000 && w.toLong()*h<=16_000_000
    fun create(resolver:ContentResolver,source:Uri,turn:Turn):Copy?{
        if(source.scheme!=ContentResolver.SCHEME_CONTENT)return null
        return runCatching {
            val bytes=resolver.openInputStream(source)?.use(PhotoCopy::readBounded) ?: return null
            encode(bytes,turn)
        }.getOrNull()
    }
    internal fun encode(bytes:ByteArray,turn:Turn):Copy? {
        if(bytes.size !in 4..PhotoCopy.MAX_SOURCE || bytes[0]!=(-1).toByte() || bytes[1]!=0xd8.toByte())return null
        return runCatching{
            val original=ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))){decoder,info,_->
                require(info.mimeType=="image/jpeg" && sizeAllowed(info.size.width,info.size.height))
                decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
            }
            try{
                val rotation=Matrix().apply{postRotate(turn.degrees.toFloat())}
                val rotated=Bitmap.createBitmap(original,0,0,original.width,original.height,rotation,true)
                try{
                    val out=ByteArrayOutputStream()
                    if(!rotated.compress(Bitmap.CompressFormat.JPEG,92,out))return null
                    val ratio=minOf(1.0,420.0/maxOf(rotated.width,rotated.height))
                    val preview=Bitmap.createScaledBitmap(rotated,(rotated.width*ratio).toInt().coerceAtLeast(1),
                        (rotated.height*ratio).toInt().coerceAtLeast(1),true)
                    val safePreview=if(preview===rotated)preview.copy(Bitmap.Config.ARGB_8888,false) else preview
                    Copy(out.toByteArray(),rotated.width,rotated.height,checkNotNull(safePreview))
                }finally{if(rotated!==original)rotated.recycle()}
            }finally{original.recycle()}
        }.getOrNull()
    }
}
