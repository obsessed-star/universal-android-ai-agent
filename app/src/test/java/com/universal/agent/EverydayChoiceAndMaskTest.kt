package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class EverydayChoiceAndMaskTest {
    @Test fun recognizesFreshPhrasings() {
        val list = listOf(
            Triple("Şu isimlerden birini kurayla seç: Ece, Can",TaskRouting.Route.RANDOM_CHOICE,Regex("Seçilen: (Ece|Can)")),
            Triple("Bunların arasından birini seçer misin: Ada; Deniz",TaskRouting.Route.RANDOM_CHOICE,Regex("Seçilen: (Ada|Deniz)")),
            Triple("Listeyi eşit takımlara böl: 2 | Ece, Can, Ada, Deniz",TaskRouting.Route.RANDOM_CHOICE,Regex("Takım 1: .+, .+\\nTakım 2: .+, .+")),
            Triple("Bana bu aralıktan rastgele bir sayı söyle: -3 ile -3",TaskRouting.Route.RANDOM_CHOICE,Regex("Seçilen sayı: -3")),
            Triple("Bu yazıdaki telefon ve e-postaları gizler misin: qa@example.org / 05001234567",TaskRouting.Route.REDACT,Regex("\\[E-POSTA\\] / \\[TELEFON\\]")),
            Triple("Şu yazıyı paylaşmadan önce kişisel bilgileri gizle: Test: qa@example.org",TaskRouting.Route.REDACT,Regex("Test: \\[E-POSTA\\]")),
            Triple("Numara ve mail adreslerini maskele: tel: 500 123 45 67, qa@example.org",TaskRouting.Route.REDACT,Regex("tel: \\[TELEFON\\], \\[E-POSTA\\]")),
            Triple("Yazıdaki kişisel bilgileri kapat: Başlık: Çay. qa@example.org",TaskRouting.Route.REDACT,Regex("Başlık: Çay. \\[E-POSTA\\]"))
        )
        val failures=list.mapNotNull { (input,route,expected) ->
            val canonical=EverydayWording.rewrite(input)
            val got=if(route==TaskRouting.Route.REDACT)TextRedaction.mask(canonical)?.text
                 else RandomChoice.draw(canonical,Random(42))
            if(got!=null && expected.matches(got) &&
                TaskRouting.choose(input,true,true,true,true)==route &&
                TaskRouting.choose(input,false,false,false,false)==route &&
                !RemotePlan.eligible(input) &&
                canonical.substringAfter(':')==input.substringAfter(':')) null else input.substringBefore(':')
        }
        assertTrue(failures.joinToString(" | "),failures.isEmpty())
    }

    @Test fun neverConvertsNegationOrAnActualShareRequest() {
        for(input in listOf("Numara ve mail adreslerini maskeleme: x",
            "Yazıdaki kişisel bilgileri kapat ve gönder: x",
            "Şu isimlerden birini kurayla seçme: Ece, Can")){
            assertEquals(input,EverydayWording.rewrite(input))
        }
        assertNull(RandomChoice.draw(EverydayWording.rewrite("Listeyi eşit takımlara böl: 5 | Ece, Can")))
        assertNull(RandomChoice.draw(EverydayWording.rewrite("Bana bu aralıktan rastgele bir sayı söyle: 9 ile 1")))
    }
}