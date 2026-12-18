package com.universal.agent.core

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.provider.OpenableColumns
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

/** Compares provider-reported metadata only. Never opens, edits, or sends file content. */
internal object AttachmentLimit {
    private val tr=Locale.forLanguageTag("tr")
    private const val amount="""(?<amount>[0-9]{1,7}(?:[.,][0-9]{1,3})?)\s*(?<unit>bayt|kib|mib|gib|kb|mb|gb)"""
    private val request=Regex("""(?:(?:bu|su|sececegim) )?(?:dosya|belge|pdf|fotograf|resim|gorsel|video) $amount (?<question>(?:(?:sinirina|limitine) sigar mi)|(?:sinirini )?(?:asiyor mu|asar mi|geciyor mu)|altinda mi)""")
    private val lessThan=Regex("""(?:(?:bu|su|sececegim) )?(?:dosya|belge|pdf|fotograf|resim|gorsel|video) $amount *['’]?(?:den|dan|ten|tan) (?:daha )?(?:kucuk mu|dusuk mu|az mi)""")
    private val explicit=Regex("""(?:dosya|fotograf) boyutu sinirini kontrol et\s*:\s*$amount""")
    private val enFit=Regex("""(?:will|does) (?:this |the )?(?:file|pdf|photo|video) fit (?:within|in) (?:an? )?$amount (?:limit|size limit)""")
    private val enUnder=Regex("""is (?:this |the )?(?:file|pdf|photo|video) (?:under|less than|smaller than) $amount""")
    private fun english(s:String)=s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
        .removePrefix("please ").removeSuffix(" please")
    private val units=mapOf("bayt" to 1L,"kb" to 1_000L,"mb" to 1_000_000L,"gb" to 1_000_000_000L,
        "kib" to 1_024L,"mib" to 1_048_576L,"gib" to 1_073_741_824L)
    data class Check(val bytes:Long,val strict:Boolean){
        fun actual(bytes:Long?):Boolean?=bytes?.takeIf{it>=0}?.let{if(strict)it<this.bytes else it<=this.bytes}
        fun label():String=(if(strict)"Must be under " else "Maximum size: ")+format(bytes)
    }
    private fun folded(s:String):String?{
        if(s.length>140 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return null
        return LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("lutfen ").removeSuffix(" lutfen")
    }
    fun isRequest(s:String):Boolean=folded(s)?.let{request.matches(it) || lessThan.matches(it) || explicit.matches(it) || enFit.matches(english(s)) || enUnder.matches(english(s))}==true
    fun parse(s:String):Check?{
        val normalized=folded(s) ?: return null
        val natural=request.matchEntire(normalized)
        val strictComparison=lessThan.matchEntire(normalized)
        val en=english(s)
        val englishStrict=enUnder.matchEntire(en)
        val englishFit=enFit.matchEntire(en)
        val found=natural ?: strictComparison ?: explicit.matchEntire(normalized) ?: englishStrict ?: englishFit ?: return null
        val raw=found.groups["amount"]?.value ?: return null
        // In Turkish 1.000 can mean one thousand, not one. Require unambiguous input.
        if(('.' in raw || ((englishStrict!=null || englishFit!=null) && ',' in raw)) && raw.substringAfterLast('.').substringAfterLast(',').length==3)return null
        val count=raw.replace(',','.').toBigDecimalOrNull() ?: return null
        val multiplier=units[found.groups["unit"]?.value] ?: return null
        val bytes=runCatching{count.multiply(BigDecimal.valueOf(multiplier)).longValueExact()}.getOrNull() ?: return null
        if(bytes !in 1..10_737_418_240L)return null
        return Check(bytes,englishStrict!=null || strictComparison!=null || natural?.groups?.get("question")?.value=="altinda mi")
    }
    fun format(n:Long)=NumberFormat.getIntegerInstance(Locale.ENGLISH).format(n)+" bytes"
    fun size(resolver:ContentResolver, uri:Uri):Long?{
        if(uri.scheme!=ContentResolver.SCHEME_CONTENT)return null
        return runCatching {
            resolver.query(uri,arrayOf(OpenableColumns.SIZE),null,null,null)?.use(::sizeFromCursor)
        }.getOrNull()
    }

    /** Unknown metadata must never be presented as a verified zero-byte file. */
    internal fun sizeFromCursor(cursor:Cursor):Long?{
        val i=cursor.getColumnIndex(OpenableColumns.SIZE)
        if(i<0 || !cursor.moveToFirst())return null
        return when(cursor.getType(i)){
            Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(i).takeIf{it>=0}
            Cursor.FIELD_TYPE_STRING -> cursor.getString(i)?.takeIf{
                it.length in 1..19 && it.all{c->c in '0'..'9'}
            }?.toLongOrNull()
            else -> null
        }
    }
}
