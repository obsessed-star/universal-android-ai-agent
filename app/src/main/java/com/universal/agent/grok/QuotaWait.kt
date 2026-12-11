package com.universal.agent.grok

import kotlinx.coroutines.delay

/** No API request is made while waiting. A local interruption returns control to the agent loop. */
class QuotaWaitInterrupted : RuntimeException("Local interruption needs a fresh decision")

object QuotaWait {
    suspend fun await(duration:Long, observer:suspend ()->Boolean = {false},
        pause:suspend (Long)->Unit = {delay(it)}, clock:()->Long = {System.nanoTime()/1_000_000}) {
        val started=clock()
        while(clock()-started<duration) {
            if(observer()) throw QuotaWaitInterrupted()
            pause(minOf(2000L,(duration-(clock()-started)).coerceAtLeast(0)))
        }
    }
}
