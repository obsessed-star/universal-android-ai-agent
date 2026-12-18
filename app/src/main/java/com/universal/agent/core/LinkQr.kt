package com.universal.agent.core

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.net.URI
import java.util.Locale

/** Encodes one literal HTTPS address on-device. It never loads or follows the URL. */
internal object LinkQr {
    data class Target(val url:String,val domain:String)
    private val tr=Locale.forLanguageTag("tr")
    private val head=Regex("""qr(?: kodu?)? (?:yap|olustur|uret|hazirla)|(?:baglantiyi|linki|adresi) qr koda cevir|(?:baglanti|link|adres) icin qr (?:uret|olustur)|bu (?:baglantiyi|linki) qr koda cevir""")
    private val englishHead=Regex("""(?:make|create|generate) (?:a )?qr(?: code)? for (?:this |the )?(?:link|url)""")
    private val tail=Regex("""(?:icin )?qr (?:kodu? )?(?:olustur|hazirla|yap|uret)|qr koda cevir""")
    private fun fold(s:String)=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ").removePrefix("lutfen ")
    private fun payload(s:String):String? {
        val colon=s.indexOf(':')
        if(colon>0){
            val prefix=s.substring(0,colon)
            val en=prefix.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ").removePrefix("please ")
            if(head.matches(fold(prefix)) || englishHead.matches(en))return s.substring(colon+1).trim()
        }
        val space=s.indexOf(' ')
        if(space>0 && tail.matches(fold(s.substring(space+1)).trimEnd('?','!','.')))return s.substring(0,space)
        return null
    }
    fun isRequest(s:String)=payload(s.trim().take(580))!=null
    fun parse(s:String):Target? {
        if(s.length>570 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return null
        val literal=payload(s.trim())?.takeIf{
            it.length in 9..420 && it.none{c->c.isWhitespace() || c.code !in 33..126}
        } ?: return null
        val uri=runCatching{URI(literal)}.getOrNull() ?: return null
        val host=uri.host ?: return null
        if(!uri.scheme.equals("https",ignoreCase=true) || uri.userInfo!=null || host.isBlank() ||
            !host.contains('.') || host.endsWith('.') || uri.port !in -1..65535 || uri.port==0)return null
        return Target(literal,host)
    }
    fun matrix(target:Target,edge:Int=768):BitMatrix=matrixForLiteral(target.url,edge)
    fun matrixForLiteral(literal:String,edge:Int=768):BitMatrix =
        QRCodeWriter().encode(literal,BarcodeFormat.QR_CODE,edge,edge,mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 4
        ))
}
