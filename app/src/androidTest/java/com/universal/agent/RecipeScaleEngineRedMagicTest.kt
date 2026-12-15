package com.universal.agent

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.LocalTextTools
import com.universal.agent.core.RemotePlan
import com.universal.agent.ui.TaskRouting
import android.os.Bundle
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RecipeScaleEngineRedMagicTest {
    @Test fun checksAndroidAmountsWithoutOpeningPhoneUi(){
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-recipe-engine")
        val cases=listOf(
            "Tarifi ölçekle: 4 -> 6: 200 g un; 2 yumurta" to "6 kişilik:\n300 g un\n3 yumurta",
            "4 kişilik tarifi 2 kişiliğe indir: 1,5 bardak süt, 4 yumurta" to "2 kişilik:\n0,75 bardak süt\n2 yumurta",
            "Tarifi 2 kişiden 4 kişiye çıkar: yarım bardak su; 1/4 kaşık tuz" to "4 kişilik:\n1 bardak su\n0,5 kaşık tuz",
            "Tarifi uyarla: 2 → 6: ½ bardak Su\n¼ kaşık yağ\n¾ bardak un" to "6 kişilik:\n1,5 bardak Su\n0,75 kaşık yağ\n2,25 bardak un",
            "3 kişiden 1 kişiye çevir: 1 yumurta" to "1 kişilik:\n≈ 0,333 yumurta",
            "5 kisilik tarifi 10 kisilige uyarla: 0.5 litre su; 100 g Yulaf" to "10 kişilik:\n1 litre su\n200 g Yulaf",
            "Tarifi ölçekle: 3 -> 2: 3/2 bardak süt; 6 zeytin" to "2 kişilik:\n1 bardak süt\n4 zeytin",
            "Tarifi ölçekle: 3 -> 3: 1,25 kg patates; çeyrek demet maydanoz" to "3 kişilik:\n1,25 kg patates\n0,25 demet maydanoz"
        )
        cases.forEachIndexed { idx, (goal, expected) ->
            val local=TaskRouting.choose(goal,false,false,false,false)==TaskRouting.Route.LOCAL_TEXT && !RemotePlan.eligible(goal)
            val pass=LocalTextTools.transform(goal)==expected && local
            instrumentation.sendStatus(2,Bundle().apply{putString("recipeCase",(idx+1).toString()+" pass="+pass)})
            assertTrue(goal,pass)
        }
        val invalid="Tarifi ölçekle: 2 -> 4: 100 g un; miktarı belirsiz tuz"
        assertNull(LocalTextTools.transform(invalid))
        assertFalse(RemotePlan.eligible(invalid))
    }
}
