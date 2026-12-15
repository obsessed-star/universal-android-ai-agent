package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class RecipeScaleTest {
    @Test fun adjustsTheWholeRecipeLocally(){
        for((goal,result) in listOf(
            "Tarifi ölçekle: 4 -> 6: 200 g un; 2 yumurta" to "6 kişilik:\n300 g un\n3 yumurta",
            "4 kişilik tarifi 2 kişiliğe indir: 1,5 bardak süt, 4 yumurta" to "2 kişilik:\n0,75 bardak süt\n2 yumurta",
            "Tarifi 2 kişiden 4 kişiye çıkar: yarım bardak su; 1/4 kaşık tuz" to "4 kişilik:\n1 bardak su\n0,5 kaşık tuz",
            "Tarifi uyarla: 2 → 6: ½ bardak Su\n¼ kaşık yağ\n¾ bardak un" to "6 kişilik:\n1,5 bardak Su\n0,75 kaşık yağ\n2,25 bardak un",
            "3 kişiden 1 kişiye çevir: 1 yumurta" to "1 kişilik:\n≈ 0,333 yumurta",
            "5 kisilik tarifi 10 kisilige uyarla: 0.5 litre su; 100 g Yulaf" to "10 kişilik:\n1 litre su\n200 g Yulaf",
            "Tarifi ölçekle: 3 -> 2: 3/2 bardak süt; 6 zeytin" to "2 kişilik:\n1 bardak süt\n4 zeytin",
            "Tarifi ölçekle: 3 -> 3: 1,25 kg patates; çeyrek demet maydanoz" to "3 kişilik:\n1,25 kg patates\n0,25 demet maydanoz"
        )){
            assertEquals(goal,result,LocalTextTools.transform(goal))
            assertEquals(goal,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(goal,false,false,false,false))
            assertEquals(goal,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(goal,true,true,true,true))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
    }
    @Test fun badValuesDoNotYieldAPartialOrRemoteTask(){
        for(goal in listOf("Tarifi ölçekle: 0 -> 4: 200 g un",
            "Tarifi ölçekle: 2 -> 4: 100 g un; göz kararı tuz",
            "Tarifi ölçekle: 2 -> 4: 1/0 bardak süt",
            "Tarifi ölçekle: 2 -> 4: 1.000 g un",
            "2 kişiden 4 kişiye uyarla: 2-3 yumurta",
            "Tarifi ölçekle: 2 -> 4: 100 g un; Wi-Fi aç")){
            assertTrue(goal,RecipeScale.isRequest(goal))
            assertNull(goal,LocalTextTools.transform(goal))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
        assertFalse(RecipeScale.isRequest("YouTube'da mercimek tarifi ara"))
    }
}
