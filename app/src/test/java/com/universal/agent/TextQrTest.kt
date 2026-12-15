package com.universal.agent
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.universal.agent.core.LinkQr
import com.universal.agent.core.TextQr
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class TextQrTest {
    @Test fun preservesLiteralForFourHeadersAndDoesNotShadowLinkQr(){
        val s="Çalışma Salonu: İkinci Kat\nSaat: 14.00; 2 kişi"
        listOf("Metni QR koda çevir","Yazı QR kodu oluştur","Lütfen şu yazıyı QR koduna çevir","QR metni").forEach{
            val q=it+": "+s
            assertEquals(s,TextQr.payload(q))
            assertEquals(TaskRouting.Route.TEXT_QR,TaskRouting.choose(q,true,true,true,true))
        }
        assertFalse(TextQr.isRequest("QR kod oluştur: https://example.org"))
        assertNotNull(LinkQr.parse("QR kod oluştur: https://example.org"))
    }
    @Test fun unicodeRoundTripAndInvalidInput(){
        val body="ÖĞRENCİ: Tuna / Çarşamba\nÇ, Ş, İ, ı, ğ, ö, ü"
        val m=LinkQr.matrixForLiteral(body)
        val pixels=IntArray(m.width*m.height){if(m[it%m.width,it/m.width])0xff000000.toInt() else -1}
        val bb=BinaryBitmap(HybridBinarizer(RGBLuminanceSource(m.width,m.height,pixels)))
        assertEquals(body,QRCodeReader().decode(bb).text)
        assertNull(TextQr.payload("QR metni:   "))
        assertNull(TextQr.payload("QR metni: "+"ş".repeat(241)))
        assertNull(TextQr.payload("QR metni: abc\u001b"))
        assertNull(TextQr.payload("QR metni: a\u202eb"))
    }
}