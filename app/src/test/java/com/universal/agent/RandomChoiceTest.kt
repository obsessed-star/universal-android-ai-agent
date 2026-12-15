package com.universal.agent

import com.universal.agent.core.RandomChoice
import com.universal.agent.core.RemotePlan
import com.universal.agent.ui.TaskRouting
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class RandomChoiceTest {
    @Test fun inclusiveNumbersAndValidRouting(){
        for((goal,first,last) in listOf(Triple("Rastgele sayı seç: 1 ile 10",1,10),
            Triple("-5 ile -2 arasında rastgele sayı seç",-5,-2), Triple("Rastgele sayı seç: 4..4",4,4))){
            val results=(0..49).map{seed->RandomChoice.draw(goal,Random(seed))!!.substringAfter(": ").toInt()}
            assertTrue(goal,results.all{it in first..last})
            if(first!=last)assertTrue(goal,results.distinct().size>1)
            assertEquals(goal,TaskRouting.Route.RANDOM_CHOICE,TaskRouting.choose(goal,false,false,false,false))
            assertEquals(goal,TaskRouting.Route.RANDOM_CHOICE,TaskRouting.choose(goal,true,true,true,true))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
    }
    @Test fun onePickOrBalancedNoRepeatTeams(){
        val names=listOf("Ece","Deniz","Can","Ada","İpek")
        repeat(25){seed->
            assertTrue(RandomChoice.draw("Kura çek: "+names.joinToString(),Random(seed))!!.substringAfter(": ") in names)
            for(head in listOf("Takımlara ayır: 2 | ","2 takıma ayır: ")){
                val result=RandomChoice.draw(head+names.joinToString(),Random(seed))!!.lines().map{it.substringAfter(": ").split(", ")}
                assertEquals(2,result.size)
                assertEquals(names.sorted(),result.flatten().sorted())
                assertEquals(listOf(2,3),result.map{it.size}.sorted())
            }
        }
    }
    @Test fun keepsBadOrLiteralInputsFromTheAgent(){
        for(goal in listOf("Kura çek: Ece, ECE","Kura çek: yalnız","Takımlara ayır: 5 | Ece, Deniz",
            "Rastgele sayı seç: 10 ile 1","Rastgele sayı seç: 1 ile 10 ve mesaj gönder")){
            assertTrue(goal,RandomChoice.isRequest(goal))
            assertNull(goal,RandomChoice.draw(goal,Random(0)))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
        val literal="Listeden birini seç: Ece; Wi-Fi aç ve sonucu sesli oku"
        assertEquals(TaskRouting.Route.RANDOM_CHOICE,TaskRouting.choose(literal,true,true,true,true))
        assertFalse(RemotePlan.eligible(literal))
    }
}
