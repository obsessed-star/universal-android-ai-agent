package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class RecentPromptSweepTest {
    data class Case(val id:String,val route:String,val prompt:String,val expected:String)
    private val today=LocalDate.parse("2031-01-25")
    private val cases=listOf(
            Case("Q1","TEXT_QR","Metni QR koda çevir: Bugün çay saat 4’te.","Bugün çay saat 4’te."),
            Case("Q2","TEXT_QR","Şu yazıyı karekoda çevir: Kapı: 03, Çarşamba.","Kapı: 03, Çarşamba."),
            Case("Q3","TEXT_QR","Bu yazıyı QR koduna çevirir misin: İkinci kat, saat 14.30","İkinci kat, saat 14.30"),
            Case("Q4","TEXT_QR","Metin qr kdu oluştur: Görüşme No: 007","Görüşme No: 007"),
            Case("F1","PHOTO_PAIR","Lütfen iki resmi alt alta koy.","Stacked"),
            Case("F2","PHOTO_PAIR","Bu iki resmi kırpmadan yan yana getirir misin?","Side by side"),
            Case("F3","PHOTO_PAIR","İki fotoyu üst üste değil yan yana koy.","Side by side"),
            Case("F4","PHOTO_PAIR","İki fotğrafı yanyana birleştir.","Side by side"),
            Case("V1","SHIFT_LEDGER","Lütfen vardiyamı kaydet: 2031-01-31 20.00 ile 02.00, 30 dk mola","5 hr 30 min"),
            Case("V2","SHIFT_LEDGER","Bu ay kaç saat çalıştım?","AY"),
            Case("V3","SHIFT_LEDGER","Vardiya defterime işle: 2031-01-31 20:00-02:00, 30 dakika mola","5 hr 30 min"),
            Case("V4","SHIFT_LEDGER","Vardya kayıtlarım: 2031-01","2031-01"),
            Case("K1","PARCEL_TRACKING","Lütfen Aras kargo takip kodu: 001234567890.","ARAS:001234567890"),
            Case("K2","PARCEL_TRACKING","PTT kargom nerede: RR 000012345 TR","PTT:RR000012345TR"),
            Case("K3","PARCEL_TRACKING","Aras gönderimi sorgular mısın: 000012345678","ARAS:000012345678"),
            Case("K4","PARCEL_TRACKING","Yurtiçi kargo takp: 000987654321","YURTICI:000987654321"),
    )
    @Test fun recentCommandRoutingAndLiteralData(){
        val failures=mutableListOf<String>()
        for((id,route,prompt,expected) in cases){
            val q=EverydayWording.rewrite(prompt)
            val actual=TaskRouting.choose(prompt,true,true,true,true).name
            val details=when(actual){
                "TEXT_QR"->TextQr.payload(q)
                "PHOTO_PAIR"->PhotoPair.parse(q)?.label
                "SHIFT_LEDGER"->when(val command=ShiftLedger.parse(q,today)){
                    is ShiftLedger.Command.Add->ShiftHours.shown(command.entry.net)
                    is ShiftLedger.Command.Month->if(expected=="AY" && command.month.toString()=="2031-01")"AY" else command.month.toString()
                    null->null
                }
                "PARCEL_TRACKING"->ParcelTracking.parse(q)?.let{it.carrier.name+":"+it.code}
                else->null
            }
            val ok=actual==route&&details==expected
            println("SWEEP "+id+" "+(if(ok)"PASS" else "FAIL")+" route="+actual+" payload="+details)
            if(!ok)failures.add(id)
        }
        assertTrue("Unmatched: "+failures,failures.isEmpty())
    }
}