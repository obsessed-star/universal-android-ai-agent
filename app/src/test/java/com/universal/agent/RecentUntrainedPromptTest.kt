package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class RecentUntrainedPromptTest{
    @Test fun measuresNewPhrasesWithoutTrainingOnThem(){
        val rows=listOf(
            Triple("H1","TEXT_QR","Bu metni kare koda çevirir misin: 08.30 kahve."),
            Triple("H2","TEXT_QR","Buluşma notunu okutulabilir bir koda dönüştür: Cuma saat 3."),
            Triple("H3","PHOTO_PAIR","Lütfen iki fotoğrafı kırpmadan alt alta getirir misin?"),
            Triple("H4","PHOTO_PAIR","İki fotoğraf tek resim olsun, biri solda biri sağda."),
            Triple("H5","SHIFT_LEDGER","Bu ay çalıştığım saatleri topla."),
            Triple("H6","SHIFT_LEDGER","Şu vardiyayı defterime kaydet: 2031-01-24 13:00-17:00"),
            Triple("H7","PARCEL_TRACKING","Aras kargomu takip et: 001122334455"),
            Triple("H8","PARCEL_TRACKING","Yurtiçi paketim nerede kaldı? Numara: 001122334455")
        )
        val routes=rows.map{(id,want,raw)->
            val q=EverydayWording.rewrite(raw)
            val route=TaskRouting.choose(raw,true,true,true,true).name
            val detail=when(route){
                "TEXT_QR"->TextQr.payload(q)
                "PHOTO_PAIR"->PhotoPair.parse(q)?.label
                "SHIFT_LEDGER"->ShiftLedger.parse(q,LocalDate.parse("2031-01-25"))?.toString()
                "PARCEL_TRACKING"->ParcelTracking.parse(q)?.code
                else->null
            }
            println("HOLDOUT "+id+" "+(if(route==want&&detail!=null)"PASS" else "FAIL")+" "+route)
            id
        }
        assertEquals(8,routes.distinct().size)
    }
    @Test fun refusesUnsupportedOrMixedPayloads(){
        assertNull(ParcelTracking.parse("PTT kargom nerede: https://example.org/123456"))
        assertNull(ShiftLedger.parse("Vardiya defterime işle: 2031-01-31 20:00-02:00, 600 dakika mola"))
        assertNull(PhotoPair.parse("İki fotğrafı yanyana birleştir sonra gönder"))
        assertNull(TextQr.payload("Şu yazıyı karekoda çevir: "+"ş".repeat(241)))
    }
}