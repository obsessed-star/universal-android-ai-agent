package com.universal.agent
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.universal.agent.core.LinkQr
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class LinkQrTest {
    @Test fun wordingPreservesLiteralUrl(){
        val url="https://example.org/Case?item=7&name=A%20B#part"
        val cases=listOf("QR kod oluştur: $url","QR kodu yap: $url","Bağlantıyı QR koda çevir: $url",
            "Bu linki QR koda çevir: $url","Lütfen link için QR üret: $url","Adres için QR oluştur: $url",
            "$url için QR kod hazırla","$url QR koda çevir")
        for(s in cases){
            assertEquals(s,url,LinkQr.parse(s)?.url)
            assertEquals(s,TaskRouting.Route.LINK_QR,TaskRouting.choose(s,true,true,true,true))
        }
    }
    @Test fun rejectsMalformedOrAmbiguousPayloadAndDecodesQr(){
        for(s in listOf("http://example.org","https://example.org ve gönder","https://example.org https://example.net",
            "https://user:secret@example.org/path","https://example.org:99999",
            "https://example.org/\u202eexample","javascript:alert(1)","https://example.org/"+"a".repeat(440))){
            assertNull(s,LinkQr.parse("QR kod oluştur: "+s))
        }
        val target=LinkQr.parse("QR kod oluştur: https://example.org/Ok?X=Ab3")!!
        val m=LinkQr.matrix(target,360)
        val pixels=IntArray(m.width*m.height){if(m[it%m.width,it/m.width])0xff000000.toInt() else -1}
        assertEquals(target.url,QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(m.width,m.height,pixels)))).text)
    }
}
