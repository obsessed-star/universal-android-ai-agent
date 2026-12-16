package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class LocalTextToolsTest {
    @Test fun operatesOnTurkishTextWithoutAnyAppOrProvider() {
        for((input,expected) in listOf(
            "Büyük harfe çevir: ılık ışık, izmir" to "ILIK IŞIK, İZMİR",
            "Şunu büyük harfle yaz: çorba, ördek ve üzüm" to "ÇORBA, ÖRDEK VE ÜZÜM",
            "Küçük harfe çevir: IĞDIR ve İZMİR" to "ığdır ve izmir",
            "Bunu küçük harfle yaz: KİTAP, ÜÇ ÇİZGİ" to "kitap, üç çizgi",
            "Kelime say: İzmir’de bugün hava çok güzel." to "Word count: 5",
            "Bu metinde kaç kelime var: Bir, iki; üç!" to "Word count: 3",
            "Karakter say: Ş 👩‍💻" to "Character count including spaces: 3",
            "Kaç karakter var: A\nB" to "Character count including spaces: 3",
            "Liste yap: ekmek, süt; elma" to "• ekmek\n• süt\n• elma",
            "Madde madde yaz: su\nmakarna\nyoğurt" to "• su\n• makarna\n• yoğurt",
            "Liste yap: ekmek; mesaj gönder" to "• ekmek\n• mesaj gönder",
            "Kelime say: 😀" to "Word count: 0"
        )){
            assertEquals(input,expected,LocalTextTools.transform(input))
            assertEquals(input,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(input,true,true,true,true))
            assertEquals(input,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(input,false,false,false,false))
            assertFalse(input,RemotePlan.eligible(input))
        }
    }
    @Test fun missingOrCompoundPrefixCannotBecomeACloudOrPhoneTask() {
        for(input in listOf("Kelime say","Liste yap:","Büyük harfe çevir ve gönder: deneme","Karakter say: "+ "a".repeat(2001))){
            assertTrue(input,LocalTextTools.isRequest(input))
            assertNull(input,LocalTextTools.transform(input))
            assertEquals(input,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(input,true,true,true,true))
            assertFalse(input,RemotePlan.eligible(input))
        }
        assertFalse(LocalTextTools.isRequest("Telefon yazılarını büyüt"))
    }
}
