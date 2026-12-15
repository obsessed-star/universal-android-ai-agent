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
class ListComparisonEngineRedMagicTest {
    @Test fun checksListComparisonOnAndroidWithoutOpeningUi(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-list-engine")
        val cases=listOf(
            "Eksikleri bul: süt, ekmek, yumurta | süt, yumurta" to "İkinci listede eksik:\n• ekmek",
            "İki listeyi karşılaştır: süt, ekmek | ekmek, yoğurt" to "Yalnızca birinci listede:\n• süt\n\nYalnızca ikinci listede:\n• yoğurt\n\nOrtak:\n• ekmek",
            "Ortak maddeleri bul: İNCİR; SÜT; İNCİR | incir; süt" to "Ortak:\n• İNCİR\n• SÜT",
            "Eksik kalemleri bul: 1. kalem\n2. defter\n• silgi | defter; kalem" to "İkinci listede eksik:\n• silgi",
            "Liste farkını göster: yeşil   çay, su | Yeşil çay, tuz" to "Yalnızca birinci listede:\n• su\n\nYalnızca ikinci listede:\n• tuz\n\nOrtak:\n• yeşil   çay",
            "Eksikleri göster: 1,5 L süt; ekmek | []" to "İkinci listede eksik:\n• 1,5 L süt\n• ekmek",
            "Ortak olanları göster: ışık, incir | IŞIK; İNCİR" to "Ortak:\n• ışık\n• incir",
            "Listeleri karşılaştır: süt, sonucu sesli oku, Wi-Fi aç | süt" to "Yalnızca birinci listede:\n• sonucu sesli oku\n• Wi-Fi aç\n\nYalnızca ikinci listede: Yok\n\nOrtak:\n• süt"
        )
        cases.forEachIndexed { idx, (goal, expected) ->
            val local=TaskRouting.choose(goal,false,false,false,false)==TaskRouting.Route.LOCAL_TEXT && !RemotePlan.eligible(goal)
            val pass=LocalTextTools.transform(goal)==expected && local
            i.sendStatus(2,Bundle().apply{putString("listCase",(idx+1).toString()+" pass="+pass)})
            assertTrue(goal,pass)
        }
        assertNull(LocalTextTools.transform("Eksikleri bul: süt | "))
    }
}
