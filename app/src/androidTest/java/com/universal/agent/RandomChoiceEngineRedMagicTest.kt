package com.universal.agent

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.RandomChoice
import com.universal.agent.core.RemotePlan
import com.universal.agent.ui.TaskRouting
import android.os.Bundle
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RandomChoiceEngineRedMagicTest {
    @Test fun testsOfflineChoicesWithoutLaunchingOtherActions(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-random-choice")
        val queries=listOf("Kura çek: Ece, Deniz","Listeden isim seç: Ece, Deniz",
            "Takımlara ayır: 2 | Ece, Deniz","2 takıma ayır: Ece, Deniz",
            "Rastgele sayı seç: 4..4","-2 ile -2 arasında rastgele sayı seç")
        val rng=Random(31)
        queries.forEachIndexed{index,goal->
            val result=RandomChoice.draw(goal,rng)
            val value=when(index){
                0,1 -> result in setOf("Selected: Ece","Selected: Deniz")
                2,3 -> result?.lines()?.map{it.substringAfter(": ")}?.sorted()==listOf("Deniz","Ece")
                4 -> result=="Selected number: 4"
                else -> result=="Selected number: -2"
            }
            val pass=value && TaskRouting.choose(goal,true,true,true,true)==TaskRouting.Route.RANDOM_CHOICE && !RemotePlan.eligible(goal)
            i.sendStatus(2,Bundle().apply{putString("choiceCase",(index+1).toString()+" pass="+pass)})
            assertTrue("case "+index,pass)
        }
    }
}
