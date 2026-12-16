package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class LocalShoppingMathTest {
    @Test fun checkoutMathDoesNotLaunchAppsOrModels() {
        for((goal,expected) in listOf(
            "800 TL'ye yüzde 25 indirim olursa kaça düşer?" to "600.00 TL",
            "179,90 lira %15 indirimle ne kadar öderim?" to "152.92 TL",
            "250₺ %100 indirimli fiyatı kaç?" to "0.00 TL",
            "200 tl %12,5 indirim uygula" to "175.00 TL",
            "100 TL 3 kişiye eşit böl" to "1 person pays 33.34 TL, 2 people pay 33.33 TL each",
            "Hesap 240 lira 4 kişiyiz, kişi başı ne kadar düşer?" to "60.00 TL per person",
            "89,99 TL hesap 2 kişiye böl" to "1 person pays 45.00 TL, 1 person pays 44.99 TL",
            "450 TL 9 kisiye bol" to "50.00 TL per person",
            "750 gram 120 TL ise kilosu kaç lira?" to "160.00 TL / kg",
            "500 ml 42,50 lira litresi ne kadar eder?" to "85.00 TL / L",
            "6 adet 105₺ tanesi kaç olur?" to "17.50 TL / item",
            "3 tane 100 TL adedi ne kadar?" to "≈ 33.33 TL / item"
        )){
            assertEquals(goal,expected,LocalTextTools.transform(goal))
            assertEquals(goal,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(goal,false,false,false,false))
            assertEquals(goal,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(goal,true,true,true,true))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
    }
    @Test fun guardsAgainstInvalidValuesAndExtraActions(){
        for(goal in listOf("120 TL %125 indirimle ne kadar öderim","50 TL 0 kişiye böl",
            "0 g 99 TL kilosu kaç","3 litre 20 TL kilosu kaç","1,5 adet 20 TL adedi kaç",
            "120 TL %15 indirim olursa ne kadar öderim ve sipariş ver")){
            assertTrue(goal,LocalTextTools.isRequest(goal))
            assertNull(goal,LocalTextTools.transform(goal))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
        assertFalse(LocalTextTools.isRequest("Chrome'da 120 TL'lik ürünü ara"))
    }
}
