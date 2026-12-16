package com.universal.agent.core

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.provider.DocumentsContract
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.roundToInt

internal object PhotoPair {
    enum class Layout(val label:String){SIDE("Side by side"),STACK("Stacked")}
    data class Placement(val x:Int,val y:Int,val w:Int,val h:Int)
    data class Plan(val width:Int,val height:Int,val first:Placement,val second:Placement)
    data class Copy(val jpeg:ByteArray,val plan:Plan,val preview:Bitmap)
    sealed interface Result {
        data class Ready(val copy:Copy):Result
        data object Duplicate:Result
        data object Failed:Result
    }
    private val tr=Locale.forLanguageTag("tr")
    private const val subject="""(?:(?:bu )?iki (?:fotografi|fotgrafi|fotoyu|resmi)|(?:bu )?(?:fotograflari|resimleri))"""
    private const val direction="""(yan yana|yanyana|alt alta|altalta)"""
    private val phrases=listOf(
        Regex("""$subject (?:kirpmadan )?$direction (?:koy|birlestir|getir|duzenle|getirir misin|koyar misin)(?:ip tek gorsel yap)?"""),
        Regex("""$subject (?:ust uste|alt alta) degil (yan yana|yanyana) (?:koy|birlestir|getir)"""),
        Regex("""$direction $subject (?:koy|birlestir|getir)"""),
        Regex("""$subject (?:tek gorselde|tek resimde) $direction birlestir"""),
        Regex("""$subject birlestir(?:,)? $direction olsun""")
    )
    fun parse(input:String):Layout?{
        if(input.length>145||input.any{it.isISOControl()||Character.getType(it)==Character.FORMAT.toInt()})return null
        val q=LocalSpelling.fold(input.trim().lowercase(tr)).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen")
        val side=phrases.firstNotNullOfOrNull{it.matchEntire(q)?.groupValues?.get(1)}?:return null
        return if(side.startsWith("yan"))Layout.SIDE else Layout.STACK
    }
    internal fun plan(a:Int,b:Int,c:Int,d:Int,layout:Layout):Plan?{
        if(listOf(a,b,c,d).any{it<=0})return null
        fun fit(w:Int,h:Int):Pair<Int,Int>{
            val ratio=minOf(1.0,800.0/maxOf(w,h))
            return (w*ratio).roundToInt().coerceAtLeast(1) to (h*ratio).roundToInt().coerceAtLeast(1)
        }
        val (aw,ah)=fit(a,b);val (bw,bh)=fit(c,d)
        return if(layout==Layout.SIDE){
            val h=maxOf(ah,bh)
            Plan(aw+bw,h,Placement(0,(h-ah)/2,aw,ah),Placement(aw,(h-bh)/2,bw,bh))
        }else{
            val w=maxOf(aw,bw)
            Plan(w,ah+bh,Placement((w-aw)/2,0,aw,ah),Placement((w-bw)/2,ah,bw,bh))
        }
    }
    fun same(a:Uri,b:Uri)=a==b || (a.authority==b.authority && runCatching{
        DocumentsContract.getDocumentId(a)==DocumentsContract.getDocumentId(b)
    }.getOrDefault(false))

    private fun source(r:ContentResolver,u:Uri):ByteArray?{
        if(u.scheme!=ContentResolver.SCHEME_CONTENT||u.authority.isNullOrBlank())return null
        return r.openInputStream(u)?.use(PhotoCopy::readBounded)
    }
    private fun read(bytes:ByteArray):Bitmap{
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))){decoder,info,_->
            val w=info.size.width;val h=info.size.height
            require(info.mimeType in setOf("image/jpeg","image/png"))
            require(w in 1..12000 && h in 1..12000 && w.toLong()*h<=40_000_000L)
            decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
            val edge=maxOf(w,h)
            if(edge>800){
                decoder.setTargetSize((w*800.0/edge).roundToInt().coerceAtLeast(1),
                    (h*800.0/edge).roundToInt().coerceAtLeast(1))
            }
        }
    }
    fun create(r:ContentResolver,a:Uri,b:Uri,layout:Layout):Result=runCatching{
        if(same(a,b))return Result.Duplicate
        val aBytes=source(r,a)?:return Result.Failed
        val bBytes=source(r,b)?:return Result.Failed
        // DocumentsUI can return a Recents alias for the same underlying file.
        if(aBytes.contentEquals(bBytes))return Result.Duplicate
        val first=read(aBytes)
        try{
            val second=read(bBytes)
            try{
                val plan=plan(first.width,first.height,second.width,second.height,layout)?:return Result.Failed
                val sheet=Bitmap.createBitmap(plan.width,plan.height,Bitmap.Config.ARGB_8888)
                try{
                    val canvas=Canvas(sheet)
                    canvas.drawColor(Color.WHITE)
                    val paint=Paint(Paint.FILTER_BITMAP_FLAG)
                    fun draw(bitmap:Bitmap,p:Placement){
                        canvas.drawBitmap(bitmap,null,Rect(p.x,p.y,p.x+p.w,p.y+p.h),paint)
                    }
                    draw(first,plan.first);draw(second,plan.second)
                    val jpeg=ByteArrayOutputStream()
                    if(!sheet.compress(Bitmap.CompressFormat.JPEG,92,jpeg))return Result.Failed
                    val scale=minOf(1.0,520.0/maxOf(sheet.width,sheet.height))
                    val img=Bitmap.createScaledBitmap(sheet,(sheet.width*scale).roundToInt().coerceAtLeast(1),
                        (sheet.height*scale).roundToInt().coerceAtLeast(1),true)
                    Result.Ready(Copy(jpeg.toByteArray(),plan,if(img===sheet)checkNotNull(sheet.copy(Bitmap.Config.ARGB_8888,false)) else img))
                }finally{sheet.recycle()}
            }finally{second.recycle()}
        }finally{first.recycle()}
    }.getOrDefault(Result.Failed)
}