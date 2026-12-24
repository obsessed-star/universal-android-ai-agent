package com.universal.agent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.CommandCatalog
import com.universal.agent.core.RemotePlan
import com.universal.agent.ui.TaskRouting
import android.os.Bundle
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CommandCatalogEngineRedMagicTest {
    @Test fun findsExpectedCategoriesWithoutStartingAnything(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-command-catalog")
        val cases=listOf(
            "Zerage neler yapabilir?" to 7,
            "Zerage komutları: not" to 2,
            "Komut rehberi: pil" to 1,
            "Zerage yardım: vize" to 1,
            "Komut listesi: dünya saati" to 1,
            "Zerage komutları göster: klavye" to 1,
            "Zerage komutları: tarif" to 1,
            "Zerage komutları: ses" to 1
        )
        cases.forEachIndexed { index,(input,n)->
            val pass=CommandCatalog.find(input)?.size==n &&
                TaskRouting.choose(input,false,false,false,false)==TaskRouting.Route.CATALOG && !RemotePlan.eligible(input)
            i.sendStatus(2,Bundle().apply{putString("catalogCase",(index+1).toString()+" pass="+pass)})
            assertTrue(input,pass)
        }
        assertNull(CommandCatalog.find("Zerage komutları ve cihazı yeniden başlat"))
    }
}
