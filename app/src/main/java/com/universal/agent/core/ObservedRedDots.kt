package com.universal.agent.core

/** Independent per-surface badge history. An unseen badge never becomes clear by navigation. */
internal class ObservedRedDots {
    enum class State { UNKNOWN, PRESENT, CLEAR }
    private val states=linkedMapOf<String,State>()
    private var previousRead=emptyMap<String,Boolean?>()
    private var previousFrame:Any?=null
    private var overflow=false

    fun interrupt() {
        previousRead=emptyMap()
        previousFrame=null
    }

    fun observe(frame:Any, reading:Map<String,Boolean?>) {
        if(frame===previousFrame) return
        for((key,value) in reading) {
            if(key !in states && states.size>=192) {overflow=true;continue}
            val initial=states[key]?:State.UNKNOWN
            states[key]=when(value) {
                true -> State.PRESENT
                null -> if(initial==State.PRESENT) initial else State.UNKNOWN
                false -> if(previousRead[key]==false) State.CLEAR else initial
            }
        }
        previousFrame=frame
        previousRead=reading.toMap()
    }

    fun invalidateClearEvidence() {
        for(entry in states.entries) if(entry.value==State.CLEAR) entry.setValue(State.UNKNOWN)
        interrupt()
    }

    fun hasMarkedEventChild(categoryGrid:String):Boolean =
        categoryGrid.matches(Regex("[0-9]{1,2},[0-9]{1,2}")) && states.any { (key,state) ->
            state==State.PRESENT && key.startsWith("event/") && key.contains("/category:"+categoryGrid+"/")
        }

    fun tally(state:State)=states.values.count {it==state}
    fun validated():Boolean=states.isNotEmpty() && !overflow && states.values.all {it==State.CLEAR}
}
