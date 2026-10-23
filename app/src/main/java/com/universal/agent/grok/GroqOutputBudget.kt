package com.universal.agent.grok

/** Numeric statistics only. Keep headroom for reasoning; never learn from rejected/partial output. */
object GroqOutputBudget {
    private val samples=linkedMapOf<String,ArrayDeque<Long>>()
    private val ceilings=linkedMapOf<String,Long>()
    @Synchronized fun cap(modelPrefix:String,tokens:Long) {
        if(tokens !in 1..32768) return
        ceilings[modelPrefix]=tokens
        while(ceilings.size>32) ceilings.remove(ceilings.keys.first())
    }
    @Synchronized fun limit(key:String,baseline:Long,floor:Long):Long {
        val ceiling=ceilings.filterKeys {key.startsWith("$it/")}.values.minOrNull() ?: baseline
        val maximum=minOf(baseline,ceiling)
        val recent=samples[key] ?: return maximum
        if(recent.size<2) return maximum
        val padded=kotlin.math.ceil((recent.max()*1.35+64)/64).toLong()*64
        return padded.coerceIn(minOf(floor,maximum),maximum)
    }
    @Synchronized fun validated(key:String,completionTokens:Long) {
        if(completionTokens !in 1..32768) return
        val recent=samples.remove(key) ?: ArrayDeque()
        recent.addLast(completionTokens)
        while(recent.size>8) recent.removeFirst()
        samples[key]=recent
        while(samples.size>32) samples.remove(samples.keys.first())
    }
    @Synchronized fun invalidate(key:String) {samples.remove(key)}
}
