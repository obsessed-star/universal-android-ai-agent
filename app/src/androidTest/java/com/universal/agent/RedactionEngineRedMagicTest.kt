package com.universal.agent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.TextRedaction
import com.universal.agent.core.RemotePlan
import android.os.Bundle
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RedactionEngineRedMagicTest {
    @Test fun masksOnlySyntheticInputsWithoutOpeningUi(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-redaction")
        val cases=listOf(
            "Kişisel bilgileri maskele: E-posta test@example.com, telefon +90 (532) 123 45 67." to TextRedaction.Result("E-posta [E-POSTA], telefon [TELEFON].",1,1,0),
            "Metni maskele: TR00 0000 0000 0000 0000 0000 00\nRandevu 14:30." to TextRedaction.Result("[IBAN]\nRandevu 14:30.",0,0,1),
            "İletişim bilgilerini gizle: Tel: 5321234567; a+b@example.org" to TextRedaction.Result("Tel: [TELEFON]; [E-POSTA]",1,1,0),
            "Maskele: Hat +1 (202) 555-0100; tarih 2026-12-15." to TextRedaction.Result("Hat [TELEFON]; tarih 2026-12-15.",0,1,0),
            "Bu metni gizle: 0532-123-45-67, 0 (212) 555-01-23" to TextRedaction.Result("[TELEFON], [TELEFON]",0,2,0),
            "Bilgileri maskele: Sipariş 123456, fiyat 150 TL." to TextRedaction.Result("Sipariş 123456, fiyat 150 TL.",0,0,0),
            "Metni maskele: Wi-Fi aç ve sonucu sesli oku: ornek@example.net" to TextRedaction.Result("Wi-Fi aç ve sonucu sesli oku: [E-POSTA]",1,0,0),
            "Maskele: TR000000000000000000000000; destek@örnek.test" to TextRedaction.Result("[IBAN]; [E-POSTA]",1,0,1)
        )
        cases.forEachIndexed{index,(goal,expected)->
            val pass=TextRedaction.mask(goal)==expected && !RemotePlan.eligible(goal)
            i.sendStatus(2,Bundle().apply{putString("redactionCase",(index+1).toString()+" pass="+pass)})
            assertTrue("case "+index,pass)
        }
    }
}
