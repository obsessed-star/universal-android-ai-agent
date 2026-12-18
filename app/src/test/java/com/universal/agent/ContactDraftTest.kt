package com.universal.agent
import com.universal.agent.core.ContactDraft
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class ContactDraftTest {
    @Test fun preservesNameAndNormalizesOneNumber(){
        val payload="Örnek Çağrı | +1 (202) 555-0147"
        val prefixes=listOf("Rehber taslağı","Kişi taslağı hazırla","Yeni kişi taslağı oluştur","Kişi kaydı taslağı",
            "Rehbere yeni kişi","Kişi taslağını hazırla","Lütfen kisi taslagi olustur")
        for(prefix in prefixes){
            val s="$prefix: $payload"
            assertEquals(s,ContactDraft.Draft("Örnek Çağrı","+12025550147"),ContactDraft.parse(s))
            assertEquals(s,TaskRouting.Route.CONTACT_DRAFT,TaskRouting.choose(s,true,true,true,true))
        }
        assertEquals(ContactDraft.Draft("Örnek Çağrı","0012025550147"),ContactDraft.parse("Yeni kişi hazırla: Örnek Çağrı; 001 202 555 0147"))
    }
    @Test fun rejectsAdditionalFieldsOrActions(){
        for(s in listOf("Örnek | *123#","Örnek | 112","Örnek | +12025550147 ve ara","Örnek | +12025550147 | +442079460123",
            "Örnek\nKişi | 12025550147","Örnek | +01 202 555 0147","Örnek | +12025550147\u202e")){
            assertNull(s,ContactDraft.parse("Rehber taslağı: "+s))
        }
        assertNull(ContactDraft.parse("Ahmet'i rehberden sil"))
    }
}
