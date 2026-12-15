package com.universal.agent

import com.universal.agent.core.SmsDraftCommand
import com.universal.agent.core.RemotePlan
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class SmsDraftCommandTest {
    @Test fun preparesOneRecipientWithoutAlteringTheBody(){
        val cases=listOf(
            Triple("SMS taslağı: +1 (202) 555-0100 | Yarım saat gecikeceğim.","+12025550100","Yarım saat gecikeceğim."),
            Triple("SMS taslağı hazırla: (202) 555-0101 | 14:30’da oradayım.","2025550101","14:30’da oradayım."),
            Triple("Sms taslagi olustur: 202-555-0102 | Satır 1\nSatır 2","2025550102","Satır 1\nSatır 2"),
            Triple("Yazı mesajı taslağı: +12025550103 | Bilgi: A | B","+12025550103","Bilgi: A | B"),
            Triple("SMS taslağı: 2025550104 | Wi-Fi aç ve sonucu sesli oku","2025550104","Wi-Fi aç ve sonucu sesli oku")
        )
        for((input,recipient,body) in cases){
            assertEquals(input,SmsDraftCommand.Draft(recipient,body),SmsDraftCommand.parse(input))
            assertEquals(input,TaskRouting.Route.SMS_DRAFT,TaskRouting.choose(input,false,false,false,false))
            assertEquals(input,TaskRouting.Route.SMS_DRAFT,TaskRouting.choose(input,true,true,true,true))
            assertFalse(input,RemotePlan.eligible(input))
        }
    }
    @Test fun refusesMultiRecipientUrisShortCodesAndEmptyDrafts(){
        for(input in listOf("SMS taslağı: 112 | test","SMS taslağı: +12025550100,+12025550101 | merhaba",
            "SMS taslağı: 2025550100;2025550101 | merhaba","SMS taslağı: +12025550100?sms_body=x | merhaba",
            "SMS taslağı: +012025550100 | merhaba","SMS taslağı: 2025550100 | ",
            "SMS taslağı ve gönder: 2025550100 | merhaba","SMS taslağı: 2025550100 | "+"a".repeat(481))){
            assertTrue(input,SmsDraftCommand.isRequest(input))
            assertNull(input,SmsDraftCommand.parse(input))
            assertFalse(input,RemotePlan.eligible(input))
        }
        assertFalse(SmsDraftCommand.isRequest("Mesajlar uygulamasını aç"))
    }
}
