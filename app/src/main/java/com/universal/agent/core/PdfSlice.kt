package com.universal.agent.core

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/** Renders selected pages to a new visual PDF; never preserves the source's interactive data. */
internal object PdfSlice {
    const val MAX_PAGES=5
    private const val MAX_BYTES=20_000_000L
    private val tr=Locale.forLanguageTag("tr")
    private const val list="""[0-9 ,.\-ve]+"""
    private val direct=Regex("""(?:bu )?pdf(?:den|nin) (?:sadece )?(?<pages>$list) sayfa(?:sini|larini|yi) (?:ayir|cikar|al|ayri kaydet)""")
    private val between=Regex("""(?:bu )?pdf(?:den|nin) (?<start>[0-9]{1,4})\.? (?:ile|ve) (?<end>[0-9]{1,4})\.? arasindaki sayfalari (?:ayir|cikar|ayri kaydet)""")
    private val colon=Regex("""pdf(?:den)? sayfa(?:larini|lari)? (?:ayir|cikar)\s*:\s*(?<pages>$list)""")
    private val first=Regex("""(?:bu )?pdf(?:den|nin) ilk sayfasini (?:ayir|cikar|al|ayri kaydet)""")
    private val token=Regex("""([0-9]{1,4})(?:\s*-\s*([0-9]{1,4}))?""")
    private fun normalize(s:String):String?=s.takeIf{it.length<=150 && it.none{c->c.isISOControl() || Character.getType(c)==Character.FORMAT.toInt()}}
        ?.let{LocalSpelling.fold(it.trim().lowercase(tr)).replace("'","").replace(Regex(" +")," ")
             .trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen")}

    fun isRequest(input:String):Boolean=normalize(input)?.let{first.matches(it)||direct.matches(it)||colon.matches(it)||between.matches(it)}==true
    fun parse(input:String):List<Int>?{
        val s=normalize(input) ?: return null
        if(first.matches(s))return listOf(1)
        val range = between.matchEntire(s)
        val raw = if (range != null) {
            checkNotNull(range.groups["start"]).value + "-" + checkNotNull(range.groups["end"]).value
        } else (direct.matchEntire(s) ?: colon.matchEntire(s))?.groups?.get("pages")?.value?.trim() ?: return null
        val parts=raw.replace(Regex("""\s+ve\s+"""),",").split(',')
        val result=mutableListOf<Int>()
        for(part in parts){
            val m=token.matchEntire(part.trim().removeSuffix(".")) ?: return null
            val from=m.groupValues[1].toInt()
            val to=m.groupValues[2].toIntOrNull() ?: from
            if(from !in 1..9999 || to !in from..9999 || to-from+1>MAX_PAGES-result.size)return null
            for(p in from..to){
                if(p in result)return null
                result.add(p)
            }
        }
        return result.takeIf{it.isNotEmpty()}
    }

    sealed interface Result {
        data class Ready(val bytes:ByteArray,val pages:List<Int>):Result
        data class OutOfRange(val total:Int):Result
        data object Unreadable:Result
        data object TooLarge:Result
    }
    fun create(r:ContentResolver,uri:Uri,pages:List<Int>,cache:File):Result{
        if(uri.scheme!=ContentResolver.SCHEME_CONTENT || pages.size !in 1..MAX_PAGES ||
            pages.any{it !in 1..9999} || pages.toSet().size!=pages.size)return Result.Unreadable
        val temp=runCatching{File.createTempFile("orbit-pdf-source-", ".pdf",cache)}.getOrNull() ?: return Result.Unreadable
        return try{
            val input=r.openInputStream(uri) ?: return Result.Unreadable
            input.use { source->
                temp.outputStream().use{ sink->
                    val b=ByteArray(8192)
                    var written=0L
                    while(true){
                        val n=source.read(b)
                        if(n<0)break
                        if(n==0)return Result.Unreadable
                        written+=n
                        if(written>MAX_BYTES)return Result.TooLarge
                        sink.write(b,0,n)
                    }
                }
            }
            val fd=ParcelFileDescriptor.open(temp,ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer=try{PdfRenderer(fd)}catch(e:Exception){fd.close();throw e}
            renderer.use{ doc ->
                if(pages.any{it>doc.pageCount})return Result.OutOfRange(doc.pageCount)
                Result.Ready(copyPages(doc,pages),pages.toList())
            }
        }catch(_:Exception){Result.Unreadable}
        finally{temp.delete()}
    }
    private fun copyPages(input:PdfRenderer,pages:List<Int>):ByteArray{
        val out=ByteArrayOutputStream()
        val result=PdfDocument()
        val bitmaps=ArrayList<Bitmap>(pages.size)
        try{
            pages.forEachIndexed{n,number->
                input.openPage(number-1).use{page->
                    require(page.width in 1..8000 && page.height in 1..8000)
                    val scale=1400.0/maxOf(page.width,page.height)
                    val w=(page.width*scale).roundToInt().coerceAtLeast(1)
                    val h=(page.height*scale).roundToInt().coerceAtLeast(1)
                    val bmp=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
                    bitmaps.add(bmp)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp,null,null,PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    val dest=result.startPage(PdfDocument.PageInfo.Builder(page.width,page.height,n+1).create())
                    try{
                        dest.canvas.drawBitmap(bmp,null,RectF(0f,0f,page.width.toFloat(),page.height.toFloat()),Paint(Paint.FILTER_BITMAP_FLAG))
                    }finally{result.finishPage(dest)}
                }
            }
            result.writeTo(out)
        }finally{result.close();bitmaps.forEach{it.recycle()}}
        return out.toByteArray()
    }
}