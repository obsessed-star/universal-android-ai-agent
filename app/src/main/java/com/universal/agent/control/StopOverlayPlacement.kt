package com.universal.agent.control

/** Move only our own stop control; never adjust an app target or its coordinates. */
object StopOverlayPlacement {
    fun away(width:Int,height:Int,buttonWidth:Int,buttonHeight:Int,x:Int,y:Int,endX:Int,endY:Int):Pair<Int,Int>? {
        val inset=8
        val right=width-buttonWidth-inset;val bottom=height-buttonHeight-inset
        if(right<inset || bottom<inset) return null
        val left=minOf(x,endX)-inset;val top=minOf(y,endY)-inset
        val farRight=maxOf(x,endX)+inset;val farBottom=maxOf(y,endY)+inset
        return listOf(Pair(inset,inset),Pair(right,inset),Pair(inset,bottom),Pair(right,bottom)).firstOrNull {(a,b)->
            a+buttonWidth<left || a>farRight || b+buttonHeight<top || b>farBottom
        }
    }
}
