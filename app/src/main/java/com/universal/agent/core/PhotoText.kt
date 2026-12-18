package com.universal.agent.core

import android.content.ContentResolver
import android.content.Intent
import android.graphics.ImageDecoder
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/** Uses the bundled Latin OCR model; recognized text is never treated as a command. */
internal object PhotoText {
    sealed interface Result {
        data class Found(val text:String,val shortened:Boolean):Result
        data object Blank:Result
        data object Unreadable:Result
    }
    private val forms=listOf(
        Regex("""(?:bu )?(?:fotograftaki|resimdeki|gorseldeki|ekran goruntusundeki) (?:yaziyi|yazilari|metni) (?:bana )?(?:oku(?:r musun)?|cikar|goster|metne cevir)"""),
        Regex("""(?:fotograftan|resimden|gorselden|ekran goruntusunden) (?:yazi|metin) (?:oku|cikar)"""),
        Regex("""(?:bu )?(?:fotografta|resimde|gorselde) ne yaziyor"""),
        Regex("""(?:fotografi|resmi|gorseli) (?:yaziya|metne) (?:cevir|donustur)""")
    )
    private val english=Regex("""(?:what does (?:this |the )?(?:screenshot|photo|image) say|(?:read|extract|show) (?:the )?text (?:in|from) (?:this |the )?(?:screenshot|photo|image))""")
    fun matches(s:String):Boolean {
        if(s.length>130 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return false
        val q=LocalSpelling.fold(s.trim().lowercase(Locale.forLanguageTag("tr")))
            .replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("lutfen ").removeSuffix(" lutfen").replace("fotograftki","fotograftaki")
        val en=s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("please ").removeSuffix(" please")
        return forms.any{it.matches(q)} || english.matches(en)
    }
    fun picker():Intent=ScreenshotQr.picker()
    internal fun display(raw:String):Result {
        val clean=raw.filterNot{(it.isISOControl() && it !in "\n\r\t") || Character.getType(it)==Character.FORMAT.toInt()}.trim()
        if(clean.isBlank())return Result.Blank
        val shortened=clean.length>5000
        val safe=if(shortened)clean.take(5000).trimEnd().trimEnd{it.isHighSurrogate()} else clean
        return Result.Found(safe,shortened)
    }
    suspend fun read(r:ContentResolver,u:Uri):Result {
        if(u.scheme!="content")return Result.Unreadable
        val bitmap=try {
            if((AttachmentLimit.size(r,u)?:0)>16L*1024*1024)return Result.Unreadable
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(r,u)){decoder,info,_->
                require(info.mimeType in setOf("image/png","image/jpeg","image/webp"))
                val w=info.size.width
                val h=info.size.height
                require(w in 1..16000 && h in 1..16000 && w.toLong()*h<=70_000_000L)
                val scale=minOf(1.0,2200.0/maxOf(w,h))
                decoder.setTargetSize((w*scale).toInt().coerceAtLeast(1),(h*scale).toInt().coerceAtLeast(1))
                decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }catch(_:Exception){return Result.Unreadable}
        try{
            val ocr=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try{
                return suspendCoroutine { k->
                    ocr.process(InputImage.fromBitmap(bitmap,0)).addOnCompleteListener{task->
                        k.resume(if(task.isSuccessful)display(task.result.text) else Result.Unreadable)
                    }
                }
            }finally{ocr.close()}
        }catch(_:Exception){return Result.Unreadable}
        finally{bitmap.recycle()}
    }
}