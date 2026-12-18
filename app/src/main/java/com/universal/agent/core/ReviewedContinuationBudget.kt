package com.universal.agent.core

/** A new approval does not renew the originating free task's time or request allowance. */
internal object ReviewedContinuationBudget {
    data class Remaining(val requests:Int,val millis:Long)
    fun remaining(requestLimit:Int,used:Int,deadline:Long,now:Long):Remaining? {
        val requests=(requestLimit-used).coerceAtLeast(0)
        val millis=(deadline-now).coerceAtLeast(0)
        return if(requests>0 && millis>0) Remaining(requests,millis) else null
    }
}
