package com.universal.agent.core

import android.content.ContentResolver
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayInputStream
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

/** Reports the timestamp stored as original capture metadata, never file dates or GPS. */
internal object PhotoTakenTime {
    private val tr=Locale.forLanguageTag("tr")
    private val command=Regex("""(?:(?:bu|su) )?(?:fotograf|resim|gorsel) (?:ne zaman|hangi tarihte|hangi gun|saat kacta) cekilmis|(?:(?:bu|su) )?(?:fotografin|resmin) (?:cekim tarihini|cekildigi tarihi|cekim saatini) (?:soyle|goster|bul)|fotograf ne zaman cekildi""")
    private val english=Regex("""when was (?:this |the )?(?:photo|picture|image) taken|(?:show|tell) me (?:the )?capture (?:date|time) of (?:this |the )?(?:photo|picture|image)""")
    private val raw=DateTimeFormatter.ofPattern("uuuu:MM:dd HH:mm:ss",Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)
    private val display=DateTimeFormatter.ofPattern("dd.MM.uuuu HH:mm:ss",tr)
    data class Stamp(val text:String,val zone:String)
    sealed interface Result {
        data class Known(val stamp:Stamp):Result
        data object Missing:Result
        data object Unreadable:Result
    }
    fun matches(s:String):Boolean{
        if(s.length>132 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return false
        val en=s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("please ").removeSuffix(" please")
        return command.matches(LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen")) || english.matches(en)
    }
    internal fun stamp(date:String?,off:String?):Stamp? {
        if(date==null || !Regex("""[0-9]{4}:[0-9]{2}:[0-9]{2} [0-9]{2}:[0-9]{2}:[0-9]{2}""").matches(date))return null
        val local=runCatching{LocalDateTime.parse(date,raw)}.getOrNull() ?: return null
        if(local.year<1900)return null
        val candidate=off?.takeIf{Regex("""[+-][0-9]{2}:[0-9]{2}""").matches(it) && it!="-00:00"}
        val offset=candidate?.let{runCatching{ZoneOffset.of(it)}.getOrNull()}
        return Stamp(local.format(display),if(offset==null)"No time zone recorded." else "UTC offset: UTC"+candidate)
    }
    fun read(resolver:ContentResolver,uri:Uri):Result {
        if(uri.scheme!=ContentResolver.SCHEME_CONTENT)return Result.Unreadable
        return runCatching{
            val bytes=resolver.openInputStream(uri)?.use(PhotoCopy::readBounded) ?: return Result.Unreadable
            if(bytes.size<4 || bytes[0]!=(-1).toByte() || bytes[1]!=0xd8.toByte())return Result.Unreadable
            val info=ExifInterface(ByteArrayInputStream(bytes))
            val capture=stamp(info.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),
                info.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL))
            if(capture==null)Result.Missing else Result.Known(capture)
        }.getOrDefault(Result.Unreadable)
    }
}
