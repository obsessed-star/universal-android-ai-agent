package com.universal.agent

import com.universal.agent.core.DialDraft
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class DialDraftTest {
    @Test fun understandsDifferentWording(){
        val cases=listOf("Numarayı hazırla: +1 (202) 555-0147", "Lütfen +1 (202) 555 0147 arama ekranına gir",
            "+1 202 555 0147 numarasını tuş takımına yaz", "Tuş takımında yaz: +12025550147",
            "Telefon numarasını gir: +1 202-555-0147", "+12025550147'yi telefona yaz ama arama",
            "Arama ekranında hazırla: +1 2025550147", "+12025550147 arama ekranına koy")
        for(s in cases){
            assertEquals(s,"+12025550147",DialDraft.parse(s))
            assertEquals(s,TaskRouting.Route.DIAL_DRAFT,TaskRouting.choose(s,true,true,true,true))
        }
        assertEquals("0012025550147",DialDraft.parse("Numarayı yaz: 001 202 555 0147"))
    }
    @Test fun rejectsAdditionalActionsMalformedAndShortCodes(){
        for(s in listOf("Numarayı hazırla: *123#","Numarayı hazırla: 112","Numarayı gir: tel:+12025550147",
            "Numarayı yaz: +12025550147 ve ara","Numarayı hazırla: +12025550147,+442079460123",
            "Numarayı hazırla: " + "1".repeat(43) + "a","Numarayı hazırla: +12025550147;9","Numarayı hazırla: +12025550147\u200b",
            "Numarayı hazırla: 0000000000","Numarayı hazırla: +02025550147",
            "Numarayı hazırla: +12025550147\nsonra ara","Numarayı hazırla: +1 (202 5550147")){
            assertTrue(s,DialDraft.isRequest(s))
            assertNull(s,DialDraft.parse(s))
        }
    }
}
