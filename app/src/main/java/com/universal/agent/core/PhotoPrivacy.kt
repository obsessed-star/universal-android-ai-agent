package com.universal.agent.core

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.Locale

/** Displays only readable GPS metadata. A fresh JPEG is encoded from pixels, not from source metadata. */
internal object PhotoPrivacy {
    enum class Action { INSPECT, CLEAN }
    data class Fix(val lat:Double,val lon:Double) {
        fun label()=String.format(Locale.ROOT,"Latitude: %.5f · Longitude: %.5f",lat,lon)
    }
    data class Original(val jpeg:ByteArray,val fix:Fix?)
    private val check=listOf(
        Regex("""(?:bu )?(?:fotografta|resimde) (?:kayitli )?(?:konum|gps|konum bilgisi) var mi"""),
        Regex("""(?:bu )?(?:fotografin|resmin|fotograftaki|resimdeki) (?:kayitli )?konum(?:unu|u| bilgisini) (?:goster|kontrol et|oku)"""),
        Regex("""(?:bu )?(?:fotograf|resim) nerede cekilmis""")
    )
    private val clean=listOf(
        Regex("""(?:bu )?(?:fotografi|resmi) konum(?: bilgisi)? olmadan (?:kopyala|kaydet)"""),
        Regex("""(?:bu )?(?:fotografin|resmin) konumsuz (?:kopyasini )?(?:olustur|kaydet)""")
    )
    private val englishInspect=Regex("""(?:does (?:this |the )?(?:photo|image) (?:contain|have) (?:gps|location data|location information)|(?:show|check) the (?:gps|location data) (?:in|on) (?:this |the )?(?:photo|image))""")
    private val englishCopy=Regex("""(?:save|make|create) a copy of (?:this |the )?(?:photo|image) without (?:gps|location data|location information)""")
    private val naturalCopy=Regex("""(?:bu )?(?:fotografin|resmin) konum bilgisini (?:silip|kaldirip) kopyasini (?:kaydet|olustur)""")
    fun parse(s:String):Action?{
        if(s.length>135||s.any{it.isISOControl()||Character.getType(it)==Character.FORMAT.toInt()})return null
        val q=LocalSpelling.fold(s.trim().lowercase(Locale.forLanguageTag("tr")))
            .replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("lutfen ").removeSuffix(" lutfen").replace("fotograftki","fotograftaki")
        val en=s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
        return when{
            clean.any{it.matches(q)} || naturalCopy.matches(q) || englishCopy.matches(en) -> Action.CLEAN
            check.any{it.matches(q)} || englishInspect.matches(en) -> Action.INSPECT
            else->null
        }
    }
    internal fun valid(lat:Double,lon:Double):Fix? =
        if(lat.isFinite()&&lon.isFinite()&&lat in -90.0..90.0&&lon in -180.0..180.0)Fix(lat,lon) else null
    private fun fix(e:ExifInterface):Fix?{
        val array=FloatArray(2)
        return if(e.getLatLong(array))valid(array[0].toDouble(),array[1].toDouble()) else null
    }
    fun read(r:ContentResolver,u:Uri):Original?{
        if(u.scheme!="content")return null
        return runCatching {
            val b=r.openInputStream(u)?.use(PhotoCopy::readBounded)?:return null
            if(b.size<4||b[0]!=0xff.toByte()||b[1]!=0xd8.toByte())return null
            val e=ExifInterface(ByteArrayInputStream(b))
            Original(b,fix(e))
        }.getOrNull()
    }
    fun cleanCopy(o:Original):ByteArray?=runCatching {
        val b=ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(o.jpeg))){decoder,info,_->
            require(info.mimeType=="image/jpeg")
            val w=info.size.width
            val h=info.size.height
            require(w in 1..16_000&&h in 1..16_000&&w.toLong()*h<=70_000_000)
            val scale=minOf(1.0,3200.0/maxOf(w,h))
            decoder.setTargetSize((w*scale).toInt().coerceAtLeast(1),(h*scale).toInt().coerceAtLeast(1))
            decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
        }
        try{
            val dest=ByteArrayOutputStream()
            if(!b.compress(Bitmap.CompressFormat.JPEG,92,dest))return null
            val data=dest.toByteArray()
            val check=ExifInterface(ByteArrayInputStream(data))
            if(fix(check)!=null || check.getAttribute(ExifInterface.TAG_GPS_LATITUDE)!=null ||
                check.getAttribute(ExifInterface.TAG_GPS_LONGITUDE)!=null)return null
            data
        }finally{b.recycle()}
    }.getOrNull()
}