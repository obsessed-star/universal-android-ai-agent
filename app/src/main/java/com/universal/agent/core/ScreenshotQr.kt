package com.universal.agent.core

import android.content.ContentResolver
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.qrcode.QRCodeMultiReader
import java.io.IOException
import java.util.Locale

/** Decodes locally selected images as plain text. QR payloads are never executed. */
internal object ScreenshotQr {
    sealed interface Result {
        data class Text(val content:String):Result
        data object NoCode:Result
        data object Multiple:Result
        data object UnsafeText:Result
        data object InvalidImage:Result
    }
    private val forms=listOf(
        Regex("""(?:(?:bu )?(?:ekran goruntusundeki|fotograftaki|resimdeki|gorseldeki) )?qr(?: kodu(?:nu)?|'i)? (?:oku(?:r musun)?|tara|neyi gosteriyor)"""),
        Regex("""(?:ekran goruntusunden|fotograftan|resimden) qr(?: kodu)? (?:oku|tara)"""),
        Regex("""(?:bu )?(?:qr kodu(?:nun)?|qr'in) (?:icinde ne var|ne yaziyor|ne diyor)"""),
        Regex("""bu karekodu oku""")
    )
    fun matches(s:String):Boolean {
        if(s.length>115 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return false
        val line=LocalSpelling.fold(s.trim().lowercase(Locale.forLanguageTag("tr")))
            .replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("lutfen ").removeSuffix(" lutfen")
            .replace("goruntsundeki","goruntusundeki").replace("kare kodu","karekodu")
        return forms.any{it.matches(line)}
    }
    fun picker():Intent=FileCompare.picker().setType("image/*")
        .putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("image/png","image/jpeg","image/webp"))
    fun read(r:ContentResolver,u:Uri):Result {
        if(u.scheme!="content")return Result.InvalidImage
        return try{
            if((AttachmentLimit.size(r,u) ?:0)>16L*1024*1024)return Result.InvalidImage
            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            val header=r.openInputStream(u) ?: return Result.InvalidImage
            header.use{BitmapFactory.decodeStream(it,null,bounds)}
            if(bounds.outWidth !in 1..12000 || bounds.outHeight !in 1..12000 ||
                bounds.outMimeType !in setOf("image/png","image/jpeg","image/webp"))return Result.InvalidImage
            var sample=1
            while((maxOf(bounds.outWidth,bounds.outHeight)+sample-1)/sample>2048)sample*=2
            val bitmap=r.openInputStream(u)?.use{
                BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{
                    inSampleSize=sample;inPreferredConfig=Bitmap.Config.ARGB_8888
                })
            }?:return Result.InvalidImage
            try{
                if(bitmap.width !in 1..2048 || bitmap.height !in 1..2048)return Result.InvalidImage
                val colors=IntArray(bitmap.width*bitmap.height)
                bitmap.getPixels(colors,0,bitmap.width,0,0,bitmap.width,bitmap.height)
                decodePixels(colors,bitmap.width,bitmap.height)
            }finally{bitmap.recycle()}
        }catch(_:IOException){Result.InvalidImage}
        catch(_:SecurityException){Result.InvalidImage}
        catch(_:IllegalArgumentException){Result.InvalidImage}
    }
    internal fun displayable(s:String)=s.length in 1..1800 && s.isNotBlank() &&
        s.none{(it.isISOControl() && it!='\n' && it!='\r' && it!='\t') || Character.getType(it)==Character.FORMAT.toInt()}
    internal fun decodePixels(colors:IntArray,w:Int,h:Int):Result{
        if(w !in 1..2048 || h !in 1..2048 || colors.size!=w*h)return Result.InvalidImage
        val source=RGBLuminanceSource(w,h,colors)
        val results=listOf(source,source.invert()).flatMap{luma->
            try{QRCodeMultiReader().decodeMultiple(BinaryBitmap(HybridBinarizer(luma)),
                mapOf(DecodeHintType.TRY_HARDER to true)).map{it.text}}
            catch(_:ReaderException){emptyList()}
        }.distinct()
        return when {
            results.isEmpty()->Result.NoCode
            results.size>1->Result.Multiple
            !displayable(results.single())->Result.UnsafeText
            else->Result.Text(results.single())
        }
    }
}