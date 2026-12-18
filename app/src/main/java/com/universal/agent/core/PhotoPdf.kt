package com.universal.agent.core

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.Locale

/** Ordered, bounded JPEG/PNG-to-PDF. Reads only individually picked photos. */
internal object PhotoPdf {
    internal const val MAX_PAGES=5
    private val tr=Locale.forLanguageTag("tr")
    private val grammar=Regex("""(?:sistem pdf istiyor,? )?(?:(?:bu |su )?(?:belge )?(?:fotograf(?:i|ini)|resmi|gorseli|jpegi|jpg dosyasini) (?:pdf(?:ye|e)? (?:yap(?:ar misin)?|cevir|donustur)|pdf olarak kaydet|pdf dosyasi yap)|fotograftan (?:tek sayfalik )?pdf hazirla)""")
    private val multi=Regex("""(?:iki |uc |dort |bes |bu |su |belge |sayfa |evrak )?fotograf(?:i|lari|larini) (?:tek (?:bir )?pdf(?:de|ye| dosyasinda)? (?:yap|birlestir|topla|donustur)|sirayla pdf yap|cok sayfali pdf olarak kaydet)|(?:birden (?:fazla|cok) )?fotograflardan (?:tek )?pdf (?:olustur|hazirla)|birden (?:fazla|cok) fotograftan (?:tek )?pdf (?:olustur|hazirla)|(?:birden (?:fazla|cok) )?jpegleri? tek pdf(?:ye|e) (?:cevir|donustur)|birden (?:fazla|cok) jpegi tek pdf(?:ye|e) (?:cevir|donustur)|(?:evrak|belge) fotograflarindan tek pdf hazirla""")
    private val screenshotPages=Regex("""(?:iki |uc |dort |bes |bu )?ekran goruntusu(?:nu|nü|lerini|leri)? (?:tek (?:bir )?pdf(?:ye|de)? (?:yap(?:ar misin)?|birlestir|cevir)|sirayla pdf yap)""")
    private fun fold(s:String):String? = s.takeIf{it.length<=150 && it.none{c->c.isISOControl() || Character.getType(c)==Character.FORMAT.toInt()}}
        ?.let{LocalSpelling.fold(it.trim().lowercase(tr)).replace("'","").replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen")}
    fun matches(s:String):Boolean=fold(s)?.let(grammar::matches)==true
    fun matchesMultiple(s:String):Boolean=fold(s)?.let{multi.matches(it)||screenshotPages.matches(it)}==true

    internal data class Layout(val width:Int,val height:Int,val left:Float,val top:Float,val right:Float,val bottom:Float)
    internal fun layout(w:Int,h:Int):Layout{
        require(w>0 && h>0)
        val (pw,ph)=if(w>h)842 to 595 else 595 to 842
        val ratio=minOf((pw-48).toFloat()/w,(ph-48).toFloat()/h)
        val width=w*ratio; val height=h*ratio
        return Layout(pw,ph,(pw-width)/2,(ph-height)/2,(pw+width)/2,(ph+height)/2)
    }
    data class Copy(val pdf:ByteArray,val landscape:Boolean,val pages:Int)
    fun sameDocument(a:Uri,b:Uri):Boolean=SelectedDocument.same(a,b)

    fun name(r:ContentResolver,uri:Uri):String=runCatching{
        r.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{
            if(it.moveToFirst())it.getString(0)?.take(100)?.filterNot{c->c.isISOControl() || Character.getType(c)==Character.FORMAT.toInt()} else null
        }
    }.getOrNull()?.takeIf(String::isNotBlank) ?: "Selected image"

    fun create(r:ContentResolver, source:Uri):Copy?=createPages(r,listOf(source))
    fun createPages(r:ContentResolver, sources:List<Uri>):Copy? {
        if(sources.size !in 1..MAX_PAGES || sources.any{it.scheme!=ContentResolver.SCHEME_CONTENT})return null
        if(sources.indices.any{i->(0 until i).any{j->sameDocument(sources[i],sources[j])}})return null
        val bitmaps=ArrayList<Bitmap>(sources.size)
        return try{
            val cap=if(sources.size==1)2000 else 1300
            for(source in sources){
                val bytes=r.openInputStream(source)?.use(PhotoCopy::readBounded) ?: return null
                if(bytes.size<8)return null
                bitmaps+=ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))){decoder,info,_->
                    require(info.mimeType in setOf("image/jpeg","image/png"))
                    val (w,h)=requireNotNull(PhotoCopy.dimensions(info.size.width,info.size.height,cap))
                    decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.setTargetSize(w,h)
                }
            }
            compose(bitmaps)
        }catch(_:Exception){null}
        finally{bitmaps.forEach{it.recycle()}}
    }
    internal fun compose(bitmaps:List<Bitmap>):Copy{
        require(bitmaps.size in 1..MAX_PAGES)
        val out=ByteArrayOutputStream()
        val doc=PdfDocument()
        try{
            bitmaps.forEachIndexed { index, bitmap->
                val l=layout(bitmap.width,bitmap.height)
                val page=doc.startPage(PdfDocument.PageInfo.Builder(l.width,l.height,index+1).create())
                try {
                    page.canvas.drawBitmap(bitmap,null,RectF(l.left,l.top,l.right,l.bottom),Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                }finally{doc.finishPage(page)}
            }
            doc.writeTo(out)
        }finally{doc.close()}
        return Copy(out.toByteArray(),bitmaps.first().width>bitmaps.first().height,bitmaps.size)
    }
}