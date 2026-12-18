package com.universal.agent

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.universal.agent.core.ScreenshotQr
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class ScreenshotQrTest {
    @Test fun recognizesScreenshotAndPhotoRequestsWithoutFollowingLinks(){
        for(s in listOf("Ekran görüntüsündeki QR kodunu oku","Bu fotoğraftaki qr kodu tara","Bu kare kodu oku",
            "Resimden QR oku","QR kodunun içinde ne var?","Görseldeki QR’ı oku",
            "Lütfen ekran göruntsündeki QR kodunu oku","QR kodunu okur musun?")){
            assertTrue(s,ScreenshotQr.matches(s))
            assertEquals(s,TaskRouting.Route.SCREENSHOT_QR,TaskRouting.choose(s,true,true,true,true))
        }
        assertFalse(ScreenshotQr.matches("QR kodunu oku ve içindeki adresi aç"))
        assertFalse(ScreenshotQr.matches("QR kod oluştur: https://example.org"))
    }
    @Test fun decodesLiteralNormalAndInvertedWithoutOpeningIt(){
        val s="https://example.org/Case?item=7#part"
        val edge=320
        val matrix=QRCodeWriter().encode(s,BarcodeFormat.QR_CODE,edge,edge)
        val pixels=IntArray(edge*edge){if(matrix[it%edge,it/edge])0xff000000.toInt() else -1}
        assertEquals(ScreenshotQr.Result.Text(s),ScreenshotQr.decodePixels(pixels,edge,edge))
        assertEquals(ScreenshotQr.Result.Text(s),ScreenshotQr.decodePixels(pixels.map{it xor 0xffffff}.toIntArray(),edge,edge))
        assertEquals(ScreenshotQr.Result.NoCode,ScreenshotQr.decodePixels(IntArray(edge*edge){-1},edge,edge))
    }
    @Test fun keepsReadableUnicodeButStopsInvisiblyReorderedOrHugeValues(){
        assertTrue(ScreenshotQr.displayable("Örnek içerik\nİkinci satır"))
        assertFalse(ScreenshotQr.displayable("abc\u202Edef"))
        assertFalse(ScreenshotQr.displayable("a".repeat(1801)))
        assertFalse(ScreenshotQr.displayable(" \n"))
    }
}